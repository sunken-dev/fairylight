package fairylight.sunken.dev.nfc

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.nfc.NfcAdapter
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android 17 hands NFC reads to an app targeting it only through an activity guarded by
 * DISPATCH_NFC_MESSAGE, which only the system's NFC stack holds (developer.android.com, NFC basics).
 */
@RunWith(AndroidJUnit4::class)
class NfcDispatchTest {
    private val packageManager = ApplicationProvider.getApplicationContext<android.content.Context>().packageManager
    private val link = "https://fairylight.sunken.dev/e#AQEAAAAB"

    private fun only(intent: Intent): ActivityInfo {
        val found = packageManager.queryIntentActivities(intent, 0)
        assertEquals("one activity for $intent: $found", 1, found.size)
        return found.single().activityInfo
    }

    private val ActivityInfo.opens: String get() = targetActivity ?: name

    @Test
    fun codes_read_by_nfc_open_fairylight_only_when_the_nfc_stack_delivers_them() {
        val reads = listOf(
            Intent(NfcAdapter.ACTION_NDEF_DISCOVERED).setType(Ndef.CODE_MIME_TYPE),
            Intent(NfcAdapter.ACTION_NDEF_DISCOVERED, Uri.parse(link)),
        )
        for (read in reads) {
            val activity = only(read)
            assertEquals(MainActivity::class.java.name, activity.opens)
            assertEquals("the entry SharedCode reads NFC through", fairylight.sunken.dev.incoming.SharedCode.NFC_ENTRY, activity.name)
            assertEquals("$read", "android.permission.DISPATCH_NFC_MESSAGE", activity.permission)
            assertTrue("the NFC stack, another app, may start it: $read", activity.exported)
        }
    }

    @Test
    fun the_launcher_shares_and_opened_links_need_no_permission() {
        val starts = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage("fairylight.sunken.dev"),
            Intent(Intent.ACTION_SEND).setType("text/plain"),
            Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE),
        )
        for (start in starts) {
            val activity = only(start)
            assertEquals(MainActivity::class.java.name, activity.opens)
            assertNull("$start", activity.permission)
        }
    }
}
