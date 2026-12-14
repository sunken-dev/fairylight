package fairylight.sunken.dev.profile

import fairylight.core.team.TeamMessage

/**
 * How this person appears to the awareness team: any name or nickname (it does not have to be
 * the real one) and optional pronouns. Kept in Settings so it is entered once.
 */
data class UserProfile(val name: String, val pronouns: String?) {
    /** "Kim (they/them)" or just "Kim". */
    val display: String get() = if (pronouns.isNullOrBlank()) name else "$name ($pronouns)"

    companion object {
        const val MAX_NAME_LENGTH = 20
        const val MAX_PRONOUNS_LENGTH = 16

        fun validName(name: String): Boolean = name.trim().length in 1..MAX_NAME_LENGTH

        init {
            check(MAX_NAME_LENGTH + MAX_PRONOUNS_LENGTH + 3 <= TeamMessage.MAX_NAME_LENGTH)
        }
    }
}

/** Whether the stored profile has been read yet, so the app does not ask before it knows. */
sealed interface ProfileState {
    data object Loading : ProfileState

    data class Loaded(val profile: UserProfile?) : ProfileState
}
