package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import fairylight.core.ZoneId
import fairylight.core.event.EventInfo
import fairylight.core.event.GuestIdentity
import fairylight.sunken.dev.R
import java.time.Instant
import java.time.ZoneId as TimeZone
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun zoneName(event: EventInfo, zone: ZoneId?): String =
    zone?.value?.let(event.zones::getOrNull) ?: stringResource(R.string.alert_zone_unknown)

@Composable
internal fun ago(now: Long, at: Long): String {
    val minutes = ((now - at).coerceAtLeast(0) / 60_000).toInt()
    return if (minutes == 0) stringResource(R.string.just_now) else pluralStringResource(R.plurals.minutes_ago, minutes, minutes)
}

/** Digits of equal width, so changing times ("3 min ago") never shift the text around them. */
internal val TabularNumbers = TextStyle(fontFeatureSettings = "tnum")

internal fun clockTime(wallMillis: Long): String =
    Instant.ofEpochMilli(wallMillis).atZone(TimeZone.systemDefault()).format(CLOCK_24H)

/**
 * Who a report is about, for putting reports of one person together: a number in it decides
 * (wristbands are unique), otherwise the name, ignoring case and extra spaces; null for nobody.
 */
internal fun personKey(who: String?): String? {
    val text = who?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    Regex("\\d+").find(text)?.let { return "#" + it.value }
    return text.lowercase().split(Regex("\\s+")).joinToString(" ")
}

/** Times are always on the 24-hour clock, whatever the phone's locale (user decision 2026-12-15). */
internal val CLOCK_24H: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** The phone's short date with a 24-hour time, e.g. "16/12/2026 08:00". */
internal fun dateAndTime(at: java.time.ZonedDateTime): String =
    at.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)) + " " + at.format(CLOCK_24H)

@Composable
internal fun personText(identity: GuestIdentity, who: String?): String = when {
    who == null -> stringResource(R.string.sighting_unknown_person)
    isWristNumber(identity, who) -> stringResource(R.string.sighting_number, who)
    else -> who
}

/** A wrist number when the event allows them and the text is only digits. */
internal fun isWristNumber(identity: GuestIdentity, who: String): Boolean = identity.allowsNumber && who.isNotEmpty() && who.all(Char::isDigit)
