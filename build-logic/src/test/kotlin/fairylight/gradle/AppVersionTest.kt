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
}
