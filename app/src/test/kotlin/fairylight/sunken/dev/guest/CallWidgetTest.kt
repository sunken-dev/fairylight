package fairylight.sunken.dev.guest

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.pm.PackageManager
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.core.EventId
import fairylight.core.GuestAlertState
import fairylight.core.GuestPhase
import fairylight.core.event.CodeFormat
import fairylight.core.event.EventInfo
import fairylight.sunken.dev.FairylightApp
import fairylight.sunken.dev.MainActivity
import fairylight.sunken.dev.OpenTarget
import fairylight.sunken.dev.R
import fairylight.sunken.dev.crypto.EventKeys
import fairylight.sunken.dev.virtualTimeContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** The home and lock screen widget: a tap arms the call like the tile, the hold happens on the call screen; without an event it joins one. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CallWidgetTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val app = ApplicationProvider.getApplicationContext<FairylightApp>()
    private val manager = AppWidgetManager.getInstance(app)
    private val dispatcher = StandardTestDispatcher()
    private val wall = 1_000_000_000_000L
    private val event = EventInfo(EventId(7), "Party", wall - 1_000, wall + 3_600_000L, 1, listOf("Bar"))

    private fun shown(mode: TileMode, call: GuestAlertState = GuestAlertState()): View =
        CallWidget.views(app, CallWidget.look(mode, call, radioRunning = true)).apply(app, FrameLayout(app))

    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()

    private fun newWidget(): Int {
        val id = 1
        shadowOf(manager).bindAppWidgetId(id, ComponentName(app, CallWidgetProvider::class.java))
        return id
    }

    private fun widgetLabel(id: Int) = shadowOf(manager).getViewFor(id)?.text(R.id.call_widget_label)

    @Test
    fun the_widget_names_the_call_and_says_what_a_tap_does_on_guest_and_team_phones() {
        val statuses = listOf(TileMode.READY, TileMode.TEAM).map { mode -> shown(mode).text(R.id.call_widget_status) }

        assertEquals(listOf("Tap, then hold the firefly", "Only on guest phones"), statuses)
        assertEquals("Alert the team", shown(TileMode.READY).text(R.id.call_widget_label))
        assertEquals("Alert the team", shown(TileMode.TEAM).text(R.id.call_widget_label))
    }

    @Test
    fun without_an_event_the_widget_offers_to_join_one_with_a_scan_icon_instead_of_the_firefly() {
        val view = shown(TileMode.NO_CODE)

        assertEquals("Join an event", view.text(R.id.call_widget_label))
        assertEquals("Scan the code", view.text(R.id.call_widget_status))
        assertEquals("Join an event. Scan the code", view.findViewById<View>(R.id.call_widget).contentDescription)
        assertNotNull(view.findViewById<View>(R.id.call_widget_scan))
        assertNull(view.findViewById<View>(R.id.call_widget_firefly))
    }

    @Test
    fun in_an_event_the_widget_shows_the_firefly_and_no_scan_icon() {
        val view = shown(TileMode.READY)

        assertNotNull(view.findViewById<View>(R.id.call_widget_firefly))
        assertNull(view.findViewById<View>(R.id.call_widget_scan))
    }

    @Test
    fun an_open_call_shows_how_it_is_going_like_the_tile() {
        val view = shown(TileMode.READY, GuestAlertState(phase = GuestPhase.COMING))

        assertEquals("Someone is coming", view.text(R.id.call_widget_status))
    }

    @Test
    fun talkback_reads_the_call_and_its_status_as_one() {
        val view = shown(TileMode.READY)

        assertEquals("Alert the team. Tap, then hold the firefly", view.findViewById<View>(R.id.call_widget).contentDescription)
    }

    @Test
    fun a_tap_on_a_guest_phone_opens_the_hold_screen_over_the_lock_screen() {
        val tap = CallWidget.tapIntent(app, TileMode.READY)!!

        assertEquals(LockScreenCallActivity::class.java.name, shadowOf(tap).savedIntent.component?.className)
        assertTrue(shadowOf(tap).isActivity)
        assertTrue(tap.isImmutable)
        assertTrue(shown(TileMode.READY).findViewById<View>(R.id.call_widget).hasOnClickListeners())
    }

    @Test
    fun without_an_event_a_tap_opens_the_code_scanner_in_the_app() {
        val tap = CallWidget.tapIntent(app, TileMode.NO_CODE)!!

        assertEquals(MainActivity::class.java.name, shadowOf(tap).savedIntent.component?.className)
        assertEquals(OpenTarget.SCAN, OpenTarget.from(shadowOf(tap).savedIntent))
        assertTrue(tap.isImmutable)
        assertTrue(shown(TileMode.NO_CODE).findViewById<View>(R.id.call_widget).hasOnClickListeners())
    }

    @Test
    fun on_a_team_phone_a_tap_does_nothing_like_the_tile() {
        val tap = CallWidget.tapIntent(app, TileMode.TEAM)

        assertNull(tap)
        assertFalse(shown(TileMode.TEAM).findViewById<View>(R.id.call_widget).hasOnClickListeners())
    }

    @Test
    fun the_widgets_follow_the_event_mode_once_the_stored_event_is_read() = runTest(dispatcher) {
        val job = Job()
        try {
            val container = virtualTimeContainer(app, dispatcher, job, tmp.root, wallStart = wall)
            val widget = newWidget()
            CallWidget.keepUpdated(app, container)
            runCurrent()
            val withoutEvent = widgetLabel(widget)

            container.events.applyScanned(CodeFormat.encodeEntrance(EventKeys.entranceFor(EventKeys.newEvent(event))), deviceSecure = false)
            runCurrent()
            val asGuest = widgetLabel(widget)

            container.events.leave()
            runCurrent()
            val afterLeaving = widgetLabel(widget)

            assertEquals("Join an event", withoutEvent)
            assertEquals("Alert the team", asGuest)
            assertEquals("Join an event", afterLeaving)
        } finally {
            job.cancel()
        }
    }

    @Test
    fun a_widget_just_added_shows_the_current_state_at_once() {
        runBlocking { app.container.ready.first { it } }
        val widget = newWidget()

        CallWidgetProvider().onUpdate(app, manager, intArrayOf(widget))

        assertEquals("Join an event", widgetLabel(widget))
    }

    @Test
    fun the_widget_is_offered_for_the_home_and_the_lock_screen_without_polling() {
        val receiver = app.packageManager.getReceiverInfo(ComponentName(app, CallWidgetProvider::class.java), PackageManager.GET_META_DATA)
        val info = app.resources.getXml(receiver.metaData.getInt(AppWidgetManager.META_DATA_APPWIDGET_PROVIDER))
        while (info.name != "appwidget-provider") info.next()

        val categories = info.getAttributeIntValue(ANDROID, "widgetCategory", 0)
        val updatePeriod = info.getAttributeIntValue(ANDROID, "updatePeriodMillis", -1)

        assertEquals(AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN or AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD, categories)
        assertEquals(0, updatePeriod)
    }

    private companion object {
        const val ANDROID = "http://schemas.android.com/apk/res/android"
    }
}
