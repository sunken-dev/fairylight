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
    Instant.ofEpochMilli(wallMillis).atZone(TimeZone.systemDefault()).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

@Composable
internal fun personText(identity: GuestIdentity, who: String?): String = when {
    who == null -> stringResource(R.string.sighting_unknown_person)
    isWristNumber(identity, who) -> stringResource(R.string.sighting_number, who)
    else -> who
}

/** A wrist number when the event allows them and the text is only digits. */
internal fun isWristNumber(identity: GuestIdentity, who: String): Boolean = identity.allowsNumber && who.isNotEmpty() && who.all(Char::isDigit)
