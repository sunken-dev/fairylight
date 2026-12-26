package fairylight.sunken.dev.team

import android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS
import android.app.NotificationManager.INTERRUPTION_FILTER_ALL
import android.app.NotificationManager.INTERRUPTION_FILTER_NONE
import android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmsBlockedTest {
    @Test
    fun only_total_silence_and_a_do_not_disturb_without_alarms_block_them() {
        assertEquals(true, alarmsBlocked(INTERRUPTION_FILTER_NONE, alarmsArePriority = true))
        assertEquals(true, alarmsBlocked(INTERRUPTION_FILTER_PRIORITY, alarmsArePriority = false))
        assertEquals(false, alarmsBlocked(INTERRUPTION_FILTER_PRIORITY, alarmsArePriority = true))
        assertEquals(false, alarmsBlocked(INTERRUPTION_FILTER_ALARMS, alarmsArePriority = false))
        assertEquals(false, alarmsBlocked(INTERRUPTION_FILTER_ALL, alarmsArePriority = false))
    }
}
