package fairylight.core.team

import fairylight.core.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A neighbour as the map knows it: [member] is the device that reported [peer] as its radio id, null when unknown. */
data class HeardLink(val peer: Int, val rssi: Int, val member: Long?)

/** The latest heartbeat of one team phone or anchor, with its neighbours resolved where possible. */
data class NetworkDevice(
    val member: Long,
    val peer: Int,
    val role: TeamMessage.DeviceRole,
    val zone: ZoneId?,
    val name: String?,
    val othersInRange: Int,
    val atWall: Long,
    val heard: List<HeardLink>,
    /** Battery in percent from the newest report; null when unknown or not shared. */
    val battery: Int? = null,
    val charging: Boolean = false,
)

/**
 * Who hears whom among team phones and anchors, from their heartbeats (spec: network view).
 * Only the newest report per device counts; radio ids change when an app restarts, so
 * neighbours are matched to devices by the radio id in each device's newest report.
 */
class NetworkMap {
    private val reports = LinkedHashMap<Long, TeamMessage.Neighbors>()
    private val _devices = MutableStateFlow<List<NetworkDevice>>(emptyList())
    val devices: StateFlow<List<NetworkDevice>> = _devices.asStateFlow()

    @Synchronized
    fun onReport(report: TeamMessage.Neighbors) {
        val known = reports[report.member]
        if (known != null && known.atWall >= report.atWall) return
        reports.remove(report.member)
        reports[report.member] = report
        if (reports.size > MAX_DEVICES) reports.values.minByOrNull { it.atWall }?.let { reports.remove(it.member) }
        publish()
    }

    /** Radio ids of the devices on the map, so a heartbeat lists only team phones and anchors, never guests. */
    @Synchronized
    fun knownPeers(): Set<Int> = reports.values.mapTo(HashSet()) { it.peer }

    private fun publish() {
        val memberByPeer = reports.values.associate { it.peer to it.member }
        _devices.value = reports.values.map { r ->
            NetworkDevice(
                member = r.member,
                peer = r.peer,
                role = r.role,
                zone = r.zone,
                name = r.name,
                othersInRange = r.othersInRange,
                atWall = r.atWall,
                heard = r.heard.map { HeardLink(it.peer, it.rssi, memberByPeer[it.peer]) },
                battery = r.battery,
                charging = r.charging,
            )
        }
    }

    companion object {
        const val MAX_DEVICES = 200
    }
}
