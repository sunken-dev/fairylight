package fairylight.sunken.dev

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestAlertState
import fairylight.core.GuestCancel
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.MonotonicClock
import fairylight.core.PeerId
import fairylight.core.TeamHeartbeat
import fairylight.core.ZoneId
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.core.event.TeamCode
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.event.EventMode
import fairylight.sunken.dev.event.EventStore
import fairylight.sunken.dev.guest.OpenAlert
import fairylight.sunken.dev.guest.OpenAlertStore
import fairylight.sunken.dev.guest.SentCancelStore
import fairylight.sunken.dev.service.Farewell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/** The container on virtual time, with its own settings file; its scope ends with each test. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AppContainerTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<FairylightApp>()
    private val dispatcher = StandardTestDispatcher()
    private val wall = 1_000_000_000_000L
    private val hour = 3_600_000L

    private fun newAead(): Aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config)
        .getPrimitive(EventKeys.config, Aead::class.java)

    private fun info(id: Int, createdAt: Long = wall - 1_000, expiresAt: Long = wall + hour) =
        EventInfo(EventId(id), "Party", createdAt, expiresAt, 1, listOf("Bar"))

    private fun entranceText(team: TeamCode) = CodeFormat.encodeEntrance(EventKeys.entranceFor(team))

    private fun storeEvent(aead: Aead, text: String) {
        EventStore(File(context.filesDir, "event.bin"), aead).write(text)
    }

    private fun withContainer(
        aead: Aead? = newAead(),
        storageAead: () -> Aead? = { aead },
        onEventEnded: (String) -> Unit = {},
        block: suspend TestScope.(AppContainer) -> Unit,
    ) = runTest(dispatcher) {
        val containerJob = Job()
        try {
            val container = AppContainer(
                context,
                storageAead,
                onEventEnded,
                scopeContext = dispatcher + containerJob,
                io = dispatcher,
                clock = MonotonicClock { testScheduler.currentTime },
                wallClock = { wall },
                settingsStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher + containerJob)) {
                    tmp.root.resolve("settings.preferences_pb")
                },
            )
            block(container)
        } finally {
            containerJob.cancel()
        }
    }

    @Test
    fun the_stored_event_and_its_key_are_read_in_the_background_after_construction() {
        val aead = newAead()
        storeEvent(aead, entranceText(EventKeys.newEvent(info(18))))
        var keyFetched = false

        withContainer(storageAead = { keyFetched = true; aead }) { container ->
            val fetchedAtConstruction = keyFetched
            val readyAtConstruction = container.ready.value
            runCurrent()

            assertFalse(fetchedAtConstruction)
            assertFalse(readyAtConstruction)
            assertTrue(container.ready.value)
            assertEquals(EventId(18), container.currentEventId.value)
        }
    }

    @Test
    fun a_key_that_cannot_be_read_at_start_still_ends_the_wait_without_an_event() {
        storeEvent(newAead(), entranceText(EventKeys.newEvent(info(19))))

        withContainer(storageAead = { throw IllegalStateException("Keystore unavailable") }) { container ->
            runCurrent()

            assertTrue(container.ready.value)
            assertEquals(EventMode.None, container.events.mode.value)
        }
    }

    @Test
    fun scanning_entrance_code_lets_the_real_tracker_verify_replies() = withContainer { container ->
        container.events.applyScanned(entranceText(EventKeys.newEvent(info(3))), deviceSecure = false)
        runCurrent()

        assertTrue(container.realTracker.state.value.hasEventCode)
        assertEquals(EventId(3), container.currentEventId.value)

        container.events.leave()
        runCurrent()

        assertFalse(container.realTracker.state.value.hasEventCode)
    }

    @Test
    fun alert_without_event_is_not_restored_at_start() {
        OpenAlertStore(File(context.filesDir, "open-alert"))
            .save(OpenAlert(MessageId(42), GuestPhase.SENT, sentAt = 1, receivedAt = null, boot = 0, eventId = null))

        withContainer(aead = null) { container ->
            runCurrent()

            assertEquals("an alert without an event is not brought back", GuestPhase.IDLE, container.realTracker.state.value.phase)
        }
    }

    @Test
    fun restored_alert_of_the_current_event_holds_off_the_wipe() {
        val aead = newAead()
        val expired = EventKeys.newEvent(info(9, createdAt = wall - 10 * hour, expiresAt = wall - 10 * 60_000L))
        storeEvent(aead, entranceText(expired))
        OpenAlertStore(File(context.filesDir, "open-alert"))
            .save(OpenAlert(MessageId(43), GuestPhase.SENT, sentAt = 1, receivedAt = null, boot = 0, eventId = EventId(9)))

        withContainer(aead) { container ->
            runCurrent()

            assertEquals(GuestPhase.SENT, container.realTracker.state.value.phase)
            assertEquals(MessageId(43), container.realTracker.state.value.alertId)
            assertEquals(false, container.wipeIfExpired())
            assertEquals("the restored alert is offered to the mesh again", 1, container.realNode.storedCount)
        }
    }

    @Test
    fun a_taken_back_call_is_offered_to_the_mesh_again_after_a_restart() {
        val aead = newAead()
        storeEvent(aead, entranceText(EventKeys.newEvent(info(15))))
        val cancel = GuestCancel(MessageId(77), ByteArray(16) { 3 })
        SentCancelStore(File(context.filesDir, "sent-cancels")).save(EventId(15), listOf(cancel))

        withContainer(aead) { container ->
            runCurrent()

            assertTrue(container.realNode.held().any { it.body == cancel })
        }
    }

    @Test
    fun a_failure_in_the_app_scope_is_logged_and_the_app_keeps_running() = withContainer { container ->
        container.appScope.launch { throw IllegalStateException("broken") }
        runCurrent()

        val stillRunning = container.appScope.launch { }
        runCurrent()

        assertTrue(stillRunning.isCompleted)
        val log = container.techLog.export(tmp.newFolder("log"))!!.readText()
        assertTrue(log, log.contains("uncaught IllegalStateException"))
    }

    @Test
    fun a_member_salt_that_cannot_be_saved_does_not_stop_the_start() {
        // A directory where the salt file belongs: writing it fails.
        val salt = File(context.noBackupFilesDir, "member-salt").apply { delete() }
        File(salt, "blocker").apply { parentFile!!.mkdirs(); writeText("x") }

        withContainer { container ->
            container.events.createEvent(info(17))
            runCurrent()

            assertNotNull(container.team.value)
        }
    }

    @Test
    fun the_call_stays_findable_for_a_while_after_someone_is_coming() {
        val minute = 60_000L
        fun state(phase: GuestPhase, comingAt: Long? = null) = GuestAlertState(phase = phase, comingAtMillis = comingAt)

        assertEquals(false, advertisesOpenCall(state(GuestPhase.IDLE), now = 0))
        assertEquals(true, advertisesOpenCall(state(GuestPhase.SENT), now = 0))
        assertEquals(true, advertisesOpenCall(state(GuestPhase.RECEIVED), now = 0))
        assertEquals(true, advertisesOpenCall(state(GuestPhase.COMING, comingAt = 0), now = 14 * minute))
        assertEquals(false, advertisesOpenCall(state(GuestPhase.COMING, comingAt = 0), now = 16 * minute))
    }

    @Test
    fun team_mode_runs_a_team_session_until_the_event_is_left() = withContainer { container ->
        assertNull(container.team.value)

        container.events.createEvent(info(12))
        runCurrent()

        assertNotNull(container.team.value)

        container.events.leave()
        runCurrent()

        assertNull(container.team.value)
    }

    @Test
    fun leaving_a_team_event_is_instant_and_the_goodbye_is_kept_until_it_went_out() = withContainer { container ->
        container.events.createEvent(info(14))
        advanceTimeBy(STATUS_WAIT_MILLIS)
        runCurrent()
        assertNotNull(container.team.value)
        assertTrue(container.realNode.storedCount > 0)
        val before = testScheduler.currentTime

        container.leaveEvent()

        assertEquals("leaving waits for nothing", before, testScheduler.currentTime)
        assertEquals(EventMode.None, container.events.mode.value)
        advanceTimeBy(Farewell.GRACE_MILLIS - 1)
        runCurrent()
        assertTrue("the goodbye waits for the radio", container.realNode.storedCount > 0)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(0, container.realNode.storedCount)
    }

    @Test
    fun switching_to_guest_mode_keeps_the_event_and_switching_back_needs_no_scan() = withContainer { container ->
        container.events.createEvent(info(13))
        runCurrent()
        assertTrue(container.team.value!!.sendPublicAlert("Exit B is closed"))
        runCurrent()
        assertTrue(container.publicAlerts.value.isNotEmpty())
        val held = container.realNode.storedCount
        // Every value the list takes: a mode change empties it, the replay fills it again.
        val sizes = mutableListOf<Int>()
        val watcher = container.appScope.launch { container.publicAlerts.collect { sizes += it.size } }
        runCurrent()

        var marker = sizes.size
        assertTrue(container.switchToGuest())
        runCurrent()

        assertNull(container.team.value)
        assertTrue((container.events.mode.value as EventMode.Guest).keptTeam != null)
        assertTrue("nothing of the event is wiped", container.realNode.storedCount >= held)
        assertTrue("emptied and refilled: $sizes", sizes.drop(marker).contains(0) && sizes.last() > 0)

        marker = sizes.size
        assertTrue(container.events.switchToTeam())
        runCurrent()

        assertNotNull(container.team.value)
        assertTrue("emptied and refilled: $sizes", sizes.drop(marker).contains(0) && sizes.last() > 0)
        watcher.cancel()
    }

    @Test
    fun a_switch_that_cannot_be_saved_keeps_the_team_phone() = withContainer { container ->
        container.events.createEvent(info(14))
        runCurrent()
        val stored = File(context.filesDir, "event.bin")
        // A directory where the event file belongs: saving the guest-mode choice fails.
        stored.delete()
        File(stored, "blocker").apply { parentFile!!.mkdirs(); writeText("x") }

        val switched = container.switchToGuest()
        runCurrent()

        assertEquals(false, switched)
        assertTrue(container.events.mode.value is EventMode.Team)
        assertNotNull(container.team.value)
        stored.deleteRecursively()
    }

    @Test
    fun with_battery_sharing_off_even_the_first_heartbeat_after_start_has_no_battery() = withContainer { container ->
        @Suppress("DEPRECATION")
        context.sendStickyBroadcast(
            android.content.Intent(android.content.Intent.ACTION_BATTERY_CHANGED)
                .putExtra(android.os.BatteryManager.EXTRA_LEVEL, 50)
                .putExtra(android.os.BatteryManager.EXTRA_SCALE, 100),
        )
        container.settings.setShareBattery(false)

        container.events.createEvent(info(16))
        advanceTimeBy(HEARTBEAT_WAIT_MILLIS)
        runCurrent()

        val heartbeat = container.realNode.held().first { it.body is TeamHeartbeat }
        val report = container.team.value!!.readTeam(heartbeat.body) as TeamMessage.Neighbors
        assertEquals(null, report.battery)
    }

    @Test
    fun ended_event_is_left_automatically_and_announced() {
        val aead = newAead()
        storeEvent(aead, entranceText(EventKeys.newEvent(info(11, createdAt = wall - 10 * hour, expiresAt = wall - 1_000L))))
        val announced = mutableListOf<String>()

        withContainer(aead, onEventEnded = { announced += it }) { container ->
            val left = container.wipeIfExpired()

            assertEquals(true, left)
            assertEquals(EventMode.None, container.events.mode.value)
            assertEquals(listOf("Party"), announced)
        }
    }

    @Test
    fun leaving_the_event_clears_the_open_alert() = withContainer { container ->
        val openAlert = File(context.filesDir, "open-alert")
        container.events.applyScanned(entranceText(EventKeys.newEvent(info(4))), deviceSecure = false)
        container.realTracker.onSent(Envelope(MessageId(77), EventId(4), PeerId(1), 0, 0, GuestAlert(null)))
        runCurrent()
        assertTrue(openAlert.exists())

        container.events.leave()
        runCurrent()

        assertEquals(GuestPhase.IDLE, container.realTracker.state.value.phase)
        assertFalse(openAlert.exists())
    }

    @Test
    fun leaving_the_event_deletes_the_tech_log() = withContainer { container ->
        container.events.applyScanned(entranceText(EventKeys.newEvent(info(21))), deviceSecure = false)
        runCurrent()
        container.techLog.log("radio", "peer 1234 synced")
        runCurrent()

        container.leaveEvent()
        runCurrent()

        val log = container.techLog.export(tmp.newFolder("log"))!!.readText()
        assertFalse(log, log.contains("peer 1234 synced"))
    }

    @Test
    fun leaving_the_event_forgets_the_wristband_number() = withContainer { container ->
        container.events.applyScanned(entranceText(EventKeys.newEvent(info(22))), deviceSecure = false)
        container.settings.setWristNumber(EventId(22), "4711")
        runCurrent()

        container.leaveEvent()
        runCurrent()

        assertNull(container.settings.wristNumber(EventId(22)).first())
    }

    @Test
    fun leaving_a_team_event_forgets_the_beacon_zone_and_the_busy_choice() = withContainer { container ->
        container.events.createEvent(info(23))
        container.settings.setAnchorZone(EventId(23), ZoneId(0))
        container.settings.setTeamBusy(EventId(23), true)
        runCurrent()

        container.leaveEvent()
        runCurrent()

        assertNull(container.settings.anchorZone(EventId(23)).first())
        assertFalse(container.settings.teamBusy(EventId(23)).first())
    }

    @Test
    fun leaving_the_event_forgets_its_messages() = withContainer { container ->
        container.events.applyScanned(entranceText(EventKeys.newEvent(info(24))), deviceSecure = false)
        container.realNode.send(GuestAlert(zone = null), eventId = EventId(24))
        runCurrent()

        container.leaveEvent()
        runCurrent()

        assertEquals(0, container.realNode.storedCount)
    }

    @Test
    fun an_expired_event_is_wiped_like_a_left_one() {
        val aead = newAead()
        storeEvent(aead, entranceText(EventKeys.newEvent(info(25, createdAt = wall - 10 * hour, expiresAt = wall - 1_000L))))

        withContainer(aead) { container ->
            runCurrent()
            container.settings.setWristNumber(EventId(25), "4711")
            container.realNode.send(GuestAlert(zone = null), eventId = EventId(25))
            container.techLog.log("radio", "peer 1234 synced")
            runCurrent()

            container.wipeIfExpired()
            runCurrent()

            val log = container.techLog.export(tmp.newFolder("log"))!!.readText()
            assertFalse(log, log.contains("peer 1234 synced"))
            assertNull(container.settings.wristNumber(EventId(25)).first())
            assertEquals(0, container.realNode.storedCount)
        }
    }

    @Test
    fun joining_another_event_during_a_team_phones_goodbye_drops_the_old_messages_first() = withContainer { container ->
        container.events.createEvent(info(26))
        advanceTimeBy(STATUS_WAIT_MILLIS)
        runCurrent()
        container.leaveEvent()
        runCurrent()
        val heldDuringGoodbye = container.realNode.storedCount

        container.events.applyScanned(entranceText(EventKeys.newEvent(info(27))), deviceSecure = false)
        runCurrent()

        assertTrue(heldDuringGoodbye > 0)
        assertTrue(container.realNode.held().none { it.eventId == EventId(26) })
    }

    @Test
    fun practice_never_reaches_the_real_node() = withContainer { container ->
        val heard = mutableListOf<Envelope>()
        val listening = container.appScope.launch { container.realNode.delivered.collect { heard += it } }
        runCurrent()

        container.newPracticeSession().use { session ->
            runCurrent()
            session.tracker.onSent(session.guestNode.send(GuestAlert(zone = null), eventId = null))
            withTimeout(5_000) { session.tracker.state.first { it.phase == GuestPhase.RECEIVED } }
        }
        listening.cancel()

        assertTrue(heard.isEmpty())
        assertTrue(container.realNode.peers.value.isEmpty())
        assertEquals(GuestPhase.IDLE, container.realTracker.state.value.phase)
    }

    private companion object {
        /** Longer than a new team session takes to send its first status. */
        const val STATUS_WAIT_MILLIS = 1_000L

        /** Longer than the first heartbeat of a new team session takes. */
        const val HEARTBEAT_WAIT_MILLIS = 20_000L
    }
}
