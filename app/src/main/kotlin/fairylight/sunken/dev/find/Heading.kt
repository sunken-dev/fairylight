package fairylight.sunken.dev.find

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Where the phone points, in degrees clockwise from magnetic north; [reliable] is false while the
 * compass is badly calibrated; [upright] while the phone is held up with its screen standing, not
 * lying flat; [portrait] while the screen is in the phone's natural rotation.
 */
data class Heading(val degrees: Float, val reliable: Boolean, val upright: Boolean, val portrait: Boolean)

interface HeadingSource {
    val headings: Flow<Heading>
}

/**
 * Reads the compass from the rotation-vector sensor, or from accelerometer plus magnetometer when
 * the phone has none, and follows the rotation of the default display ([headingOf]).
 * Sensors listen only while [headings] is collected.
 */
class SensorHeadingSource(context: Context) : HeadingSource {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)

    override val headings: Flow<Heading> = callbackFlow {
        val manager = sensors
        if (manager == null) {
            close()
            return@callbackFlow
        }
        val rotation = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnetometer = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        val matrix = FloatArray(MATRIX_SIZE)
        val gravity = FloatArray(VECTOR_SIZE)
        val field = FloatArray(VECTOR_SIZE)
        var haveGravity = false

        var upright = false

        fun send(accuracy: Int) {
            val reliable = accuracy > SensorManager.SENSOR_STATUS_ACCURACY_LOW
            val heading = headingOf(matrix, display?.rotation ?: Surface.ROTATION_0, reliable, wasUpright = upright)
            upright = heading.upright
            trySend(heading)
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(matrix, event.values)
                        send(event.accuracy)
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        event.values.copyInto(gravity, endIndex = VECTOR_SIZE)
                        haveGravity = true
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        event.values.copyInto(field, endIndex = VECTOR_SIZE)
                        if (haveGravity && SensorManager.getRotationMatrix(matrix, null, gravity, field)) send(event.accuracy)
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }

        val sources = if (rotation != null) listOf(rotation) else listOfNotNull(accelerometer, magnetometer)
        if (sources.isEmpty()) {
            close()
            return@callbackFlow
        }
        sources.forEach { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        awaitClose { manager.unregisterListener(listener) }
    }

    private companion object {
        const val MATRIX_SIZE = 9
        const val VECTOR_SIZE = 3
    }
}

/**
 * Where a phone points, from its rotation [matrix] (device to world: east, north, up; row-major as
 * SensorManager gives it) and the display's rotation (Surface.ROTATION_*): held upright, out of
 * the back of the phone, in any rotation; lying flat, the top edge of the screen as the user sees
 * it. A device axis in world coordinates is a column of the matrix. Around 45 degrees, a usual
 * reading angle, the phone counts as upright from [UPRIGHT_BELOW] and as flat again from
 * [FLAT_ABOVE] ([wasUpright] says which it was), so a hand held there does not switch back and forth.
 */
internal fun headingOf(matrix: FloatArray, displayRotation: Int, reliable: Boolean, wasUpright: Boolean): Heading {
    val up = abs(matrix[DEVICE_Z_UP])
    val upright = if (wasUpright) up <= FLAT_ABOVE else up < UPRIGHT_BELOW
    // The pointing axis: -Z out of the back; else the axis on top of the screen: +Y, +X, -Y or -X.
    val column = when {
        upright -> AXIS_Z
        displayRotation == Surface.ROTATION_90 || displayRotation == Surface.ROTATION_270 -> AXIS_X
        else -> AXIS_Y
    }
    val sign = if (upright || displayRotation == Surface.ROTATION_180 || displayRotation == Surface.ROTATION_270) -1f else 1f
    val east = sign * matrix[column]
    val north = sign * matrix[ROW + column]
    val degrees = (Math.toDegrees(atan2(east, north).toDouble()).toFloat() + FULL_TURN) % FULL_TURN
    return Heading(degrees, reliable, upright, portrait = displayRotation == Surface.ROTATION_0)
}

private const val AXIS_X = 0
private const val AXIS_Y = 1
private const val AXIS_Z = 2
private const val ROW = 3
private const val DEVICE_Z_UP = 8
/** How much the screen faces up (the upward part of its normal) below which a flat phone counts as upright. */
private const val UPRIGHT_BELOW = 0.65f

/** How much the screen faces up above which an upright phone counts as flat again. */
private const val FLAT_ABOVE = 0.75f
private const val FULL_TURN = 360f

/** For tests and previews: a source that never reports a heading. */
object NoHeading : HeadingSource {
    override val headings: Flow<Heading> = emptyFlow()
}
