package fairylight.gradle

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Reads the version from the Gradle property fairylight.version (gradle.properties, or -P for
 * releases) as the extension fairylightVersion.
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
    }

    private companion object {
        const val PROPERTY = "fairylight.version"
    }
}
