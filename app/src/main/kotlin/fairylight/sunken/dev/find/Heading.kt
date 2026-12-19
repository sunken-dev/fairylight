package fairylight.sunken.dev.find

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Where the phone points, in degrees clockwise from magnetic north; [reliable] is false while the
 * compass is badly calibrated; [upright] while the phone is held up with its screen standing, not
 * lying flat.
 */
data class Heading(val degrees: Float, val reliable: Boolean, val upright: Boolean)

interface HeadingSource {
    val headings: Flow<Heading>
}

/**
 * Reads the compass from the rotation-vector sensor, or from accelerometer plus magnetometer when
 * the phone has none. The heading follows the top edge of a flat phone and the back of an upright one.
 * Sensors listen only while [headings] is collected.
 */
class SensorHeadingSource(context: Context) : HeadingSource {
    private val sensors = context.getSystemService(SensorManager::class.java)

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
        val remapped = FloatArray(MATRIX_SIZE)
        val orientation = FloatArray(VECTOR_SIZE)
        val gravity = FloatArray(VECTOR_SIZE)
        val field = FloatArray(VECTOR_SIZE)
        var haveGravity = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(matrix, event.values)
                        trySend(headingOf(matrix, event.accuracy, remapped, orientation))
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        event.values.copyInto(gravity, endIndex = VECTOR_SIZE)
                        haveGravity = true
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        event.values.copyInto(field, endIndex = VECTOR_SIZE)
                        if (haveGravity && SensorManager.getRotationMatrix(matrix, null, gravity, field)) {
                            trySend(headingOf(matrix, event.accuracy, remapped, orientation))
                        }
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

    /** [remapped] and [orientation] are scratch arrays, reused for every reading. */
    private fun headingOf(matrix: FloatArray, accuracy: Int, remapped: FloatArray, orientation: FloatArray): Heading {
        val upright = kotlin.math.abs(matrix[DEVICE_Z_UP]) < UPRIGHT_LIMIT
        if (upright) {
            SensorManager.remapCoordinateSystem(matrix, SensorManager.AXIS_X, SensorManager.AXIS_Z, remapped)
            SensorManager.getOrientation(remapped, orientation)
        } else {
            SensorManager.getOrientation(matrix, orientation)
        }
        val degrees = (Math.toDegrees(orientation[0].toDouble()).toFloat() + FULL_TURN) % FULL_TURN
        return Heading(degrees, reliable = accuracy > SensorManager.SENSOR_STATUS_ACCURACY_LOW, upright = upright)
    }

    private companion object {
        const val MATRIX_SIZE = 9
        const val VECTOR_SIZE = 3
        const val DEVICE_Z_UP = 8
        const val UPRIGHT_LIMIT = 0.7f
        const val FULL_TURN = 360f
    }
}

/** For tests and previews: a source that never reports a heading. */
object NoHeading : HeadingSource {
    override val headings: Flow<Heading> = emptyFlow()
}
