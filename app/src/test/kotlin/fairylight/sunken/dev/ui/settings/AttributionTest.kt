package fairylight.sunken.dev.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.ui.theme.FairylightTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AttributionTest {
    @get:Rule
    val rule = createComposeRule()

    private val resources = ApplicationProvider.getApplicationContext<android.content.Context>().resources
    private val software = readThirdPartySoftware(resources)

    @Test
    fun every_library_built_in_is_listed_with_its_version_and_license() {
        val details = software.components.mapNotNull { it.detail }

        listOf("com.google.crypto.tink:tink-android ", "com.google.zxing:core ", "com.google.mlkit:barcode-scanning ", "androidx.compose.ui:ui ", "org.jetbrains.kotlin:kotlin-stdlib ")
            .forEach { library -> assertTrue(library, details.any { it.startsWith(library) && it.length > library.length }) }
        assertTrue(software.components.filter { it.licenses.isEmpty() }.toString(), software.components.all { it.licenses.isNotEmpty() })
    }

    @Test
    fun every_license_can_be_read_in_the_app_or_on_a_secure_page() {
        software.licenses.forEach { license ->
            if (license.textAsset != null) assertNotNull(license.name, readLicense(resources, license.id)) else assertTrue(license.toString(), license.url.orEmpty().startsWith("https://"))
        }
        assertEquals(
            listOf("Android Software Development Kit License", "Apache License 2.0", "BSD 3-Clause License", "MIT License", "ML Kit Terms of Service", "Unicode License V3"),
            software.licenses.map { it.name },
        )
    }

    @Test
    fun license_texts_flow_as_paragraphs_with_their_list_items() {
        assertEquals(listOf("One two", "* three four", "* five", "six"), paragraphs("  One\ntwo\n  * three\n  four\n* five\n\n\nsix\n"))
    }

    @Test
    fun the_page_names_the_people_and_opens_a_license() {
        val opened = mutableListOf<String>()
        rule.setContent { FairylightTheme { AttributionScreen(software, onBack = {}, onLicense = { opened += it.id }) } }

        rule.onNodeWithText("Dominik Moser").assertIsDisplayed()
        rule.onNodeWithText("Software Engineer").assertIsDisplayed()
        rule.onNodeWithText("Vesna Fülle").assertIsDisplayed()
        rule.onNodeWithText("Quality Engineer").assertIsDisplayed()
        val license = hasText("MIT License") and hasClickAction()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(license)
        rule.onNode(license).performScrollTo().performClick()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("ZXing Core"))

        assertEquals(listOf("MIT"), opened)
    }
}
