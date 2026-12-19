package fairylight.sunken.dev.find

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Test

class HeadingTest {
    /** Rotation matrices, device to world (east, north, up), row-major as SensorManager gives them. */
    private val flatTopNorth = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    private val flatTopEast = floatArrayOf(0f, 1f, 0f, -1f, 0f, 0f, 0f, 0f, 1f)
    private val uprightBackNorth = floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f)
    private val uprightSidewaysBackNorth = floatArrayOf(0f, -1f, 0f, 0f, 0f, -1f, 1f, 0f, 0f)

    private val rotations = listOf(Surface.ROTATION_0, Surface.ROTATION_90, Surface.ROTATION_180, Surface.ROTATION_270)

    @Test
    fun held_flat_ahead_is_the_top_edge_of_the_screen_as_the_user_sees_it() {
        assertEquals(listOf(0f, 90f, 180f, 270f), rotations.map { headingOf(flatTopNorth, it, reliable = true).degrees })
        assertEquals(listOf(90f, 180f, 270f, 0f), rotations.map { headingOf(flatTopEast, it, reliable = true).degrees })
        rotations.forEach { assertEquals(false, headingOf(flatTopNorth, it, reliable = true).upright) }
    }

    @Test
    fun held_upright_ahead_is_out_of_the_back_in_every_rotation() {
        for (rotation in rotations) {
            for (matrix in listOf(uprightBackNorth, uprightSidewaysBackNorth)) {
                val heading = headingOf(matrix, rotation, reliable = true)
                assertEquals(0f, heading.degrees, 0.01f)
                assertEquals(true, heading.upright)
            }
        }
    }

    @Test
    fun only_the_natural_rotation_counts_as_portrait() {
        assertEquals(listOf(true, false, false, false), rotations.map { headingOf(uprightBackNorth, it, reliable = true).portrait })
    }

    @Test
    fun reliability_is_passed_through() {
        assertEquals(false, headingOf(flatTopNorth, Surface.ROTATION_0, reliable = false).reliable)
    }
}
