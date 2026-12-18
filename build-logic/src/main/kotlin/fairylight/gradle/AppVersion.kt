package fairylight.gradle

/**
 * The app version, written X.Y.Z for releases and X.Y.Z-SNAPSHOT for builds between them.
 * The version code is major * 10000 + minor * 100 + patch, so minor and patch stay below 100.
 */
data class AppVersion(val major: Int, val minor: Int, val patch: Int, val isSnapshot: Boolean) {

    init {
        require(minor <= MAX_PART && patch <= MAX_PART) { "Minor and patch go up to $MAX_PART in $versionName, so version codes stay unique" }
        val code = major * 10_000L + minor * 100 + patch
        require(code in 1..MAX_VERSION_CODE) { "$versionName gives version code $code; Android needs 1 to $MAX_VERSION_CODE" }
    }

    val versionName: String get() = "$major.$minor.$patch" + if (isSnapshot) SNAPSHOT_SUFFIX else ""

    val versionCode: Int get() = major * 10_000 + minor * 100 + patch

    /** The next patch as a snapshot; past patch 99 the next minor, past minor 99 the next major. */
    fun nextSnapshot(): AppVersion = when {
        patch < MAX_PART -> AppVersion(major, minor, patch + 1, isSnapshot = true)
        minor < MAX_PART -> AppVersion(major, minor + 1, 0, isSnapshot = true)
        else -> AppVersion(major + 1, 0, 0, isSnapshot = true)
    }

    companion object {
        private const val MAX_PART = 99
        // The highest version code Google Play accepts.
        private const val MAX_VERSION_CODE = 2_100_000_000L
        private const val SNAPSHOT_SUFFIX = "-SNAPSHOT"
        private const val NUMBER = "(0|[1-9][0-9]{0,8})"
        private val FORMAT = Regex("$NUMBER\\.$NUMBER\\.$NUMBER($SNAPSHOT_SUFFIX)?")

        fun parse(text: String): AppVersion {
            val match = requireNotNull(FORMAT.matchEntire(text)) { "Version \"$text\" is not X.Y.Z or X.Y.Z$SNAPSHOT_SUFFIX" }
            val (major, minor, patch) = match.destructured
            return AppVersion(major.toInt(), minor.toInt(), patch.toInt(), isSnapshot = match.groupValues[4].isNotEmpty())
        }

        /** The version released after [lastReleaseTag] (vX.Y.Z); without an earlier release, [current]'s numbers. */
        fun releaseAfter(lastReleaseTag: String?, current: AppVersion, bump: Bump): AppVersion {
            if (lastReleaseTag == null) return current.copy(isSnapshot = false)
            val last = parse(lastReleaseTag.removePrefix("v"))
            require(lastReleaseTag.startsWith("v") && !last.isSnapshot) { "Release tag \"$lastReleaseTag\" is not vX.Y.Z" }
            return when (bump) {
                Bump.PATCH -> AppVersion(last.major, last.minor, last.patch + 1, isSnapshot = false)
                Bump.MINOR -> AppVersion(last.major, last.minor + 1, 0, isSnapshot = false)
                Bump.MAJOR -> AppVersion(last.major + 1, 0, 0, isSnapshot = false)
            }
        }
    }
}

enum class Bump {
    PATCH, MINOR, MAJOR;

    companion object {
        fun parse(name: String): Bump = entries.firstOrNull { it.name.lowercase() == name }
            ?: throw IllegalArgumentException("Bump \"$name\" is not one of ${entries.joinToString { it.name.lowercase() }}")
    }
}
