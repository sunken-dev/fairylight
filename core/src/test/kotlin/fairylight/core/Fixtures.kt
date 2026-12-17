package fairylight.core

import java.util.HexFormat

/** Golden files under resources/fixtures: one "name value" per line; "#" starts a comment. */
object Fixtures {
    fun load(path: String): Map<String, String> {
        val resource = requireNotNull(Fixtures::class.java.getResource("/fixtures/$path")) { "No fixture $path" }
        return resource.readText().lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .associate { it.substringBefore(' ') to it.substringAfter(' ') }
    }

    fun hex(text: String): ByteArray = HexFormat.of().parseHex(text)

    fun hex(bytes: ByteArray): String = HexFormat.of().formatHex(bytes)
}
