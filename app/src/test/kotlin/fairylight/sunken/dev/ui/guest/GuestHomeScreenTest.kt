package fairylight.sunken.dev.ui.guest

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onLast
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import fairylight.core.event.GuestIdentity
import org.junit.Assert.assertEquals
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.core.MessageId
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Rule
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import fairylight.sunken.dev.ui.common.overflow
import fairylight.sunken.dev.ui.common.controlsInLiveRegions
import fairylight.sunken.dev.ui.common.liveAreaSaying
import fairylight.sunken.dev.ui.common.said
import fairylight.sunken.dev.ui.common.hasClickLabel
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.height
import org.robolectric.annotation.Config
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GuestHomeScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private var scanned = 0

    /** A text on the page, not in what the page only measures (the usual alert below the firefly). */
    private fun placedText(text: String, substring: Boolean = false) = hasText(text, substring) and SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }

    private var okay = 0

    private fun showBeingFound(beingFound: Boolean, fontScale: Float = 1f): androidx.compose.runtime.MutableState<Boolean> {
        val found = androidx.compose.runtime.mutableStateOf(beingFound)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    GuestHomeScreen(
                        ui = state(GuestPhase.SENT),
                        practiceBanner = false,
                        onBulbTriggered = {},
                        onWristNumberSubmitted = {},
                        onOpenSettings = {},
                        beingFound = found.value,
                    )
                }
            }
        }
        return found
    }

    private fun assertTheBeingFoundLineMovesNothing(fontScale: Float = 1f) {
        val found = showBeingFound(false, fontScale)
        fun fieldTop() = rule.onNodeWithText("Wristband number (optional)").getUnclippedBoundsInRoot().top
        rule.onNodeWithText("Wristband number (optional)").performScrollTo()
        val before = fieldTop()

        found.value = true
        rule.waitForIdle()
        val whileFound = fieldTop()
        found.value = false
        rule.waitForIdle()

        assertEquals(before, whileFound)
        assertEquals(before, fieldTop())
    }

    private fun assertTheBeingFoundLineIsReadable(fontScale: Float) {
        showBeingFound(true, fontScale)

        val line = rule.onNode(placedText("Someone from the team is finding you."), useUnmergedTree = true).performScrollTo()
        line.assertIsDisplayed()
        val node = line.fetchSemanticsNode()
        assertTrue(node.boundsInRoot.height > 0f)
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        layouts.forEach { assertFalse(it.didOverflowHeight || it.multiParagraph.didExceedMaxLines || (0 until it.lineCount).any(it::isLineEllipsized)) }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_the_being_found_line_does_not_move_the_wristband_field() = assertTheBeingFoundLineMovesNothing()

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: long text wraps.
    fun held_upright_with_large_text_the_being_found_line_moves_nothing() = assertTheBeingFoundLineMovesNothing(fontScale = 1.5f)

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: long text wraps.
    fun held_upright_with_large_text_the_being_found_line_is_readable() = assertTheBeingFoundLineIsReadable(1.5f)

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: long text wraps.
    fun held_sideways_with_large_text_the_being_found_line_is_readable() = assertTheBeingFoundLineIsReadable(1.5f)

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: long text wraps.
    fun held_sideways_with_large_text_the_being_found_line_moves_nothing() = assertTheBeingFoundLineMovesNothing(fontScale = 1.5f)

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun while_being_found_the_guest_sees_the_quiet_line() {
        val found = showBeingFound(false)
        rule.onNodeWithText("Someone from the team is finding you.").assertDoesNotExist()

        found.value = true
        rule.waitForIdle()
        val line = rule.onNodeWithText("Someone from the team is finding you.")
        line.assertIsDisplayed()
        line.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))

        found.value = false
        rule.waitForIdle()
        rule.onNodeWithText("Someone from the team is finding you.").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun the_being_found_line_does_not_move_the_wristband_field() {
        val found = showBeingFound(false)
        fun fieldTop() = rule.onNodeWithText("Wristband number (optional)").fetchSemanticsNode().boundsInRoot.top
        val before = fieldTop()

        found.value = true
        rule.onNodeWithText("Someone from the team is finding you.").assertIsDisplayed()

        assertEquals(before, fieldTop())
    }

    private fun show(ui: GuestUi, fontScale: Float = 1f, onScanCode: (() -> Unit)? = null, onImOkay: (() -> Unit)? = null, helpPoint: String? = null, onResolvedRead: () -> Unit = {}) {
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    GuestHomeScreen(
                        ui = ui,
                        practiceBanner = false,
                        onBulbTriggered = {},
                        onWristNumberSubmitted = {},
                        onOpenSettings = {},
                        onScanCode = onScanCode,
                        onImOkay = onImOkay,
                        helpPoint = helpPoint,
                        onResolvedRead = onResolvedRead,
                    )
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun firefly_sits_in_the_middle_of_the_room_an_alert_leaves_it() {
        show(state(GuestPhase.IDLE))
        val root = rule.onRoot().getBoundsInRoot()
        val firefly = rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot()
        val middle = (firefly.top + firefly.bottom) / 2
        val height = root.bottom - root.top
        // Above the middle of the screen: below it stays room for the status and the wristband field of an alert.
        assertTrue("firefly centre at ${middle / height} of the screen", middle > height * 0.37f && middle < height * 0.45f)
    }

    @Test
    @Config(qualifiers = "w900dp-h900dp")
    fun a_typed_wristband_number_stays_when_the_phone_is_turned() {
        var sideways by androidx.compose.runtime.mutableStateOf(false)
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(rule)
        restoration.setContent {
            FairylightTheme {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(if (sideways) 800.dp else 400.dp, if (sideways) 400.dp else 800.dp)) {
                    GuestHomeScreen(ui = state(GuestPhase.SENT), practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {})
                }
            }
        }
        rule.onNode(placedText("Wristband number (optional)"), useUnmergedTree = true).performScrollTo()
        rule.onNode(hasSetTextAction() and SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }).performTextInput("1234")

        sideways = true
        restoration.emulateSavedInstanceStateRestore()

        rule.onNode(hasSetTextAction() and SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }).assert(hasText("1234"))
    }

    @Test
    fun name_field_starts_with_my_name_from_settings() {
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(
                    ui = state(GuestPhase.SENT).copy(identity = GuestIdentity.NAME),
                    practiceBanner = false,
                    onBulbTriggered = {},
                    onWristNumberSubmitted = {},
                    onOpenSettings = {},
                    myName = "Kim (they/them)",
                )
            }
        }
        rule.onNodeWithText("Kim (they/them)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun public_alerts_from_the_team_are_shown_without_extra_notes() {
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(
                    ui = state(GuestPhase.IDLE),
                    practiceBanner = false,
                    onBulbTriggered = {},
                    onWristNumberSubmitted = {},
                    onOpenSettings = {},
                    publicAlerts = listOf(fairylight.core.ShownPublicAlert(MessageId(1), 0, "Please leave by the main stairs")),
                )
            }
        }
        rule.onNodeWithText("Please leave by the main stairs", substring = true).assertIsDisplayed()
        rule.onNodeWithText("From the awareness team", substring = true).assertDoesNotExist()
        rule.onNodeWithText("evacuation", substring = true).assertDoesNotExist()
    }

    @Test
    fun a_guest_in_an_event_is_welcomed_with_its_name_above_the_firefly() {
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(ui = state(GuestPhase.IDLE), practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, eventName = "Kellerparty")
            }
        }
        // Read as one heading; measured as separate texts.
        val welcome = rule.onNodeWithText("Welcome to", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val name = rule.onNodeWithText("Kellerparty", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val firefly = rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot()
        assertTrue("the name is on the line under the welcome", name.top >= welcome.bottom)
        assertTrue("both are above the firefly", name.bottom <= firefly.top)
    }

    /** One state of the page; [usual] states are those of a usual alert, from before it until after it. */
    private class Scene(
        val name: String,
        val ui: GuestUi,
        val step: fairylight.sunken.dev.setup.SetupStep = fairylight.sunken.dev.setup.SetupStep.READY,
        val alerts: List<fairylight.core.ShownPublicAlert> = emptyList(),
        val usual: Boolean = true,
        val beingFound: Boolean = false,
        /** Says more than a usual alert, a warning or how to alert again; with very large text it may move the firefly. */
        val warns: Boolean = false,
    )

    private val longMessage = "Please use the side exit next to the bar because the main stairs are being cleaned right now. ".repeat(2).trim()

    private fun scenes() = listOf(
        Scene("idle", state(GuestPhase.IDLE)),
        Scene("sent with the wristband field", state(GuestPhase.SENT)),
        Scene("received", state(GuestPhase.RECEIVED)),
        Scene("coming", state(GuestPhase.COMING)),
        Scene("resolved", state(GuestPhase.RESOLVED), warns = true),
        Scene("wristband number sent", state(GuestPhase.RECEIVED).copy(wristNumberSent = true)),
        Scene("call taken back", state(GuestPhase.IDLE).let { it.copy(alert = it.alert.copy(cancelledAtMillis = 5)) }),
        Scene("sent, can't reach the team, being found", state(GuestPhase.SENT, noPeers = true), beingFound = true, warns = true),
        Scene("not reachable", state(GuestPhase.IDLE, noPeers = true), usual = false),
        Scene("no answer", state(GuestPhase.SENT, fallback = true), usual = false),
        Scene("every warning", state(GuestPhase.SENT, noPeers = true, fallback = true), fairylight.sunken.dev.setup.SetupStep.BLUETOOTH, usual = false),
        Scene("battery hint", state(GuestPhase.IDLE), fairylight.sunken.dev.setup.SetupStep.BATTERY, usual = false),
        Scene("public message", state(GuestPhase.IDLE), alerts = listOf(fairylight.core.ShownPublicAlert(MessageId(1), 10, longMessage)), usual = false),
        Scene(
            "everything at once",
            state(GuestPhase.SENT, noPeers = true, fallback = true),
            fairylight.sunken.dev.setup.SetupStep.LOCATION,
            listOf(fairylight.core.ShownPublicAlert(MessageId(2), 20, "Exit B is closed"), fairylight.core.ShownPublicAlert(MessageId(1), 10, longMessage)),
            usual = false,
        ),
    )

    /** Where the firefly is and how much of the page does not fit on the screen, in dp. */
    private class Seen(val firefly: androidx.compose.ui.unit.DpRect, val overflow: Float, val cutOff: Float)

    /**
     * How far anything reaches past where it can be seen, in dp: past the end of the scrolling part
     * it is in, or else past the screen; 0 when nothing is cut off.
     */
    private fun cutOff(): Float {
        val dp = rule.density.density
        val screen = rule.onRoot().fetchSemanticsNode().size.height.toFloat()
        val range = SemanticsProperties.VerticalScrollAxisRange
        return rule.onAllNodes(SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }, useUnmergedTree = true).fetchSemanticsNodes().maxOf { node ->
            val scroller = generateSequence(node.parent) { it.parent }.firstOrNull { range in it.config }
            val end = scroller?.let { it.positionInRoot.y + it.size.height + it.config[range].maxValue() } ?: screen
            (node.positionInRoot.y + node.size.height - end) / dp
        }.coerceAtLeast(0f)
    }


    /** The page in every scene, shown one after the other on one screen. */
    private fun everyScene(fontScale: Float = 1f, scenes: List<Scene> = scenes()): Map<String, Seen> {
        var scene by androidx.compose.runtime.mutableStateOf(scenes.first())
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    GuestHomeScreen(
                        ui = scene.ui, practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {},
                        eventName = "Kellerparty", setupStep = scene.step, publicAlerts = scene.alerts, onImOkay = {}, beingFound = scene.beingFound,
                    )
                }
            }
        }
        return scenes.associate { next ->
            scene = next
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(1_000)
            next.name to Seen(rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot(), rule.overflow(), cutOff())
        }
    }

    private fun androidx.compose.ui.unit.DpRect.sameAs(other: androidx.compose.ui.unit.DpRect) =
        listOf(left - other.left, top - other.top, right - other.right, bottom - other.bottom).all { kotlin.math.abs(it.value) <= 0.5f }

    private fun assertFireflyNeverMoves(fontScale: Float = 1f, scenes: List<Scene> = scenes()) {
        val bounds = everyScene(fontScale, scenes).mapValues { it.value.firefly }
        val first = bounds.values.first()

        assertEquals("idle at $first", emptyMap<String, androidx.compose.ui.unit.DpRect>(), bounds.filterValues { !it.sameAs(first) })
    }

    private fun assertEverythingFits(fontScale: Float, scenes: List<Scene>) {
        val overflowing = everyScene(fontScale, scenes).mapValues { it.value.overflow }.filterValues { it > 0.5f }

        assertEquals(emptyMap<String, Float>(), overflowing)
    }

    private fun named(vararg names: String) = scenes().filter { it.name in names }

    /** The usual alert's states without the warning that can come with it: they never move the firefly, also with very large text. */
    private fun plainScenes() = scenes().filter { it.usual && !it.warns }

    /** How big the firefly is drawn, in dp: its touch area without the caption below it. */
    private fun fireflySide(): Float {
        val bulb = rule.onNodeWithContentDescription("Alert the awareness team", useUnmergedTree = true).fetchSemanticsNode()
        val caption = bulb.children.sumOf { it.size.height }
        return (bulb.size.height - caption) / rule.density.density
    }

    private fun assertNothingIsCutOff(fontScale: Float) {
        val cut = everyScene(fontScale, scenes()).mapValues { it.value.cutOff }.filterValues { it > 0.5f }

        assertEquals(emptyMap<String, Float>(), cut)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun the_firefly_never_moves_during_a_usual_alert() {
        assertFireflyNeverMoves(scenes = scenes().filter { it.usual })
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun the_firefly_never_moves_during_a_usual_alert_with_large_text() {
        assertFireflyNeverMoves(fontScale = 2f, scenes = plainScenes())
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun held_upright_the_firefly_only_gets_smaller_to_make_room_for_more_below_it() {
        val seen = everyScene(scenes = scenes().filter { it.alerts.isEmpty() }).mapValues { it.value.firefly }
        val idle = seen.getValue("idle")

        val moved = seen.filterValues { kotlin.math.abs((it.top - idle.top).value) > 0.5f || !it.copy(top = idle.top, bottom = idle.bottom).sameAs(idle) || it.bottom > idle.bottom + Dp(0.5f) }
        assertEquals("idle at $idle", emptyMap<String, androidx.compose.ui.unit.DpRect>(), moved)
        assertTrue("more than a usual alert makes the firefly smaller: ${seen.getValue("every warning")}", seen.getValue("every warning").bottom < idle.bottom)
    }

    // A Pixel 7 without its status bar and navigation bar, upright and sideways.
    @Test
    @Config(qualifiers = "w411dp-h840dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_upright_everything_fits_without_scrolling() {
        assertEverythingFits(1f, scenes())
    }

    @Test
    @Config(qualifiers = "w411dp-h840dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_upright_with_large_text_a_usual_alert_fits_without_scrolling() {
        assertEverythingFits(2f, plainScenes())
    }

    @Test
    @Config(qualifiers = "w411dp-h840dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_upright_with_large_text_the_waiting_firefly_keeps_a_good_size() {
        everyScene(2f, named("idle"))

        assertTrue("firefly side ${fireflySide()} dp", fireflySide() >= 159.5f)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun held_upright_a_lost_connection_does_not_move_the_waiting_firefly() {
        assertFireflyNeverMoves(scenes = named("idle", "not reachable"))
    }


    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun on_a_small_phone_a_message_to_all_guests_makes_the_firefly_smaller_from_its_top_only() {
        val seen = everyScene(scenes = named("idle", "public message")).mapValues { it.value.firefly }
        val idle = seen.getValue("idle")
        val withMessage = seen.getValue("public message")

        assertEquals("what is below the firefly stays in place", idle.bottom.value, withMessage.bottom.value, 0.5f)
        assertTrue("$withMessage gives way from the top of $idle", withMessage.top >= idle.top)
    }
    @Test
    @Config(qualifiers = "w360dp-h640dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun on_a_small_phone_an_alert_with_a_warning_fits_without_scrolling() {
        assertEverythingFits(1f, scenes().filter { it.usual } + named("not reachable", "no answer", "every warning", "public message"))
    }

    @Test
    @Config(qualifiers = "w914dp-h371dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_sideways_an_alert_with_a_warning_fits_without_scrolling() {
        assertEverythingFits(1f, scenes().filter { it.usual } + named("not reachable", "no answer", "every warning", "battery hint", "public message"))
    }

    @Test
    @Config(qualifiers = "w914dp-h371dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_sideways_with_large_text_a_usual_alert_fits_without_scrolling() {
        assertEverythingFits(2f, plainScenes())
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_sideways_on_a_small_phone_a_usual_alert_fits_without_scrolling() {
        assertEverythingFits(1f, plainScenes() + named("no answer", "public message"))
    }

    // Where the text is taller than the screen even with the smallest firefly, it scrolls; it is never cut off.
    @Test
    @Config(qualifiers = "w640dp-h360dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_sideways_on_a_small_phone_with_large_text_nothing_is_cut_off() {
        assertNothingIsCutOff(2f)
    }

    @Test
    @Config(qualifiers = "w914dp-h371dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_sideways_with_large_text_nothing_is_cut_off() {
        assertNothingIsCutOff(2f)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_upright_on_a_small_phone_with_large_text_nothing_is_cut_off() {
        assertNothingIsCutOff(2f)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun the_firefly_never_moves_held_sideways() {
        assertFireflyNeverMoves()
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun the_firefly_never_moves_held_sideways_with_large_text() {
        assertFireflyNeverMoves(fontScale = 2f)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts have their widths.
    fun the_welcome_is_a_left_aligned_title_at_the_top_and_status_and_warnings_follow_the_firefly() {
        showWithSetup(state(GuestPhase.SENT, fallback = true), fairylight.sunken.dev.setup.SetupStep.BLUETOOTH, eventName = "Kellerparty")

        val root = rule.onRoot().getBoundsInRoot()
        val welcome = rule.onNodeWithText("Welcome to", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val name = rule.onNodeWithText("Kellerparty", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val firefly = rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot()
        val status = rule.onNode(placedText("Look for someone from the team."), useUnmergedTree = true).getBoundsInRoot()
        val warning = rule.onNode(placedText("Bluetooth is off", substring = true), useUnmergedTree = true).getBoundsInRoot()

        assertEquals("welcome at the page's left edge", 16f, welcome.left.value, 0.5f)
        assertEquals("name at the page's left edge", 16f, name.left.value, 0.5f)
        assertTrue("the name is not centred: $name in $root", name.right < (root.left + root.right) / 2)
        assertTrue("the title is above the firefly", name.bottom <= firefly.top)
        assertTrue("the status is part of the firefly's area, in the place of its caption: $status in $firefly", status.top > firefly.top && status.bottom <= firefly.bottom + Dp(0.5f))
        assertTrue("the warning is below the firefly", warning.top >= firefly.bottom)
        assertTrue("status and warning start at the left: $status, $warning", status.left < firefly.left + (firefly.right - firefly.left) / 2 && warning.left < firefly.left + (firefly.right - firefly.left) / 2)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts have their widths.
    fun held_sideways_the_welcome_is_a_left_aligned_title_above_the_firefly() {
        showWithSetup(state(GuestPhase.SENT), fairylight.sunken.dev.setup.SetupStep.READY, eventName = "Kellerparty")

        val welcome = rule.onNodeWithText("Welcome to", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val name = rule.onNodeWithText("Kellerparty", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()
        val firefly = rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot()
        val status = rule.onNode(placedText("Waiting for the team."), useUnmergedTree = true).getBoundsInRoot()

        assertTrue("$welcome above $firefly", name.bottom <= firefly.top)
        assertEquals("welcome and name start at one edge", welcome.left.value, name.left.value, 0.5f)
        assertEquals("the title starts where the firefly's side does", firefly.left.value, welcome.left.value, 0.5f)
        assertTrue("the status is beside the firefly", status.left >= firefly.right)
    }

    private fun showMessages(ui: GuestUi, alerts: List<fairylight.core.ShownPublicAlert>) = rule.setContent {
        FairylightTheme {
            GuestHomeScreen(ui = ui, practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, eventName = "Kellerparty", publicAlerts = alerts)
        }
    }

    /** Opens the messages to all guests in full: the one-line message says it does that. */
    private fun openMessages() {
        rule.onNode(androidx.compose.ui.test.hasClickAction() and SemanticsMatcher("shows messages in full") { it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label?.startsWith("Show") == true })
            .performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun on_a_small_phone_a_message_to_all_guests_is_above_the_firefly_during_a_call() {
        showMessages(state(GuestPhase.SENT), listOf(fairylight.core.ShownPublicAlert(MessageId(1), 10, longMessage)))

        val root = rule.onRoot().getBoundsInRoot()
        val firefly = rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot()
        val message = rule.onNode(hasText(longMessage) and androidx.compose.ui.test.hasClickAction()).assertIsDisplayed().getBoundsInRoot()

        val name = rule.onNodeWithText("Kellerparty", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("$message below the event's name $name", message.top >= name.bottom)
        assertTrue("$message above $firefly", message.bottom <= firefly.top)
        assertTrue("$firefly on the screen $root", firefly.bottom <= root.bottom)
    }

    @Test
    @Config(qualifiers = "w411dp-h840dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun a_message_to_all_guests_takes_the_free_room_above_the_firefly_and_does_not_move_it() {
        assertFireflyNeverMoves(scenes = named("idle", "public message"))
    }

    @Test
    fun a_message_to_all_guests_opens_in_full_on_a_tap_and_closes_again() {
        showMessages(state(GuestPhase.IDLE), listOf(fairylight.core.ShownPublicAlert(MessageId(1), 10, longMessage)))
        val oneLine = rule.onNode(hasText(longMessage) and androidx.compose.ui.test.hasClickAction()).getBoundsInRoot().height

        openMessages()
        val whole = rule.onNode(hasText(longMessage) and hasClickLabel("Show less")).assertIsDisplayed()
        val wholeHeight = whole.getBoundsInRoot().height
        whole.performClick()

        assertTrue("$oneLine one line, $wholeHeight whole", wholeHeight > oneLine)
        rule.onNode(hasText(longMessage) and hasClickLabel("Show the whole message")).assertIsDisplayed()
    }

    @Test
    fun an_open_message_to_all_guests_ends_in_an_arrow_like_the_one_line_does() {
        showMessages(state(GuestPhase.IDLE), listOf(fairylight.core.ShownPublicAlert(MessageId(1), 10, "Exit B is closed")))
        val line = arrowRoom(hasClickLabel("Show the whole message"))

        openMessages()
        val open = arrowRoom(hasClickLabel("Show less"))

        assertTrue("$open room after the time, $line after the one line's text", open >= line)
    }

    /** The room, in dp, between the right end of the card's last text and the card's right edge. */
    private fun arrowRoom(card: SemanticsMatcher): Float {
        val bounds = rule.onNode(card).performScrollTo().getBoundsInRoot()
        val texts = rule.onAllNodes(androidx.compose.ui.test.hasAnyAncestor(card) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
        val textEnd = with(rule.density) { texts.maxOf { it.boundsInRoot.right }.toDp() }
        return (bounds.right - textEnd).value
    }

    @Test
    fun several_public_alerts_are_swiped_through_newest_first_and_show_in_full() {
        val alerts = listOf(
            fairylight.core.ShownPublicAlert(MessageId(2), 20, "Newest message"),
            fairylight.core.ShownPublicAlert(MessageId(1), 10, "Older message"),
        )
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(ui = state(GuestPhase.IDLE), practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, publicAlerts = alerts)
            }
        }
        openMessages()
        rule.onNodeWithText("Newest message", substring = true).assertIsDisplayed()
        rule.onNode(hasText("Newest message", substring = true) and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Message 1 of 2")).assertExists()
        rule.onNodeWithText("Newest message", substring = true).performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.onNodeWithText("Older message", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Older message", substring = true).performClick()
        rule.onNodeWithText("Close").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h1600dp") // Tall enough that the messages below the firefly are measured whole, not cut by the screen edge.
    fun a_long_public_alert_is_shown_whole_and_short_ones_take_the_same_room() {
        val long = "Please use the side exit next to the bar because the main stairs are being cleaned right now. ".repeat(2).trim()
        val alerts = listOf(
            fairylight.core.ShownPublicAlert(MessageId(2), 20, "Short"),
            fairylight.core.ShownPublicAlert(MessageId(1), 10, long),
        )
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(ui = state(GuestPhase.IDLE), practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, publicAlerts = alerts)
            }
        }
        openMessages()
        val shortHeight = rule.onNode(hasText("Short") and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)).getBoundsInRoot().height
        rule.onNodeWithText("Short").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        val longNode = rule.onNode(hasText(long) and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription))
        longNode.assertIsDisplayed()
        assertEquals("swiping never changes the height", shortHeight, longNode.getBoundsInRoot().height)
    }

    @Test
    @Config(qualifiers = "w411dp-h1600dp") // Tall enough that the messages below the firefly are measured whole, not cut by the screen edge.
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: long text wraps.
    fun a_new_longer_public_alert_makes_the_row_taller() {
        val short = fairylight.core.ShownPublicAlert(MessageId(1), 10, "Short")
        val long = fairylight.core.ShownPublicAlert(MessageId(2), 20, "Please use the side exit next to the bar because the main stairs are being cleaned right now. ".repeat(3).trim())
        var alerts by androidx.compose.runtime.mutableStateOf(listOf(short))
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(ui = state(GuestPhase.IDLE), practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, publicAlerts = alerts)
            }
        }
        openMessages()
        val before = rule.onNodeWithText("Short").getBoundsInRoot().height

        alerts = listOf(long, short)
        rule.waitForIdle()

        val after = rule.onNode(hasText(long.text) and SemanticsMatcher.keyIsDefined(SemanticsProperties.StateDescription)).getBoundsInRoot().height
        assertTrue("$before before, $after after", after > before)
    }

    @Test
    fun many_public_alerts_show_a_counter_instead_of_dots() {
        val alerts = (10 downTo 1).map { fairylight.core.ShownPublicAlert(MessageId(it.toLong()), it.toLong(), "Message number $it") }
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(ui = state(GuestPhase.IDLE), practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, publicAlerts = alerts)
            }
        }
        openMessages()
        rule.onNodeWithText("1 / 10").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun after_calling_the_number_field_waits_for_a_tap_instead_of_opening_the_keyboard() {
        show(state(GuestPhase.SENT))
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertExists()
        rule.onNode(hasSetTextAction() and isFocused()).assertDoesNotExist()
    }

    @Test
    fun name_events_ask_for_a_name_instead_of_a_number() {
        show(state(GuestPhase.SENT).copy(identity = GuestIdentity.NAME))
        rule.onNodeWithText("Name (optional)").performScrollTo().performTextInput("Alex B.")
        rule.onNodeWithText("Alex B.").assertIsDisplayed()
        rule.onNodeWithContentDescription("Send name").performScrollTo().assertIsEnabled()
    }

    private val ownCall = fairylight.core.CancelProof.newSecret(kotlin.random.Random(1)).let { fairylight.core.OwnCall(fairylight.core.CancelProof.alertIdFor(it), it) }

    private fun state(phase: GuestPhase, noPeers: Boolean = false, fallback: Boolean = false, canAddWrist: Boolean = true) = GuestUi(
        alert = GuestAlertState(
            phase = phase,
            alertId = if (phase == GuestPhase.IDLE) null else ownCall.id,
            calls = if (phase == GuestPhase.IDLE) emptyList() else listOf(ownCall),
            noPeersNearby = noPeers,
            showFallback = fallback,
            hasEventCode = true,
        ),
        wristNumberSent = false,
        canAddWristNumber = canAddWrist,
    )

    private fun liveRegions() = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes().map { it.id }

    private fun showChanging(initial: GuestUi, practice: Boolean = false): androidx.compose.runtime.MutableState<GuestUi> {
        val ui = androidx.compose.runtime.mutableStateOf(initial)
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(ui = ui.value, practiceBanner = practice, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {})
            }
        }
        return ui
    }

    @Test
    fun the_first_call_status_is_announced_by_the_live_region_that_was_already_there() {
        val ui = showChanging(state(GuestPhase.IDLE))
        val before = liveRegions()

        ui.value = state(GuestPhase.SENT)
        rule.waitForIdle()

        val region = rule.onNode(liveAreaSaying("Sent.", substring = true)).fetchSemanticsNode()
        assertTrue("${region.id} in $before", region.id in before)
        assertEquals("Sent. Waiting for the team.", region.said())
    }

    @Test
    fun a_warning_that_appears_is_announced_by_the_same_live_region() {
        val ui = showChanging(state(GuestPhase.SENT))
        val before = rule.onNode(liveAreaSaying("Sent.", substring = true)).fetchSemanticsNode().id

        ui.value = state(GuestPhase.SENT, fallback = true)
        rule.waitForIdle()

        val region = rule.onNode(liveAreaSaying("No answer yet.", substring = true)).fetchSemanticsNode()
        assertEquals(before, region.id)
        assertEquals("Look for someone from the team. No answer yet. Hold the firefly for 2 seconds to alert again.", region.said())
    }

    @Test
    fun a_setup_problem_that_appears_is_announced_by_the_live_region_that_was_already_there() {
        var step by androidx.compose.runtime.mutableStateOf(fairylight.sunken.dev.setup.SetupStep.READY)
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(ui = state(GuestPhase.IDLE), practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, setupStep = step)
            }
        }
        val regions = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes().map { it.id }

        step = fairylight.sunken.dev.setup.SetupStep.BLUETOOTH
        rule.waitForIdle()

        val region = rule.onNode(liveAreaSaying("Bluetooth is off", substring = true)).fetchSemanticsNode()
        assertTrue("${region.id} in $regions", region.id in regions)
    }

    @Test
    fun the_live_regions_hold_the_messages_and_only_their_own_actions() {
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(
                    ui = state(GuestPhase.SENT, fallback = true, noPeers = true), practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {},
                    onOpenSettings = {}, onScanCode = {}, onImOkay = {}, setupStep = fairylight.sunken.dev.setup.SetupStep.BLUETOOTH,
                )
            }
        }

        assertEquals(listOf("Fix"), rule.controlsInLiveRegions())
        rule.onNode(hasText("Fix") and fairylight.sunken.dev.ui.common.hasClickLabel("Fix. Bluetooth is off")).assertExists()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun held_upright_the_status_takes_the_place_of_the_holding_instruction() {
        val ui = showChanging(state(GuestPhase.IDLE))
        fun shown() = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(HOLD_CAPTION_TAG) and SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }, useUnmergedTree = true).fetchSemanticsNodes().size
        assertEquals(1, shown())

        for (phase in listOf(GuestPhase.SENT, GuestPhase.RECEIVED, GuestPhase.COMING)) {
            ui.value = state(phase)
            rule.waitForIdle()
            assertEquals("$phase", 0, shown())
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_the_holding_instruction_shows_only_while_holding_works() {
        val ui = showChanging(state(GuestPhase.IDLE))
        fun shown() = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(HOLD_CAPTION_TAG) and SemanticsMatcher("is placed") { it.layoutInfo.isPlaced }, useUnmergedTree = true).fetchSemanticsNodes().size
        assertEquals(1, shown())

        ui.value = state(GuestPhase.SENT)
        rule.waitForIdle()
        assertEquals(0, shown())

        ui.value = state(GuestPhase.SENT, fallback = true)
        rule.waitForIdle()
        assertEquals(1, shown())
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun im_okay_now_is_a_button_as_wide_as_the_page() {
        show(state(GuestPhase.SENT), onImOkay = { okay++ })

        val button = rule.onNode(hasText("I'm okay now") and androidx.compose.ui.test.hasClickAction()).assertIsDisplayed().getBoundsInRoot()

        assertEquals(328f, (button.right - button.left).value, 0.5f)
        assertTrue("$button", button.height >= 48.dp)
    }

    private fun assertEveryStatusIsAsTall() {
        val ui = showChanging(state(GuestPhase.SENT))
        val heights = listOf(
            state(GuestPhase.SENT) to "Sent.",
            state(GuestPhase.RECEIVED) to "The team got your alert.",
            state(GuestPhase.COMING) to "Someone is coming.",
            state(GuestPhase.RESOLVED) to "Resolved by the team.",
        ).map { (next, text) ->
            ui.value = next
            rule.waitForIdle()
            // The innermost shaped node around the text: its card.
            rule.onAllNodes(
                androidx.compose.ui.test.hasAnyDescendant(placedText(text)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Shape),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().last().size.height
        }
        assertEquals("$heights", 1, heights.toSet().size)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_upright_every_status_is_as_tall_as_the_others() = assertEveryStatusIsAsTall()

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) // Real text measurement: texts take their real room.
    fun held_sideways_every_status_is_as_tall_as_the_others() = assertEveryStatusIsAsTall()

    @Test
    fun a_lost_connection_before_an_alert_says_first_where_to_go() {
        show(state(GuestPhase.IDLE, noPeers = true), helpPoint = "Bar")

        rule.onNodeWithText("Need help now? Go to the help point: Bar. The team can't be reached from here right now.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun an_alert_that_waits_for_a_connection_says_it_goes_out_by_itself() {
        show(state(GuestPhase.SENT, noPeers = true), helpPoint = "Bar")

        rule.onNode(liveAreaSaying("Your alert goes out by itself once there's a connection.", substring = true)).assertExists()
        assertEquals("Go to the help point: Bar. The team can't be reached from here right now.", rule.onNode(liveAreaSaying("Go to the help point: Bar.", substring = true)).fetchSemanticsNode().said())
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun a_long_wait_says_that_holding_the_firefly_alerts_again() {
        val ui = showChanging(state(GuestPhase.SENT))
        rule.onNode(placedText("Hold the firefly for 2 seconds to alert again."), useUnmergedTree = true).assertDoesNotExist()

        ui.value = state(GuestPhase.SENT, fallback = true)
        rule.waitForIdle()

        rule.onNode(placedText("Hold the firefly for 2 seconds to alert again."), useUnmergedTree = true).assertIsDisplayed()
    }

    private fun showWithSetup(ui: GuestUi, step: fairylight.sunken.dev.setup.SetupStep, eventName: String? = null) {
        rule.setContent {
            FairylightTheme {
                GuestHomeScreen(ui = ui, practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, setupStep = step, eventName = eventName)
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun a_warning_sits_at_the_bottom_of_the_screen() {
        showWithSetup(state(GuestPhase.IDLE), fairylight.sunken.dev.setup.SetupStep.BATTERY)

        assertNearTheBottom(rule.onNode(placedText("Fix"), useUnmergedTree = true).getBoundsInRoot().bottom)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun during_an_alert_the_warning_sits_at_the_bottom_below_the_wristband_field() {
        show(state(GuestPhase.RECEIVED, noPeers = true))

        val field = rule.onNode(placedText("Wristband number (optional)"), useUnmergedTree = true).getBoundsInRoot()
        val warning = rule.onNode(placedText("The team can't be reached", substring = true), useUnmergedTree = true).getBoundsInRoot()
        assertTrue("warning at ${warning.top}, field ends at ${field.bottom}", warning.top > field.bottom)
        assertNearTheBottom(warning.bottom)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun during_an_alert_the_wristband_field_sits_at_the_bottom() {
        show(state(GuestPhase.RECEIVED))

        val status = rule.onNode(placedText("The team got your alert", substring = true), useUnmergedTree = true).getBoundsInRoot()
        val field = rule.onNode(placedText("Wristband number (optional)"), useUnmergedTree = true).getBoundsInRoot()
        assertTrue("field at ${field.top}, status ends at ${status.bottom}", field.top > status.bottom)
        assertNearTheBottom(field.bottom)
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun the_wristband_field_stays_below_the_status_when_the_status_changes() {
        var ui by androidx.compose.runtime.mutableStateOf(state(GuestPhase.IDLE))
        rule.setContent {
            FairylightTheme {
                CompositionLocalProvider(fairylight.sunken.dev.ui.theme.LocalReducedMotion provides false) {
                    GuestHomeScreen(ui = ui, practiceBanner = false, onBulbTriggered = {}, onWristNumberSubmitted = {}, onOpenSettings = {}, onImOkay = {})
                }
            }
        }

        ui = state(GuestPhase.SENT)
        rule.mainClock.advanceTimeBy(2_000)
        ui = state(GuestPhase.RECEIVED, fallback = true)
        rule.mainClock.advanceTimeBy(2_000)

        val status = rule.onNode(placedText("No one is coming yet."), useUnmergedTree = true).fetchSemanticsNode()
        val field = rule.onNode(placedText("Wristband number (optional)"), useUnmergedTree = true).fetchSemanticsNode()
        val card = generateSequence(status.parent) { it.parent }.first { it.size.height > status.size.height }
        assertTrue("field at ${field.positionInRoot.y}, status ends at ${card.positionInRoot.y + card.size.height}", field.positionInRoot.y >= card.positionInRoot.y + card.size.height - 1)
    }

    private fun assertNearTheBottom(bottom: androidx.compose.ui.unit.Dp) {
        val screen = with(rule.density) { rule.onRoot().fetchSemanticsNode().size.height.toDp() }
        assertTrue("ends at $bottom of $screen", screen - bottom < 64.dp)
    }

    @Test
    fun not_reachable_and_no_answer_show_as_one_message() {
        show(state(GuestPhase.SENT, noPeers = true, fallback = true))

        rule.onNode(liveAreaSaying("The team can't be reached from here right now.", substring = true)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("No answer yet.", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Sent.", substring = true).assertDoesNotExist()
        assertEquals(1, rule.onAllNodes(placedText("Look for someone", substring = true), useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun a_setup_problem_during_an_alert_says_once_where_to_go_and_offers_its_fix() {
        showWithSetup(state(GuestPhase.SENT, noPeers = true, fallback = true), fairylight.sunken.dev.setup.SetupStep.BLUETOOTH)

        rule.onNodeWithText("Bluetooth is off. Alerts are not passed on.").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Sent.", substring = true).assertDoesNotExist()
        assertEquals(1, rule.onAllNodes(placedText("Bluetooth is off", substring = true), useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodes(placedText("Look for someone", substring = true), useUnmergedTree = true).fetchSemanticsNodes().size)
        rule.onNodeWithText("Fix").assertExists()
    }

    @Test
    fun the_alert_and_the_warning_are_said_by_one_live_area_each() {
        showWithSetup(state(GuestPhase.SENT, fallback = true), fairylight.sunken.dev.setup.SetupStep.BLUETOOTH)

        val regions = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).fetchSemanticsNodes()

        assertEquals(
            listOf("Look for someone from the team. The team can't be reached from here right now. Hold the firefly for 2 seconds to alert again.", "Bluetooth is off. Alerts are not passed on."),
            regions.map { it.said() },
        )
    }

    @Test
    fun someone_coming_is_announced_at_once() {
        val ui = showChanging(state(GuestPhase.RECEIVED))

        ui.value = state(GuestPhase.COMING)
        rule.waitForIdle()

        rule.onNode(liveAreaSaying("Someone is coming.")).assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, androidx.compose.ui.semantics.LiveRegionMode.Assertive))
    }

    @Test
    fun a_practice_status_is_announced_as_practice() {
        showChanging(state(GuestPhase.SENT), practice = true)

        val said = rule.onNode(liveAreaSaying("Sent.")).fetchSemanticsNode().said()

        assertTrue(said, said.startsWith("Tour: "))
    }

    @Test
    fun a_status_shown_in_the_live_region_stays_readable() {
        show(state(GuestPhase.SENT))

        rule.onNode(liveAreaSaying("Sent.")).assertExists()
        rule.onNode(placedText("Sent."), useUnmergedTree = true)
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.HideFromAccessibility))
    }

    @Test
    fun shows_sent_state_text() {
        show(state(GuestPhase.SENT))
        rule.onNode(liveAreaSaying("Waiting for the team.")).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun shows_received_state_text() {
        show(state(GuestPhase.RECEIVED))
        rule.onNodeWithText("The team got your alert.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun shows_coming_state_text() {
        show(state(GuestPhase.COMING))
        rule.onNodeWithText("Someone is coming.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun says_the_team_cannot_be_reached_when_no_fairylight_device_is_near() {
        show(state(GuestPhase.IDLE, noPeers = true))
        rule.onNodeWithText("Need help now? Look for someone from the team. The team can't be reached from here right now.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun fallback_card_visible_when_overdue() {
        show(state(GuestPhase.SENT, fallback = true))
        rule.onNode(liveAreaSaying("No answer yet.", substring = true)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun the_fallback_sends_the_guest_to_the_help_point_of_the_event() {
        show(state(GuestPhase.SENT, fallback = true), helpPoint = "Garden")
        rule.onNode(liveAreaSaying("Go to the help point: Garden.")).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun without_a_connection_the_guest_is_sent_to_the_help_point_of_the_event() {
        show(state(GuestPhase.IDLE, noPeers = true), helpPoint = "Garden")
        rule.onNodeWithText("Need help now? Go to the help point: Garden.", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun bulb_enabled_again_when_fallback_shows() {
        show(state(GuestPhase.SENT, fallback = true))
        rule.onNodeWithContentDescription("Alert the awareness team").assertIsEnabled()
    }

    @Test
    fun bulb_disabled_while_waiting() {
        show(state(GuestPhase.SENT))
        rule.onNodeWithContentDescription("Alert the awareness team").assertIsNotEnabled()
    }

    @Test
    fun wrist_number_field_offered_after_sending() {
        show(state(GuestPhase.SENT))
        rule.onNodeWithText("Wristband number (optional)").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun without_code_wrist_number_shows_hint() {
        show(state(GuestPhase.SENT, canAddWrist = false))
        rule.onNodeWithText("Wristband number (optional)").assertDoesNotExist()
        rule.onNodeWithText("Scan the guest code to add your wristband number.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun scan_card_shown_without_event() {
        show(state(GuestPhase.IDLE), onScanCode = { scanned++ })
        rule.onNodeWithText("Scan code").performScrollTo().performClick()
        assertEquals(1, scanned)
    }

    @Test
    fun no_scan_card_with_event() {
        show(state(GuestPhase.IDLE), onScanCode = null)
        rule.onNodeWithText("Scan code").assertDoesNotExist()
    }

    @Test
    fun renders_at_font_scale_2() {
        show(state(GuestPhase.SENT, fallback = true), fontScale = 2f)
        rule.onNodeWithContentDescription("Alert the awareness team").performScrollTo().assertIsDisplayed()
        rule.onNode(liveAreaSaying("No answer yet.", substring = true)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescription("Profile").assertIsDisplayed()
    }

    @Test
    fun an_open_call_offers_im_okay_and_asks_first() {
        show(state(GuestPhase.SENT), onImOkay = { okay++ })
        rule.onNodeWithText("I'm okay now").performScrollTo().performClick()
        assertEquals(0, okay)
        rule.onNodeWithText("Are you okay?").assertIsDisplayed()
        rule.onNodeWithText("I'm okay").performClick()
        assertEquals(1, okay)
    }

    @Test
    fun im_okay_is_not_offered_when_the_call_cannot_be_taken_back() {
        show(state(GuestPhase.SENT).let { it.copy(alert = it.alert.copy(calls = emptyList())) }, onImOkay = { okay++ })
        rule.onNodeWithText("I'm okay now").assertDoesNotExist()
    }

    @Test
    fun the_dialog_keeps_the_call_when_dismissed() {
        show(state(GuestPhase.SENT), onImOkay = { okay++ })
        rule.onNodeWithText("I'm okay now").performScrollTo().performClick()
        rule.onNodeWithText("Keep alert").performClick()
        assertEquals(0, okay)
    }

    @Test
    fun im_okay_is_only_offered_while_a_call_is_open() {
        show(state(GuestPhase.IDLE), onImOkay = { okay++ })
        rule.onNodeWithText("I'm okay now").assertDoesNotExist()
    }

    @Test
    fun after_cancelling_the_guest_sees_the_team_knows() {
        show(state(GuestPhase.IDLE).let { it.copy(alert = it.alert.copy(cancelledAtMillis = 5)) }, onImOkay = { okay++ })
        rule.onNodeWithText("Alert taken back.").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp")
    fun cards_stacked_on_the_home_screen_share_one_shape() {
        rule.setContent {
            FairylightTheme {
                // Without the size animation, whose clip would stand in for the card's own shape.
                androidx.compose.runtime.CompositionLocalProvider(fairylight.sunken.dev.ui.theme.LocalReducedMotion provides true) {
                GuestHomeScreen(
                    ui = state(GuestPhase.SENT),
                    practiceBanner = false,
                    onBulbTriggered = {},
                    onWristNumberSubmitted = {},
                    onOpenSettings = {},
                    publicAlerts = listOf(fairylight.core.ShownPublicAlert(MessageId(5), 0L, "Exit B is closed")),
                    setupStep = fairylight.sunken.dev.setup.SetupStep.BLUETOOTH,
                )
                }
            }
        }
        // The innermost shaped node around the text: its card.
        fun shapeOf(text: String) = rule.onAllNodes(
            androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText(text, substring = true)) and
                androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Shape),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().last().config[androidx.compose.ui.semantics.SemanticsProperties.Shape]

        val shapes = listOf(shapeOf("Exit B is closed"), shapeOf("Bluetooth is off"), shapeOf("Look for someone from the team."))

        assertEquals(shapes.toString(), 1, shapes.toSet().size)
    }

    private fun fireflyTop(fontScale: Float, withOkay: Boolean): Float {
        // "I'm okay now" shows once the alert can be taken back.
        val offered = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                FairylightTheme {
                    GuestHomeScreen(
                        ui = state(GuestPhase.RECEIVED).let { if (offered.value) it else it.copy(alert = it.alert.copy(calls = emptyList())) },
                        practiceBanner = false,
                        onBulbTriggered = {},
                        onWristNumberSubmitted = {},
                        onOpenSettings = {},
                        onImOkay = { okay++ },
                    )
                }
            }
        }
        rule.onNodeWithText("I'm okay now").assertDoesNotExist()
        val without = rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot().top.value
        offered.value = withOkay
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        if (withOkay) rule.onNodeWithText("I'm okay now").assertExists()
        val with = rule.onNodeWithContentDescription("Alert the awareness team").getBoundsInRoot().top.value
        assertEquals("the firefly keeps its place", without, with, 0.5f)
        return with
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun im_okay_does_not_move_the_firefly() {
        fireflyTop(fontScale = 1f, withOkay = true)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun im_okay_does_not_move_the_firefly_with_large_text() {
        fireflyTop(fontScale = 2f, withOkay = true)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp")
    fun a_resolved_alert_can_be_sent_again_or_put_away() {
        var read = 0
        show(state(GuestPhase.RESOLVED), onImOkay = {}, onResolvedRead = { read++ })

        rule.onNodeWithText("Resolved by the team.").assertIsDisplayed()
        rule.onNodeWithText("Still need help? Alert again.").assertIsDisplayed()
        rule.onNode(placedText("Hold the firefly for 2 seconds to alert again."), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithContentDescription("Alert the awareness team").assertIsEnabled()
        rule.onNodeWithText("I'm okay now").assertDoesNotExist()
        rule.onNodeWithText("Wristband number (optional)").assertDoesNotExist()

        rule.onNodeWithText("OK").performClick()

        assertEquals(1, read)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun held_sideways_a_resolved_alert_also_shows_how_to_alert_again() {
        show(state(GuestPhase.RESOLVED))

        rule.onNodeWithText("Resolved by the team.").assertIsDisplayed()
        rule.onNode(placedText("Hold the firefly for 2 seconds to alert again."), useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("OK").assertIsDisplayed()
    }
}
