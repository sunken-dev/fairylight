package fairylight.sunken.dev.find

import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

class HeadingTest {
    /** Rotation matrices, device to world (east, north, up), row-major as SensorManager gives them. */
    private val flatTopNorth = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    private val flatTopEast = floatArrayOf(0f, 1f, 0f, -1f, 0f, 0f, 0f, 0f, 1f)
    private val uprightBackNorth = floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f)
    private val uprightSidewaysBackNorth = floatArrayOf(0f, -1f, 0f, 0f, 0f, -1f, 1f, 0f, 0f)

    private val rotations = listOf(Surface.ROTATION_0, Surface.ROTATION_90, Surface.ROTATION_180, Surface.ROTATION_270)

    @Test
    fun held_flat_ahead_is_the_top_edge_of_the_screen_as_the_user_sees_it() {
        assertEquals(listOf(0f, 90f, 180f, 270f), rotations.map { headingOf(flatTopNorth, it, reliable = true, wasUpright = false).degrees })
        assertEquals(listOf(90f, 180f, 270f, 0f), rotations.map { headingOf(flatTopEast, it, reliable = true, wasUpright = false).degrees })
        rotations.forEach { assertEquals(false, headingOf(flatTopNorth, it, reliable = true, wasUpright = false).upright) }
    }

    @Test
    fun held_upright_ahead_is_out_of_the_back_in_every_rotation() {
        for (rotation in rotations) {
            for (matrix in listOf(uprightBackNorth, uprightSidewaysBackNorth)) {
                val heading = headingOf(matrix, rotation, reliable = true, wasUpright = false)
                assertEquals(0f, heading.degrees, 0.01f)
                assertEquals(true, heading.upright)
            }
        }
    }

    /** Lying flat with the top edge north, tilted up about the phone's x axis until its screen's normal has [up] as its upward part. */
    private fun tilted(up: Float): FloatArray {
        val side = sqrt(1f - up * up)
        return floatArrayOf(1f, 0f, 0f, 0f, up, -side, 0f, side, up)
    }

    @Test
    fun upright_changes_only_past_a_margin_around_45_degrees() {
        fun upright(up: Float, was: Boolean) = headingOf(tilted(up), Surface.ROTATION_0, reliable = true, wasUpright = was).upright

        assertEquals(listOf(false, false, true), listOf(0.70f, 0.66f, 0.64f).map { upright(it, was = false) })
        assertEquals(listOf(true, true, false), listOf(0.70f, 0.74f, 0.76f).map { upright(it, was = true) })
    }

    @Test
    fun only_the_natural_rotation_counts_as_portrait() {
        assertEquals(listOf(true, false, false, false), rotations.map { headingOf(uprightBackNorth, it, reliable = true, wasUpright = false).portrait })
    }

    @Test
    fun reliability_is_passed_through() {
        assertEquals(false, headingOf(flatTopNorth, Surface.ROTATION_0, reliable = false, wasUpright = false).reliable)
    }
}
