package fairylight.gradle

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Reads the version from the Gradle property fairylight.version (gradle.properties, or -P for
 * releases) as the extension fairylightVersion, and registers releaseVersion for the release
 * workflow: with -Pbump=patch|minor|major and -PlastReleaseTag=vX.Y.Z (empty when there is none)
 * it prints version=X.Y.Z and next_snapshot=<the snapshot after it>.
 */
class AppVersionPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val text = project.providers.gradleProperty(PROPERTY).orNull
            ?: throw GradleException("No $PROPERTY: set it in gradle.properties, e.g. $PROPERTY=0.2.0-SNAPSHOT")
        val version = try {
            AppVersion.parse(text)
        } catch (e: IllegalArgumentException) {
            throw GradleException("Invalid $PROPERTY: ${e.message}", e)
        }
        project.extensions.add(AppVersion::class.java, "fairylightVersion", version)

        val bump = project.providers.gradleProperty("bump")
        val lastReleaseTag = project.providers.gradleProperty("lastReleaseTag")
        project.tasks.register("releaseVersion") {
            description = "Prints the next release version and the snapshot after it."
            doLast {
                val bumpName = bump.orNull ?: throw GradleException("releaseVersion needs -Pbump=patch|minor|major")
                val release = AppVersion.releaseAfter(lastReleaseTag.orNull?.ifEmpty { null }, version, Bump.parse(bumpName))
                println("version=${release.versionName}")
                println("next_snapshot=${release.nextSnapshot().versionName}")
            }
        }
    }

    private companion object {
        const val PROPERTY = "fairylight.version"
    }
}
