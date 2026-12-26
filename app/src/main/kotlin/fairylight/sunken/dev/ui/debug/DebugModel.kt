package fairylight.sunken.dev.ui.debug

import fairylight.core.AlertReply
import fairylight.core.BeaconReport
import fairylight.core.BeaconSetupMessage
import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.core.GuestCancel
import fairylight.core.PeerId
import fairylight.core.PublicAlert
import fairylight.core.PublicAlertWithdrawal
import fairylight.core.TeamHeartbeat
import fairylight.core.TeamPayload
import fairylight.core.WristNumber
import fairylight.sunken.dev.service.Redaction

data class PeerRow(val peer: PeerId, val rssi: Int?, val secondsSinceSync: Long?)

/** Peers in range, strongest first, with the time since the last successful sync. */
fun peerRows(peers: Set<PeerId>, rssi: (PeerId) -> Int?, lastSync: Map<PeerId, Long>, now: Long): List<PeerRow> =
    peers.map { PeerRow(it, rssi(it), lastSync[it]?.let { at -> (now - at) / 1_000 }) }
        .sortedByDescending { it.rssi ?: Int.MIN_VALUE }

data class MessageRow(val type: String, val ageSeconds: Long, val origin: Int, val hops: Int) {
    /** The message in one line, its origin as a [Redaction.shortId]. */
    fun line(): String = "$type · ${ageSeconds}s · from ${Redaction.shortId(origin)} · hops $hops"
}

/** The type a debug row shows for [env]: on a phone that is not a team phone, every team-only type is just [TEAM_MESSAGE]. */
fun messageRowOf(env: Envelope, ageSeconds: Long, teamPhone: Boolean): MessageRow {
    val teamOnly = when (env.body) {
        is TeamPayload, is TeamHeartbeat, is WristNumber, is BeaconReport, is BeaconSetupMessage -> true
        is GuestAlert, is GuestCancel, is AlertReply, is PublicAlert, is PublicAlertWithdrawal -> false
    }
    val type = if (teamOnly && !teamPhone) TEAM_MESSAGE else env.body.javaClass.simpleName
    return MessageRow(type, ageSeconds, env.origin.value, env.hops)
}

const val TEAM_MESSAGE = "team message"
