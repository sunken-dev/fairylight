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
    }
}
