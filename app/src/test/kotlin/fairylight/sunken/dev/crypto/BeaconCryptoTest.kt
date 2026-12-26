package fairylight.sunken.dev.crypto

import fairylight.core.BeaconReport
import fairylight.core.MessageId
import fairylight.core.ZoneId
import fairylight.core.event.BeaconCode
import fairylight.core.event.BeaconPrivateKeys
import fairylight.core.event.BeaconReportContent
import fairylight.core.event.BeaconSigning
import fairylight.core.team.TeamMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeaconCryptoTest {
    private val team = EventKeys.newEvent(eventInfo())
    private val beacons = TeamBeacons(team)
    private val beacon = beacons.newBeacon(ZoneId(1), atWall = 1_500)
    private val message = TeamMessage.AlertZone(MessageId(3), 1_500, ZoneId(1))

    @Test
    fun a_new_beacon_knows_its_event_and_its_own_zone() {
        assertEquals("Test party", beacon.setup.event.name)
        assertEquals(ZoneId(1), beacon.setup.zone)
        assertEquals("Main room", beacon.setup.zoneName)
        assertTrue(BeaconKeyring.isGenuine(beacon))
        assertNotEquals("every beacon has its own keys", beacon.keys, beacons.newBeacon(ZoneId(1), atWall = 1_500).keys)
    }

    @Test
    fun nothing_the_team_keeps_secret_is_in_a_beacons_code() {
        val stored = java.util.Base64.getUrlDecoder().decode(BeaconCode.encodeSecret(beacon).removePrefix("FLBS:")).toString(Charsets.ISO_8859_1)

        for (secret in listOf(team.teamKey, team.signingKey, team.wristPrivateKey)) {
            assertFalse(stored.contains(secret.toString(Charsets.ISO_8859_1)))
        }
    }

    @Test
    fun a_setup_changed_on_the_way_or_with_other_private_keys_is_not_genuine() {
        val other = BeaconKeyring.newKeys()

        assertFalse(BeaconKeyring.isGenuine(beacon.copy(setup = beacon.setup.copy(zone = ZoneId(0)))))
        assertFalse(BeaconKeyring.isGenuine(beacon.copy(setup = beacon.setup.copy(pass = ByteArray(64)))))
        assertFalse(BeaconKeyring.isGenuine(beacon.copy(keys = other)))
        assertFalse(BeaconKeyring.isGenuine(beacon.copy(keys = BeaconPrivateKeys(beacon.keys.public, other.signPrivate, other.sealPrivate))))
        assertFalse(BeaconKeyring.isGenuine(beacon.copy(setup = beacon.setup.copy(verifyKey = byteArrayOf(1)))))
    }

    @Test
    fun a_setup_sent_by_radio_opens_only_for_its_beacon() {
        val keys = BeaconKeyring.newKeys()
        val sent = beacons.setupMessage(keys.public, ZoneId(0), atWall = 1_600)

        val opened = BeaconKeyring.open(sent, keys)

        assertEquals(keys.public.id, sent.beaconId)
        assertEquals("Bar", opened?.setup?.zoneName)
        assertEquals(keys, opened?.keys)
        assertNull(BeaconKeyring.open(sent, BeaconKeyring.newKeys()))
    }

    @Test
    fun a_setup_signed_by_nobody_from_the_event_is_refused() {
        val keys = BeaconKeyring.newKeys()
        val stranger = TeamBeacons(EventKeys.newEvent(eventInfo()))
        val forged = stranger.setup(keys.public, ZoneId(0), atWall = 1_600).copy(verifyKey = beacon.setup.verifyKey, wristKey = beacon.setup.wristKey)

        assertFalse(BeaconKeyring.isGenuine(fairylight.core.event.Beacon(forged, keys)))
    }

    @Test
    fun only_the_team_reads_what_a_beacon_reports() {
        val report = BeaconReporter(beacon).report(message, shortLived = false)

        assertEquals(beacon.keys.public to message, beacons.open(report))
        assertNull(TeamBeacons(EventKeys.newEvent(eventInfo())).open(report))
        assertNull(beacons.open(BeaconReport(false, byteArrayOf(1, 2, 3))))
    }

    @Test
    fun a_report_without_the_events_pass_or_signed_by_another_key_is_refused() {
        val stranger = TeamBeacons(EventKeys.newEvent(eventInfo())).newBeacon(ZoneId(1), atWall = 1_500)
        val withoutPass = stranger.copy(setup = stranger.setup.copy(wristKey = beacon.setup.wristKey))
        val borrowedPass = withoutPass.copy(setup = withoutPass.setup.copy(beacon = beacon.keys.public, pass = beacon.setup.pass))

        assertNull(beacons.open(BeaconReporter(withoutPass).report(message, shortLived = false)))
        assertNull(beacons.open(BeaconReporter(borrowedPass).report(message, shortLived = false)))
    }

    @Test
    fun a_new_team_code_version_keeps_the_beacons() {
        val newer = TeamBeacons(EventKeys.nextTeamVersion(team))

        assertEquals(message, newer.open(BeaconReporter(beacon).report(message, shortLived = true))?.second)
    }
}
