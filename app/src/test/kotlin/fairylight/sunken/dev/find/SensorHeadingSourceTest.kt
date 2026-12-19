package fairylight.sunken.dev.find

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.SensorEventBuilder
import org.robolectric.shadows.ShadowSensor

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SensorHeadingSourceTest {
    @Test
    fun a_phone_held_up_in_front_is_upright_and_one_lying_flat_is_not() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = shadowOf(context.getSystemService(SensorManager::class.java))
        val rotation = ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR)
        manager.addSensor(rotation)
        val headings = mutableListOf<Heading>()
        val listening = launch(UnconfinedTestDispatcher(testScheduler)) { SensorHeadingSource(context).headings.toList(headings) }

        // Rotation vectors (x, y, z, w): lying flat, then turned up by 90 degrees about the phone's x axis.
        for (values in listOf(floatArrayOf(0f, 0f, 0f, 1f), floatArrayOf(0.7071f, 0f, 0f, 0.7071f))) {
            manager.sendSensorEventToListeners(
                SensorEventBuilder.newBuilder()
                    .setSensor(rotation)
                    .setValues(values)
                    .setAccuracy(SensorManager.SENSOR_STATUS_ACCURACY_HIGH)
                    .setTimestamp(0L)
                    .build(),
            )
        }
        listening.cancel()

        assertEquals(listOf(false, true), headings.map { it.upright })
    }

    @Test
    fun a_flat_phone_turned_sideways_points_where_the_top_of_its_screen_is() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)).setRotation(Surface.ROTATION_90)
        val manager = shadowOf(context.getSystemService(SensorManager::class.java))
        val rotation = ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR)
        manager.addSensor(rotation)
        val headings = mutableListOf<Heading>()
        val listening = launch(UnconfinedTestDispatcher(testScheduler)) { SensorHeadingSource(context).headings.toList(headings) }

        // Lying flat with the phone's own top edge to the north: in landscape the screen's top is to the east.
        manager.sendSensorEventToListeners(
            SensorEventBuilder.newBuilder()
                .setSensor(rotation)
                .setValues(floatArrayOf(0f, 0f, 0f, 1f))
                .setAccuracy(SensorManager.SENSOR_STATUS_ACCURACY_HIGH)
                .setTimestamp(0L)
                .build(),
        )
        listening.cancel()

        assertEquals(90f, headings.single().degrees, 0.01f)
        assertEquals(false, headings.single().portrait)
    }
}
