package fairylight.core.team

import fairylight.core.MessageId
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TeamBoardTest {
    private val board = TeamBoard()

    @Test
    fun status_keeps_pronouns_apart_from_the_name() {
        board.onMessage(TeamMessage.Status(member = 1, atWall = 20, name = "Kim", busy = false, pronouns = "she/her"))
        assertEquals(MemberStatus(1, "Kim", busy = false, lastHeardWall = 20, pronouns = "she/her"), board.statuses.value.single())
    }

    @Test
    fun broadcasts_newest_first_and_once() {
        board.onMessage(TeamMessage.Broadcast(MessageId(1), 10, "one", "Kim"))
        board.onMessage(TeamMessage.Broadcast(MessageId(2), 20, "two", "Sam"))
        board.onMessage(TeamMessage.Broadcast(MessageId(1), 10, "one", "Kim"))
        assertEquals(listOf("two", "one"), board.broadcasts.value.map { it.text })
    }

    @Test
    fun a_full_board_drops_the_oldest_broadcast() {
        repeat(501) { board.onMessage(TeamMessage.Broadcast(MessageId(it.toLong()), it.toLong(), "m$it", "Kim")) }
        assertEquals("m500", board.broadcasts.value.first().text)
        assertEquals(500, board.broadcasts.value.size)
    }

    private val minute = 60_000L
    private val kim = 3L
    private val sam = 4L
    private val original = TeamMessage.Broadcast(MessageId(1), 10 * minute, "Meet at the bar", "Kim", member = kim)

    @Test
    fun a_batch_shows_what_one_message_at_a_time_shows_and_publishes_once() = runTest {
        val messages = listOf(
            original,
            TeamMessage.Broadcast(MessageId(2), 11 * minute, "On my way", "Sam", member = sam, replyTo = original.id),
            TeamMessage.BroadcastEdit(original.id, 12 * minute, "Meet at the stage", member = kim),
            TeamMessage.BroadcastReaction(original.id, 13 * minute, member = sam, name = "Sam", emoji = "👍"),
            TeamMessage.BroadcastPin(original.id, 14 * minute, member = sam, name = "Sam", pinned = true),
            TeamMessage.Status(member = sam, atWall = 15 * minute, name = "Sam", busy = true),
            TeamMessage.Missing(MessageId(3), 16 * minute, "Alex", "Red jacket", "Kim"),
        )
        val oneByOne = TeamBoard().apply { messages.forEach(::onMessage) }
        val published = mutableListOf<List<ChatMessage>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { board.broadcasts.collect { published += it } }

        board.onMessages(messages)

        assertEquals(oneByOne.broadcasts.value, board.broadcasts.value)
        assertEquals(oneByOne.pinned.value, board.pinned.value)
        assertEquals(oneByOne.statuses.value, board.statuses.value)
        assertEquals(oneByOne.missing.value, board.missing.value)
        assertEquals(2, published.size, "the empty chat, then the whole batch")
    }

    @Test
    fun a_reply_names_the_message_it_answers() {
        board.onMessage(original)

        board.onMessage(TeamMessage.Broadcast(MessageId(2), 11 * minute, "On my way", "Sam", member = sam, replyTo = MessageId(1)))

        assertEquals(MessageId(1), board.broadcasts.value.first().replyTo)
    }

    @Test
    fun the_sender_edits_a_message_within_five_minutes() {
        board.onMessage(original)

        board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 15 * minute, "Meet at the stage", member = kim))

        val shown = board.broadcasts.value.single()
        assertEquals("Meet at the stage", shown.text)
        assertTrue(shown.edited)
        assertEquals(10 * minute, shown.atWall, "the message keeps its place")
    }

    @Test
    fun an_edit_later_than_five_minutes_after_the_message_is_ignored() {
        board.onMessage(original)

        board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 15 * minute + 1, "Meet at the stage", member = kim))

        assertEquals(ChatMessage(MessageId(1), 10 * minute, "Meet at the bar", "Kim", member = kim), board.broadcasts.value.single())
    }

    @Test
    fun an_edit_dated_before_the_message_is_ignored() {
        board.onMessage(original)

        board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 10 * minute - 1, "Meet at the stage", member = kim))

        assertEquals("Meet at the bar", board.broadcasts.value.single().text)
    }

    @Test
    fun an_edit_from_another_member_is_ignored() {
        board.onMessage(original)

        board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 11 * minute, "Meet at the stage", member = sam))

        assertEquals("Meet at the bar", board.broadcasts.value.single().text)
    }

    @Test
    fun the_latest_edit_wins_whatever_order_edits_arrive_in() {
        board.onMessage(original)

        board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 13 * minute, "Meet at the stage", member = kim))
        board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 12 * minute, "Meet at the gate", member = kim))

        assertEquals("Meet at the stage", board.broadcasts.value.single().text)
    }

    @Test
    fun two_edits_with_the_same_time_end_the_same_on_every_phone_whatever_order_they_arrive_in() {
        val stage = TeamMessage.BroadcastEdit(MessageId(1), 12 * minute, "Meet at the stage", member = kim)
        val gate = TeamMessage.BroadcastEdit(MessageId(1), 12 * minute, "Meet at the gate", member = kim)
        val otherPhone = TeamBoard()

        listOf(original, stage, gate).forEach(board::onMessage)
        listOf(original, gate, stage).forEach(otherPhone::onMessage)

        assertEquals(board.broadcasts.value.single().text, otherPhone.broadcasts.value.single().text)
    }

    @Test
    fun at_most_eight_changes_wait_for_a_message_that_has_not_arrived() {
        (1..9).forEach { board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 10 * minute + it, "Edit $it", member = kim)) }

        board.onMessage(original)

        assertEquals("Edit 8", board.broadcasts.value.single().text, "the ninth waiting edit was not kept")
    }

    @Test
    fun a_deleted_message_stays_as_a_placeholder_without_its_text() {
        board.onMessage(original)

        board.onMessage(TeamMessage.BroadcastDelete(MessageId(1), 12 * minute, member = kim))

        val shown = board.broadcasts.value.single()
        assertTrue(shown.deleted)
        assertEquals("", shown.text)
        assertEquals(MessageId(1), shown.id)
    }

    @Test
    fun a_delete_later_than_five_minutes_or_from_another_member_is_ignored() {
        board.onMessage(original)

        board.onMessage(TeamMessage.BroadcastDelete(MessageId(1), 16 * minute, member = kim))
        board.onMessage(TeamMessage.BroadcastDelete(MessageId(1), 11 * minute, member = sam))

        assertEquals(false, board.broadcasts.value.single().deleted)
    }

    @Test
    fun a_deleted_message_cannot_be_edited_back() {
        board.onMessage(original)
        board.onMessage(TeamMessage.BroadcastDelete(MessageId(1), 13 * minute, member = kim))

        board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 14 * minute, "Meet at the stage", member = kim))

        assertTrue(board.broadcasts.value.single().deleted)
        assertEquals("", board.broadcasts.value.single().text)
    }

    @Test
    fun edits_and_deletes_that_arrive_before_their_message_apply_once_it_arrives() {
        board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 11 * minute, "Meet at the stage", member = sam))
        board.onMessage(TeamMessage.BroadcastEdit(MessageId(1), 12 * minute, "Meet at the gate", member = kim))
        board.onMessage(TeamMessage.BroadcastDelete(MessageId(2), 12 * minute, member = kim))

        board.onMessage(original)
        board.onMessage(TeamMessage.Broadcast(MessageId(2), 11 * minute, "Oops", "Kim", member = kim))

        val byId = board.broadcasts.value.associateBy { it.id }
        assertEquals("Meet at the gate", byId.getValue(MessageId(1)).text, "only the sender's edit counts")
        assertTrue(byId.getValue(MessageId(2)).deleted)
    }

    @Test
    fun only_the_sender_may_change_a_message_and_only_for_five_minutes() {
        val message = ChatMessage(MessageId(1), 10 * minute, "Meet at the bar", "Kim", member = kim)

        val bySender = message.changeableBy(kim, 15 * minute)
        val byOther = message.changeableBy(sam, 11 * minute)
        val late = message.changeableBy(kim, 15 * minute + 1)
        val deleted = message.copy(text = "", deleted = true).changeableBy(kim, 11 * minute)

        assertEquals(listOf(true, false, false, false), listOf(bySender, byOther, late, deleted))
    }

    private fun reaction(member: Long, at: Long, emoji: String?, name: String = if (member == kim) "Kim" else "Sam", id: Long = 1) =
        TeamMessage.BroadcastReaction(MessageId(id), at, member, name, emoji)

    private fun reactionsOf(id: Long = 1) = board.broadcasts.value.single { it.id == MessageId(id) }.reactions

    @Test
    fun every_member_reacts_once_to_a_message_listed_oldest_first() {
        board.onMessage(original)

        board.onMessage(reaction(sam, 12 * minute, "👍"))
        board.onMessage(reaction(kim, 11 * minute, "❤️"))

        assertEquals(listOf(Reaction(kim, "Kim", "❤️", 11 * minute), Reaction(sam, "Sam", "👍", 12 * minute)), reactionsOf())
    }

    @Test
    fun a_members_newest_reaction_wins_whatever_the_arrival_order() {
        board.onMessage(original)

        board.onMessage(reaction(sam, 13 * minute, "❤️"))
        board.onMessage(reaction(sam, 12 * minute, "👍"))

        assertEquals(listOf("❤️"), reactionsOf().map { it.emoji })
    }

    @Test
    fun a_reaction_taken_back_stays_gone_when_an_older_copy_arrives_again() {
        board.onMessage(original)
        board.onMessage(reaction(sam, 12 * minute, "👍"))

        board.onMessage(reaction(sam, 13 * minute, null))
        board.onMessage(reaction(sam, 12 * minute, "👍"))

        assertEquals(emptyList(), reactionsOf())
    }

    @Test
    fun two_reactions_of_a_member_at_the_same_time_end_the_same_on_every_phone() {
        val other = TeamBoard()
        board.onMessage(original)
        other.onMessage(original)

        board.onMessage(reaction(sam, 12 * minute, "👍"))
        board.onMessage(reaction(sam, 12 * minute, "😂"))
        other.onMessage(reaction(sam, 12 * minute, "😂"))
        other.onMessage(reaction(sam, 12 * minute, "👍"))

        assertEquals(board.broadcasts.value.single().reactions, other.broadcasts.value.single().reactions)
    }

    @Test
    fun a_reaction_that_comes_before_its_message_shows_once_the_message_comes() {
        board.onMessage(reaction(sam, 12 * minute, "👍"))

        board.onMessage(original)

        assertEquals(listOf("👍"), reactionsOf().map { it.emoji })
    }

    @Test
    fun a_deleted_message_shows_no_reactions() {
        board.onMessage(original)
        board.onMessage(reaction(sam, 11 * minute, "👍"))

        board.onMessage(TeamMessage.BroadcastDelete(MessageId(1), 12 * minute, member = kim))
        board.onMessage(reaction(sam, 13 * minute, "❤️"))

        assertEquals(emptyList(), reactionsOf())
    }

    @Test
    fun a_message_takes_reactions_of_at_most_as_many_members_as_the_board_holds() {
        val small = TeamBoard(capacity = 2)
        small.onMessage(original)

        listOf(11L, 12L, 13L).forEach { member -> small.onMessage(reaction(member, member * minute, "👍", name = "M$member")) }

        assertEquals(listOf(11L, 12L), small.broadcasts.value.single().reactions.map { it.member })
    }

    @Test
    fun reactions_wait_for_at_most_as_many_messages_as_the_board_holds() {
        val small = TeamBoard(capacity = 2)
        listOf(7L, 8L, 9L).forEach { id -> small.onMessage(reaction(sam, 14 * minute, "❤️", id = id)) }

        listOf(7L, 9L).forEach { id -> small.onMessage(TeamMessage.Broadcast(MessageId(id), 10 * minute, "m$id", "Kim", member = kim)) }

        val reacted = small.broadcasts.value.associate { it.id.value to it.reactions.size }
        assertEquals(mapOf(7L to 0, 9L to 1), reacted, "the reaction waiting longest was dropped")
    }

    private fun pin(id: Long, at: Long, pinned: Boolean = true, member: Long = sam) = TeamMessage.BroadcastPin(MessageId(id), at, member, "Sam", pinned)

    private fun message(id: Long, at: Long = 10 * minute) = TeamMessage.Broadcast(MessageId(id), at, "m$id", "Kim", member = kim)

    @Test
    fun a_pinned_message_is_pinned_for_everyone_with_who_pinned_it() {
        board.onMessage(original)

        board.onMessage(pin(1, 11 * minute))

        assertEquals(listOf(PinnedMessage(MessageId(1), by = "Sam", atWall = 11 * minute)), board.pinned.value)
    }

    @Test
    fun up_to_three_messages_are_pinned_the_newest_pin_first() {
        listOf(1L, 2L, 3L, 4L).forEach { board.onMessage(message(it)) }

        listOf(1L, 2L, 3L, 4L).forEach { board.onMessage(pin(it, (10 + it) * minute)) }

        assertEquals(listOf(4L, 3L, 2L), board.pinned.value.map { it.id.value })
    }

    @Test
    fun an_unpin_counts_only_against_the_message_it_names() {
        listOf(1L, 2L).forEach { board.onMessage(message(it)) }
        board.onMessage(pin(1, 11 * minute))

        board.onMessage(pin(2, 12 * minute, pinned = false))

        assertEquals(listOf(MessageId(1)), board.pinned.value.map { it.id })
    }

    @Test
    fun an_older_pin_that_comes_after_its_unpin_stays_unpinned() {
        board.onMessage(original)

        board.onMessage(pin(1, 13 * minute, pinned = false))
        board.onMessage(pin(1, 12 * minute))

        assertEquals(emptyList<PinnedMessage>(), board.pinned.value)
    }

    @Test
    fun pins_end_the_same_whatever_the_arrival_order() {
        val events = listOf(pin(1, 11 * minute), pin(2, 12 * minute), pin(2, 13 * minute, pinned = false), pin(1, 14 * minute), pin(3, 14 * minute))
        val other = TeamBoard()
        listOf(board, other).forEach { b -> listOf(1L, 2L, 3L).forEach { b.onMessage(message(it)) } }

        events.forEach(board::onMessage)
        events.reversed().forEach(other::onMessage)

        assertEquals(listOf(3L, 1L), board.pinned.value.map { it.id.value })
        assertEquals(board.pinned.value, other.pinned.value)
    }

    @Test
    fun a_pin_that_comes_before_its_message_shows_once_the_message_comes() {
        board.onMessage(pin(1, 11 * minute))
        val early = board.pinned.value

        board.onMessage(original)

        assertEquals(emptyList<PinnedMessage>(), early)
        assertEquals(listOf(MessageId(1)), board.pinned.value.map { it.id })
    }

    @Test
    fun a_deleted_message_is_no_longer_pinned() {
        board.onMessage(original)
        board.onMessage(pin(1, 11 * minute))

        board.onMessage(TeamMessage.BroadcastDelete(MessageId(1), 12 * minute, member = kim))

        assertEquals(emptyList<PinnedMessage>(), board.pinned.value)
    }

    @Test
    fun newest_status_wins_per_member_even_with_the_same_name() {
        board.onMessage(TeamMessage.Status(member = 1, atWall = 20, name = "Kim", busy = true))
        board.onMessage(TeamMessage.Status(member = 1, atWall = 10, name = "Kim", busy = false))
        board.onMessage(TeamMessage.Status(member = 2, atWall = 15, name = "Kim", busy = false))
        val statuses = board.statuses.value.associateBy { it.member }
        assertEquals(true, statuses.getValue(1).busy)
        assertEquals(20, statuses.getValue(1).lastHeardWall)
        assertEquals(false, statuses.getValue(2).busy)
    }

    @Test
    fun a_later_status_with_the_same_time_wins() {
        board.onMessage(TeamMessage.Status(member = 1, atWall = 20, name = "Kim", busy = false))
        board.onMessage(TeamMessage.Status(member = 1, atWall = 20, name = "Kim", busy = true))
        assertEquals(true, board.statuses.value.single().busy)
    }

    @Test
    fun missing_person_stays_open_until_found_also_when_found_arrives_first() {
        board.onMessage(TeamMessage.Found(MessageId(9), 30, "Kim"))
        board.onMessage(TeamMessage.Missing(MessageId(9), 10, "17", "Red jacket", "Sam"))
        board.onMessage(TeamMessage.Missing(MessageId(8), 20, "Alex", "Blue hat", "Sam"))
        val byId = board.missing.value.associateBy { it.id }
        assertEquals("Kim", byId.getValue(MessageId(9)).foundBy)
        assertNull(byId.getValue(MessageId(8)).foundBy)
        assertEquals(MessageId(8), board.missing.value.first().id)
    }

    @Test
    fun a_member_who_left_is_listed_as_left_after_everyone_else() {
        board.onMessage(TeamMessage.Status(1, 10, "Alex", busy = false))
        board.onMessage(TeamMessage.Status(2, 10, "Kim", busy = true))
        board.onMessage(TeamMessage.Status(1, 20, "Alex", busy = false, left = true))
        assertEquals(listOf("Kim", "Alex"), board.statuses.value.map { it.name })
        assertTrue(board.statuses.value.last().left)
    }

    @Test
    fun a_member_in_guest_mode_is_listed_after_those_on_duty_and_before_those_who_left() {
        board.onMessage(TeamMessage.Status(1, 10, "Alex", busy = false))
        board.onMessage(TeamMessage.Status(2, 10, "Kim", busy = true))
        board.onMessage(TeamMessage.Status(3, 10, "Sam", busy = false, left = true))
        board.onMessage(TeamMessage.Status(1, 20, "Alex", busy = false, offDuty = true))
        assertEquals(listOf("Kim", "Alex", "Sam"), board.statuses.value.map { it.name })
        assertTrue(board.statuses.value[1].offDuty)
    }

    @Test
    fun a_member_back_from_guest_mode_is_on_duty_again() {
        board.onMessage(TeamMessage.Status(1, 20, "Alex", busy = false, offDuty = true))
        board.onMessage(TeamMessage.Status(1, 30, "Alex", busy = true))
        assertEquals(listOf(false), board.statuses.value.map { it.offDuty })
    }
}
