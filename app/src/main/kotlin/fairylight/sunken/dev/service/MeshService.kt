package fairylight.sunken.dev.service

import fairylight.sunken.dev.OpenTarget
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.R
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.event
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import fairylight.sunken.dev.team.AlertRinger
import fairylight.sunken.dev.team.RingPlan
import fairylight.sunken.dev.team.mutedAlert
import fairylight.sunken.dev.team.ringPlans
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps the Bluetooth mesh running with the screen off (foreground service, type
 * connectedDevice). Started only from the visible app; stops itself when its lifetime ends
 * or the guest switches it off from the notification.
 */
class MeshService : Service() {
    private val container get() = (application as FairylightApp).container
    private var loop: Job? = null
    private var ringing: Job? = null
    private val ringer by lazy {
        AlertRinger(
            applicationContext,
            prefs = { container.alertPrefs.value.within(container.events.mode.value.event) },
            escalatedPrefs = { container.alertPrefs.value.escalatedWithin(container.events.mode.value.event) },
            muteIntent = ::muteIntent,
            beforeRinging = { container.alarmPreview.stop() },
            onState = { container.ringingState.value = it },
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_SWITCH_OFF) {
            container.appScope.launch {
                container.awaitReady()
                container.events.mode.value.event?.let { container.settings.switchOffUntil(ServiceLifetime.switchOffUntil(it)) }
                container.techLog.log("service", "switched off by user")
            }
            shutDown()
            return START_NOT_STICKY
        }
        // "Mute 1 min" on the ringing notification; the service then carries on as on any start.
        if (intent?.action == ACTION_MUTE && intent.hasExtra(EXTRA_ALERT_ID)) {
            val alertId = MessageId(intent.getLongExtra(EXTRA_ALERT_ID, 0))
            // After a restart by the system the team session may still be on its way.
            container.appScope.launch {
                container.awaitReady()
                container.team.value?.mute(alertId)
            }
        }
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
        } catch (e: RuntimeException) {
            // Not allowed from the background, or a Bluetooth permission was revoked.
            container.techLog.log("service", "could not start in foreground: ${e.javaClass.simpleName}")
            stopSelf()
            return START_NOT_STICKY
        }
        container.serviceRunning.value = true
        container.radio.start()
        container.wifiRunner.start()
        if (loop == null) loop = container.appScope.launch { keepAlive() }
        if (ringing == null) ringing = container.appScope.launch { ringWhileNeeded() }
        container.techLog.log("service", "started")
        return START_STICKY
    }

    override fun onDestroy() {
        loop?.cancel()
        loop = null
        ringing?.cancel()
        ringing = null
        ringer.stop()
        container.serviceRunning.value = false
        container.wifiRunner.stop()
        container.radio.stop()
        container.techLog.log("service", "stopped")
        super.onDestroy()
    }

    /**
     * Rings while tonight's team session has an alert nobody is coming to (a busy member only once a
     * call escalates, see ringPlan); while it rings for none, shows an alert muted here quietly (see
     * mutedAlert). Stops when the phone leaves team mode.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun ringWhileNeeded() {
        combine(container.team, container.anchorZone) { session, anchorZone -> session.takeIf { anchorZone == null } }
            .flatMapLatest { session ->
                if (session == null) {
                    flowOf(Ringing(null, emptySet(), null))
                } else {
                    combine(ringPlans(session.inbox.alerts, session.busy, session.quiet, now = container.clock::nowMillis), session.silenced, session.muted, session.inbox.alerts) { plan, silenced, muted, alerts ->
                        val quietly = if (plan == null) mutedAlert(alerts, muted.keys, silenced) else null
                        Ringing(plan, silenced + muted.keys, quietly?.let { it to muted.getValue(it.id) })
                    }
                }
            }
            .distinctUntilChanged()
            .collect { (plan, quiet, muted) ->
                val zones = container.events.mode.value.event?.zones.orEmpty()
                val placeOf = { alert: fairylight.core.team.TeamAlert -> alert.zone?.value?.let(zones::getOrNull) }
                if (muted != null) {
                    val (alert, until) = muted
                    val ringsAgainAt = container.wallClock() + (until - container.clock.nowMillis())
                    ringer.showMuted(alert.id, placeOf(alert), alert.teammate, ringsAgainAt)
                    return@collect
                }
                val alert = plan?.alert
                ringer.update(alert?.id, place = alert?.let(placeOf), teammate = alert?.teammate, escalated = plan?.escalated == true, loud = plan?.loud == true, quiet = quiet)
            }
    }

    /** What [ringWhileNeeded] shows: [plan] rings; else [muted] (the alert and its mute's end, monotonic) is shown quietly. */
    private data class Ringing(val plan: RingPlan?, val quiet: Set<MessageId>, val muted: Pair<fairylight.core.team.TeamAlert, Long>?)

    private suspend fun keepAlive() {
        // After a restart by the system the stored event is still being read: no event yet is not the end of one.
        if (!container.ready.value) {
            container.awaitReady()
            refreshNotification()
        }
        var lastBeat = 0L
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            val now = container.wallClock()
            container.wipeIfExpired()
            val prefs = container.settings.service.first()
            val mode = container.events.mode.value
            val event = mode.event
            val phase = container.realTracker.state.value.phase
            val alertOpen = phase == GuestPhase.SENT || phase == GuestPhase.RECEIVED
            if (!ServiceLifetime.shouldRun(now, event, prefs.switchedOffUntil, alertOpen)) {
                if (event == null && !afterFarewell()) {
                    refreshNotification()
                    continue
                }
                container.techLog.log("service", "lifetime over")
                container.settings.heartbeat(now, bootCount(this), expected = false)
                shutDown()
                return
            }
            if (now - lastBeat >= HeartbeatGap.HEARTBEAT_MILLIS) {
                container.settings.heartbeat(now, bootCount(this), expected = true)
                container.techLog.log("service", "heartbeat peers=${container.radio.peers.value.size}")
                lastBeat = now
            }
            // Leaving the event stops the mesh at once, not at the next check.
            val changed = withTimeoutOrNull(CHECK_MILLIS) { container.events.mode.changeFrom(mode) } ?: continue
            when (ServiceLifetime.afterModeChange(changed.event)) {
                ModeChange.STOP -> {
                    if (!afterFarewell()) {
                        refreshNotification()
                        continue
                    }
                    container.techLog.log("service", "event left")
                    shutDown()
                    return
                }
                // A guest who joins the team loses the switch-off action (team phones stay on duty).
                ModeChange.REFRESH_NOTIFICATION -> getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
            }
        }
    }

    private fun muteIntent(alertId: MessageId): PendingIntent = PendingIntent.getService(
        this, 2, Intent(this, MeshService::class.java).setAction(ACTION_MUTE).putExtra(EXTRA_ALERT_ID, alertId.value),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Shows the current event in the ongoing notification, e.g. one joined during a goodbye. */
    private fun refreshNotification() = getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())

    /** Waits for a leaving team phone's goodbye to go out; false when an event was joined meanwhile. */
    private suspend fun afterFarewell(): Boolean {
        kotlinx.coroutines.delay(container.farewell.remainingMillis())
        return container.events.mode.value.event == null
    }

    private fun shutDown() {
        container.appScope.launch { container.settings.heartbeat(container.wallClock(), bootCount(this@MeshService), expected = false) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Some phones keep a foreground notification that was re-posted; remove it for sure.
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.service_channel), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            },
        )
        val open = OpenTarget.HOME.pendingIntent(this)
        val switchOff = PendingIntent.getService(
            this, 1, Intent(this, MeshService::class.java).setAction(ACTION_SWITCH_OFF), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.service_title))
            .setContentText(container.events.mode.value.event?.name?.let { getString(R.string.service_text, it) })
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        // Guests leaving early may switch off; team phones stay on duty (spec).
        if (container.events.mode.value !is EventMode.Team) builder.addAction(0, getString(R.string.service_switch_off), switchOff)
        return builder.build()
    }

    companion object {
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL_ID = "mesh"
        private const val ACTION_SWITCH_OFF = "fairylight.sunken.dev.SWITCH_OFF"
        private const val ACTION_MUTE = "fairylight.sunken.dev.MUTE"
        private const val EXTRA_ALERT_ID = "alert"
        private const val CHECK_MILLIS = 60_000L

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, MeshService::class.java))
        }

        fun bootCount(context: Context): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    }
}
