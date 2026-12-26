package fairylight.sunken.dev.guest

import fairylight.sunken.dev.OpenTarget
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import fairylight.core.GuestAlertTracker
import fairylight.core.GuestPhase
import fairylight.sunken.dev.R
import fairylight.sunken.dev.haptics.ReplyHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/**
 * Tells the guest when the team answered, also with the app closed: one vibration per new
 * state and a silent notification. A state restored after a restart gives no feedback.
 */
class ReplyFeedback(
    private val tracker: GuestAlertTracker,
    private val haptics: ReplyHaptics,
    private val notify: (GuestPhase) -> Unit,
) {
    fun start(scope: CoroutineScope) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var previous = tracker.state.value.phase
            tracker.state.collect { state ->
                if (state.phase != previous) {
                    when (state.phase) {
                        GuestPhase.RECEIVED -> {
                            haptics.received()
                            notify(GuestPhase.RECEIVED)
                        }
                        GuestPhase.COMING -> {
                            haptics.coming()
                            notify(GuestPhase.COMING)
                        }
                        GuestPhase.RESOLVED -> {
                            haptics.resolved()
                            notify(GuestPhase.RESOLVED)
                        }
                        else -> Unit
                    }
                    previous = state.phase
                }
            }
        }
    }
}

/** Silent notification for a reply; nothing when notifications are not allowed. */
class ReplyNotifier(private val context: Context) {
    fun show(phase: GuestPhase) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
        ) {
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.reply_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
            },
        )
        val text = when (phase) {
            GuestPhase.COMING -> context.getString(R.string.guest_state_coming)
            GuestPhase.RESOLVED -> context.getString(R.string.guest_state_resolved) + " " + context.getString(R.string.guest_resolved_detail)
            else -> context.getString(R.string.reply_received)
        }
        val open = OpenTarget.HOME.pendingIntent(context)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private companion object {
        const val CHANNEL_ID = "replies"
        const val NOTIFICATION_ID = 2
    }
}
