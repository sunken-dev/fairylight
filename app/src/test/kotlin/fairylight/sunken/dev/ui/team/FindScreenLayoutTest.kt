package fairylight.sunken.dev.ui.team

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.ble.Trend
import fairylight.core.find.SweepResult
import fairylight.sunken.dev.find.UwbState
import fairylight.sunken.dev.ui.theme.FairylightTheme
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Find screen held upright and sideways: nothing moves between states, everything fits or scrolls, nothing is cut. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text measurement: texts have their widths and wrap.
class FindScreenLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    private data class Scene(
        val trend: Trend = Trend.STEADY,
        val guessing: Boolean = false,
        val sweep: SweepState = SweepState.Idle,
        val stale: Boolean = false,
        val arrow: Float? = null,
        val calibrate: Boolean = false,
        val uwb: UwbState? = null,
        val holdUpright: Boolean = false,
    )

    private val clear = SweepState.Done(SweepResult.Direction(90f, clear = true), atMillis = 0)
    private val rough = SweepState.Done(SweepResult.Direction(90f, clear = false), atMillis = 0)

    /** Every line that comes and goes, one after the other. */
    private val scenes = listOf(
        Scene(),
        Scene(trend = Trend.WARMER, guessing = true),
        Scene(uwb = UwbState.Busy, trend = Trend.COLDER),
        Scene(sweep = SweepState.Sweeping(0.4f), calibrate = true),
        Scene(sweep = rough, arrow = -100f),
        Scene(sweep = clear, arrow = 10f),
        Scene(sweep = clear, stale = true),
        Scene(sweep = clear, calibrate = true),
        Scene(sweep = SweepState.Done(SweepResult.Unclear, atMillis = 0), calibrate = true),
        Scene(uwb = UwbState.Ranging(3f, -20f), sweep = clear, arrow = 10f),
        Scene(uwb = UwbState.Ranging(3f, null), holdUpright = true, trend = Trend.LOST),
    )

    /** The scene with the most text at once. */
    private val busiest = Scene(trend = Trend.LOST, guessing = true, sweep = rough, arrow = -100f, uwb = UwbState.Busy)

    private fun show(scene: Scene, fontScale: Float = 1f): (Scene) -> Unit {
        val shown = mutableStateOf(scene)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    val s = shown.value
                    FindScreen(
                        s.trend, signal = -70, zone = "Garden", onBack = {},
                        guessing = s.guessing, sweep = s.sweep, sweepStale = s.stale,
                        arrowDegrees = s.arrow, calibrate = s.calibrate, uwb = s.uwb, holdUpright = s.holdUpright,
                    )
                }
            }
        }
        return { shown.value = it }
    }

    private fun bounds(tag: String): DpRect = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun landmarks() = listOf("find-ring", "find-hint", "find-button").associateWith { bounds(it).let { b -> b.left to b.top } }

    private fun assertNothingMoves(fontScale: Float = 1f) {
        val change = show(scenes.first(), fontScale)
        val before = landmarks()
        for (scene in scenes.drop(1)) {
            change(scene)
            rule.waitForIdle()
            assertEquals("in $scene", before, landmarks())
        }
    }

    @Test
    @Config(qualifiers = "w400dp-h900dp")
    fun held_upright_nothing_moves_while_lines_come_and_go() = assertNothingMoves()

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_nothing_moves_while_lines_come_and_go() = assertNothingMoves()

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun held_upright_with_large_text_nothing_moves_either() = assertNothingMoves(fontScale = 1.5f)

    @Test
    @Config(qualifiers = "w400dp-h900dp")
    fun held_upright_everything_is_in_one_column_under_the_ring() {
        show(busiest)

        val ring = bounds("find-ring")
        assertTrue(ring.bottom <= bounds("find-hint").top)
        assertTrue(bounds("find-hint").bottom <= bounds("find-button").top)
    }

    private val texts = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)

    private fun assertEverythingFitsWithoutScrolling() {
        show(busiest)

        val ring = bounds("find-ring")
        val hint = bounds("find-hint")
        assertTrue("ring $ring beside hint $hint", ring.right <= hint.left)
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val nodes = rule.onAllNodes(texts, useUnmergedTree = true)
        for (i in nodes.fetchSemanticsNodes().indices) {
            nodes[i].assertIsDisplayed()
            val b = nodes[i].getUnclippedBoundsInRoot()
            assertTrue("${nodes[i].fetchSemanticsNode().config[SemanticsProperties.Text]} at $b", b.top >= root.top && b.bottom <= root.bottom)
        }
        val button = bounds("find-button")
        assertTrue("button $button", button.bottom <= root.bottom)
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun on_a_landscape_phone_everything_fits_beside_the_ring_without_scrolling() = assertEverythingFitsWithoutScrolling()

    @Test
    @Config(qualifiers = "w720dp-h360dp-land")
    fun on_a_small_landscape_phone_everything_fits_beside_the_ring_without_scrolling() = assertEverythingFitsWithoutScrolling()

    @Test
    @Config(qualifiers = "de-w720dp-h360dp-land")
    fun on_a_small_landscape_phone_everything_fits_without_scrolling_in_german_too() = assertEverythingFitsWithoutScrolling()

    private fun assertReadable(scene: Scene) {
        show(scene, fontScale = 1.5f)

        val nodes = rule.onAllNodes(texts, useUnmergedTree = true)
        for (i in nodes.fetchSemanticsNodes().indices) {
            val node = nodes[i]
            // Lines outside a scrolling pane have nothing to scroll.
            runCatching { node.performScrollTo() }
            node.assertIsDisplayed()
            val semantics = node.fetchSemanticsNode()
            val text = semantics.config[SemanticsProperties.Text]
            assertTrue("$text has no height", semantics.boundsInRoot.height > 0f)
            val layouts = mutableListOf<TextLayoutResult>()
            semantics.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            // Centred text reports a wider paragraph than it takes, so only cut lines count, never width.
            layouts.forEach { layout ->
                val cut = layout.didOverflowHeight || layout.multiParagraph.didExceedMaxLines || (0 until layout.lineCount).any(layout::isLineEllipsized)
                assertFalse("$text is cut", cut)
            }
        }
        rule.onNodeWithTag("find-button").performScrollTo().assertIsDisplayed()
    }

    /** The word's corners stay inside the arrow's circle, so it touches neither the arrow nor the ring, and it is never cut. */
    private fun assertWordFitsInsideTheRing(trend: Trend) {
        show(Scene(trend = trend, sweep = clear, arrow = 10f), fontScale = 2f)

        val ring = bounds("find-ring")
        val word = rule.onNodeWithTag("find-word")
        val b = word.getUnclippedBoundsInRoot()
        val radius = (ring.right - ring.left).value / 2
        val centreX = ring.left.value + radius
        val centreY = ring.top.value + radius
        val dx = maxOf(abs(b.left.value - centreX), abs(b.right.value - centreX))
        val dy = maxOf(abs(b.top.value - centreY), abs(b.bottom.value - centreY))
        assertTrue("word $b in ring $ring", hypot(dx, dy) <= radius * 0.56f)
        val layouts = mutableListOf<TextLayoutResult>()
        word.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        layouts.forEach { assertFalse("word is cut", it.hasVisualOverflow || it.isLineEllipsized(0)) }
    }

    @Test
    @Config(qualifiers = "de-w400dp-h800dp")
    fun held_upright_with_large_text_the_longest_word_fits_inside_the_ring() {
        assertWordFitsInsideTheRing(Trend.LOST)
        rule.onNodeWithTag("find-word").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "de-w720dp-h360dp-land")
    fun held_sideways_with_large_text_the_word_fits_inside_the_ring() = assertWordFitsInsideTheRing(Trend.WARMER)

    private val sweepingUnsure = Scene(trend = Trend.LOST, guessing = true, sweep = SweepState.Sweeping(0.5f), calibrate = true, uwb = UwbState.Ranging(3f, null), holdUpright = true)

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun held_upright_with_large_text_every_line_is_readable() {
        assertReadable(busiest)
    }

    @Test
    @Config(qualifiers = "w400dp-h800dp")
    fun held_upright_with_large_text_every_line_is_readable_while_sweeping() {
        assertReadable(sweepingUnsure)
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_every_line_is_readable() {
        assertReadable(busiest)
    }

    @Test
    @Config(qualifiers = "w850dp-h400dp-land")
    fun held_sideways_with_large_text_every_line_is_readable_while_sweeping() {
        assertReadable(sweepingUnsure)
    }
}
