package fairylight.sunken.dev.team

import fairylight.core.BeaconSetupMessage
import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.core.MeshNode
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.event.Beacon
import fairylight.core.team.TeamMessage
import fairylight.core.team.TeamTime
import fairylight.sunken.dev.crypto.BeaconKeyring
import fairylight.sunken.dev.crypto.BeaconReporter
import java.security.SecureRandom
import kotlin.random.Random
import kotlin.random.asKotlinRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * What a beacon does besides passing messages on: it reports whom it hears, adds its zone to alerts
 * it hears directly and that came without one, and takes a new zone from the team. It has no key to
 * read anything the team or guests write.
 */
class BeaconSession(
    private val beacon: Beacon,
    private val node: MeshNode,
    parent: CoroutineScope,
    private val random: Random = SecureRandom().asKotlinRandom(),
    private val wallClock: () -> Long = System::currentTimeMillis,
    /** Phones this one hears right now, with signal strength. */
    private val neighbours: () -> Map<PeerId, Int> = { emptyMap() },
    /** Those of [neighbours] that say they are beacons. */
    private val beaconsHeard: () -> Set<PeerId> = { emptySet() },
    /** This phone's battery; null when unknown or not shared (Settings). */
    private val battery: suspend () -> BatteryLevel? = { null },
    /** The team gave this beacon another zone. */
    private val onSetup: suspend (Beacon) -> Unit,
) : AutoCloseable {
    private val job = SupervisorJob(parent.coroutineContext[Job])
    private val scope = CoroutineScope(parent.coroutineContext + job)
    private val setup = beacon.setup
    private val reporter = BeaconReporter(beacon)
    private val placed = HashSet<MessageId>()
    private var newestSetupAt = setup.atWall

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { node.delivered.collect(::onDelivered) }
        scope.launch {
            delay(random.nextLong(0, FIRST_HEARTBEAT_JITTER_MILLIS + 1))
            // The first report knows few neighbours yet; a second one soon after fills in the map.
            sendHeartbeat()
            delay(SECOND_HEARTBEAT_MILLIS)
            while (isActive) {
                sendHeartbeat()
                delay(setup.heartbeatMinutes * 60_000L + random.nextLong(0, HEARTBEAT_JITTER_MILLIS + 1))
            }
        }
    }

    private suspend fun onDelivered(env: Envelope) {
        if (env.eventId != setup.eventId) return
        when (val body = env.body) {
            is GuestAlert -> if (body.zone == null && env.hops <= 1 && placed.add(env.id)) addZoneLater(env.id)
            is BeaconSetupMessage -> if (body.beaconId == beacon.keys.public.id) onSetupMessage(body)
            else -> Unit
        }
    }

    private suspend fun onSetupMessage(message: BeaconSetupMessage) {
        val newer = BeaconKeyring.open(message, beacon.keys) ?: return
        val at = newer.setup.atWall
        if (at <= newestSetupAt || !newer.setup.isOfSameEvent(setup) || !TeamTime.plausible(at, setup.event, wallClock())) return
        newestSetupAt = at
        onSetup(newer)
    }

    /** The random pause keeps several beacons that heard the same alert from all sending at once. */
    private fun addZoneLater(alertId: MessageId) {
        scope.launch {
            delay(random.nextLong(0, ZONE_JITTER_MILLIS + 1))
            node.send(reporter.report(TeamMessage.AlertZone(alertId, wallClock(), setup.zone), shortLived = false), setup.eventId)
        }
    }

    /** A beacon cannot tell guests from team phones, so it names other beacons first, then the strongest phones it hears; team phones keep only those they know. */
    private suspend fun sendHeartbeat() {
        val beacons = beaconsHeard()
        val heard = neighbours().filterKeys { it != node.self }.entries
            .sortedWith(compareByDescending<Map.Entry<PeerId, Int>> { it.key in beacons }.thenByDescending { it.value })
        val level = battery()
        val report = TeamMessage.Neighbors(
            member = beacon.keys.public.id,
            atWall = wallClock(),
            peer = node.self.value,
            role = TeamMessage.DeviceRole.ANCHOR,
            zone = setup.zone,
            name = null,
            othersInRange = (heard.size - TeamMessage.MAX_HEARD).coerceAtLeast(0),
            heard = heard.take(TeamMessage.MAX_HEARD).map { TeamMessage.Heard(it.key.value, it.value) },
            battery = level?.percent,
            charging = level?.charging == true,
        )
        node.send(reporter.report(report, shortLived = true), setup.eventId)
    }

    override fun close() = job.cancel()

    private companion object {
        const val FIRST_HEARTBEAT_JITTER_MILLIS = 10_000L
        const val SECOND_HEARTBEAT_MILLIS = 90_000L
        const val HEARTBEAT_JITTER_MILLIS = 30_000L
        const val ZONE_JITTER_MILLIS = 1_000L
    }
}
