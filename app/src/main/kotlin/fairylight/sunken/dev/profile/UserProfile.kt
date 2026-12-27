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
        const val MAX_NAME_LENGTH = 15

        /** Room for the longest pronouns to pick. */
        const val MAX_PRONOUNS_LENGTH = 16
        const val MAX_OWN_PRONOUNS_LENGTH = 10

        private val notInNames = Regex("[^\\p{L}\\p{M}\\p{Nd} '’.-]")

        /** [text] without what no name has: only letters of any script with their marks, digits, spaces, apostrophes, hyphens and full stops stay. */
        fun onlyNameCharacters(text: String): String = text.replace(notInNames, "")

        /** Whether [name] can be set: at most [MAX_NAME_LENGTH] name characters, one of them a letter. */
        fun validName(name: String): Boolean =
            name.trim().length <= MAX_NAME_LENGTH && name.any(Char::isLetter) && !notInNames.containsMatchIn(name)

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
