package fairylight.sunken.dev.ui.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.BuildConfig
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class HelpAndAppScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(event: EventSettingsState) {
        rule.setContent {
            FairylightTheme {
                HelpAndAppScreen(
                    event = event,
                    onBack = {},
                    onGuestTour = { calls += "guest tour" },
                    onTeamTour = { calls += "team tour" },
                    onShareApp = { calls += "share app" },
                    onEventHistory = { calls += "history" },
                    onAboutTapped = { calls += "about" },
                    onAttribution = { calls += "attribution" },
                )
            }
        }
    }

    @Test
    fun during_an_event_every_row_is_there_in_order() {
        show(EventSettingsState.GUEST)

        val tops = listOf("Take a tour", "Share the app", "Event history", "About", "Attribution").map { rule.onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted().distinct(), tops)
    }

    @Test
    fun without_an_event_there_is_no_history() {
        show(EventSettingsState.NONE)
        rule.onNodeWithText("About").assertExists()
        rule.onNodeWithText("Event history").assertDoesNotExist()
    }

    @Test
    fun the_app_the_history_and_about_can_be_tapped() {
        show(EventSettingsState.TEAM)
        listOf("Share the app", "Event history", "About", "Attribution").forEach { rule.onNodeWithText(it).performScrollTo().performClick() }
        assertEquals(listOf("share app", "history", "about", "attribution"), calls)
    }

    @Test
    fun a_guest_starts_the_guest_tour_at_once() {
        show(EventSettingsState.GUEST)
        rule.onNodeWithText("Take a tour").performScrollTo().performClick()
        assertEquals(listOf("guest tour"), calls)
        rule.onNodeWithText("Team tour").assertDoesNotExist()
    }

    @Test
    fun a_team_phone_chooses_between_both_tours() {
        show(EventSettingsState.TEAM)

        for (tour in listOf("Guest tour", "Team tour")) {
            rule.onNodeWithText("Take a tour").performScrollTo().performClick()
            rule.onNodeWithText(tour).performClick()
            rule.onNodeWithText(tour).assertDoesNotExist()
        }

        assertEquals(listOf("guest tour", "team tour"), calls)
    }

    @Test
    fun about_shows_version_build_and_commit() {
        show(EventSettingsState.NONE)
        rule.onNodeWithText("Version ${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE} · ${BuildConfig.GIT_SHA}").performScrollTo()
    }

    /**
     * The colours of the badge leading the row [title], most used first: its circle, then its icon.
     * Read across the 40 dp badge after the row's 16 dp start padding, where nothing else but the card is drawn.
     */
    private fun badgeColours(title: String): List<Color> {
        val image = rule.onNodeWithText(title).performScrollTo().captureToImage().toPixelMap()
        val (from, to) = with(rule.density) { 16.dp.roundToPx() to 56.dp.roundToPx() }
        val counts = (from until minOf(to, image.width)).flatMap { x -> (0 until image.height).map { y -> image[x, y] } }.groupingBy { it }.eachCount()
        val card = image[0, image.height / 2]
        return counts.filterKeys { it != card }.entries.sortedByDescending { it.value }.take(2).map { it.key }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun about_wears_the_same_badge_colours_as_the_other_rows() {
        show(EventSettingsState.TEAM)

        val others = listOf("Take a tour", "Share the app", "Event history").map(::badgeColours)
        val about = badgeColours("About")

        assertEquals("the rows agree among themselves: $others", 1, others.distinct().size)
        assertEquals(others.first(), about)
    }
}
