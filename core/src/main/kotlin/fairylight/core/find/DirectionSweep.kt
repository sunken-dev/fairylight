package fairylight.core.find

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

sealed interface SweepResult {
    data class Direction(val bearingDegrees: Float, val clear: Boolean) : SweepResult

    data object Unclear : SweepResult

    data object TooFew : SweepResult
}

/** Collects (heading, signal strength) samples during one turn and estimates where the signal is strongest. */
class DirectionSweep {
    private val sums = DoubleArray(SECTORS)
    private val counts = IntArray(SECTORS)

    val coveredSectors: Int get() = counts.count { it > 0 }

    fun sample(headingDegrees: Float, rssi: Int) {
        val heading = ((headingDegrees % 360f) + 360f) % 360f
        val sector = (heading / SECTOR_DEGREES).toInt().coerceAtMost(SECTORS - 1)
        sums[sector] += rssi
        counts[sector]++
    }

    fun result(): SweepResult {
        if (coveredSectors < MIN_COVERED_SECTORS) return SweepResult.TooFew
        val means = DoubleArray(SECTORS) { if (counts[it] > 0) sums[it] / counts[it] else Double.NaN }
        val covered = means.indices.filter { counts[it] > 0 }
        val strongest = covered.maxBy { means[it] }
        val weakest = covered.minOf { means[it] }
        val margin = means[strongest] - weakest
        if (margin < ROUGH_MARGIN_DB) return SweepResult.Unclear

        val neighbour = listOf((strongest + 1) % SECTORS, (strongest + SECTORS - 1) % SECTORS)
            .filter { counts[it] > 0 }
            .maxByOrNull { means[it] }
        val picks = listOfNotNull(strongest, neighbour)
        var x = 0.0
        var y = 0.0
        for (sector in picks) {
            val weight = means[sector] - weakest
            val angle = Math.toRadians(sector * SECTOR_DEGREES + SECTOR_DEGREES / 2.0)
            x += weight * cos(angle)
            y += weight * sin(angle)
        }
        val bearing = (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        return SweepResult.Direction(bearing.toFloat(), clear = margin >= CLEAR_MARGIN_DB)
    }

    private companion object {
        const val SECTORS = 12
        const val SECTOR_DEGREES = 30.0
        const val MIN_COVERED_SECTORS = 9
        const val CLEAR_MARGIN_DB = 6.0
        const val ROUGH_MARGIN_DB = 4.0
    }
}

/** Angle from the heading to the target, in -180..180 degrees (positive is clockwise). */
fun relativeBearing(target: Float, heading: Float): Float {
    var delta = (target - heading) % 360f
    if (delta > 180f) delta -= 360f
    if (delta < -180f) delta += 360f
    return delta
}
