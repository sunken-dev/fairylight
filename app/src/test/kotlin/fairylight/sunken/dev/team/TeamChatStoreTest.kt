package fairylight.sunken.dev.team

import com.google.crypto.tink.Aead
import fairylight.core.EventId
import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.team.TeamBoard
import fairylight.core.team.TeamMessage
import fairylight.sunken.dev.newTestAead
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.GeneralSecurityException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class TeamChatStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val file get() = tmp.root.resolve("team-chat")
    private val party = EventId(7)
    private val key = newTestAead()

    private val hello = TeamMessage.Broadcast(MessageId(1), 100, "Bar is full", "Kim (they/them)", member = 1)
    private val reply = TeamMessage.Broadcast(MessageId(-2), 110, "On my way", "Sam", member = 2, replyTo = MessageId(1))
    private val edit = TeamMessage.BroadcastEdit(MessageId(1), 120, "Bar is full, use door 2", member = 1)
    private val delete = TeamMessage.BroadcastDelete(MessageId(-2), 130, member = 2)
    private val thumbs = TeamMessage.BroadcastReaction(MessageId(1), 140, member = 2, name = "Sam", emoji = "👍")
    private val pin = TeamMessage.BroadcastPin(MessageId(1), 150, member = 2, name = "Sam", pinned = true)
    private val chat = listOf(hello, reply, edit, delete, thumbs, pin)

    private fun TestScope.store(aead: Aead? = key) = TeamChatStore(file, lazyOf(aead), backgroundScope)

    /** A store with [party] loaded, as a team session opens it. */
    private fun TestScope.opened(aead: Aead? = key) = store(aead).apply { load(party) }

    private fun board(messages: List<TeamMessage>) = TeamBoard().apply { messages.forEach(::onMessage) }

    /** Each of [expected] once, in any order. */
    private fun assertKept(expected: List<TeamMessage>, kept: List<TeamMessage>) {
        assertEquals(expected.toSet(), kept.toSet())
        assertEquals(expected.size, kept.size)
    }

    /** Past the pause a write waits for. */
    private fun TestScope.afterThePause() {
        advanceTimeBy(TeamChatStore.WRITE_DELAY_MILLIS + 1)
        runCurrent()
    }

    @Test
    fun the_chat_survives_a_restart_once_each() = runTest {
        val kept = listOf(hello, reply, edit, thumbs, pin)
        opened().apply {
            kept.forEach { add(party, it) }
            add(party, hello)
            add(party, thumbs)
        }
        afterThePause()

        assertKept(kept, store().load(party))
    }

    @Test
    fun what_is_not_written_yet_is_still_there_for_the_next_session() = runTest {
        val store = opened()
        store.add(party, hello)

        assertEquals(listOf(hello), store.load(party))
    }

    @Test
    fun a_session_opening_again_does_not_wait_for_a_write_under_way() {
        val writing = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val slow = object : Aead {
            override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
                writing.countDown()
                finish.await(5, TimeUnit.SECONDS)
                return key.encrypt(plaintext, associatedData)
            }

            override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray = key.decrypt(ciphertext, associatedData)
        }
        val writes = SupervisorJob()
        val writer = CoroutineScope(Dispatchers.IO + writes)
        val session = Executors.newSingleThreadExecutor()
        try {
            val store = TeamChatStore(file, lazyOf(slow), writer).apply {
                load(party)
                add(party, hello)
            }
            assertTrue(writing.await(5, TimeUnit.SECONDS))

            val reopened = session.submit<List<TeamMessage>> { store.load(party) }

            assertEquals(listOf(hello), reopened.get(1, TimeUnit.SECONDS))
        } finally {
            finish.countDown()
            session.shutdownNow()
            // The write ends before the test does, so nothing lands in the temporary folder afterwards.
            runBlocking {
                withTimeout(5_000) {
                    writes.complete()
                    writes.join()
                }
            }
        }
    }

    @Test
    fun only_chat_messages_are_kept() = runTest {
        val store = opened()
        store.add(party, hello)
        store.add(party, TeamMessage.Status(member = 2, atWall = 160, name = "Sam", busy = true))
        store.add(party, TeamMessage.AlertResolved(MessageId(9), 170, by = "Sam"))
        store.add(party, TeamMessage.TeamCall(MessageId(10), 180, "Sam", ZoneId(0), member = 2))
        afterThePause()

        assertEquals(listOf(hello), store().load(party))
    }

    @Test
    fun it_belongs_to_one_event_and_goes_when_another_one_is_loaded() = runTest {
        opened().add(party, hello)
        afterThePause()

        val otherEvent = store().load(EventId(8))
        val deleted = !file.exists()
        val again = store().load(party)

        assertEquals(List(2) { emptyList<TeamMessage>() }, listOf(otherEvent, again))
        assertTrue(deleted)
    }

    @Test
    fun nothing_comes_back_after_leaving_also_from_a_late_change() = runTest {
        val store = opened()
        store.add(party, hello)
        afterThePause()

        store.clear()
        store.add(party, reply)
        store.add(EventId(8), reply)
        afterThePause()

        assertFalse(file.exists())
        assertEquals(emptyList<TeamMessage>(), store().load(party))
    }

    @Test
    fun changes_for_an_event_that_is_not_loaded_are_ignored() = runTest {
        val store = opened()
        store.add(EventId(8), reply)
        store().add(party, reply)
        afterThePause()

        assertFalse(file.exists())
        assertEquals(emptyList<TeamMessage>(), store.load(party))
    }

    @Test
    fun leaving_the_event_clears_it_also_what_is_not_written_yet() = runTest {
        val store = opened()
        store.add(party, hello)
        afterThePause()
        store.add(party, reply)
        // What a write cut short by a crash may leave.
        val unfinished = tmp.root.resolve("team-chat.tmp").apply { writeBytes(file.readBytes()) }

        store.clear()
        afterThePause()

        assertFalse(file.exists())
        assertFalse(unfinished.exists())
        assertEquals(emptyList<TeamMessage>(), store.load(party))
        assertEquals(emptyList<TeamMessage>(), store().load(party))
    }

    @Test
    fun a_missing_or_damaged_file_or_one_of_another_key_holds_none() = runTest {
        val missing = store().load(party)
        file.writeBytes(ByteArray(64) { it.toByte() })
        val damaged = store().load(party)
        val deleted = !file.exists()
        opened(newTestAead()).add(party, hello)
        afterThePause()
        val otherKey = store().load(party)

        assertEquals(List(3) { emptyList<TeamMessage>() }, listOf(missing, damaged, otherKey))
        assertTrue(deleted)
    }

    @Test
    fun without_a_key_nothing_is_written() = runTest {
        opened(aead = null).add(party, hello)
        afterThePause()

        assertFalse(file.exists())
        assertEquals(emptyList<TeamMessage>(), store(aead = null).load(party))
    }

    @Test
    fun the_file_holds_no_plain_text() = runTest {
        opened().apply { chat.forEach { add(party, it) } }
        afterThePause()

        // ISO 8859-1 maps every byte to one character, so any plain text would show as it is.
        val bytes = file.readBytes().toString(Charsets.ISO_8859_1)
        listOf("Bar is full", "On my way", "door 2", "Kim", "Sam").forEach { assertFalse(it, bytes.contains(it)) }
    }

    @Test
    fun a_burst_of_changes_is_written_once_after_a_pause() = runTest {
        val counting = CountingAead(key)
        val store = opened(counting)
        store.add(party, hello)
        repeat(20) { store.add(party, TeamMessage.BroadcastReaction(hello.id, 200L + it, member = it.toLong(), name = "Sam", emoji = "👍")) }

        advanceTimeBy(TeamChatStore.WRITE_DELAY_MILLIS - 1)
        runCurrent()
        val writtenDuringThePause = file.exists()
        afterThePause()

        assertFalse(writtenDuringThePause)
        assertEquals(1, counting.encrypted)
        assertEquals(21, store().load(party).size)
    }

    @Test
    fun a_failed_write_is_tried_again_after_the_next_pause() = runTest {
        opened(FailingAead(key, failures = 1)).add(party, hello)
        afterThePause()
        val writtenAfterTheFailure = file.exists()

        afterThePause()

        assertFalse(writtenAfterTheFailure)
        assertEquals(listOf(hello), store().load(party))
    }

    @Test
    fun failing_writes_are_tried_ever_less_often_up_to_once_a_minute_and_as_usual_after_a_success() = runTest {
        val aead = FailingAead(key, failures = 8) { testScheduler.currentTime }
        val store = opened(aead)
        store.add(party, hello)
        advanceTimeBy(5 * 60_000L)
        runCurrent()
        val gaps = aead.tried.zipWithNext { earlier, later -> later - earlier }
        val changedAt = testScheduler.currentTime

        store.add(party, reply)
        afterThePause()

        assertEquals(listOf(1_000L, 2_000, 4_000, 8_000, 16_000, 32_000, 60_000, 60_000), gaps)
        assertEquals(changedAt + TeamChatStore.WRITE_DELAY_MILLIS, aead.tried.last())
        assertKept(listOf(hello, reply), store().load(party))
    }

    @Test
    fun a_failed_write_leaves_no_half_written_file() = runTest {
        // A folder where the file belongs: the written chat cannot take its place.
        file.mkdirs()
        file.resolve("blocker").writeText("x")

        opened().add(party, hello)
        afterThePause()

        assertFalse(tmp.root.resolve("team-chat.tmp").exists())
    }

    @Test
    fun a_change_after_a_write_is_written_after_another_pause() = runTest {
        val store = opened()
        store.add(party, hello)
        afterThePause()

        store.add(party, reply)
        afterThePause()

        assertEquals(listOf(hello, reply), store().load(party))
    }

    @Test
    fun only_the_newest_edit_reaction_and_pin_of_each_are_kept() = runTest {
        val store = opened()
        val laterEdit = edit.copy(atWall = 320, text = "Door 2 only")
        val heart = thumbs.copy(atWall = 300, emoji = "❤️")
        val unpin = pin.copy(atWall = 310, pinned = false)

        listOf(hello, edit, thumbs, pin, laterEdit, heart, unpin, thumbs, edit).forEach { store.add(party, it) }
        afterThePause()

        assertKept(listOf(hello, laterEdit, heart, unpin), store().load(party))
    }

    @Test
    fun the_kept_chat_shows_as_the_whole_chat_did_also_with_changes_at_the_same_time() = runTest {
        val all = chat + listOf(
            edit.copy(text = "Bar is full, use door 3"),
            thumbs.copy(emoji = "❤️"),
            thumbs.copy(member = 3, name = "Alex", emoji = null),
            pin.copy(pinned = false),
            pin.copy(broadcastId = reply.id, pinned = true),
            TeamMessage.BroadcastPin(reply.id, 150, member = 3, name = "Alex", pinned = true),
        )
        opened().apply { all.shuffled(Random(3)).forEach { add(party, it) } }
        afterThePause()

        val shown = board(all)
        val restored = board(store().load(party))
        assertEquals(shown.broadcasts.value, restored.broadcasts.value)
        assertEquals(shown.pinned.value, restored.pinned.value)
    }

    @Test
    fun changes_before_their_message_count_once_it_comes() = runTest {
        val all = listOf(edit, thumbs, pin, hello, delete, pin.copy(broadcastId = reply.id), reply)
        opened().apply { all.forEach { add(party, it) } }
        afterThePause()

        val restored = board(store().load(party))
        assertEquals(board(all).broadcasts.value, restored.broadcasts.value)
        assertEquals(board(all).pinned.value, restored.pinned.value)
    }

    @Test
    fun changes_the_board_would_not_apply_are_not_kept() = runTest {
        val forged = listOf(
            TeamMessage.BroadcastEdit(hello.id, 130, "Changed by Sam", member = 2),
            TeamMessage.BroadcastDelete(hello.id, 135, member = 2),
            TeamMessage.BroadcastEdit(hello.id, hello.atWall + TeamMessage.EDIT_WINDOW_MILLIS + 1, "Too late", member = 1),
            TeamMessage.BroadcastEdit(hello.id, hello.atWall - 1, "Before the message", member = 1),
        ) + (3L..TeamChatStore.MAX_CHANGES + 100L).map { TeamMessage.BroadcastEdit(hello.id, 140 + it, "Changed by $it", member = it) }
        val all = forged.take(2) + hello + edit + forged.drop(2)
        opened().apply { all.forEach { add(party, it) } }
        afterThePause()

        val kept = store().load(party)
        assertKept(listOf(hello, edit), kept)
        assertEquals(board(all).broadcasts.value, board(kept).broadcasts.value)
    }

    @Test
    fun a_deleted_message_keeps_neither_its_text_nor_its_changes() = runTest {
        val takenBack = TeamMessage.BroadcastDelete(hello.id, 160, member = 1)
        opened().apply { listOf(hello, edit, thumbs, pin, takenBack, thumbs.copy(atWall = 170)).forEach { add(party, it) } }
        afterThePause()

        val plain = key.decrypt(file.readBytes(), "fairylight-team-chat".encodeToByteArray()).toString(Charsets.ISO_8859_1)
        val kept = store().load(party)
        assertFalse(plain, plain.contains("Bar is full"))
        assertEquals(listOf(takenBack), kept.filter { it !is TeamMessage.Broadcast })
        assertTrue(board(kept).broadcasts.value.single().deleted)
    }

    @Test
    fun an_early_delete_survives_many_reactions() = runTest {
        val secret = TeamMessage.Broadcast(MessageId(1), 100_000, "Secret words", "Kim", member = 1)
        val takenBack = TeamMessage.BroadcastDelete(secret.id, 100_010, member = 1)
        val others = (2..11).map { TeamMessage.Broadcast(MessageId(it.toLong()), 50_000L + it, "Other $it", "Sam", member = 2) }
        val reactions = others.flatMap { m ->
            (0..TeamChatStore.MAX_CHANGES / 10).map { r -> TeamMessage.BroadcastReaction(m.id, 60_000L + r, member = 10L + r, name = "Sam", emoji = "👍") }
        }
        val all = others + takenBack + reactions + secret
        opened().apply { all.forEach { add(party, it) } }
        afterThePause()

        val kept = store().load(party)
        assertEquals("beyond the bound reactions went", TeamChatStore.MAX_CHANGES, kept.count { it is TeamMessage.BroadcastReaction })
        assertTrue("live board shows it deleted", board(all).broadcasts.value.single { it.id == secret.id }.deleted)
        assertFalse("secret text on disk", kept.any { it is TeamMessage.Broadcast && it.text == "Secret words" })
        assertTrue("restored board shows it deleted", board(kept).broadcasts.value.single { it.id == secret.id }.deleted)
    }

    @Test
    fun an_early_delete_survives_reactions_and_pins_waiting_for_other_messages() = runTest {
        val secret = TeamMessage.Broadcast(MessageId(1), 100_000, "Secret words", "Kim", member = 1)
        val takenBack = TeamMessage.BroadcastDelete(secret.id, 100_010, member = 1)
        val absent = (2L..TeamChatStore.MAX_MESSAGES + 1L).map(::MessageId)
        val reactions = absent.map { TeamMessage.BroadcastReaction(it, 60_000, member = 2, name = "Sam", emoji = "👍") }
        val pins = absent.map { TeamMessage.BroadcastPin(it, 60_000, member = 2, name = "Sam", pinned = true) }
        val all = listOf(takenBack) + reactions + pins + secret
        opened().apply { all.forEach { add(party, it) } }
        afterThePause()

        val plain = key.decrypt(file.readBytes(), "fairylight-team-chat".encodeToByteArray()).toString(Charsets.ISO_8859_1)
        val kept = store().load(party)
        assertTrue("live board shows it deleted", board(all).broadcasts.value.single().deleted)
        assertFalse(plain, plain.contains("Secret words"))
        assertEquals(board(all).broadcasts.value, board(kept).broadcasts.value)
    }

    @Test
    fun reactions_and_pins_wait_for_as_many_messages_as_on_the_board_the_longest_waiting_going_first() = runTest {
        val last = TeamChatStore.MAX_MESSAGES + 1L
        val waiting = (1L..last).flatMap {
            listOf(
                TeamMessage.BroadcastReaction(MessageId(it), 300, member = 2, name = "Sam", emoji = "👍"),
                TeamMessage.BroadcastPin(MessageId(it), 300, member = 2, name = "Sam", pinned = true),
            )
        }
        val first = TeamMessage.Broadcast(MessageId(1), 100, "Waited longest", "Kim", member = 1)
        val newest = TeamMessage.Broadcast(MessageId(last), 200, "Waited shortest", "Kim", member = 1)
        val all = waiting + first + newest
        opened().apply { all.forEach { add(party, it) } }
        afterThePause()

        val restored = board(store().load(party))
        assertEquals(board(all).broadcasts.value, restored.broadcasts.value)
        assertEquals(board(all).pinned.value, restored.pinned.value)
        assertEquals(listOf(1, 0), restored.broadcasts.value.map { it.reactions.size })
        assertEquals(listOf(newest.id), restored.pinned.value.map { it.id })
    }

    @Test
    fun changes_wait_for_as_many_messages_as_on_the_board_the_longest_waiting_going_first() = runTest {
        val last = TeamChatStore.MAX_MESSAGES + 1L
        val waiting = (1L..last).map { TeamMessage.BroadcastDelete(MessageId(it), 300, member = 1) }
        val first = TeamMessage.Broadcast(MessageId(1), 100, "Waited longest", "Kim", member = 1)
        val newest = TeamMessage.Broadcast(MessageId(last), 200, "Waited shortest", "Kim", member = 1)
        val all = waiting + first + newest
        opened().apply { all.forEach { add(party, it) } }
        afterThePause()

        val restored = board(store().load(party)).broadcasts.value
        assertEquals(board(all).broadcasts.value, restored)
        assertEquals(listOf(true, false), restored.map { it.deleted })
    }

    @Test
    fun a_deleted_message_stays_deleted_however_many_reactions_come() = runTest {
        val secret = TeamMessage.Broadcast(MessageId(1), 100, "Secret words", "Kim", member = 1)
        val takenBack = TeamMessage.BroadcastDelete(secret.id, 110, member = 1)
        val others = (2..TeamChatStore.MAX_MESSAGES).map { TeamMessage.Broadcast(MessageId(it.toLong()), 120L + it, "Other $it", "Sam", member = 2) }
        val reactions = others.flatMap { message ->
            (0 until 11).map { m -> TeamMessage.BroadcastReaction(message.id, 10_000L + message.id.value * 20 + m, member = 10L + m, name = "Sam", emoji = "👍") }
        }
        val all = listOf(secret, takenBack) + others + reactions
        opened().apply { all.forEach { add(party, it) } }
        afterThePause()

        val restored = board(store().load(party)).broadcasts.value
        // Beyond the bound the oldest reactions go; every message keeps its text or its deletion.
        assertEquals(board(all).broadcasts.value.map { it.copy(reactions = emptyList()) }, restored.map { it.copy(reactions = emptyList()) })
        assertTrue(restored.single { it.id == secret.id }.deleted)
    }

    @Test
    fun the_newest_messages_are_kept_with_their_changes() = runTest {
        val messages = (0..TeamChatStore.MAX_MESSAGES).map {
            TeamMessage.Broadcast(MessageId(1_000L + it), atWall = 1_000L + it, "Message $it", "Kim", member = 1)
        }
        val oldest = messages.first()
        val store = opened()
        store.add(party, TeamMessage.BroadcastReaction(oldest.id, 5_000, member = 2, name = "Sam", emoji = "👍"))
        store.add(party, TeamMessage.BroadcastPin(oldest.id, 5_001, member = 2, name = "Sam", pinned = true))

        messages.shuffled(Random(1)).forEach { store.add(party, it) }
        afterThePause()

        assertEquals(messages.drop(1).toSet(), store().load(party).toSet())
    }

    @Test
    fun of_two_oldest_messages_at_the_same_time_the_one_that_came_first_goes_as_on_the_board() = runTest {
        val first = TeamMessage.Broadcast(MessageId(1), 100, "Came first", "Kim", member = 1)
        val second = TeamMessage.Broadcast(MessageId(2), 100, "Came second", "Sam", member = 2)
        val newer = (3L..TeamChatStore.MAX_MESSAGES + 1L).map { TeamMessage.Broadcast(MessageId(it), 1_000 + it, "Message $it", "Kim", member = 1) }
        val all = listOf(TeamMessage.BroadcastReaction(second.id, 50, member = 3, name = "Alex", emoji = "👍"), first, second) + newer
        opened().apply { all.forEach { add(party, it) } }
        afterThePause()

        val restored = store().load(party)
        assertEquals(board(all).broadcasts.value, board(restored).broadcasts.value)
        // After the restart the board meets the kept messages in the order they came, so it would drop the same one again.
        val next = TeamMessage.Broadcast(MessageId(1_000), 2_000, "One more", "Kim", member = 1)
        assertEquals(board(all + next).broadcasts.value, board(restored + next).broadcasts.value)
    }

    @Test
    fun changes_are_bounded_too_the_oldest_going_first() = runTest {
        val reactions = (0..TeamChatStore.MAX_CHANGES).map {
            TeamMessage.BroadcastReaction(hello.id, 1_000L + it, member = it.toLong(), name = "Sam", emoji = "👍")
        }
        val store = opened()
        store.add(party, hello)

        reactions.shuffled(Random(2)).forEach { store.add(party, it) }
        afterThePause()

        assertEquals((listOf(hello) + reactions.drop(1)).toSet(), store().load(party).toSet())
    }

    /** Fails its first [failures] encryptions, as a Keystore hiccup fails a write, and notes when each was tried. */
    private class FailingAead(private val inner: Aead, private var failures: Int, private val now: () -> Long = { 0 }) : Aead {
        val tried = mutableListOf<Long>()

        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
            tried += now()
            if (failures > 0) {
                failures--
                throw GeneralSecurityException("not now")
            }
            return inner.encrypt(plaintext, associatedData)
        }

        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray = inner.decrypt(ciphertext, associatedData)
    }

    /** Counts what it encrypts, which is what the store writes. */
    private class CountingAead(private val inner: Aead) : Aead {
        var encrypted = 0

        override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
            encrypted++
            return inner.encrypt(plaintext, associatedData)
        }

        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray = inner.decrypt(ciphertext, associatedData)
    }
}
