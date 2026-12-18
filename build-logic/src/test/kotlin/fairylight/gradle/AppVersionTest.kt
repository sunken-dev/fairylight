package fairylight.gradle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AppVersionTest {

    @Test
    fun `a snapshot keeps its name and counts as a snapshot`() {
        val version = AppVersion.parse("0.2.0-SNAPSHOT")

        assertEquals("0.2.0-SNAPSHOT", version.versionName)
        assertTrue(version.isSnapshot)
    }

    @Test
    fun `the version code combines major, minor and patch`() {
        val version = AppVersion.parse("1.2.3")

        assertEquals(10203, version.versionCode)
    }

    @Test
    fun `a snapshot has the version code of its release`() {
        val snapshot = AppVersion.parse("0.2.0-SNAPSHOT")

        assertEquals(AppVersion.parse("0.2.0").versionCode, snapshot.versionCode)
    }

    @Test
    fun `malformed versions are rejected with the expected format`() {
        listOf("", "0.2", "0.2.0.1", "v0.2.0", "0.2.0-beta", "0.2.0-snapshot", "01.2.0", "0.2.x", " 0.2.0").forEach { text ->
            val error = assertFailsWith<IllegalArgumentException>(text) { AppVersion.parse(text) }

            assertTrue("X.Y.Z" in error.message.orEmpty(), error.message)
        }
    }

    @Test
    fun `minor and patch above 99 are rejected, as they would share version codes`() {
        listOf("0.100.0", "0.1.100").forEach { text ->
            assertFailsWith<IllegalArgumentException>(text) { AppVersion.parse(text) }
        }
    }

    @Test
    fun `0_0_0 is rejected, as Android needs a positive version code`() {
        assertFailsWith<IllegalArgumentException> { AppVersion.parse("0.0.0") }
    }

    @Test
    fun `a version code above what Google Play accepts is rejected`() {
        listOf("210000.0.1", "999999999.0.0").forEach { text ->
            assertFailsWith<IllegalArgumentException>(text) { AppVersion.parse(text) }
        }
    }

    @Test
    fun `a minor release after v0_1_0 is 0_2_0`() {
        val release = AppVersion.releaseAfter("v0.1.0", AppVersion.parse("0.2.0-SNAPSHOT"), Bump.MINOR)

        assertEquals("0.2.0", release.versionName)
    }

    @Test
    fun `each bump raises its part and resets the smaller ones`() {
        val snapshot = AppVersion.parse("1.4.8-SNAPSHOT")

        assertEquals("1.4.8", AppVersion.releaseAfter("v1.4.7", snapshot, Bump.PATCH).versionName)
        assertEquals("1.5.0", AppVersion.releaseAfter("v1.4.7", snapshot, Bump.MINOR).versionName)
        assertEquals("2.0.0", AppVersion.releaseAfter("v1.4.7", snapshot, Bump.MAJOR).versionName)
    }

    @Test
    fun `without an earlier release the snapshot's numbers are released`() {
        val release = AppVersion.releaseAfter(null, AppVersion.parse("0.2.0-SNAPSHOT"), Bump.MAJOR)

        assertEquals("0.2.0", release.versionName)
    }

    @Test
    fun `a release tag that is not vX_Y_Z is rejected`() {
        listOf("0.1.0", "v0.1", "v0.1.0-SNAPSHOT").forEach { tag ->
            assertFailsWith<IllegalArgumentException>(tag) {
                AppVersion.releaseAfter(tag, AppVersion.parse("0.2.0-SNAPSHOT"), Bump.MINOR)
            }
        }
    }

    @Test
    fun `the next snapshot follows the release with the next patch`() {
        val next = AppVersion.parse("0.2.0").nextSnapshot()

        assertEquals("0.2.1-SNAPSHOT", next.versionName)
    }

    @Test
    fun `after patch 99 the next snapshot moves to the next minor`() {
        val next = AppVersion.parse("0.2.99").nextSnapshot()

        assertEquals("0.3.0-SNAPSHOT", next.versionName)
    }

    @Test
    fun `after minor and patch 99 the next snapshot moves to the next major`() {
        val next = AppVersion.parse("1.99.99").nextSnapshot()

        assertEquals("2.0.0-SNAPSHOT", next.versionName)
    }

    @Test
    fun `bumps are read from their lower-case names`() {
        assertEquals(listOf(Bump.PATCH, Bump.MINOR, Bump.MAJOR), listOf("patch", "minor", "major").map(Bump::parse))
    }

    @Test
    fun `an unknown bump names the valid ones`() {
        val error = assertFailsWith<IllegalArgumentException> { Bump.parse("huge") }

        assertTrue("patch, minor, major" in error.message.orEmpty(), error.message)
    }
}
