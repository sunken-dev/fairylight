package fairylight.sunken.dev.team

import android.app.NotificationManager
import android.os.Build

/** Whether Do Not Disturb now keeps alarms from ringing and vibrating; no app can get past that. */
fun alarmsBlocked(manager: NotificationManager): Boolean {
    // Before Android 11 an app cannot read whether alarms are let through; the phone's default lets them.
    val alarmsArePriority = Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
        manager.consolidatedNotificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS != 0
    return alarmsBlocked(manager.currentInterruptionFilter, alarmsArePriority)
}

internal fun alarmsBlocked(filter: Int, alarmsArePriority: Boolean): Boolean = when (filter) {
    NotificationManager.INTERRUPTION_FILTER_NONE -> true
    NotificationManager.INTERRUPTION_FILTER_PRIORITY -> !alarmsArePriority
    else -> false
}
