package fairylight.sunken.dev.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ZoneId
import fairylight.core.Radio
import fairylight.core.Received
import fairylight.core.ReplyVerifier
import fairylight.core.ble.Adverts
import fairylight.core.ble.AlertAdvert
import fairylight.core.ble.FastPath
import fairylight.core.ble.MeshTiming
import fairylight.core.ble.PeerTable
import fairylight.core.ble.PresenceAdvert
import fairylight.core.ble.ScanThrottle
import fairylight.core.ble.SyncScheduler
import fairylight.core.ble.eventTag
import fairylight.core.find.UwbAnswer
import fairylight.core.find.UwbHandshake
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

data class RadioState(
    val running: Boolean = false,
    val bluetoothOn: Boolean = false,
    val canAdvertise: Boolean = false,
    val secondAdvertisingSet: Boolean = true,
    val lastError: String? = null,
)

/**
 * The real radio: advertisements for presence and guest alerts, a filtered scan, and short
 * GATT syncs with phones whose digest differs. Failures are logged and counted, never thrown.
 */
@SuppressLint("MissingPermission") // Started only when the setup guide reports the permissions as granted.
class BleRadio(
    private val context: Context,
    private val clock: MonotonicClock,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
    private val ownEvent: () -> EventId?,
    private val ownAlertOpen: () -> Boolean,
    /** Set when this phone is an anchor: its zone goes into every presence advert. */
    private val anchorZone: () -> ZoneId? = { null },
    /** Checks "someone is coming" replies, so a call nobody needs to hear any more is no longer repeated; null without an event code. */
    replyVerifier: () -> ReplyVerifier? = { null },
    /** Answers a team phone's UWB handshake sent over the sync exchange; refuses without one. */
    private val answerUwb: suspend (ByteArray) -> ByteArray = { UwbHandshake.answer(UwbAnswer.Refused) },
    /** Sends one request to a phone's sync server; null uses the GATT client of the started radio. */
    private val sync: (suspend (BluetoothDevice, ByteArray) -> ByteArray?)? = null,
) : Radio {
    private val peerTable = PeerTable(clock)
    private val scheduler = SyncScheduler(clock)
    private val fastPath = FastPath(clock, replyVerifier, ownEvent)
    private val devices = ConcurrentHashMap<PeerId, BluetoothDevice>()
    private val _incoming = MutableSharedFlow<Received>(extraBufferCapacity = 256)
    private val _samples = MutableSharedFlow<Pair<PeerId, Int>>(extraBufferCapacity = 64)
    private val _state = MutableStateFlow(RadioState())
    private val _transmitFailures = MutableStateFlow(0)
    private val _lastSync = MutableStateFlow<Map<PeerId, Long>>(emptyMap())

    /** One GATT exchange from this phone at a time: sync pulls and [exchange]. */
    private val exchanges = Mutex()

    private lateinit var node: MeshNode
    private var adapter: BluetoothAdapter? = null
    private var advertiser: BleAdvertiser? = null
    private var scanner: BleScanner? = null
    private var server: GattSyncServer? = null
    private var client: GattSyncClient? = null
    private var loops: Job? = null
    private var receiverRegistered = false

    /** Set by [start], cleared by [stop]: Bluetooth coming back on restarts only a wanted radio. */
    @Volatile private var wanted = false

    override val peers: StateFlow<Set<PeerId>> = peerTable.peers
    override val incoming: Flow<Received> = _incoming.asSharedFlow()

    /** Every signal-strength reading of a peer, for the warmer/colder meter; while collected, the scan runs in low-latency mode. */
    val samples: SharedFlow<Pair<PeerId, Int>> = _samples.asSharedFlow()
    val state: StateFlow<RadioState> = _state.asStateFlow()
    val transmitFailures: StateFlow<Int> = _transmitFailures.asStateFlow()
    val lastSync: StateFlow<Map<PeerId, Long>> = _lastSync.asStateFlow()

    fun rssi(peer: PeerId): Int? = peerTable.rssi(peer)

    /** Zone of the strongest anchor heard in the last 30 s, for a guest alert and as a hint where a team member is. */
    fun strongestAnchorZone(): ZoneId? {
        val event = ownEvent() ?: return null
        return peerTable.strongestAnchor(ANCHOR_MAX_AGE_MILLIS, eventTag(event))
    }

    /** Other beacons of this phone's event. */
    fun beaconsHeard(): Set<PeerId> = peerTable.anchors(eventTag(ownEvent()))

    /** Phones advertising an open call, for the Find meter when the caller is not known. */
    fun openCallers(): Set<PeerId> = peerTable.openAlertPeers(eventTag(ownEvent()))

    fun attach(node: MeshNode) {
        this.node = node
    }

    override suspend fun broadcast(envelope: Envelope) {
        fastPath.relay(envelope)
    }

    /** The sync server's answer: the request's first byte tells a UWB handshake from a pull. */
    internal suspend fun answer(request: ByteArray): ByteArray =
        if (request.firstOrNull() == UwbHandshake.FORMAT) answerUwb(request) else node.answerSync(request)

    /**
     * One request over the sync exchange to [peer], such as a UWB handshake; null when the peer
     * was not heard directly, the radio is off or the exchange failed. It waits for a sync pull
     * under way: the peer's sync server keeps one request per phone, so two at once would mix.
     */
    suspend fun exchange(peer: PeerId, request: ByteArray): ByteArray? = devices[peer]?.let { exchange(it, request) }

    internal suspend fun exchange(device: BluetoothDevice, request: ByteArray): ByteArray? = inTurn(device, request)

    /** One sync pull from [device]: the answer to this phone's sync request. */
    internal suspend fun pull(device: BluetoothDevice): ByteArray? = inTurn(device, node.syncRequest())

    /** Waits for any other exchange from this phone first: the peer's sync server keeps one request per phone. */
    private suspend fun inTurn(device: BluetoothDevice, request: ByteArray): ByteArray? = exchanges.withLock {
        if (sync != null) sync.invoke(device, request) else client?.sync(device, request)
    }

    /** Stops repeating the call [alertId] in advertisements, e.g. once the team resolved it. */
    fun stopRelaying(alertId: MessageId) = fastPath.settle(alertId)

    @Synchronized
    fun start() {
        wanted = true
        if (loops != null) return
        val bluetooth = context.getSystemService(BluetoothManager::class.java)?.adapter
        adapter = bluetooth
        registerStateReceiver()
        if (bluetooth == null || !bluetooth.isEnabled) {
            _state.update { it.copy(running = false, bluetoothOn = false) }
            return
        }
        advertiser = BleAdvertiser(bluetooth, clock::nowMillis, log) { _transmitFailures.update { it + 1 } }
        scanner = BleScanner(bluetooth, ScanThrottle(clock), clock::nowMillis, log, ::onScanResult)
        server = GattSyncServer(context, scope, ::answer, log).also { it.start() }
        client = GattSyncClient(context, log)
        _state.update { RadioState(running = true, bluetoothOn = true, canAdvertise = advertiser?.canAdvertise == true) }
        loops = scope.launch {
            launch { contained("advertise") { advertiseLoop() } }
            launch { contained("scan") { scanLoop() } }
            launch { contained("sync") { syncLoop() } }
        }
        log("radio started")
    }

    @Synchronized
    fun stop() {
        wanted = false
        halt()
    }

    /** Stops radio activity but keeps the wish to run (used while Bluetooth is off). */
    @Synchronized
    private fun halt() {
        loops?.cancel()
        loops = null
        advertiser?.stop()
        scanner?.stop()
        server?.stop()
        advertiser = null
        scanner = null
        server = null
        _state.update { it.copy(running = false) }
        log("radio stopped")
    }

    private suspend fun contained(name: String, loop: suspend () -> Unit) = restartOnFailure(LOOP_RESTART_MILLIS, { e ->
        log("$name loop failed: ${e.javaClass.simpleName}")
        _transmitFailures.update { it + 1 }
    }, loop)

    private suspend fun advertiseLoop() {
        var alternate = false
        while (currentCoroutineContext().isActive) {
            val self = node.self
            val open = ownAlertOpen()
            val presence = Adverts.encode(PresenceAdvert(self, eventTag(ownEvent()), node.digest.value, open, anchorZone()))
            val alerts = fastPath.current()
            val ad = advertiser ?: return
            if (alerts.isEmpty()) {
                ad.showAlert(null)
                ad.showPresence(presence, lowLatency = open)
            } else {
                val alert = Adverts.encode(alerts[(clock.nowMillis() / MeshTiming.ADVERT_ALTERNATE_MILLIS % alerts.size).toInt()])
                if (ad.showAlert(alert)) {
                    ad.showPresence(presence, lowLatency = open)
                } else {
                    alternate = !alternate
                    ad.showPresence(if (alternate) alert else presence, lowLatency = true)
                }
            }
            _state.update { it.copy(secondAdvertisingSet = ad.secondAdvertisingSetAvailable()) }
            delay(MeshTiming.ADVERT_ALTERNATE_MILLIS)
        }
    }

    private suspend fun scanLoop() {
        while (currentCoroutineContext().isActive) {
            scanner?.ensure(wantLowLatency = wantsLowLatencyScan())
            // Expired heartbeats leave the advertised digest, so peers do not pull for them.
            node.expireStale()
            val before = peerTable.peers.value
            peerTable.tick()
            (before - peerTable.peers.value).forEach { gone ->
                scheduler.forget(gone)
                devices.remove(gone)
            }
            delay(SCAN_CHECK_MILLIS)
        }
    }

    /** Fast scanning while a call is open or repeated, or while someone follows [samples] (the Find meter needs several readings a second). */
    internal fun wantsLowLatencyScan(): Boolean =
        ownAlertOpen() || fastPath.current().isNotEmpty() || _samples.subscriptionCount.value > 0

    private suspend fun syncLoop() {
        while (currentCoroutineContext().isActive) {
            delay(SYNC_CHECK_MILLIS)
            val ours = node.digest.value
            val peer = peerTable.peers.value.firstOrNull { peer ->
                val presence = peerTable.presence(peer)
                presence != null && devices.containsKey(peer) && scheduler.shouldSync(peer, presence.digest, ours)
            } ?: continue
            val theirDigest = peerTable.presence(peer)?.digest ?: continue
            val device = devices[peer] ?: continue
            val ok = scheduler.pullOnce(peer, theirDigest, log) {
                pull(device)?.let { answer -> node.applySync(answer, peer).worthPullingAgain }
            }
            if (ok) _lastSync.update { it + (peer to clock.nowMillis()) } else log("sync with a peer failed")
        }
    }

    private fun onScanResult(result: ScanResult) {
        val payload = result.scanRecord?.getServiceData(BleIds.SERVICE_PARCEL) ?: return
        when (val advert = Adverts.decode(payload)) {
            is PresenceAdvert -> {
                if (!::node.isInitialized || advert.peer == node.self) return
                devices[advert.peer] = result.device
                peerTable.heard(advert.peer, result.rssi, advert)
                _samples.tryEmit(advert.peer to result.rssi)
            }
            is AlertAdvert -> {
                val env = fastPath.toEnvelope(advert)
                if (env != null) {
                    _incoming.tryEmit(Received(env, from = PeerId(result.device.address.hashCode())))
                } else if (fastPath.passOn(advert)) {
                    log("alert of another event passed on")
                }
            }
        }
    }

    private fun registerStateReceiver() {
        if (receiverRegistered) return
        ContextCompat.registerReceiver(context, stateReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_ON -> {
                    log("bluetooth on")
                    if (wanted) {
                        halt()
                        start()
                    }
                }
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    log("bluetooth off")
                    halt()
                    _state.update { it.copy(bluetoothOn = false) }
                }
            }
        }
    }

    private companion object {
        const val ANCHOR_MAX_AGE_MILLIS = 30_000L
        const val SCAN_CHECK_MILLIS = 5_000L
        const val SYNC_CHECK_MILLIS = 2_000L
        const val LOOP_RESTART_MILLIS = 5_000L
    }
}

/** Runs [loop] until it returns; an unexpected Bluetooth exception goes to [onFailure] and the loop starts again after [restartMillis]. */
internal suspend fun restartOnFailure(restartMillis: Long, onFailure: (RuntimeException) -> Unit, loop: suspend () -> Unit) {
    while (currentCoroutineContext().isActive) {
        try {
            loop()
            return
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            onFailure(e)
            delay(restartMillis)
        }
    }
}

/**
 * One pull from [peer]: [pull] tells whether its answer brought news, or null without an answer.
 * The scheduler hears how it ended in every case, also when it failed or was cancelled, so the
 * peer can be pulled again later. True when an answer came.
 */
internal suspend fun SyncScheduler.pullOnce(peer: PeerId, theirDigest: Int, log: (String) -> Unit, pull: suspend () -> Boolean?): Boolean {
    started(peer)
    var answered = false
    var gotNews = false
    try {
        val news = pull()
        answered = news != null
        gotNews = news == true
    } catch (e: CancellationException) {
        throw e
    } catch (e: RuntimeException) {
        log("sync error: ${e.javaClass.simpleName}")
    } finally {
        finished(peer, answered, theirDigest, gotNews)
    }
    return answered
}
