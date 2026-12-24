package fairylight.sunken.dev.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TilesTest {
    @get:Rule
    val rule = createComposeRule()

    private val tapped = mutableListOf<String>()

    private fun show(vararg titles: String, summary: String? = "Second line", fontScale: Float = 1f, opensPage: Boolean = false) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    TileGrid(titles.map { title -> TileSpec(Icons.Filled.Place, title, summary, opensPage) { tapped += title } }, Modifier.fillMaxWidth().verticalScroll(rememberScrollState()))
                }
            }
        }
    }

    private fun bounds(title: String): DpRect = rule.onNodeWithText(title).getUnclippedBoundsInRoot()

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun two_tiles_share_a_row_at_the_same_height() {
        show("Code", "A much longer title that needs several lines here")

        val (code, long) = bounds("Code") to bounds("A much longer title that needs several lines here")
        assertEquals(code.top, long.top)
        assertEquals(code.height.value, long.height.value, 0.5f)
        assertEquals(code.width.value, long.width.value, 1f)
        assertTrue(code.right < long.left)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun of_three_tiles_upright_the_first_has_the_whole_width() {
        show("Code", "Guest mode", "Network")

        val (first, second, third) = listOf("Code", "Guest mode", "Network").map(::bounds)
        assertEquals(second.left, first.left)
        assertEquals(third.right.value, first.right.value, 0.5f)
        assertTrue(first.bottom < second.top)
        assertEquals(second.top, third.top)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun held_sideways_three_tiles_share_one_row() {
        show("Code", "Guest mode", "Network")

        assertEquals(1, listOf("Code", "Guest mode", "Network").map { bounds(it).top }.distinct().size)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun held_sideways_two_tiles_share_the_width() {
        show("This phone", "Help and app")

        assertTrue(bounds("This phone").width > 400.dp)
    }

    @Test
    @Config(qualifiers = "de-w320dp-h640dp")
    fun with_very_large_text_the_tiles_stand_below_each_other_and_no_word_is_cut() {
        show("Armbandnummer", "Benachrichtigungen", fontScale = 2f)

        assertTrue(bounds("Armbandnummer").bottom < bounds("Benachrichtigungen").top)
        rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            val layout = layouts.single()
            assertTrue("'${layout.layoutInput.text}' is cut", layout.multiParagraph.intrinsics.minIntrinsicWidth <= layout.layoutInput.constraints.maxWidth)
        }
    }

    @Test
    fun a_tile_is_one_button_with_both_lines() {
        show("Code", summary = "Scan a code")

        rule.onNode(hasText("Code") and hasText("Scan a code") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).performClick()

        assertEquals(listOf("Code"), tapped)
    }

    @Test
    fun only_a_tile_that_opens_a_page_has_an_arrow() {
        show("Code")
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag(TILE_ARROW), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun a_tile_that_opens_a_page_has_an_arrow() {
        show("This phone", opensPage = true)
        rule.onAllNodes(androidx.compose.ui.test.hasTestTag(TILE_ARROW), useUnmergedTree = true).assertCountEquals(1)
    }
}
