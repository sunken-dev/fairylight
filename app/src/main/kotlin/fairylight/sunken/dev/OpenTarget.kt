package fairylight.sunken.dev

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** Where tapping a notification or the widget leads inside the app. */
enum class OpenTarget {
    /** The home screen of the phone's mode: start, guest or team home. */
    HOME,

    /** The team home on its Alerts tab. */
    TEAM_ALERTS,

    /** The team home on its Chat tab. */
    TEAM_CHAT,

    /** The team home on its Team tab (teammates and their status). */
    TEAM_STATUS,

    /** The code scanner over the home, to join an event. */
    SCAN;

    /**
     * The tap action of a notification or the widget: brings the running app forward (MainActivity is
     * single-task) and tells it where to go. Each target has its own request code, so taps of
     * different notifications never replace each other.
     */
    fun pendingIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_CODE_BASE + ordinal,
        Intent(context, MainActivity::class.java)
            .putExtra(EXTRA, name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val EXTRA = "fairylight.open"
        private const val REQUEST_CODE_BASE = 100

        /** The target a tap asked for; null for any other way of opening the app. */
        fun from(intent: Intent?): OpenTarget? = intent?.getStringExtra(EXTRA)?.let { name -> entries.firstOrNull { it.name == name } }
    }
}
