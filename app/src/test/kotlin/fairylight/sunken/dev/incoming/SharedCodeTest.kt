package fairylight.sunken.dev.incoming

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import androidx.test.ext.junit.runners.AndroidJUnit4
import fairylight.sunken.dev.nfc.Ndef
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

    /** Delivered by the NFC stack, which alone may start the entry that reads NFC. */
    private fun Intent.byNfc(): Intent = setComponent(ComponentName("fairylight.sunken.dev", SharedCode.NFC_ENTRY))

    @Test
    fun reads_codes_handed_over_by_nfc_as_link_or_team_record() {
        val linkTap = Intent(android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED, Uri.parse(link)).byNfc()
        assertTrue(SharedCode.isIncoming(linkTap))
        assertEquals(link, SharedCode.fromText(linkTap))

        val teamCode = "FLT1:AQEAAAAB"
        val record = android.nfc.NdefRecord.createMime(fairylight.sunken.dev.nfc.Ndef.CODE_MIME_TYPE, teamCode.encodeToByteArray())
        val teamTap = Intent(android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED)
            .setType(fairylight.sunken.dev.nfc.Ndef.CODE_MIME_TYPE)
            .putExtra(android.nfc.NfcAdapter.EXTRA_NDEF_MESSAGES, arrayOf(android.nfc.NdefMessage(record)))
            .byNfc()
        assertEquals(teamCode, SharedCode.fromText(teamTap))
    }

    @Test
    fun an_nfc_read_sent_by_another_app_straight_to_fairylight_is_ignored() {
        val teamCode = "FLT1:AQEAAAAB"
        val spoofed = listOf(
            Intent(NfcAdapter.ACTION_NDEF_DISCOVERED).setType(Ndef.CODE_MIME_TYPE)
                .putExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, arrayOf(NdefMessage(Ndef.invite(teamCode)))),
            Intent(NfcAdapter.ACTION_NDEF_DISCOVERED, Uri.parse(link)),
        )
        for (sent in spoofed) {
            for (to in listOf(sent, Intent(sent).setComponent(ComponentName("fairylight.sunken.dev", "fairylight.sunken.dev.MainActivity")))) {
                assertFalse("$to", SharedCode.isIncoming(to))
                assertNull("$to", SharedCode.fromText(to))
            }
        }
    }

    /** As Android reads what this phone hands over: the type of the first record picks the app. */
    private fun tapOn(code: String): Intent {
        val message = NdefMessage(Ndef.invite(code))
        return Intent(NfcAdapter.ACTION_NDEF_DISCOVERED)
            .setType(message.records.first().toMimeType())
            .putExtra(NfcAdapter.EXTRA_NDEF_MESSAGES, arrayOf(message))
            .byNfc()
    }

    @Test
    fun the_guest_code_by_nfc_opens_fairylight_and_still_carries_the_link() {
        val message = NdefMessage(Ndef.invite(link))
        assertEquals(Ndef.CODE_MIME_TYPE, message.records[0].toMimeType())
        assertEquals("for readers that look for a link", Uri.parse(link), message.records[1].toUri())

        val tap = tapOn(link)
        assertTrue(SharedCode.isIncoming(tap))
        assertEquals(link, SharedCode.fromText(tap))
    }

    @Test
    fun the_team_code_by_nfc_is_only_fairylights_record() {
        val teamCode = "FLT1:AQEAAAAB"
        val message = NdefMessage(Ndef.invite(teamCode))
        assertEquals(Ndef.CODE_MIME_TYPE, message.records.single().toMimeType())
        assertEquals(teamCode, SharedCode.fromText(tapOn(teamCode)))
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
