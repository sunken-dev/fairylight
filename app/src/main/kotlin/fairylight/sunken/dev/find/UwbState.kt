package fairylight.sunken.dev.find

/** What the UWB ranging to the followed phone currently offers. */
sealed interface UwbState {
    data object Unavailable : UwbState

    data object Busy : UwbState

    data class Ranging(val metres: Float?, val azimuthDegrees: Float?) : UwbState
}
