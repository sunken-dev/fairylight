package fairylight.core.team

import fairylight.core.MessageId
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
    fun a_member_in_guest_mode_leaves_the_list_and_comes_back_on_switching_back() {
        board.onMessage(TeamMessage.Status(1, 10, "Alex", busy = false))
        board.onMessage(TeamMessage.Status(2, 10, "Kim", busy = true))
        board.onMessage(TeamMessage.Status(1, 20, "Alex", busy = false, offDuty = true))
        assertEquals(listOf("Kim"), board.statuses.value.map { it.name })
        board.onMessage(TeamMessage.Status(1, 30, "Alex", busy = true))
        assertEquals(listOf("Kim", "Alex"), board.statuses.value.map { it.name }.sorted().reversed())
    }
}
