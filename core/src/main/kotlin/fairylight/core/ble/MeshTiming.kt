package fairylight.core.ble

/** Radio timing in one place (plan 3 Global Constraints; tune after field tests). */
object MeshTiming {
    const val PEER_TIMEOUT_MILLIS = 30_000L
    const val SCAN_RESTART_MILLIS = 25 * 60_000L
    const val SCAN_STARTS_PER_WINDOW = 4
    const val SCAN_WINDOW_MILLIS = 30_000L
    const val SYNC_COOLDOWN_MILLIS = 20_000L
    const val SYNC_MIN_GAP_MILLIS = 3_000L
    const val SYNC_ALERTS_PER_MINUTE = 60
    const val SYNC_OTHERS_PER_MINUTE = 300
    const val SYNC_BACKOFF_MIN_MILLIS = 5_000L
    const val SYNC_BACKOFF_MAX_MILLIS = 60_000L
    const val SYNC_RETRY_WITHOUT_NEWS_MIN_MILLIS = 60_000L
    const val SYNC_RETRY_WITHOUT_NEWS_MAX_MILLIS = 30 * 60_000L
    const val GATT_CONNECT_TIMEOUT_MILLIS = 8_000L
    const val SYNC_TIMEOUT_MILLIS = 15_000L
    const val ALERT_RELAY_MILLIS = 5 * 60_000L
    const val ADVERT_ALTERNATE_MILLIS = 2_000L
    const val REQUESTED_MTU = 247
    const val SYNC_MAX_IDS = 512
    const val SYNC_MAX_RESPONSE_BYTES = 16 * 1_024
}
