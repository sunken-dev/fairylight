package fairylight.core.find

sealed interface SweepResult {
    data class Direction(val bearingDegrees: Float, val clear: Boolean) : SweepResult

    data object Unclear : SweepResult

    data object TooFew : SweepResult
}

/**
 * Collects (heading, signal strength) samples during one turn and estimates where the signal is
 * strongest. A sector's level is the median of its samples, so one outlier cannot move a sector
 * with three or more. The bearing is the top of a parabola through the strongest sector and its
 * two neighbours, so neither side is favoured, also across north.
 */
class DirectionSweep {
    private val samples = Array(SECTORS) { mutableListOf<Int>() }

    val coveredSectors: Int get() = samples.count { it.size >= MIN_SAMPLES_PER_SECTOR }

    fun sample(headingDegrees: Float, rssi: Int) {
        val heading = ((headingDegrees % 360f) + 360f) % 360f
        val sector = (heading / SECTOR_DEGREES).toInt().coerceAtMost(SECTORS - 1)
        samples[sector] += rssi
    }

    fun result(): SweepResult {
        if (coveredSectors < MIN_COVERED_SECTORS) return SweepResult.TooFew
        val covered = samples.indices.filter { samples[it].size >= MIN_SAMPLES_PER_SECTOR }
        val levels = DoubleArray(SECTORS) { if (it in covered) median(samples[it]) else Double.NaN }
        val strongest = covered.maxBy { levels[it] }
        val weakest = covered.minOf { levels[it] }
        val margin = levels[strongest] - weakest
        if (margin < ROUGH_MARGIN_DB) return SweepResult.Unclear

        val before = (strongest + SECTORS - 1) % SECTORS
        val after = (strongest + 1) % SECTORS
        val offset = if (before in covered && after in covered) peakOffset(levels[before], levels[strongest], levels[after]) else 0.0
        val bearing = ((strongest + 0.5 + offset) * SECTOR_DEGREES + 360.0) % 360.0
        return SweepResult.Direction(bearing.toFloat(), clear = margin >= CLEAR_MARGIN_DB)
    }

    private companion object {
        const val SECTORS = 12
        const val SECTOR_DEGREES = 30.0
        const val MIN_SAMPLES_PER_SECTOR = 2
        const val MIN_COVERED_SECTORS = 9
        const val CLEAR_MARGIN_DB = 6.0
        const val ROUGH_MARGIN_DB = 4.0
    }
}

/** Where the top of a parabola through three neighbouring levels lies, in sectors from the middle one: -0.5..0.5. */
private fun peakOffset(before: Double, middle: Double, after: Double): Double {
    val curve = before - 2 * middle + after
    return if (curve >= 0.0) 0.0 else (0.5 * (before - after) / curve).coerceIn(-0.5, 0.5)
}

private fun median(values: List<Int>): Double {
    val sorted = values.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle].toDouble() else (sorted[middle - 1] + sorted[middle]) / 2.0
}

/** Angle from the heading to the target, in -180..180 degrees (positive is clockwise). */
fun relativeBearing(target: Float, heading: Float): Float {
    var delta = (target - heading) % 360f
    if (delta > 180f) delta -= 360f
    if (delta < -180f) delta += 360f
    return delta
}
