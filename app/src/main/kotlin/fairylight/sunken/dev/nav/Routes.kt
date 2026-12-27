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

    /** Warmer/colder towards the phone that sent the alert [alertId]. */
    @Serializable
    data class FindPerson(val alertId: Long) : Route

    @Serializable
    data object Settings : Route

    /** Settings of the phone itself: sound, battery, Wi-Fi, setup, language. */
    @Serializable
    data object ThisPhone : Route

    /** The tours, the event history and the app itself. */
    @Serializable
    data object HelpAndApp : Route

    /** Who makes the app and what it is built with. */
    @Serializable
    data object Attribution : Route

    /** The text of one license shipped with the app. */
    @Serializable
    data class LicenseText(val id: String) : Route

    /** Everything this phone received for tonight's event. */
    @Serializable
    data object EventHistory : Route

    /** Team: how alerts ring (sound, volume, silent mode). */
    @Serializable
    data object AlertSettings : Route

    @Serializable
    data object Scan : Route

    /**
     * A code that arrived from outside the app (shared picture, chat message or opened link). The
     * route only names the request: the code, possibly a team code with secret keys, stays out of the saved back stack.
     */
    @Serializable
    data class ImportCode(val id: Long) : Route

    @Serializable
    data object NewEvent : Route

    @Serializable
    data object Codes : Route

    @Serializable
    data object Debug : Route

    /** Team: set up a beacon, by a code shown here or the one on the beacon. */
    @Serializable
    data object SetUpBeacon : Route

    /** A phone without an event becomes a beacon. */
    @Serializable
    data object BecomeBeacon : Route

    /** Team: who hears whom among beacons and team phones. */
    @Serializable
    data object Network : Route
}
