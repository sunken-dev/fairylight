package fairylight.sunken.dev.ui.team

import fairylight.core.MessageId
import fairylight.core.team.ChatMessage
import fairylight.core.team.TeamMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The chat's reply, edit, delete and highlight rules, without a screen. */
class ChatStateTest {
    private val minute = 60_000L
    private val now = 100 * minute
    private val me = 7L
    private val kim = 3L
    private val mine = ChatMessage(MessageId(1), now - minute, "Meet at the bar", "Me", member = me)
    private val kims = ChatMessage(MessageId(2), now - minute, "On my way", "Kim", member = kim)
    private val messages = listOf(mine, kims).associateBy { it.id }
    private val state = ChatState()

    @Test
    fun a_draft_goes_out_as_a_message_and_the_input_empties() {
        state.type("All good")

        val sent = state.send(messages, me, now)

        assertEquals(ChatOutgoing.Message("All good", replyTo = null), sent)
        assertEquals("", state.draft)
    }

    @Test
    fun a_blank_draft_sends_nothing() {
        state.type("   ")

        assertNull(state.send(messages, me, now))
    }

    @Test
    fun the_draft_is_cut_at_the_longest_message() {
        state.type("x".repeat(TeamMessage.MAX_BROADCAST_LENGTH + 5))

        assertEquals(TeamMessage.MAX_BROADCAST_LENGTH, state.draft.length)
    }

    @Test
    fun a_reply_names_the_answered_message_and_ends_with_sending() {
        state.startReply(kims.id)
        state.type("Thanks")

        val sent = state.send(messages, me, now)

        assertEquals(ChatOutgoing.Message("Thanks", replyTo = kims.id), sent)
        assertNull(state.replyTo)
    }

    @Test
    fun an_edit_puts_the_draft_aside_and_back_once_saved() {
        state.type("half written")
        state.startEdit(mine, me, now)
        val inInput = state.draft
        state.type("Meet at the stage")

        val sent = state.send(messages, me, now)

        assertEquals("Meet at the bar", inInput)
        assertEquals(ChatOutgoing.Edit(mine.id, "Meet at the stage"), sent)
        assertEquals("half written", state.draft)
        assertNull(state.editing)
    }

    @Test
    fun an_unchanged_edit_sends_nothing() {
        state.startEdit(mine, me, now)

        assertNull(state.send(messages, me, now))
        assertNull(state.editing)
    }

    @Test
    fun an_edit_whose_message_is_gone_sends_nothing() {
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")

        assertNull(state.send(emptyMap(), me, now))
    }

    @Test
    fun starting_a_reply_ends_an_edit_and_starting_an_edit_ends_a_reply() {
        state.type("half written")
        state.startEdit(mine, me, now)
        state.startReply(kims.id)
        val afterReply = Triple(state.editing, state.replyTo, state.draft)

        state.startEdit(mine, me, now)

        assertEquals(Triple(null, kims.id, "half written"), afterReply)
        assertNull(state.replyTo)
        assertEquals(mine.id, state.editing)
    }

    @Test
    fun only_own_messages_within_five_minutes_can_be_edited_or_deleted() {
        state.startEdit(kims, me, now)
        state.askDelete(kims, me, now)
        state.startEdit(mine, me, mine.atWall + TeamMessage.EDIT_WINDOW_MILLIS + 1)
        state.askDelete(mine, me, mine.atWall + TeamMessage.EDIT_WINDOW_MILLIS + 1)

        assertNull(state.editing)
        assertNull(state.deleting)
    }

    @Test
    fun a_confirmed_delete_names_the_message_once() {
        state.askDelete(mine, me, now)

        val first = state.confirmDelete(messages, me, now)

        assertEquals(ChatOutgoing.Delete(mine.id), first)
        assertNull(state.confirmDelete(messages, me, now))
    }

    @Test
    fun a_save_after_five_minutes_is_too_late_and_keeps_the_new_text_to_send_as_a_message() {
        state.type("half written")
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")

        val sent = state.send(messages, me, mine.atWall + TeamMessage.EDIT_WINDOW_MILLIS + 1)

        assertEquals(ChatOutgoing.TooLate, sent)
        assertNull(state.editing)
        assertEquals("Meet at the stage", state.draft)
        assertEquals(ChatOutgoing.Message("Meet at the stage", replyTo = null), state.send(messages, me, now))
    }

