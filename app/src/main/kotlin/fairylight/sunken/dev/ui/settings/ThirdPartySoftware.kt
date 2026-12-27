package fairylight.sunken.dev.ui.settings

import android.content.res.Resources
import fairylight.sunken.dev.R
import java.io.IOException
import org.json.JSONObject

/** Something not made for this app but shipped with it. [detail] tells which exactly: its coordinates and version. */
data class Component(val name: String, val detail: String?, val licenses: List<String>)

/** Terms some [Component]s come under: with a [textAsset] in the app, or else to be read at [url]. */
data class License(val id: String, val name: String, val textAsset: String?, val url: String?)

data class ThirdPartySoftware(val components: List<Component>, val licenses: List<License>) {
    fun namesOf(component: Component): String = component.licenses.joinToString { id -> licenses.first { it.id == id }.name }
}

private val shippedTexts = listOf(
    License("Apache-2.0", "Apache License 2.0", "licenses/Apache-2.0.txt", url = null),
    License("BSD-3-Clause", "BSD 3-Clause License", "licenses/BSD-3-Clause.txt", url = null),
    License("MIT", "MIT License", "licenses/MIT.txt", url = null),
    License("Unicode-3.0", "Unicode License V3", "emoji/LICENSE-unicode.txt", url = null),
)

/** What is copied into the app instead of being built in as a library. */
private val copied = listOf(
    Component("Material Symbols and Material Icons", detail = null, listOf("Apache-2.0")),
    Component("Unicode CLDR emoji names", detail = null, listOf("Unicode-3.0")),
)

/** [libraries] is the list the build writes of the libraries in this very app (see aboutLibraries in build.gradle.kts). */
internal fun thirdPartySoftware(libraries: String): ThirdPartySoftware {
    val root = JSONObject(libraries)
    val built = root.getJSONArray("libraries").let { all -> List(all.length(), all::getJSONObject) }.map { library ->
        val ids = library.getJSONArray("licenses")
        Component(
            name = library.getString("name"),
            detail = library.getString("uniqueId") + " " + library.getString("artifactVersion"),
            licenses = List(ids.length(), ids::getString),
        )
    }
    val named = root.getJSONObject("licenses")
    val linked = named.keys().asSequence().filter { id -> shippedTexts.none { it.id == id } }.map { id ->
        named.getJSONObject(id).let { License(id, it.getString("name"), textAsset = null, it.optString("url").ifEmpty { null }) }
    }
    val components = (built + copied).sortedBy { it.name.lowercase() }
    val used = components.flatMapTo(HashSet()) { it.licenses }
    return ThirdPartySoftware(components, (shippedTexts + linked).filter { it.id in used }.sortedBy { it.name.lowercase() })
}

internal fun readThirdPartySoftware(resources: Resources): ThirdPartySoftware =
    thirdPartySoftware(resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { it.readText() })

/** The paragraphs of the license [id] in the app; null for an unknown one. */
internal fun readLicense(resources: Resources, id: String): Pair<String, List<String>>? {
    val license = shippedTexts.firstOrNull { it.id == id } ?: return null
    val asset = license.textAsset ?: return null
    return try {
        license.name to paragraphs(resources.assets.open(asset).bufferedReader().use { it.readText() })
    } catch (_: IOException) {
        null
    }
}

/** License texts are wrapped at a fixed width; joined to paragraphs they fit any screen. A list item starts a new one. */
internal fun paragraphs(text: String): List<String> = text.lines().fold(mutableListOf("")) { done, raw ->
    val line = raw.trim()
    when {
        line.isEmpty() -> done += ""
        line.startsWith("* ") || done.last().isEmpty() -> done += line
        else -> done[done.lastIndex] = done.last() + " " + line
    }
    done
}.filter { it.isNotEmpty() }
