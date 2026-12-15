package fairylight.sunken.dev.ui.team

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.TimeZone

class ClockTimeTest {
    @Test
    fun times_are_on_the_24_hour_clock_even_in_a_12_hour_locale() {
        val locale = Locale.getDefault()
        val zone = TimeZone.getDefault()
        try {
            Locale.setDefault(Locale.US)
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            val afternoon = ZonedDateTime.of(2026, 12, 15, 14, 5, 0, 0, ZoneId.of("UTC"))
            assertEquals("14:05", clockTime(afternoon.toInstant().toEpochMilli()))
            assertEquals("12/15/26 14:05", dateAndTime(afternoon))
        } finally {
            Locale.setDefault(locale)
            TimeZone.setDefault(zone)
        }
    }
}
