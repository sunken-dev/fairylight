package fairylight.sunken.dev.event

import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.aead.PredefinedAeadParameters
import fairylight.core.EventId
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.crypto.TeamBeacons
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EventRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val hour = 3_600_000L
    private var now = 1_000 * hour
    private val aead: Aead = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, EventKeys.config)
        .getPrimitive(EventKeys.config, Aead::class.java)

    private fun info(id: Int = 1) = EventInfo(EventId(id), "Party", now, now + 10 * hour, 1, listOf("Bar"))
    private fun file() = tmp.root.resolve("event.bin")
    private suspend fun repo() = EventRepository(EventStore(file(), aead)) { now }.also { it.load() }

    private val team = EventKeys.newEvent(info())
    private val entranceText = CodeFormat.encodeEntrance(EventKeys.entranceFor(team))
    private val teamText = CodeFormat.encodeTeam(team)

    /** A team code with real keys and its entrance code, as written by v0.1.0. */
    private val v010Codes: Map<String, String> = requireNotNull(javaClass.getResource("/fixtures/v0.1.0/keyed-codes.txt")).readText()
        .lines().filter { it.isNotBlank() && !it.startsWith("#") }.associate { it.substringBefore(' ') to it.substringAfter(' ') }

    @Test
    fun team_event_stored_by_v0_1_0_is_still_loaded_with_its_keys() = runBlocking<Unit> {
        EventStore(file(), aead).write(v010Codes.getValue("team"))

        val mode = repo().mode.value as EventMode.Team

        assertEquals(EventInfo(EventId(123_456), "Kellerparty ✨", 1_765_000_000_000, 1_765_050_000_000, 1, listOf("Bar", "Garden", "Dance floor")), mode.team.event)
        assertTrue(EventKeys.isUsable(mode.team))
        assertEquals(CodeFormat.decode(v010Codes.getValue("entrance")), fairylight.core.event.DecodedCode.Entrance(mode.entrance))
        assertTrue("stored event is kept", file().exists())
    }

    @Test
    fun storing_runs_on_the_io_dispatcher() = runBlocking<Unit> {
        val threads = mutableListOf<String>()
        val recording = object : Aead {
            override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray =
                aead.encrypt(plaintext, associatedData).also { threads += Thread.currentThread().name.substringBefore(" @") }
            override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray = aead.decrypt(ciphertext, associatedData)
        }
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "event-io") }
        try {
            val repository = EventRepository(EventStore(file(), recording), io = executor.asCoroutineDispatcher()) { now }

            repository.createEvent(info())

            assertEquals(listOf("event-io"), threads)
        } finally {
            executor.shutdown()
        }
    }

    @Test
    fun the_stored_event_is_read_only_when_loaded() = runBlocking<Unit> {
        repo().applyScanned(entranceText, deviceSecure = false)
        val fresh = EventRepository(EventStore(file(), aead)) { now }
        val before = fresh.mode.value

        fresh.load()

        assertEquals(EventMode.None, before)
        assertTrue(fresh.mode.value is EventMode.Guest)
    }

    @Test
    fun a_change_before_loading_is_judged_against_the_stored_event() = runBlocking<Unit> {
        repo().applyScanned(teamText, deviceSecure = true)
        val fresh = EventRepository(EventStore(file(), aead)) { now }

        val switched = fresh.switchToGuest()

        assertTrue(switched)
        assertEquals(team, (fresh.mode.value as EventMode.Guest).keptTeam)
    }

    @Test
    fun the_storage_key_is_fetched_only_when_the_event_is_read() = runBlocking<Unit> {
        var fetched = false
        val repository = EventRepository(EventStore(file(), lazy { fetched = true; aead })) { now }
        val fetchedBefore = fetched

        repository.load()

        assertFalse(fetchedBefore)
        assertTrue(fetched)
    }

    @Test
    fun starts_without_event() = runBlocking<Unit> {
        assertEquals(EventMode.None, repo().mode.value)
    }

    @Test
    fun guest_code_persists_across_instances() = runBlocking<Unit> {
        val joined = repo().applyScanned(entranceText, deviceSecure = false)
        assertTrue(joined is ScanOutcome.Joined)
        val mode = repo().mode.value
        assertTrue(mode is EventMode.Guest && mode.entrance.event == team.event.forGuests())
    }

    @Test
    fun stored_file_does_not_contain_the_code_in_clear() = runBlocking<Unit> {
        repo().applyScanned(teamText, deviceSecure = true)
        assertFalse(file().readBytes().decodeToString().contains("FLT1"))
    }

    @Test
    fun team_code_needs_screen_lock() = runBlocking<Unit> {
        val r = repo()
        assertEquals(ScanOutcome.Refused(RefusalReason.NO_SCREEN_LOCK), r.applyScanned(teamText, deviceSecure = false))
        assertEquals(EventMode.None, r.mode.value)
    }

    @Test
    fun guest_upgrades_to_team_and_team_stays_team_on_entrance_scan() = runBlocking<Unit> {
        val r = repo()
        r.applyScanned(entranceText, deviceSecure = true)
        r.applyScanned(teamText, deviceSecure = true)
        assertTrue(r.mode.value is EventMode.Team)
        r.applyScanned(entranceText, deviceSecure = true)
        assertTrue(r.mode.value is EventMode.Team)
    }

    @Test
    fun older_team_version_refused() = runBlocking<Unit> {
        val r = repo()
        r.applyScanned(CodeFormat.encodeTeam(EventKeys.nextTeamVersion(team)), deviceSecure = true)
        assertEquals(ScanOutcome.Refused(RefusalReason.OLDER_TEAM_CODE), r.applyScanned(teamText, deviceSecure = true))
    }

    @Test
    fun newer_team_version_accepted() = runBlocking<Unit> {
        val r = repo()
        r.applyScanned(teamText, deviceSecure = true)
        r.applyScanned(CodeFormat.encodeTeam(EventKeys.nextTeamVersion(team)), deviceSecure = true)
        assertEquals(2, (r.mode.value as EventMode.Team).team.event.version)
    }

    @Test
    fun conflicting_same_version_codes_end_on_the_same_winner() = runBlocking<Unit> {
        val other = EventKeys.nextTeamVersion(team).let { it.copyForTest(version = 1) }
        val a = repo().also { it.applyScanned(teamText, true) }
        val outcome = a.applyScanned(CodeFormat.encodeTeam(other), true) as ScanOutcome.Joined
        assertTrue(outcome.conflict)
        tmp.root.resolve("event.bin").delete()
        val b = repo().also { it.applyScanned(CodeFormat.encodeTeam(other), true) }
        b.applyScanned(teamText, true)
        assertEquals((a.mode.value as EventMode.Team).team, (b.mode.value as EventMode.Team).team)
    }

    @Test
    fun other_event_while_one_is_active_is_refused() = runBlocking<Unit> {
        val r = repo()
        r.applyScanned(entranceText, true)
        val otherEntrance = CodeFormat.encodeEntrance(EventKeys.entranceFor(EventKeys.newEvent(info(id = 2))))
        assertEquals(ScanOutcome.Refused(RefusalReason.OTHER_EVENT_ACTIVE), r.applyScanned(otherEntrance, true))
    }

    @Test
    fun code_with_unusable_keys_is_invalid_and_not_stored() = runBlocking<Unit> {
        val bad = fairylight.core.event.EntranceCode(team.event, byteArrayOf(9, 9, 9), EventKeys.entranceFor(team).wristKey)
        val r = repo()
        assertEquals(ScanOutcome.Refused(RefusalReason.INVALID_CODE), r.applyScanned(CodeFormat.encodeEntrance(bad), true))
        assertEquals(EventMode.None, r.mode.value)
        assertFalse(file().exists())
    }

    @Test
    fun newer_team_version_with_changed_keys_is_refused() = runBlocking<Unit> {
        val r = repo()
        r.applyScanned(teamText, true)
        val impostor = EventKeys.newEvent(info()).let { fairylight.core.event.TeamCode(it.event.copy(version = 2), it.teamKey, it.signingKey, it.wristPrivateKey) }
        assertEquals(ScanOutcome.Refused(RefusalReason.KEYS_CHANGED), r.applyScanned(CodeFormat.encodeTeam(impostor), true))
        assertEquals(team, (r.mode.value as EventMode.Team).team)
    }

    @Test
    fun guest_refuses_entrance_code_with_same_event_but_other_keys() = runBlocking<Unit> {
        val r = repo()
        r.applyScanned(entranceText, true)
        val fake = EventKeys.entranceFor(EventKeys.newEvent(info()))
        assertEquals(ScanOutcome.Refused(RefusalReason.KEYS_CHANGED), r.applyScanned(CodeFormat.encodeEntrance(fake), true))
        assertEquals(EventKeys.entranceFor(team), (r.mode.value as EventMode.Guest).entrance)
    }

    @Test
    fun team_refuses_entrance_code_with_other_keys() = runBlocking<Unit> {
        val r = repo()
        r.applyScanned(teamText, true)
        val fake = EventKeys.entranceFor(EventKeys.newEvent(info()))
        assertEquals(ScanOutcome.Refused(RefusalReason.KEYS_CHANGED), r.applyScanned(CodeFormat.encodeEntrance(fake), true))
    }

    @Test
    fun guest_refuses_team_code_whose_keys_do_not_match_the_entrance() = runBlocking<Unit> {
        val r = repo()
        r.applyScanned(entranceText, true)
        val impostor = EventKeys.newEvent(info())
        assertEquals(ScanOutcome.Refused(RefusalReason.KEYS_CHANGED), r.applyScanned(CodeFormat.encodeTeam(impostor), true))
        assertTrue(r.mode.value is EventMode.Guest)
    }

    @Test
    fun store_without_file_keeps_nothing() = runBlocking<Unit> {
        val memoryOnly = EventRepository(EventStore(null, aead)) { now }
        memoryOnly.applyScanned(entranceText, true)
        assertTrue(memoryOnly.mode.value is EventMode.Guest)
        assertEquals(EventMode.None, EventRepository(EventStore(null, aead)) { now }.mode.value)
    }

    private val failingAead = object : Aead {
        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray = throw java.security.GeneralSecurityException("keystore gone")
        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray = throw java.security.GeneralSecurityException("keystore gone")
    }

    @Test
    fun storage_failure_refuses_instead_of_crashing() = runBlocking<Unit> {
        val r = EventRepository(EventStore(file(), failingAead)) { now }
        assertEquals(ScanOutcome.Refused(RefusalReason.NOT_SAVED), r.applyScanned(entranceText, true))
        assertEquals(EventMode.None, r.mode.value)
        assertEquals(null, r.createEvent(info(id = 9)))
        assertEquals(EventMode.None, r.mode.value)
    }

    @Test
    fun unreadable_file_means_no_event() = runBlocking<Unit> {
        file().mkdirs()
        assertEquals(EventMode.None, repo().mode.value)
    }

    @Test
    fun garbage_is_invalid() = runBlocking<Unit> {
        assertEquals(ScanOutcome.Refused(RefusalReason.INVALID_CODE), repo().applyScanned("hello", true))
    }

    @Test
    fun expired_code_refused() = runBlocking<Unit> {
        now += 11 * hour
        assertEquals(ScanOutcome.Refused(RefusalReason.EXPIRED), repo().applyScanned(entranceText, true))
    }

    @Test
    fun clock_warning_when_phone_clock_is_far_before_creation() = runBlocking<Unit> {
        now -= 2 * hour
        val outcome = repo().applyScanned(teamText, true) as ScanOutcome.Joined
        assertTrue(outcome.clockWarning)
    }

    @Test
    fun expired_event_is_wiped_and_open_items_delay_it() = runBlocking<Unit> {
        repo().applyScanned(entranceText, true)
        now += 10 * hour
        val r = repo()
        assertFalse(r.wipeIfExpired(somethingOpen = true))
        assertTrue(r.mode.value is EventMode.Guest)
        assertTrue(r.wipeIfExpired(somethingOpen = false))
        assertEquals(EventMode.None, r.mode.value)
        assertEquals(EventMode.None, repo().mode.value)
    }

    @Test
    fun leave_clears_storage() = runBlocking<Unit> {
        val r = repo()
        r.applyScanned(entranceText, true)
        r.leave()
        assertEquals(EventMode.None, repo().mode.value)
    }

    @Test
    fun corrupted_file_means_no_event() = runBlocking<Unit> {
        repo().applyScanned(entranceText, true)
        file().writeBytes(byteArrayOf(1, 2, 3))
        assertEquals(EventMode.None, repo().mode.value)
    }

    @Test
    fun create_event_makes_this_phone_team_and_new_version_bumps() = runBlocking<Unit> {
        val r = repo()
        val created = r.createEvent(info(id = 5))
        assertEquals((r.mode.value as EventMode.Team).team, created)
        assertEquals(2, r.newTeamVersion()!!.event.version)
        assertEquals(2, (repo().mode.value as EventMode.Team).team.event.version)
    }



    @Test
    fun switching_to_guest_keeps_the_team_code_and_back_needs_no_scan() = runBlocking<Unit> {
        val events = repo()
        events.applyScanned(teamText, deviceSecure = true)
        assertTrue(events.switchToGuest())
        val guest = events.mode.value
        assertTrue(guest is EventMode.Guest && guest.keptTeam == team && guest.entrance.event == team.event.forGuests())
        assertEquals("the choice survives a restart", guest, repo().mode.value)
        assertTrue(events.switchToTeam())
        assertEquals(EventMode.Team(team), events.mode.value)
        assertEquals(EventMode.Team(team), repo().mode.value)
    }

    @Test
    fun only_a_team_phone_can_switch_to_guest_and_only_a_kept_team_code_switches_back() = runBlocking<Unit> {
        val events = repo()
        assertFalse(events.switchToGuest())
        events.applyScanned(entranceText, deviceSecure = false)
        assertFalse(events.switchToGuest())
        assertFalse(events.switchToTeam())
    }

    @Test
    fun scanning_the_guest_code_in_guest_mode_keeps_the_team_code() = runBlocking<Unit> {
        val events = repo()
        events.applyScanned(teamText, deviceSecure = true)
        events.switchToGuest()
        assertTrue(events.applyScanned(entranceText, deviceSecure = false) is ScanOutcome.Joined)
        assertEquals(team, (events.mode.value as EventMode.Guest).keptTeam)
    }

    @Test
    fun scanning_the_team_code_in_guest_mode_switches_back() = runBlocking<Unit> {
        val events = repo()
        events.applyScanned(teamText, deviceSecure = true)
        events.switchToGuest()
        assertTrue(events.applyScanned(teamText, deviceSecure = true) is ScanOutcome.Joined)
        assertEquals(EventMode.Team(team), events.mode.value)
    }

    @Test
    fun a_newer_team_code_in_guest_mode_switches_back_to_it_and_an_older_one_is_refused() = runBlocking<Unit> {
        val events = repo()
        val newer = EventKeys.nextTeamVersion(team)
        events.applyScanned(teamText, deviceSecure = true)
        events.switchToGuest()
        assertTrue(events.applyScanned(CodeFormat.encodeTeam(newer), deviceSecure = true) is ScanOutcome.Joined)
        assertEquals(EventMode.Team(newer), events.mode.value)

        events.switchToGuest()
        assertEquals(ScanOutcome.Refused(RefusalReason.OLDER_TEAM_CODE), events.applyScanned(teamText, deviceSecure = true))
        assertEquals("still in guest mode with the newer code", newer, (events.mode.value as EventMode.Guest).keptTeam)
    }

    @Test
    fun a_damaged_guest_mode_record_starts_without_event() = runBlocking<Unit> {
        EventStore(file(), aead).write("guest-mode:not a code")
        assertEquals(EventMode.None, repo().mode.value)
        assertFalse(file().exists())
    }

    @Test
    fun leaving_in_guest_mode_removes_the_kept_team_code() = runBlocking<Unit> {
        val events = repo()
        events.applyScanned(teamText, deviceSecure = true)
        events.switchToGuest()
        events.leave()
        assertEquals(EventMode.None, events.mode.value)
        assertEquals(EventMode.None, repo().mode.value)
        assertFalse(file().exists())
    }

    private fun beacon(code: fairylight.core.event.TeamCode = team, zone: Int = 0, at: Long = now) =
        TeamBeacons(code).newBeacon(fairylight.core.ZoneId(zone), at)

    @Test
    fun a_beacon_persists_and_never_keeps_the_team_code() = runBlocking<Unit> {
        val repo = repo()
        repo.applyScanned(teamText, deviceSecure = true)
        val beacon = beacon()

        assertTrue(repo.switchToBeacon(beacon))

        assertEquals(EventMode.Beacon(beacon), repo().mode.value)
        assertFalse(repo.switchToTeam())
        assertEquals(EventMode.Beacon(beacon), repo.mode.value)
    }

    @Test
    fun a_beacon_can_be_set_up_without_an_event_but_not_out_of_another_one() = runBlocking<Unit> {
        val free = repo()
        assertTrue(free.becomeBeacon(beacon()) is ScanOutcome.Joined)
        free.leave()
        free.createEvent(info(id = 2))

        assertEquals(ScanOutcome.Refused(RefusalReason.OTHER_EVENT_ACTIVE), free.becomeBeacon(beacon()))
    }

    @Test
    fun a_forged_or_expired_setup_is_refused() = runBlocking<Unit> {
        val repo = repo()
        val good = beacon()

        assertEquals(ScanOutcome.Refused(RefusalReason.INVALID_CODE), repo.becomeBeacon(good.copy(setup = good.setup.copy(zoneName = "Elsewhere"))))
        now += 11 * hour
        assertEquals(ScanOutcome.Refused(RefusalReason.EXPIRED), repo.becomeBeacon(good))
        assertEquals(EventMode.None, repo.mode.value)
    }

    @Test
    fun a_beacon_takes_only_a_newer_zone_signed_with_the_keys_it_knows() = runBlocking<Unit> {
        val repo = repo()
        val two = EventKeys.newEvent(info().copy(zones = listOf("Bar", "Garden")))
        val first = beacon(two)
        repo.becomeBeacon(first)
        fun moved(code: fairylight.core.event.TeamCode, at: Long) =
            fairylight.core.event.Beacon(TeamBeacons(code).setup(first.keys.public, fairylight.core.ZoneId(1), at), first.keys)

        assertFalse(repo.moveBeacon(moved(two, now - 1)))
        assertFalse(repo.moveBeacon(moved(EventKeys.newEvent(two.event), now + 1)))
        assertFalse(repo.moveBeacon(beacon(two, zone = 1, at = now + 1)))
        assertEquals(EventMode.Beacon(first), repo.mode.value)
        assertTrue(repo.moveBeacon(moved(two, now + 1)))

        assertEquals("Garden", (repo.mode.value as EventMode.Beacon).beacon.setup.zoneName)
    }

    @Test
    fun a_beacon_never_becomes_a_guest_or_team_phone_by_a_scan() = runBlocking<Unit> {
        val repo = repo()
        repo.becomeBeacon(beacon())

        assertEquals(ScanOutcome.Refused(RefusalReason.IS_BEACON), repo.applyScanned(teamText, deviceSecure = true))
        assertEquals(ScanOutcome.Refused(RefusalReason.IS_BEACON), repo.applyScanned(entranceText, deviceSecure = true))
    }

    @Test
    fun a_team_phone_stays_one_when_the_beacon_could_not_be_saved() = runBlocking<Unit> {
        var broken = false
        val breakable = object : Aead by aead {
            override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray = (if (broken) failingAead else aead).encrypt(plaintext, associatedData)
        }
        val repo = EventRepository(EventStore(file(), breakable)) { now }
        repo.applyScanned(teamText, deviceSecure = true)
        broken = true

        assertFalse(repo.switchToBeacon(beacon()))

        assertEquals(EventMode.Team(team), repo.mode.value)
        assertEquals("also after a restart", EventMode.Team(team), repo().mode.value)
    }

    @Test
    fun a_beacon_that_left_takes_no_new_zone_and_a_team_phone_that_left_becomes_no_beacon() = runBlocking<Unit> {
        val repo = repo()
        val beacon = beacon()
        repo.becomeBeacon(beacon)
        repo.leave()

        assertFalse(repo.moveBeacon(fairylight.core.event.Beacon(TeamBeacons(team).setup(beacon.keys.public, fairylight.core.ZoneId(0), now + 1), beacon.keys)))
        assertFalse(repo.switchToBeacon(beacon()))

        assertEquals(EventMode.None, repo.mode.value)
    }

    @Test
    fun a_beacon_or_team_phone_is_set_up_by_nobody_else() = runBlocking<Unit> {
        val repo = repo()
        repo.applyScanned(teamText, deviceSecure = true)

        assertEquals(ScanOutcome.Refused(RefusalReason.OTHER_EVENT_ACTIVE), repo.becomeBeacon(beacon()))
        assertFalse(repo.switchToBeacon(beacon(EventKeys.newEvent(info()))))
        repo.switchToBeacon(beacon())

        assertEquals(ScanOutcome.Refused(RefusalReason.IS_BEACON), repo.becomeBeacon(beacon()))
    }

}

private fun fairylight.core.event.TeamCode.copyForTest(version: Int) =
    fairylight.core.event.TeamCode(event.copy(version = version), teamKey, signingKey, wristPrivateKey)
