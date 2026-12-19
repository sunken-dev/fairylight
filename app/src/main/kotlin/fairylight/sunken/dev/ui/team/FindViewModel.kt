package fairylight.sunken.dev.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.ble.Meter
import fairylight.core.ble.Trend
import fairylight.core.find.DirectionSweep
import fairylight.core.find.Distance
import fairylight.core.find.DistanceWords
import fairylight.core.find.SweepResult
import fairylight.core.find.relativeBearing
import fairylight.core.team.TeamAlertPhase
import fairylight.sunken.dev.find.Heading
import fairylight.sunken.dev.find.UwbState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The compass sweep: a turn on the spot that listens for the direction the signal is strongest in. */
sealed interface SweepState {
    data object Idle : SweepState

    data class Sweeping(val progress: Float) : SweepState

    data class Done(val result: SweepResult, val atMillis: Long) : SweepState
}

/**
 * What the Find screen shows: [following] is the phone measured, [guessing] while it is only the nearest open call;
 * [signal] and [distance] only while that phone is heard.
 * [arrowDegrees] points to the phone relative to where this phone points, only from a fresh sweep that found a direction, clear or rough;
 * [calibrate] asks for a figure-eight while the compass is unreliable; [sweepStale] suggests a new sweep.
 * [uwb] carries its angle only while this phone is held upright in portrait, as only then it points
 * the way; [holdUpright] asks for that while UWB measures an angle and the phone is held otherwise.
 */
data class FindUi(
    val trend: Trend = Trend.LOST,
    val signal: Int? = null,
    val guessing: Boolean = false,
    val following: PeerId? = null,
    val distance: Distance? = null,
    val sweep: SweepState = SweepState.Idle,
    val sweepStale: Boolean = false,
    val arrowDegrees: Float? = null,
    val calibrate: Boolean = false,
    val uwb: UwbState? = null,
    val holdUpright: Boolean = false,
)

