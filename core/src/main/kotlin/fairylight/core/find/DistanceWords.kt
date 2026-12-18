package fairylight.core.find

enum class Distance { NEAR, NEARBY, FAR }

/** Maps a smoothed signal strength to a distance word; a word only changes once the signal is past its border by the hysteresis. */
class DistanceWords {
    private var current: Distance? = null

    fun update(smoothedRssi: Int): Distance {
        val next = when (current) {
            Distance.NEAR -> if (smoothedRssi >= NEAR_BORDER_DBM - HYSTERESIS_DB) Distance.NEAR else plain(smoothedRssi)
            Distance.FAR -> if (smoothedRssi < FAR_BORDER_DBM + HYSTERESIS_DB) Distance.FAR else plain(smoothedRssi)
            Distance.NEARBY -> when {
                smoothedRssi >= NEAR_BORDER_DBM + HYSTERESIS_DB -> Distance.NEAR
                smoothedRssi < FAR_BORDER_DBM - HYSTERESIS_DB -> Distance.FAR
                else -> Distance.NEARBY
            }
            null -> plain(smoothedRssi)
        }
        current = next
        return next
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