    private val tooLate = mine.atWall + TeamMessage.EDIT_WINDOW_MILLIS + 1

    @Test
    fun the_draft_put_aside_by_a_too_late_edit_comes_back_once_the_new_text_is_sent() {
        state.type("half written")
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")
        state.send(messages, me, tooLate)

        val sent = state.send(messages, me, tooLate)

        assertEquals(ChatOutgoing.Message("Meet at the stage", replyTo = null), sent)
        assertEquals("half written", state.draft)
    }

    @Test
    fun the_draft_put_aside_by_a_too_late_edit_comes_back_once_the_new_text_is_cleared() {
        state.type("half written")
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")
        state.send(messages, me, tooLate)

        state.type("")

        assertEquals("half written", state.draft)
    }

    @Test
    fun clearing_the_input_during_an_edit_keeps_it_empty() {
        state.type("half written")
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")
        state.send(messages, me, tooLate)
        state.startEdit(mine, me, now)

        state.type("")

        assertEquals("", state.draft)
        state.endEdit()
        assertEquals("Meet at the stage", state.draft)
    }

    @Test
    fun the_draft_put_aside_by_a_too_late_edit_survives_saving_and_restoring() {
        state.type("half written")
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")
        state.send(messages, me, tooLate)

        val restored = ChatState.restore(ChatState.save(state))
        restored.send(messages, me, tooLate)

        assertEquals("half written", restored.draft)
    }

    @Test
    fun a_delete_confirmed_after_five_minutes_is_too_late() {
        state.askDelete(mine, me, now)

        val confirmed = state.confirmDelete(messages, me, mine.atWall + TeamMessage.EDIT_WINDOW_MILLIS + 1)

        assertEquals(ChatOutgoing.TooLate, confirmed)
        assertNull(state.deleting)
    }

    @Test
    fun an_edit_the_team_refused_comes_back_into_the_input() {
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")
        state.send(messages, me, now)

        state.refused("Meet at the stage")

        assertEquals("Meet at the stage", state.draft)
        assertNull(state.editing)
    }

    @Test
    fun an_edit_the_team_refused_comes_back_before_the_draft_the_edit_gave_back() {
        state.type("half written")
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")
        state.send(messages, me, now)

        state.refused("Meet at the stage")
        val inInput = state.draft
        state.send(messages, me, now)

        assertEquals("Meet at the stage", inInput)
        assertEquals("half written", state.draft)
    }

    @Test
    fun an_edit_the_team_refused_never_overwrites_what_was_typed_meanwhile() {
        state.type("half written")
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")
        state.send(messages, me, now)
        state.type("half written, and more")

        state.refused("Meet at the stage")

        assertEquals("half written, and more", state.draft)
    }

    @Test
    fun an_edit_the_team_refused_never_overwrites_another_edit_started_meanwhile() {
        val other = mine.copy(id = MessageId(3), text = "Bring the keys")
        state.startEdit(mine, me, now)
        state.type("Meet at the stage")
        state.send(messages, me, now)
        state.startEdit(other, me, now)

        state.refused("Meet at the stage")

        assertEquals(Pair(other.id, "Bring the keys"), Pair(state.editing, state.draft))
    }

    @Test
    fun a_tap_highlights_a_sender_and_a_second_tap_ends_it() {
        state.toggleHighlight(kim)
        val highlighted = state.highlightedMember

        state.toggleHighlight(kim)

        assertEquals(kim, highlighted)
        assertNull(state.highlightedMember)
    }

    @Test
    fun everything_survives_saving_and_restoring() {
        state.type("half written")
        state.startEdit(mine, me, now)
        state.toggleHighlight(kim)
        state.openActions(kims.id)

        val restored = ChatState.restore(ChatState.save(state))

        assertEquals(listOf(state.draft, state.editing, state.highlightedMember, state.acting), listOf(restored.draft, restored.editing, restored.highlightedMember, restored.acting))
        restored.endEdit()
        assertEquals("half written", restored.draft)
    }
}
