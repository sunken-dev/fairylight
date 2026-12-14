package fairylight.sunken.dev.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route : NavKey {
    @Serializable
    data object Welcome : Route

    @Serializable
    data object Setup : Route

    @Serializable
    data object Practice : Route

    @Serializable
    data object GuestHome : Route

    @Serializable
    data object TeamPractice : Route

    /** Warmer/colder towards the phone [peer] that called; [zone] is the fallback. */
    @Serializable
    data class FindPerson(val peer: Int, val zone: String?) : Route

    @Serializable
    data object Settings : Route

    @Serializable
    data object Scan : Route

    /** A code that arrived from outside the app (shared picture, chat message or opened link). */
    @Serializable
    data class ImportCode(val text: String) : Route

    @Serializable
    data object NewEvent : Route

    @Serializable
    data object Codes : Route

    @Serializable
    data object Debug : Route
}