/**
 * Follows the phone that called while the Find screen is watched; sampling pauses while it is
 * not (in the background) and ends with it. Alerts heard over the advertisement path do not name
 * their phone ([peer] is PeerId(0)); then the nearest phone that advertises an open call is
 * followed instead, until the caller is known. [uwb] is asked for the followed phone, again
 * whenever that changes, and only while the screen is watched and the call ([callPhase]) is
 * neither resolved nor cancelled, by anyone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FindViewModel(
    private val samples: Flow<Pair<PeerId, Int>>,
    private val rssi: (PeerId) -> Int?,
    private val peer: PeerId,
    private val clock: MonotonicClock,
    private val openCallers: () -> Set<PeerId> = { emptySet() },
    private val currentPeer: () -> PeerId = { peer },
    private val headings: Flow<Heading> = emptyFlow(),
    private val uwb: (PeerId) -> Flow<UwbState?> = { flowOf(null) },
    private val callPhase: Flow<TeamAlertPhase?> = flowOf(null),
) : ViewModel() {
    private var meter = Meter(clock)
    private var following: PeerId? = null
    private var words = DistanceWords()

    // The state below is confined to the main thread: the coroutines of [ui] all run there, one at a
    // time, and startSweep reaches them through a channel.
    private val sweepRequests = Channel<Unit>(Channel.CONFLATED)
    private var sweep = DirectionSweep()
    private var sweepState: SweepState = SweepState.Idle
    private var sweepStartedAt = 0L
    private var heading: Heading? = null
    private var uwbState: UwbState? = null
    private val followed = MutableStateFlow<PeerId?>(null)

    val ui: StateFlow<FindUi> = channelFlow {
        launch {
            samples.collect { (from, value) ->
                if (from != following) return@collect
                meter.sample(value)
                heading?.takeIf { it.reliable && sweepState is SweepState.Sweeping }?.let { sweep.sample(it.degrees, value) }
                send(refresh())
            }
        }
        launch {
            // The compass alone refreshes at most every HEADING_REFRESH_MILLIS; the arrow's animation smooths between.
            headings.onEach { heading = it }.conflate().collect {
                send(refresh())
                delay(HEADING_REFRESH_MILLIS)
            }
        }
        launch {
            val callOver = callPhase.map { it == TeamAlertPhase.RESOLVED || it == TeamAlertPhase.CANCELLED }.distinctUntilChanged()
            combine(followed, callOver, ::Pair)
                .flatMapLatest { (peer, over) ->
                    when {
                        over -> flowOf(UwbState.Unavailable)
                        peer == null -> flowOf(null)
                        // Starts with null, so nothing measured towards the phone followed before is shown for the next one.
                        else -> uwb(peer).onStart { emit(null) }
                    }
                }
                .collect { uwbState = it; send(refresh()) }
        }
        launch { for (request in sweepRequests) { beginSweep(); send(refresh()) } }
        while (true) {
            send(refresh())
            delay(REFRESH_MILLIS)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), FindUi())

    /** Starts a new turn-on-the-spot sweep towards the followed phone. */
    fun startSweep() {
        sweepRequests.trySend(Unit)
    }

    private fun beginSweep() {
        sweep = DirectionSweep()
        sweepStartedAt = clock.nowMillis()
        sweepState = SweepState.Sweeping(0f)
    }

    private fun advanceSweep() {
        if (sweepState !is SweepState.Sweeping) return
        val now = clock.nowMillis()
        val covered = sweep.coveredSectors
        sweepState = if (covered >= SECTORS || now - sweepStartedAt >= SWEEP_MILLIS) {
            SweepState.Done(sweep.result(), now)
        } else {
            SweepState.Sweeping(covered.toFloat() / SECTORS)
        }
    }

    private fun refresh(): FindUi {
        val known = currentPeer().takeIf { it != UNKNOWN }
        val next = known ?: openCallers().maxByOrNull { rssi(it) ?: Int.MIN_VALUE }
        // Only once nothing is followed or the caller became known: hopping between candidates would make the trend useless.
        if (next != following && (following == null || known != null)) {
            following = next
            followed.value = next
            meter = Meter(clock)
            words = DistanceWords()
            sweepState = SweepState.Idle
            uwbState = null
        }
        advanceSweep()
        val trend = if (following == null) Trend.LOST else meter.trend()
        val signal = following?.takeIf { trend != Trend.LOST }?.let(rssi)
        val current = heading
        val done = sweepState as? SweepState.Done
        val stale = done != null && clock.nowMillis() - done.atMillis >= STALE_MILLIS
        val direction = (done?.result as? SweepResult.Direction)?.takeIf { !stale }
        val ranging = uwbState as? UwbState.Ranging
        val angle = ranging?.azimuthDegrees
        // The UWB angle lies in the plane of the phone held upright in portrait; any other way it points nowhere useful.
        val angleHolds = current != null && current.upright && current.portrait
        return FindUi(
            trend = trend,
            signal = signal,
            guessing = known == null && following != null,
            following = following,
            distance = signal?.let(words::update),
            sweep = sweepState,
            sweepStale = stale,
            arrowDegrees = if (direction != null && current != null && current.reliable) {
                relativeBearing(direction.bearingDegrees, current.degrees)
            } else {
                null
            },
            calibrate = sweepState !is SweepState.Idle && current?.reliable == false,
            uwb = if (angle != null && !angleHolds) ranging.copy(azimuthDegrees = null) else uwbState,
            holdUpright = angle != null && current != null && !angleHolds,
        )
    }

    private companion object {
        const val REFRESH_MILLIS = 500L
        const val HEADING_REFRESH_MILLIS = 50L

        /** Measuring and UWB go on this long after the screen is left, so a rotation does not restart them. */
        const val STOP_AFTER_MILLIS = 5_000L
        const val SWEEP_MILLIS = 20_000L
        const val STALE_MILLIS = 60_000L
        const val SECTORS = 12
        val UNKNOWN = PeerId(0)
    }
}
