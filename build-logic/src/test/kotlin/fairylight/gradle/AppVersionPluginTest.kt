package fairylight.gradle

import org.gradle.testkit.runner.GradleRunner
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class AppVersionPluginTest {

    @TempDir
    lateinit var projectDir: File

    private fun project(version: String): GradleRunner {
        projectDir.resolve("settings.gradle.kts").writeText("")
        projectDir.resolve("gradle.properties").writeText("fairylight.version=$version\n")
        projectDir.resolve("build.gradle.kts").writeText("plugins { id(\"fairylight.app-version\") }\n")
        return GradleRunner.create().withProjectDir(projectDir).withPluginClasspath()
    }

    private fun printedLines(output: String) = output.lines().filter { it.startsWith("version=") || it.startsWith("next_snapshot=") }

    @Test
    fun `releaseVersion prints the bumped release and the snapshot after it`() {
        val runner = project("0.2.0-SNAPSHOT").withArguments("-q", "releaseVersion", "-Pbump=minor", "-PlastReleaseTag=v0.1.0")

        val result = runner.build()

        assertEquals(listOf("version=0.2.0", "next_snapshot=0.2.1-SNAPSHOT"), printedLines(result.output))
    }

    @Test
    fun `an empty last release tag releases the snapshot's numbers`() {
        val runner = project("0.2.0-SNAPSHOT").withArguments("-q", "releaseVersion", "-Pbump=major", "-PlastReleaseTag=")

        val result = runner.build()

        assertEquals(listOf("version=0.2.0", "next_snapshot=0.2.1-SNAPSHOT"), printedLines(result.output))
    }

    @Test
    fun `a malformed version stops the build and names the property`() {
        val runner = project("0.2").withArguments("help")

        val result = runner.buildAndFail()

        assertContains(result.output, "Invalid fairylight.version: Version \"0.2\" is not X.Y.Z or X.Y.Z-SNAPSHOT")
    }
}
