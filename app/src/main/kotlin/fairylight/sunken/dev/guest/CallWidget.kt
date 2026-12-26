package fairylight.sunken.dev.guest

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.annotation.StringRes
import fairylight.core.GuestAlertState
import fairylight.sunken.dev.AppContainer
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.OpenTarget
import fairylight.sunken.dev.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the call widget shows: what a tap does ([mode]), its [label] and its status line ([status]). */
data class CallWidgetLook(val mode: TileMode, @param:StringRes val label: Int, @param:StringRes val status: Int)

/**
 * The "Call the team" widget for the home and the lock screen. A widget sees taps but no holds, so a
 * tap only arms the call like the tile: it opens the call screen over the lock screen, where the
 * firefly has to be held (LockScreenCallActivity). Without an event it looks different: "Join an
 * event" with a scan icon, and a tap opens the code scanner. On a team phone a tap does nothing, as the tile.
 */
object CallWidget {
    fun look(mode: TileMode, call: GuestAlertState, radioRunning: Boolean) = when (mode) {
        TileMode.NO_CODE -> CallWidgetLook(mode, R.string.widget_join, R.string.join_scan)
        else -> CallWidgetLook(mode, R.string.tile_label, CallTile.subtitle(mode, call, radioRunning))
    }

    fun current(container: AppContainer): CallWidgetLook =
        look(CallTile.modeOf(container.events.mode.value), container.realTracker.state.value, container.radio.state.value.running)

    /** Emits only when what the widget shows changes. */
    fun looks(container: AppContainer): Flow<CallWidgetLook> =
        combine(container.events.mode, container.realTracker.state, container.radio.state) { mode, call, radio ->
            look(CallTile.modeOf(mode), call, radio.running)
        }.distinctUntilChanged()

    /** Redraws every placed widget when its look changes, from the moment the stored event has been read. */
    fun keepUpdated(context: Context, container: AppContainer): Job = container.appScope.launch {
        container.ready.first { it }
        looks(container).collect { show(context, it) }
    }

    /** Draws [ids], or every placed call widget when null; nothing on phones without widgets. */
    fun show(context: Context, look: CallWidgetLook, ids: IntArray? = null) {
        val manager = context.getSystemService(AppWidgetManager::class.java) ?: return
        val widgets = ids ?: manager.getAppWidgetIds(ComponentName(context, CallWidgetProvider::class.java))
        if (widgets.isNotEmpty()) manager.updateAppWidget(widgets, views(context, look))
    }

    fun views(context: Context, look: CallWidgetLook): RemoteViews {
        val label = context.getString(look.label)
        val status = context.getString(look.status)
        val layout = if (look.mode == TileMode.NO_CODE) R.layout.call_widget_join else R.layout.call_widget
        return RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.call_widget_label, label)
            setTextViewText(R.id.call_widget_status, status)
            setContentDescription(R.id.call_widget, "$label. $status")
            setOnClickPendingIntent(R.id.call_widget, tapIntent(context, look.mode))
        }
    }

    /** What a tap opens: the call screen on a guest phone, the code scanner without an event, nothing on a team phone or a beacon. */
    fun tapIntent(context: Context, mode: TileMode): PendingIntent? = when (mode) {
        TileMode.READY -> PendingIntent.getActivity(
            context,
            0,
            Intent(context, LockScreenCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        TileMode.NO_CODE -> OpenTarget.SCAN.pendingIntent(context)
        TileMode.TEAM, TileMode.BEACON -> null
    }
}

/** Draws the call widget when Android asks (placed, resized, after a restart); later changes come from [CallWidget.keepUpdated]. */
class CallWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val container = (context.applicationContext as FairylightApp).container
        if (container.ready.value) {
            CallWidget.show(context, CallWidget.current(container), ids)
            return
        }
        // Right after a cold start the stored event is read first, so a guest is never offered "join".
        val pending: PendingResult? = goAsync()
        container.appScope.launch {
            try {
                container.awaitReady()
                CallWidget.show(context, CallWidget.current(container), ids)
            } finally {
                pending?.finish()
            }
        }
    }
}
