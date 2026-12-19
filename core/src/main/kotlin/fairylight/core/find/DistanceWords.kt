package fairylight.core.find

enum class Distance { NEAR, NEARBY, FAR }

/**
 * Maps a smoothed signal strength to a distance word; a word changes once the signal is the
 * hysteresis past its border, also when it skips the middle word.
 */
class DistanceWords {
    private var current: Distance? = null

    fun update(smoothedRssi: Int): Distance {
        val next = when (current) {
            Distance.NEAR -> if (smoothedRssi > NEAR_BORDER_DBM - HYSTERESIS_DB) Distance.NEAR else fromNearby(smoothedRssi)
            Distance.FAR -> if (smoothedRssi < FAR_BORDER_DBM + HYSTERESIS_DB) Distance.FAR else fromNearby(smoothedRssi)
            Distance.NEARBY -> fromNearby(smoothedRssi)
            null -> plain(smoothedRssi)
        }
        current = next
        return next
    }

    /** The word as seen from NEARBY: the one beyond a border the signal is the hysteresis past, else NEARBY. */
    private fun fromNearby(rssi: Int) = when {
        rssi >= NEAR_BORDER_DBM + HYSTERESIS_DB -> Distance.NEAR
        rssi <= FAR_BORDER_DBM - HYSTERESIS_DB -> Distance.FAR
        else -> Distance.NEARBY
    }

    private fun plain(rssi: Int) = when {
        rssi >= NEAR_BORDER_DBM -> Distance.NEAR
        rssi < FAR_BORDER_DBM -> Distance.FAR
        else -> Distance.NEARBY
    }

    private companion object {
        const val NEAR_BORDER_DBM = -63
        const val FAR_BORDER_DBM = -80
        const val HYSTERESIS_DB = 4
    }
}
