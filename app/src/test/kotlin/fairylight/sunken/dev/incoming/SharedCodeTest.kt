package fairylight.sunken.dev.incoming

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedCodeTest {
    private val link = "https://fairylight.sunken.dev/e#AQEAAAAB"

    @Test
    fun finds_the_link_in_shared_chat_text() {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Code for tonight:\n$link")
        assertTrue(SharedCode.isIncoming(intent))
        assertEquals(link, SharedCode.fromText(intent))
    }

    @Test
    fun reads_codes_handed_over_by_nfc_as_link_or_team_record() {
        val linkTap = Intent(android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED, Uri.parse(link))
        assertTrue(SharedCode.isIncoming(linkTap))
        assertEquals(link, SharedCode.fromText(linkTap))

        val teamCode = "FLT1:AQEAAAAB"
        val record = android.nfc.NdefRecord.createMime(fairylight.sunken.dev.nfc.Ndef.TEAM_CODE_MIME_TYPE, teamCode.encodeToByteArray())
        val teamTap = Intent(android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED)
            .setType(fairylight.sunken.dev.nfc.Ndef.TEAM_CODE_MIME_TYPE)
            .putExtra(android.nfc.NfcAdapter.EXTRA_NDEF_MESSAGES, arrayOf(android.nfc.NdefMessage(record)))
        assertEquals(teamCode, SharedCode.fromText(teamTap))
    }

    @Test
    fun finds_the_link_when_it_is_opened() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link))
        assertEquals(link, SharedCode.fromText(intent))
    }

    @Test
    fun picture_shares_carry_their_image_and_caption() {
        val image = Uri.parse("content://chat/image.jpg")
        val intent = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, image)
        assertEquals(image, SharedCode.imageUri(intent))
        assertNull(SharedCode.fromText(intent))
    }

    @Test
    fun launcher_starts_and_foreign_text_are_not_codes() {
        assertFalse(SharedCode.isIncoming(Intent(Intent.ACTION_MAIN)))
        val other = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "hello https://example.com")
        assertNull(SharedCode.fromText(other))
    }
}
