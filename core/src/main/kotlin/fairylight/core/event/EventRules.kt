package fairylight.core.event

import java.security.MessageDigest

enum class TeamCodeDecision { ACCEPT_NEWER, SAME, REJECT_OLDER, CONFLICT_KEEP_CURRENT, CONFLICT_TAKE_SCANNED, OTHER_EVENT, KEYS_CHANGED }

/** Time and version rules from the plan's "Event setup and security" section. */
object EventRules {
    private const val HOUR = 3_600_000L
    /** Codes stay valid this long after the party ends, so late calls can still be answered. */
    const val EXPIRY_AFTER_END = 4 * HOUR
    private const val CLOCK_TOLERANCE = HOUR
    private const val MAX_WIPE_DELAY = HOUR

    fun defaultExpiry(endMillis: Long): Long = endMillis + EXPIRY_AFTER_END

    /** Offline nothing corrects the clock, so warn when it disagrees with the code. */
    fun clockLooksWrong(nowWall: Long, event: EventInfo): Boolean =
        event.createdAtMillis - nowWall > CLOCK_TOLERANCE || nowWall > event.expiresAtMillis

    /** An open alert or missing person delays the wipe, by an hour at most (user decision). */
    fun shouldWipe(nowWall: Long, event: EventInfo, somethingOpen: Boolean): Boolean = when {
        nowWall < event.expiresAtMillis -> false
        nowWall - event.expiresAtMillis >= MAX_WIPE_DELAY -> true
        else -> !somethingOpen
    }

    /** Keys only change by scanning; a newer version wins, and equal versions with different keys resolve the same way on every phone. */
    fun compareTeamCodes(current: TeamCode, scanned: TeamCode): TeamCodeDecision = when {
        current.event.eventId != scanned.event.eventId -> TeamCodeDecision.OTHER_EVENT
        scanned.event.version < current.event.version -> TeamCodeDecision.REJECT_OLDER
        // Guests cannot rescan, so the signing and wrist keys never change within an event.
        !scanned.signingKey.contentEquals(current.signingKey) ||
            !scanned.wristPrivateKey.contentEquals(current.wristPrivateKey) -> TeamCodeDecision.KEYS_CHANGED
        scanned.event.version > current.event.version -> TeamCodeDecision.ACCEPT_NEWER
        scanned == current -> TeamCodeDecision.SAME
        compareUnsigned(digest(scanned), digest(current)) > 0 -> TeamCodeDecision.CONFLICT_TAKE_SCANNED
        else -> TeamCodeDecision.CONFLICT_KEEP_CURRENT
    }

    /** Hash of the whole code, so any difference decides the same way on every phone. */
    private fun digest(code: TeamCode): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(CodeFormat.encodeTeam(code).encodeToByteArray())

    private fun compareUnsigned(a: ByteArray, b: ByteArray): Int {
        for (i in 0 until minOf(a.size, b.size)) {
            val c = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (c != 0) return c
        }
        return a.size - b.size
    }
}
