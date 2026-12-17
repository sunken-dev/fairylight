package fairylight.sunken.dev

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.Envelope
import fairylight.core.GuestAlert
import fairylight.core.EventId
import fairylight.core.GuestPhase
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppContainerTest {
    private val container = ApplicationProvider.getApplicationContext<FairylightApp>().container

    @Test
    fun scanning_entrance_code_lets_the_real_tracker_verify_replies() = runBlocking {
        val now = System.currentTimeMillis()
        val team = EventKeys.newEvent(EventInfo(EventId(3), "Party", now - 1_000, now + 3_600_000, 1, listOf("Bar")))
        container.events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)), deviceSecure = false)
        withTimeout(5_000) { container.realTracker.state.first { it.hasEventCode } }
        assertEquals(EventId(3), container.currentEventId.value)
        container.events.leave()
        withTimeout(5_000) { container.realTracker.state.first { !it.hasEventCode } }
        Unit
    }

    @Test
    fun alert_without_event_is_not_restored_at_start() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        fairylight.sunken.dev.guest.OpenAlertStore(java.io.File(context.filesDir, "open-alert"))
            .save(fairylight.sunken.dev.guest.OpenAlert(fairylight.core.MessageId(42), GuestPhase.SENT, sentAt = 1, receivedAt = null, boot = 0, eventId = null))
        val fresh = AppContainer(context, storageAead = null)
        assertEquals("an alert without an event is not brought back", GuestPhase.IDLE, fresh.realTracker.state.value.phase)
    }

    @Test
    fun restored_alert_of_the_current_event_holds_off_the_wipe() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        val aead = com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.aead.PredefinedAeadParameters.AES256_GCM, EventKeys.config,
        ).getPrimitive(EventKeys.config, com.google.crypto.tink.Aead::class.java)
        val now = System.currentTimeMillis()
        val expired = EventKeys.newEvent(EventInfo(EventId(9), "Party", now - 10 * 3_600_000L, now - 10 * 60_000L, 1, listOf("Bar")))
        fairylight.sunken.dev.event.EventStore(java.io.File(context.filesDir, "event.bin"), aead)
            .write(CodeFormat.encodeEntrance(EventKeys.entranceFor(expired)))
        fairylight.sunken.dev.guest.OpenAlertStore(java.io.File(context.filesDir, "open-alert"))
            .save(fairylight.sunken.dev.guest.OpenAlert(fairylight.core.MessageId(43), GuestPhase.SENT, sentAt = 1, receivedAt = null, boot = 0, eventId = EventId(9)))

        val fresh = AppContainer(context, aead)

        assertEquals(GuestPhase.SENT, fresh.realTracker.state.value.phase)
        assertEquals(fairylight.core.MessageId(43), fresh.realTracker.state.value.alertId)
        assertEquals(false, fresh.wipeIfExpired())
        runBlocking { withTimeout(5_000) { while (fresh.realNode.storedCount == 0) kotlinx.coroutines.delay(10) } }
        assertEquals("the restored alert is offered to the mesh again", 1, fresh.realNode.storedCount)
    }

    @Test
    fun a_taken_back_call_is_offered_to_the_mesh_again_after_a_restart() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        val aead = com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.aead.PredefinedAeadParameters.AES256_GCM, EventKeys.config,
        ).getPrimitive(EventKeys.config, com.google.crypto.tink.Aead::class.java)
        val now = System.currentTimeMillis()
        val event = EventKeys.newEvent(EventInfo(EventId(15), "Party", now - 1_000, now + 3_600_000L, 1, listOf("Bar")))
        fairylight.sunken.dev.event.EventStore(java.io.File(context.filesDir, "event.bin"), aead)
            .write(CodeFormat.encodeEntrance(EventKeys.entranceFor(event)))
        val cancel = fairylight.core.GuestCancel(fairylight.core.MessageId(77), ByteArray(16) { 3 })
        fairylight.sunken.dev.guest.SentCancelStore(java.io.File(context.filesDir, "sent-cancels")).save(EventId(15), listOf(cancel))

        val fresh = AppContainer(context, aead)

        runBlocking { withTimeout(5_000) { while (fresh.realNode.held().none { it.body == cancel }) kotlinx.coroutines.delay(10) } }
        fresh.events.leave()
    }

    @Test
    fun the_call_stays_findable_for_a_while_after_someone_is_coming() {
        val minute = 60_000L
        fun state(phase: fairylight.core.GuestPhase, comingAt: Long? = null) = fairylight.core.GuestAlertState(phase = phase, comingAtMillis = comingAt)
        assertEquals(false, advertisesOpenCall(state(fairylight.core.GuestPhase.IDLE), now = 0))
        assertEquals(true, advertisesOpenCall(state(fairylight.core.GuestPhase.SENT), now = 0))
        assertEquals(true, advertisesOpenCall(state(fairylight.core.GuestPhase.RECEIVED), now = 0))
        assertEquals(true, advertisesOpenCall(state(fairylight.core.GuestPhase.COMING, comingAt = 0), now = 14 * minute))
        assertEquals(false, advertisesOpenCall(state(fairylight.core.GuestPhase.COMING, comingAt = 0), now = 16 * minute))
    }

    @Test
    fun team_mode_runs_a_team_session_until_the_event_is_left() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        val aead = com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.aead.PredefinedAeadParameters.AES256_GCM, EventKeys.config,
        ).getPrimitive(EventKeys.config, com.google.crypto.tink.Aead::class.java)
        val fresh = AppContainer(context, aead, onEventEnded = {})
        assertEquals(null, fresh.team.value)
        val now = System.currentTimeMillis()
        fresh.events.createEvent(EventInfo(EventId(12), "Party", now, now + 3_600_000L, 1, listOf("Bar")))
        runBlocking { withTimeout(5_000) { while (fresh.team.value == null) kotlinx.coroutines.delay(10) } }
        fresh.events.leave()
        runBlocking { withTimeout(5_000) { while (fresh.team.value != null) kotlinx.coroutines.delay(10) } }
    }

    @Test
    fun leaving_a_team_event_is_instant_and_the_goodbye_is_kept_until_it_went_out() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        val aead = com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.aead.PredefinedAeadParameters.AES256_GCM, EventKeys.config,
        ).getPrimitive(EventKeys.config, com.google.crypto.tink.Aead::class.java)
        val fresh = AppContainer(context, aead, onEventEnded = {})
        val now = System.currentTimeMillis()
        fresh.events.createEvent(EventInfo(EventId(14), "Party", now, now + 3_600_000L, 1, listOf("Bar")))
        runBlocking {
            withTimeout(5_000) { while (fresh.team.value == null || fresh.realNode.storedCount == 0) kotlinx.coroutines.delay(10) }
            val started = System.nanoTime()
            fresh.leaveEvent()
            val tookMillis = (System.nanoTime() - started) / 1_000_000
            assertTrue("leaving waited ${tookMillis} ms", tookMillis < fairylight.sunken.dev.service.Farewell.GRACE_MILLIS / 3)
            assertEquals(fairylight.sunken.dev.event.EventMode.None, fresh.events.mode.value)
            kotlinx.coroutines.delay(200)
            assertTrue("the goodbye waits for the radio", fresh.realNode.storedCount > 0)
            withTimeout(fairylight.sunken.dev.service.Farewell.GRACE_MILLIS + 3_000) { while (fresh.realNode.storedCount > 0) kotlinx.coroutines.delay(50) }
        }
    }

    @Test
    fun switching_to_guest_mode_keeps_the_event_and_switching_back_needs_no_scan() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        val aead = com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.aead.PredefinedAeadParameters.AES256_GCM, EventKeys.config,
        ).getPrimitive(EventKeys.config, com.google.crypto.tink.Aead::class.java)
        val fresh = AppContainer(context, aead, onEventEnded = {})
        val now = System.currentTimeMillis()
        fresh.events.createEvent(EventInfo(EventId(13), "Party", now, now + 3_600_000L, 1, listOf("Bar")))
        runBlocking {
            withTimeout(5_000) { while (fresh.team.value == null) kotlinx.coroutines.delay(10) }
            assertTrue(fresh.team.value!!.sendPublicAlert("Exit B is closed"))
            withTimeout(5_000) { fresh.publicAlerts.first { it.isNotEmpty() } }
            val held = fresh.realNode.storedCount
            // Every value the list takes: a mode change empties it, the replay fills it again.
            val sizes = java.util.Collections.synchronizedList(mutableListOf<Int>())
            val watcher = fresh.appScope.launch(kotlinx.coroutines.Dispatchers.Unconfined) { fresh.publicAlerts.collect { sizes += it.size } }
            suspend fun refilledAfterMarker(marker: Int) = withTimeout(5_000) {
                while (true) {
                    val after = synchronized(sizes) { sizes.drop(marker) }
                    if (after.contains(0) && after.last() > 0) break
                    kotlinx.coroutines.delay(10)
                }
            }

            var marker = sizes.size
            assertTrue(fresh.switchToGuest())
            withTimeout(1_000) { while (fresh.team.value != null) kotlinx.coroutines.delay(10) }
            assertTrue((fresh.events.mode.value as fairylight.sunken.dev.event.EventMode.Guest).keptTeam != null)
            assertTrue("nothing of the event is wiped", fresh.realNode.storedCount >= held)
            refilledAfterMarker(marker)

            marker = sizes.size
            assertTrue(fresh.events.switchToTeam())
            withTimeout(5_000) { while (fresh.team.value == null) kotlinx.coroutines.delay(10) }
            refilledAfterMarker(marker)
            watcher.cancel()
            fresh.events.leave()
        }
    }

    @Test
    fun a_switch_that_cannot_be_saved_keeps_the_team_phone() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        val aead = com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.aead.PredefinedAeadParameters.AES256_GCM, EventKeys.config,
        ).getPrimitive(EventKeys.config, com.google.crypto.tink.Aead::class.java)
        val fresh = AppContainer(context, aead, onEventEnded = {})
        val now = System.currentTimeMillis()
        fresh.events.createEvent(EventInfo(EventId(14), "Party", now, now + 3_600_000L, 1, listOf("Bar")))
        val stored = java.io.File(context.filesDir, "event.bin")
        // A directory where the event file belongs: saving the guest-mode choice fails.
        stored.delete()
        java.io.File(stored, "blocker").apply { parentFile!!.mkdirs(); writeText("x") }
        runBlocking {
            withTimeout(5_000) { while (fresh.team.value == null) kotlinx.coroutines.delay(10) }
            assertEquals(false, fresh.switchToGuest())
            assertTrue(fresh.events.mode.value is fairylight.sunken.dev.event.EventMode.Team)
            assertTrue(fresh.team.value != null)
        }
        stored.deleteRecursively()
        fresh.events.leave()
    }

    @Test
    fun with_battery_sharing_off_even_the_first_heartbeat_after_start_has_no_battery() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        @Suppress("DEPRECATION")
        context.sendStickyBroadcast(
            android.content.Intent(android.content.Intent.ACTION_BATTERY_CHANGED)
                .putExtra(android.os.BatteryManager.EXTRA_LEVEL, 50)
                .putExtra(android.os.BatteryManager.EXTRA_SCALE, 100),
        )
        runBlocking { container.settings.setShareBattery(false) }
        val now = System.currentTimeMillis()
        container.events.createEvent(EventInfo(EventId(16), "Party", now, now + 3_600_000L, 1, listOf("Bar")))
        runBlocking {
            val heartbeat = withTimeout(20_000) {
                var found: Envelope? = null
                while (found == null) {
                    found = container.realNode.held().firstOrNull { it.body is fairylight.core.TeamHeartbeat }
                    kotlinx.coroutines.delay(50)
                }
                found
            }
            val report = container.team.value!!.readTeam(heartbeat.body) as fairylight.core.team.TeamMessage.Neighbors
            assertEquals(null, report.battery)
            container.settings.setShareBattery(true)
        }
        container.events.leave()
    }

    @Test
    fun ended_event_is_left_automatically_and_announced() {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        val aead = com.google.crypto.tink.KeysetHandle.generateNew(
            com.google.crypto.tink.aead.PredefinedAeadParameters.AES256_GCM, EventKeys.config,
        ).getPrimitive(EventKeys.config, com.google.crypto.tink.Aead::class.java)
        val now = System.currentTimeMillis()
        val ended = EventKeys.newEvent(EventInfo(EventId(11), "Party", now - 10 * 3_600_000L, now - 1_000L, 1, listOf("Bar")))
        fairylight.sunken.dev.event.EventStore(java.io.File(context.filesDir, "event.bin"), aead)
            .write(CodeFormat.encodeEntrance(EventKeys.entranceFor(ended)))
        val announced = mutableListOf<String>()
        val fresh = AppContainer(context, aead, onEventEnded = { announced += it })

        assertEquals(true, fresh.wipeIfExpired())

        assertEquals(fairylight.sunken.dev.event.EventMode.None, fresh.events.mode.value)
        assertEquals(listOf("Party"), announced)
    }

    @Test
    fun leaving_the_event_clears_the_open_alert() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<FairylightApp>()
        val now = System.currentTimeMillis()
        val team = EventKeys.newEvent(EventInfo(EventId(4), "Party", now - 1_000, now + 3_600_000, 1, listOf("Bar")))
        container.events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(team)), deviceSecure = false)
        container.realTracker.onSent(fairylight.core.Envelope(fairylight.core.MessageId(77), EventId(4), fairylight.core.PeerId(1), 0, 0, fairylight.core.GuestAlert(null)))
        withTimeout(5_000) { while (!java.io.File(context.filesDir, "open-alert").exists()) kotlinx.coroutines.delay(10) }
        container.events.leave()
        withTimeout(5_000) { container.realTracker.state.first { it.phase == GuestPhase.IDLE } }
        withTimeout(5_000) { while (java.io.File(context.filesDir, "open-alert").exists()) kotlinx.coroutines.delay(10) }
        Unit
    }

    @Test
    fun practice_never_reaches_the_real_node() = runBlocking {
        val heard = mutableListOf<Envelope>()
        val listening = container.appScope.launch(start = CoroutineStart.UNDISPATCHED) {
            container.realNode.delivered.collect { heard += it }
        }
        container.newPracticeSession().use { session ->
            session.tracker.onSent(session.guestNode.send(GuestAlert(zone = null), eventId = null))
            withTimeout(5_000) { session.tracker.state.first { it.phase == GuestPhase.RECEIVED } }
        }
        listening.cancel()

        assertTrue(heard.isEmpty())
        assertTrue(container.realNode.peers.value.isEmpty())
        assertEquals(GuestPhase.IDLE, container.realTracker.state.value.phase)
    }
}
