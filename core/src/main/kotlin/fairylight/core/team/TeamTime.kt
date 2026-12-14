package fairylight.core.team

import fairylight.core.event.EventInfo

/**
 * Which sender times a team phone believes. The time inside a team message cannot be changed
 * on the way, but a sender with a wrong clock (or a broken phone) could still claim any time,
 * so only times around the event and not far ahead of this phone's clock are accepted.
 */
object TeamTime {
    private const val SLACK_MILLIS = 60 * 60_000L
    private const val MAX_AHEAD_MILLIS = 10 * 60_000L

    fun plausible(atWall: Long, event: EventInfo, nowWall: Long): Boolean =
        atWall >= event.createdAtMillis - SLACK_MILLIS &&
            atWall <= event.expiresAtMillis + SLACK_MILLIS &&
            atWall <= nowWall + MAX_AHEAD_MILLIS
}
