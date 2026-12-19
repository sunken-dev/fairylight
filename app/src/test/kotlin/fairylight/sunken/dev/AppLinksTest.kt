package fairylight.sunken.dev

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Entrance links open Fairylight without a chooser or the browser only when Android can verify
 * them: the site must publish /.well-known/assetlinks.json naming this app and its release key,
 * the website workflow must ship that hidden folder, and the link's intent filter must ask for
 * verification (developer.android.com, "Verify Android App Links").
 */
@RunWith(AndroidJUnit4::class)
class AppLinksTest {
    private val repository = File("..").canonicalFile

    @Test
    fun the_site_names_this_app_and_its_release_key() {
        val statements = JSONArray(File(repository, "site/.well-known/assetlinks.json").readText())
        assertEquals(1, statements.length())
        val statement = statements.getJSONObject(0)
        assertEquals("delegate_permission/common.handle_all_urls", statement.getJSONArray("relation").getString(0))
        val target = statement.getJSONObject("target")
        assertEquals("android_app", target.getString("namespace"))
        assertEquals("fairylight.sunken.dev", target.getString("package_name"))
        val keys = target.getJSONArray("sha256_cert_fingerprints")
        assertEquals(listOf(RELEASE_KEY), List(keys.length()) { keys.getString(it) })
    }

    @Test
    fun the_website_workflow_ships_the_hidden_well_known_folder() {
        val workflow = File(repository, ".github/workflows/pages.yml").readText()
        assertTrue("upload-pages-artifact leaves out folders starting with a dot unless told otherwise", Regex("""include-hidden-files:\s*true""").containsMatchIn(workflow))
    }

    @Test
    fun entrance_links_ask_android_to_verify_them() {
        val manifest = File(repository, "app/src/main/AndroidManifest.xml").readText()
        val filter = Regex("""<intent-filter[^>]*>(?:(?!</intent-filter>).)*?android:host="fairylight\.sunken\.dev"(?:(?!</intent-filter>).)*?</intent-filter>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(manifest).single { "android.intent.action.VIEW" in it.value }.value
        assertTrue(filter, filter.startsWith("""<intent-filter android:autoVerify="true">"""))
    }

    private companion object {
        /** SHA-256 of the certificate the GitHub release APKs are signed with (Fairylight-0.1.0.apk). */
        const val RELEASE_KEY = "9D:BA:7E:DB:FA:09:1E:D0:66:B4:DF:63:8D:FF:A4:62:BC:00:07:F5:5F:23:4C:F0:B0:A2:48:3E:C2:32:20:85"
    }
}
