package fairylight.sunken.dev

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.BatteryManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.crypto.tink.Aead
import fairylight.core.Envelope
import fairylight.core.EventId
import fairylight.core.GuestAlert
import fairylight.core.GuestCancel
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.core.PeerId
import fairylight.core.TeamHeartbeat
import fairylight.core.aware.AwareEvent
import fairylight.core.aware.AwarePort
import fairylight.core.ble.Adverts
import fairylight.core.ble.PresenceAdvert
import fairylight.core.ble.SyncProtocol
import fairylight.core.ble.eventTag
import kotlinx.coroutines.flow.MutableSharedFlow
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
import fairylight.sunken.dev.event.MessageStore
import fairylight.sunken.dev.service.Farewell
import fairylight.sunken.dev.team.NoteCenter
import fairylight.sunken.dev.team.TeamChatStore
import fairylight.sunken.dev.team.TeamSession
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
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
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

    private fun newAead(): Aead = newTestAead()

    private fun info(id: Int, createdAt: Long = wall - 1_000, expiresAt: Long = wall + hour) =
        EventInfo(EventId(id), "Party", createdAt, expiresAt, 1, listOf("Bar"))

    private fun entranceText(team: TeamCode) = CodeFormat.encodeEntrance(EventKeys.entranceFor(team))

    private fun storeEvent(aead: Aead, text: String) {
        EventStore(File(tmp.root, "event.bin"), aead).write(text)
    }

    private fun withContainer(
        aead: Aead? = newAead(),
        storageAead: () -> Aead? = { aead },
        onEventEnded: (String) -> Unit = {},
        wifiPort: AwarePort<*>? = null,
        block: suspend TestScope.(AppContainer) -> Unit,
    ) = runTest(dispatcher) {
        val containerJob = Job()
        try {
            val container = virtualTimeContainer(context, dispatcher, containerJob, tmp.root, storageAead, onEventEnded, wallClock = { wall }, wifiPort = wifiPort)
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
    fun the_event_is_stored_in_the_files_folder_the_container_is_given() = withContainer { container ->
        container.events.createEvent(info(20))
        runCurrent()

        assertTrue(File(tmp.root, "event.bin").isFile)
    }

    @Test
    fun scanning_an_entrance_code_lets_the_real_tracker_verify_replies() = withContainer { container ->
        container.events.applyScanned(entranceText(EventKeys.newEvent(info(3))), deviceSecure = false)
        runCurrent()

        assertTrue(container.realTracker.state.value.hasEventCode)
        assertEquals(EventId(3), container.currentEventId.value)
    }

    @Test
    fun leaving_the_event_takes_its_key_from_the_real_tracker() = withContainer { container ->
        container.events.applyScanned(entranceText(EventKeys.newEvent(info(3))), deviceSecure = false)
        runCurrent()

        container.events.leave()
        runCurrent()

        assertFalse(container.realTracker.state.value.hasEventCode)
    }

    @Test
    fun alert_without_event_is_not_restored_at_start() {
        OpenAlertStore(File(tmp.root, "open-alert"))
            .save(OpenAlert(MessageId(42), GuestPhase.SENT, sentAt = 1, receivedAt = null, boot = 0, eventId = null))

        withContainer(aead = null) { container ->
            runCurrent()

            assertEquals("an alert without an event is not brought back", GuestPhase.IDLE, container.realTracker.state.value.phase)
        }
    }

    /** An expired event whose guest call is still open, as the last run left them. */
    private fun storeExpiredEventWithOpenCall(): Aead {
        val aead = newAead()
        val expired = EventKeys.newEvent(info(9, createdAt = wall - 10 * hour, expiresAt = wall - 10 * 60_000L))
        storeEvent(aead, entranceText(expired))
        OpenAlertStore(File(tmp.root, "open-alert"))
            .save(OpenAlert(MessageId(43), GuestPhase.SENT, sentAt = 1, receivedAt = null, boot = 0, eventId = EventId(9)))
        return aead
    }

    @Test
    fun an_open_call_of_the_current_event_is_restored_at_start() {
        val aead = storeExpiredEventWithOpenCall()

        withContainer(aead) { container ->
            runCurrent()

            assertEquals(GuestPhase.SENT, container.realTracker.state.value.phase)
            assertEquals(MessageId(43), container.realTracker.state.value.alertId)
        }
    }

    @Test
    fun a_restored_open_call_holds_off_the_wipe_of_its_expired_event() {
        val aead = storeExpiredEventWithOpenCall()

        withContainer(aead) { container ->
            runCurrent()

            val wiped = container.wipeIfExpired()

            assertFalse(wiped)
        }
    }

    @Test
    fun a_restored_open_call_is_offered_to_the_mesh_again() {
        val aead = storeExpiredEventWithOpenCall()

        withContainer(aead) { container ->
            runCurrent()

            assertEquals(1, container.realNode.storedCount)
        }
    }

    @Test
    fun a_taken_back_call_is_offered_to_the_mesh_again_after_a_restart() {
        val aead = newAead()
        storeEvent(aead, entranceText(EventKeys.newEvent(info(15))))
        val cancel = GuestCancel(MessageId(77), ByteArray(16) { 3 })
        SentCancelStore(File(tmp.root, "sent-cancels")).save(EventId(15), listOf(cancel))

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
        val log = container.techLog.export()!!.readText()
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
    fun a_new_event_runs_a_team_session() = withContainer { container ->
        val before = container.team.value

        container.events.createEvent(info(12))
        runCurrent()

        assertNull(before)
        assertNotNull(container.team.value)
    }

    @Test
    fun only_a_team_phone_finds_by_uwb() = withContainer { container ->
        val withoutEvent = container.uwbFinder()
        container.events.applyScanned(entranceText(EventKeys.newEvent(info(15))), deviceSecure = false)
        runCurrent()
        val asGuest = container.uwbFinder()
        container.events.leave()
        container.events.createEvent(info(16))
        runCurrent()

        assertNull(withoutEvent)
        assertNull(asGuest)
        assertNotNull(container.uwbFinder())
    }

    @Test
    fun every_find_screen_of_an_event_shares_one_uwb_finder() = withContainer { container ->
        container.events.createEvent(info(17))
        runCurrent()
        val first = container.uwbFinder()
        val again = container.uwbFinder()
        container.events.leave()
        container.events.createEvent(info(18))
        runCurrent()

        assertNotNull(first)
        assertSame(first, again)
        assertNotSame(first, container.uwbFinder())
    }

    @Test
    fun leaving_the_event_lets_go_of_its_uwb_finder_and_its_signing_key() = withContainer { container ->
        val team = container.events.createEvent(info(19))!!
        runCurrent()
        val beforeLeaving = container.uwbFinder()
        container.events.leave()
        runCurrent()
        container.events.applyScanned(CodeFormat.encodeTeam(team), deviceSecure = true)
        runCurrent()

        assertNotNull(beforeLeaving)
        assertNotSame(beforeLeaving, container.uwbFinder())
    }

    @Test
    fun leaving_a_team_event_ends_its_session() = withContainer { container ->
        container.events.createEvent(info(12))
        runCurrent()

        container.events.leave()
        runCurrent()

        assertNull(container.team.value)
    }

    @Test
    fun leaving_a_team_event_takes_no_time() = withContainer { container ->
        container.events.createEvent(info(14))
        advanceTimeBy(STATUS_WAIT_MILLIS)
        runCurrent()
        val before = testScheduler.currentTime

        container.leaveEvent()

        assertEquals(before, testScheduler.currentTime)
        assertEquals(EventMode.None, container.events.mode.value)
    }

    @Test
    fun a_leaving_team_phone_keeps_its_messages_until_the_goodbye_went_out() = withContainer { container ->
        container.events.createEvent(info(14))
        advanceTimeBy(STATUS_WAIT_MILLIS)
        runCurrent()

        container.leaveEvent()
        advanceTimeBy(Farewell.GRACE_MILLIS - 1)
        runCurrent()
        val heldDuringGoodbye = container.realNode.storedCount
        advanceTimeBy(2)
        runCurrent()

        assertTrue(heldDuringGoodbye > 0)
        assertEquals(0, container.realNode.storedCount)
    }

    /** A team phone of event 13 that sent a message to all guests. */
    private suspend fun TestScope.teamPhoneWithAMessageToAllGuests(container: AppContainer) {
        container.events.createEvent(info(13))
        runCurrent()
        container.team.value!!.sendPublicAlert("Exit B is closed")
        runCurrent()
    }

    /** Every size the list of messages to all guests takes from now on. */
    private fun TestScope.watchMessagesToAllGuests(container: AppContainer): List<Int> {
        val sizes = mutableListOf<Int>()
        backgroundScope.launch { container.publicAlerts.collect { sizes += it.size } }
        runCurrent()
        sizes.clear()
        return sizes
    }

    @Test
    fun switching_to_guest_mode_ends_the_team_session_but_keeps_the_team_code() = withContainer { container ->
        teamPhoneWithAMessageToAllGuests(container)

        val switched = container.switchToGuest()
        runCurrent()

        assertTrue(switched)
        assertNull(container.team.value)
        assertNotNull((container.events.mode.value as EventMode.Guest).keptTeam)
    }

    @Test
    fun switching_to_guest_mode_wipes_nothing_of_the_event() = withContainer { container ->
        teamPhoneWithAMessageToAllGuests(container)
        val held = container.realNode.storedCount

        container.switchToGuest()
        runCurrent()

        assertTrue(container.realNode.storedCount >= held)
    }

    @Test
    fun switching_to_guest_mode_shows_tonights_messages_to_all_guests_again() = withContainer { container ->
        teamPhoneWithAMessageToAllGuests(container)
        val sizes = watchMessagesToAllGuests(container)

        container.switchToGuest()
        runCurrent()

        assertEquals(listOf(0, 1), sizes)
    }

    @Test
    fun switching_back_to_team_mode_needs_no_scan() = withContainer { container ->
        teamPhoneWithAMessageToAllGuests(container)
        container.switchToGuest()
        runCurrent()

        val switched = container.events.switchToTeam()
        runCurrent()

        assertTrue(switched)
        assertNotNull(container.team.value)
    }

    @Test
    fun switching_back_to_team_mode_shows_tonights_messages_to_all_guests_again() = withContainer { container ->
        teamPhoneWithAMessageToAllGuests(container)
        container.switchToGuest()
        runCurrent()
        val sizes = watchMessagesToAllGuests(container)

        container.events.switchToTeam()
        runCurrent()

        assertEquals(listOf(0, 1), sizes)
    }

    @Test
    fun a_switch_that_cannot_be_saved_keeps_the_team_phone() = withContainer { container ->
        container.events.createEvent(info(14))
        runCurrent()
        val stored = File(tmp.root, "event.bin")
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
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_LEVEL, 50)
                .putExtra(BatteryManager.EXTRA_SCALE, 100),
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
    fun the_automatic_leave_of_an_ended_event_stays_in_the_tech_log() {
        val aead = newAead()
        storeEvent(aead, entranceText(EventKeys.newEvent(info(12, createdAt = wall - 10 * hour, expiresAt = wall - 1_000L))))

        withContainer(aead) { container ->
            runCurrent()
            container.techLog.log("radio", "peer 1234 synced")
            container.wipeIfExpired()
            runCurrent()

            val log = container.techLog.export()!!.readText()
            assertTrue(log, log.contains("ended and left automatically"))
            assertFalse(log, log.contains("peer 1234 synced"))
        }
    }

    @Test
    fun leaving_the_event_clears_the_open_alert() = withContainer { container ->
        val openAlert = File(tmp.root, "open-alert")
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
    fun a_resolved_call_is_kept_for_a_restart_until_the_event_is_left() = withContainer { container ->
        val kept = File(tmp.root, "resolved-alerts")
        container.events.createEvent(info(13))
        runCurrent()

        container.team.value!!.resolve(MessageId(77))
        runCurrent()
        val keptBeforeLeaving = kept.exists() && kept.readText().contains("77")
        container.events.leave()
        runCurrent()

        assertTrue(keptBeforeLeaving)
        assertFalse(kept.exists())
    }

    @Test
    fun the_chat_with_its_pins_and_reactions_is_kept_for_a_restart_until_the_event_is_left() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val aead = newAead()
        val kept = File(tmp.root, "team-chat")

        runTest(dispatcher) {
            val beforeRestart = Job()
            try {
                val container = virtualTimeContainer(context, dispatcher, beforeRestart, tmp.root, { aead }, wallClock = { wall })
                container.events.createEvent(info(28))
                runCurrent()
                val session = container.team.value!!
                session.broadcast("Bar is full")
                runCurrent()
                val id = session.board.broadcasts.value.single().id
                session.react(id, "👍")
                session.pin(id, pinned = true)
                advanceTimeBy(TeamChatStore.WRITE_DELAY_MILLIS + 1)
                runCurrent()
            } finally {
                beforeRestart.cancel()
            }
            // A teammate's message this phone got before the restart.
            TeamChatStore(kept, lazyOf(aead), backgroundScope).apply {
                load(EventId(28))
                add(EventId(28), TeamMessage.Broadcast(MessageId(99), wall - 60_000, "Door 2 is open", "Sam", member = 99))
            }
            advanceTimeBy(TeamChatStore.WRITE_DELAY_MILLIS + 1)
            runCurrent()

            val afterRestart = Job()
            try {
                // No teammate nearby: the mesh starts empty.
                val container = virtualTimeContainer(context, dispatcher, afterRestart, tmp.root, { aead }, wallClock = { wall })
                runCurrent()
                val board = container.team.value!!.board
                val chat = board.broadcasts.value
                val pinned = board.pinned.value.map { it.id }
                advanceTimeBy(NoteCenter.SETTLE_MILLIS + 1)
                runCurrent()
                val notified = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

                container.leaveEvent()
                runCurrent()
                // A write still pending from the session would land now.
                advanceTimeBy(TeamChatStore.WRITE_DELAY_MILLIS + 1)
                runCurrent()

                assertEquals(listOf("Bar is full", "Door 2 is open"), chat.map { it.text })
                assertEquals(listOf("👍"), chat.first().reactions.map { it.emoji })
                assertEquals(listOf(chat.first().id), pinned)
                assertTrue("the kept chat is no news", notified.isEmpty())
                assertFalse(kept.exists())
            } finally {
                afterRestart.cancel()
            }
        }
    }

    /**
     * Runs [before] on a container and [after] on a new one with the same files, as when the app is
     * stopped and started again [away] milliseconds later; no other phone is nearby.
     */
    private fun acrossRestart(away: Long = 0, before: suspend TestScope.(AppContainer) -> Unit, after: suspend TestScope.(AppContainer) -> Unit) = runTest(dispatcher) {
        val aead = newAead()
        var stoppedFor = 0L
        val now = { wall + testScheduler.currentTime + stoppedFor }
        val firstRun = Job()
        try {
            before(virtualTimeContainer(context, dispatcher, firstRun, tmp.root, { aead }, wallClock = now))
            advanceTimeBy(MessageStore.WRITE_DELAY_MILLIS + 1)
            runCurrent()
        } finally {
            firstRun.cancel()
        }
        runCurrent()
        stoppedFor = away
        val secondRun = Job()
        try {
            val container = virtualTimeContainer(context, dispatcher, secondRun, tmp.root, { aead }, wallClock = now)
            runCurrent()
            after(container)
        } finally {
            secondRun.cancel()
        }
    }

    @Test
    fun missing_persons_reports_and_messages_to_guests_survive_a_restart() = acrossRestart(
        before = { container ->
            container.events.createEvent(info(31))
            runCurrent()
            val session = container.team.value!!
            assertTrue(session.reportMissing("Alex", "red jacket"))
            assertTrue(session.reportSighting("4711", ZoneId(0), "by the door"))
            session.sendPublicAlert("Exit B is closed")
            runCurrent()
        },
        after = { container ->
            val session = container.team.value!!
            assertEquals(1, session.board.missing.value.count { it.open })
            assertEquals(listOf("by the door"), session.sightings.entries.value.map { it.note })
            assertEquals(listOf("Exit B is closed"), container.publicAlerts.value.map { it.text })
            assertTrue("still this phone's own", session.isOwn(session.board.missing.value.single().id))
        },
    )

    @Test
    fun reports_from_before_a_new_team_code_survive_a_restart() = acrossRestart(
        before = { container ->
            container.events.createEvent(info(38))
            runCurrent()
            container.team.value!!.reportSighting("4711", ZoneId(0), "by the door")
            runCurrent()
            container.events.newTeamVersion()
            runCurrent()
            container.team.value!!.reportSighting("4712", ZoneId(0), "at the bar")
            runCurrent()
        },
        after = { container ->
            val session = container.team.value!!
            assertEquals(setOf("by the door", "at the bar"), session.sightings.entries.value.map { it.note }.toSet())
            val readable = container.realNode.held().mapNotNull { session.readTeam(it.body) as? TeamMessage.Sighting }
            assertEquals("the event history reads both", 2, readable.size)
        },
    )

    @Test
    fun reports_from_before_a_new_team_code_scanned_in_guest_mode_stay_readable_also_after_a_restart() = acrossRestart(
        before = { container ->
            val code = container.events.createEvent(info(39))!!
            runCurrent()
            container.team.value!!.reportSighting("4711", ZoneId(0), "by the door")
            runCurrent()
            container.events.switchToGuest()
            runCurrent()
            container.events.applyScanned(CodeFormat.encodeTeam(EventKeys.nextTeamVersion(code)), deviceSecure = true)
            runCurrent()
            assertEquals(listOf("by the door"), container.team.value!!.sightings.entries.value.map { it.note })
        },
        after = { container ->
            assertEquals(listOf("by the door"), container.team.value!!.sightings.entries.value.map { it.note })
        },
    )

    @Test
    fun an_open_alert_survives_a_restart_with_its_age() = acrossRestart(
        away = 60_000,
        before = { container ->
            container.events.createEvent(info(32))
            runCurrent()
            container.realNode.send(GuestAlert(ZoneId(0)), EventId(32))
            runCurrent()
        },
        after = { container ->
            val alert = container.team.value!!.inbox.alerts.value.single()
            assertTrue(alert.rings)
            assertTrue("a minute away counts", testScheduler.currentTime - alert.heardAtMillis >= 60_000)
        },
    )

    @Test
    fun an_alert_this_phone_is_coming_to_stays_so_after_a_restart() = acrossRestart(
        before = { container ->
            container.events.createEvent(info(33))
            runCurrent()
            container.realNode.send(GuestAlert(ZoneId(0)), EventId(33))
            container.events.switchToGuest()
            runCurrent()
            container.events.switchToTeam()
            runCurrent()
            val session = container.team.value!!
            session.imComing(session.inbox.alerts.value.single().id)
            runCurrent()
        },
        after = { container ->
            assertTrue(container.team.value!!.inbox.alerts.value.single().comingIsMe)
        },
    )

    @Test
    fun an_alert_from_before_the_restart_rings_only_after_phones_nearby_could_tell_news() = acrossRestart(
        before = { container ->
            container.events.createEvent(info(34))
            runCurrent()
            container.realNode.send(GuestAlert(ZoneId(0)), EventId(34))
            runCurrent()
        },
        after = { container ->
            val session = container.team.value!!
            val alert = session.inbox.alerts.value.single().id
            container.serviceRunning(true)
            val quietAtFirst = alert in session.quiet.first()
            advanceTimeBy(TeamSession.CATCH_UP_MILLIS + 1)
            runCurrent()

            assertTrue(quietAtFirst)
            assertFalse(alert in session.quiet.first())
        },
    )

    @Test
    fun nothing_known_before_a_restart_is_announced_again() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        var known = emptyList<Envelope>()
        acrossRestart(
            before = { container ->
                container.events.createEvent(info(35))
                runCurrent()
                container.team.value!!.reportSighting("4711", ZoneId(0))
                runCurrent()
                known = container.realNode.held()
            },
            after = { container ->
                advanceTimeBy(NoteCenter.SETTLE_MILLIS + 1)
                container.realNode.applySync(SyncProtocol.response(known), from = PeerId(77))
                runCurrent()

                assertTrue(shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.isEmpty())
            },
        )
    }

    @Test
    fun messages_stay_when_the_storage_key_cannot_be_read_at_one_start() {
        val aead = newAead()
        val kept = File(tmp.root, "messages")
        storeEvent(aead, CodeFormat.encodeTeam(EventKeys.newEvent(info(37))))
        MessageStore(kept, lazyOf(aead)) { wall }.save(EventId(37), emptyList())

        withContainer(aead = null) {
            advanceTimeBy(MessageStore.WRITE_DELAY_MILLIS + 1)
            runCurrent()

            assertTrue(kept.exists())
        }
    }

    @Test
    fun messages_of_an_event_that_is_gone_are_deleted_at_the_start() {
        val aead = newAead()
        val kept = File(tmp.root, "messages")
        MessageStore(kept, lazyOf(aead)) { wall }.save(EventId(37), emptyList())

        withContainer(aead) {
            runCurrent()

            assertFalse(kept.exists())
        }
    }

    @Test
    fun leaving_the_event_deletes_its_kept_messages() = withContainer { container ->
        val kept = File(tmp.root, "messages")
        val olderCodes = File(tmp.root, "older-team-codes")
        container.events.createEvent(info(36))
        runCurrent()
        container.events.newTeamVersion()
        runCurrent()
        container.team.value!!.reportSighting("4711", ZoneId(0))
        advanceTimeBy(MessageStore.WRITE_DELAY_MILLIS + 1)
        runCurrent()
        val keptBefore = kept.exists() && olderCodes.exists()

        container.leaveEvent()
        advanceTimeBy(Farewell.GRACE_MILLIS + MessageStore.WRITE_DELAY_MILLIS + 1)
        runCurrent()

        assertTrue(keptBefore)
        assertFalse(kept.exists())
        assertFalse(olderCodes.exists())
    }

    @Test
    fun leaving_the_event_deletes_the_tech_log() = withContainer { container ->
        container.events.applyScanned(entranceText(EventKeys.newEvent(info(21))), deviceSecure = false)
        runCurrent()
        container.techLog.log("radio", "peer 1234 synced")
        runCurrent()

        container.leaveEvent()
        runCurrent()

        val log = container.techLog.export()!!.readText()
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
    fun leaving_a_team_event_forgets_the_busy_choice() = withContainer { container ->
        container.events.createEvent(info(23))
        container.settings.setTeamBusy(EventId(23), true)
        runCurrent()

        container.leaveEvent()
        runCurrent()

        assertFalse(container.settings.teamBusy(EventId(23)).first())
    }

    @Test
    fun a_team_phone_that_becomes_a_beacon_leaves_the_team_and_cannot_alert() = withContainer { container ->
        container.events.createEvent(info(24))
        container.settings.setTeamBusy(EventId(24), true)
        runCurrent()

        val became = container.becomeBeacon(ZoneId(0))
        runCurrent()

        assertTrue(became)
        assertTrue(container.events.mode.value is EventMode.Beacon)
        assertNull(container.team.value)
        assertNull(container.wristSealer.value)
        assertFalse(container.guestCaller.call())
        assertFalse(container.settings.teamBusy(EventId(24)).first())
        container.leaveEvent()
        assertEquals(EventMode.None, container.events.mode.value)
    }

    @Test
    fun only_a_team_phone_becomes_a_beacon_of_its_event() = withContainer { container ->
        assertFalse(container.becomeBeacon(ZoneId(0)))
        container.events.createEvent(info(25))
        runCurrent()

        assertFalse("no such zone", container.becomeBeacon(ZoneId(30)))

        assertTrue(container.events.mode.value is EventMode.Team)
    }

    @Test
    fun a_team_phone_that_could_not_become_a_beacon_tells_the_team_again_that_it_is_there() {
        var diskFull = false
        val real = newAead()
        val aead = object : Aead by real {
            override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray =
                if (diskFull) throw java.security.GeneralSecurityException("full") else real.encrypt(plaintext, associatedData)
        }
        withContainer(aead) { container ->
            container.events.createEvent(info(40))
            advanceTimeBy(STATUS_WAIT_MILLIS)
            runCurrent()
            val session = container.team.value!!
            session.setBusy(true)
            runCurrent()
            val before = container.realNode.held().map { it.id }.toSet()
            diskFull = true

            val became = container.becomeBeacon(ZoneId(0))
            runCurrent()

            val told = container.realNode.held().filter { it.id !in before }.mapNotNull { session.readTeam(it.body) as? TeamMessage.Status }
            assertFalse(became)
            assertTrue(container.events.mode.value is EventMode.Team)
            assertEquals("the goodbye, then there again", listOf(true, false), told.map { it.left })
            assertTrue("busy as before", told.last().busy)
        }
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

            val log = container.techLog.export()!!.readText()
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

    /** A Wi-Fi port whose neighbours the test announces by hand. */
    private class FakeWifiPort : AwarePort<String> {
        override val maxMessageBytes = 255
        val incoming = MutableSharedFlow<AwareEvent<String>>(extraBufferCapacity = 16)
        override val events = incoming

        override suspend fun publish(serviceInfo: ByteArray, eventTag: Short) {}

        override suspend fun send(to: String, message: ByteArray) = true

        override suspend fun stop() {}
    }

    @Test
    fun the_mesh_node_hears_bluetooth_and_wifi() {
        val aead = newAead()
        storeEvent(aead, entranceText(EventKeys.newEvent(info(30))))
        val port = FakeWifiPort()

        withContainer(aead, wifiPort = port) { container ->
            runCurrent()
            container.wifiLink.start()
            runCurrent()
            val neighbour = PresenceAdvert(PeerId(77), eventTag(EventId(30)), digest = 0, ownAlertOpen = false)
            port.incoming.emit(AwareEvent.Discovered("wifi neighbour", Adverts.encode(neighbour)))
            runCurrent()

            assertEquals(setOf(PeerId(77)), container.realNode.peers.value)
            assertTrue(container.radio.peers.value.isEmpty())
            assertTrue(container.wifiLink.stats.value.running)
        }
    }

    /** Runs [block] on a container built as on a phone with Android [sdk] and, when [wifiAware], Wi-Fi Aware. */
    private fun onPhone(sdk: Int, wifiAware: Boolean, block: suspend TestScope.(AppContainer) -> Unit) {
        val imageSdk = Build.VERSION.SDK_INT
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI_AWARE, wifiAware)
        try {
            withContainer(block = block)
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", imageSdk)
        }
    }

    @Test
    fun the_wifi_toggle_is_offered_on_android_13_with_wifi_aware() = onPhone(Build.VERSION_CODES.TIRAMISU, wifiAware = true) { container ->
        assertNotNull(container.wifiRangeExtender)
    }

    @Test
    fun the_wifi_toggle_is_not_offered_below_android_13() = onPhone(Build.VERSION_CODES.S_V2, wifiAware = true) { container ->
        assertNull(container.wifiRangeExtender)
    }

    @Test
    fun the_wifi_toggle_is_not_offered_without_wifi_aware() = onPhone(Build.VERSION_CODES.TIRAMISU, wifiAware = false) { container ->
        assertNull(container.wifiRangeExtender)
    }

    @Test
    fun switches_have_no_value_until_their_stored_choice_is_read() = onPhone(Build.VERSION_CODES.TIRAMISU, wifiAware = true) { container ->
        val whileReading = container.shareBattery.value to container.wifiRangeExtender?.value
        runCurrent()

        assertEquals(null to null, whileReading)
        assertEquals(true to true, container.shareBattery.value to container.wifiRangeExtender?.value)
    }

    @Test
    fun the_wifi_link_stays_idle_until_the_mesh_service_starts_it() = withContainer { container ->
        runCurrent()

        assertFalse(container.wifiLink.stats.value.running)
    }

    private companion object {
        /** Longer than a new team session takes to send its first status. */
        const val STATUS_WAIT_MILLIS = 1_000L

        /** Longer than the first heartbeat of a new team session takes. */
        const val HEARTBEAT_WAIT_MILLIS = 20_000L
    }

    @Test
    fun a_resolved_alert_is_still_shown_after_a_restart_but_not_sent_to_nearby_phones_again() {
        val aead = newAead()
        storeEvent(aead, entranceText(EventKeys.newEvent(info(9))))
        OpenAlertStore(File(tmp.root, "open-alert"))
            .save(OpenAlert(MessageId(43), GuestPhase.RESOLVED, sentAt = 1, receivedAt = null, boot = 0, eventId = EventId(9)))

        withContainer(aead) { container ->
            runCurrent()

            assertEquals(GuestPhase.RESOLVED, container.realTracker.state.value.phase)
            assertTrue(container.realNode.held().none { it.body is GuestAlert })
        }
    }
}
