package fairylight.sunken.dev.crypto

import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.Key
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.PublicKeySign
import com.google.crypto.tink.PublicKeyVerify
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HpkePrivateKey
import com.google.crypto.tink.hybrid.HpkePublicKey
import com.google.crypto.tink.signature.Ed25519PrivateKey
import com.google.crypto.tink.signature.Ed25519PublicKey
import com.google.crypto.tink.signature.PredefinedSignatureParameters
import com.google.crypto.tink.util.Bytes
import com.google.crypto.tink.util.SecretBytes
import fairylight.core.BeaconReport
import fairylight.core.BeaconSetupMessage
import fairylight.core.EventId
import fairylight.core.ZoneId
import fairylight.core.event.Beacon
import fairylight.core.event.BeaconKeys
import fairylight.core.event.BeaconPrivateKeys
import fairylight.core.event.BeaconReportContent
import fairylight.core.event.BeaconSetup
import fairylight.core.event.BeaconSigning
import fairylight.core.event.TeamCode
import fairylight.core.team.TeamCodec
import fairylight.core.team.TeamMessage
import java.nio.ByteBuffer
import java.security.GeneralSecurityException

/** The beacon's side of its keys (plan: "Beacons and network map"): a beacon never holds a key of the team. */
object BeaconKeyring {
    /** Raw X25519 with HKDF-SHA256 and AES-128-GCM (RFC 9180), as other hardware speaks it too. */
    private val sealing: HpkeParameters = HpkeParameters.builder()
        .setVariant(HpkeParameters.Variant.NO_PREFIX)
        .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
        .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
        .setAeadId(HpkeParameters.AeadId.AES_128_GCM)
        .build()

    fun newKeys(): BeaconPrivateKeys {
        val sign = KeysetHandle.generateNew(PredefinedSignatureParameters.ED25519WithRawOutput, EventKeys.config).primary.key as Ed25519PrivateKey
        val seal = KeysetHandle.generateNew(sealing, EventKeys.config).primary.key as HpkePrivateKey
        return BeaconPrivateKeys(
            BeaconKeys(sign.publicKey.publicKeyBytes.toByteArray(), seal.publicKey.publicKeyBytes.toByteArray()),
            signPrivate = sign.privateKeyBytes.toByteArray(InsecureSecretKeyAccess.get()),
            sealPrivate = seal.privateKeyBytes.toByteArray(InsecureSecretKeyAccess.get()),
        )
    }

    /**
     * Whether a team phone of the event in the setup made it, for exactly these keys. A beacon that
     * knows its event already must also compare the event's keys with those it has.
     */
    fun isGenuine(beacon: Beacon): Boolean = try {
        val setup = beacon.setup
        signer(beacon.keys)
        opener(beacon.keys)
        EventKeys.public(setup.wristKey).getPrimitive(EventKeys.config, HybridEncrypt::class.java)
        val event = EventKeys.public(setup.verifyKey).getPrimitive(EventKeys.config, PublicKeyVerify::class.java)
        event.verify(setup.pass, BeaconSigning.pass(setup.eventId, setup.beacon))
        event.verify(setup.signature, setup.signedBytes())
        setup.beacon == beacon.keys.public
    } catch (_: GeneralSecurityException) {
        false
    }

    /** The setup in [message] for the beacon with [keys]; null when it is for another one or not [isGenuine]. */
    fun open(message: BeaconSetupMessage, keys: BeaconPrivateKeys): Beacon? = try {
        val plain = opener(keys).decrypt(message.ciphertext, setupContext(keys.public))
        BeaconSetup.decode(plain)?.let { Beacon(it, keys) }?.takeIf(::isGenuine)
    } catch (_: GeneralSecurityException) {
        null
    }

    /** Whether something can be sealed to [keys]: any 64 bytes read as a beacon code, but not all are keys. */
    fun isUsable(keys: BeaconKeys): Boolean = try {
        verifier(keys)
        sealer(keys).encrypt(ByteArray(0), setupContext(keys))
        true
    } catch (_: GeneralSecurityException) {
        false
    }

    internal fun signer(keys: BeaconPrivateKeys): PublicKeySign =
        handle(Ed25519PrivateKey.create(verifyKey(keys.public), secret(keys.signPrivate))).getPrimitive(EventKeys.config, PublicKeySign::class.java)

    internal fun verifier(keys: BeaconKeys): PublicKeyVerify = handle(verifyKey(keys)).getPrimitive(EventKeys.config, PublicKeyVerify::class.java)

    internal fun sealer(keys: BeaconKeys): HybridEncrypt = handle(sealKey(keys)).getPrimitive(EventKeys.config, HybridEncrypt::class.java)

    private fun opener(keys: BeaconPrivateKeys): HybridDecrypt =
        handle(HpkePrivateKey.create(sealKey(keys.public), secret(keys.sealPrivate))).getPrimitive(EventKeys.config, HybridDecrypt::class.java)

    private fun verifyKey(keys: BeaconKeys) = Ed25519PublicKey.create(Bytes.copyFrom(keys.signKey))

    private fun sealKey(keys: BeaconKeys) = HpkePublicKey.create(sealing, Bytes.copyFrom(keys.sealKey), null)

    private fun secret(bytes: ByteArray) = SecretBytes.copyFrom(bytes, InsecureSecretKeyAccess.get())

    private fun handle(key: Key): KeysetHandle = KeysetHandle.newBuilder().addEntry(KeysetHandle.importKey(key).withRandomId().makePrimary()).build()
}

/** A team phone's side: sets beacons up and reads what they report. */
class TeamBeacons(private val team: TeamCode) {
    private val entrance = EventKeys.entranceFor(team)
    private val sign: PublicKeySign = EventKeys.secret(team.signingKey).getPrimitive(EventKeys.config, PublicKeySign::class.java)
    private val verify: PublicKeyVerify = EventKeys.public(entrance.verifyKey).getPrimitive(EventKeys.config, PublicKeyVerify::class.java)
    private val open: HybridDecrypt = EventKeys.secret(team.wristPrivateKey).getPrimitive(EventKeys.config, HybridDecrypt::class.java)

    /** Puts [beacon] into [zone], which must be one of the event's, from [atWall] on. */
    fun setup(beacon: BeaconKeys, zone: ZoneId, atWall: Long): BeaconSetup {
        val event = team.event
        val unsigned = BeaconSetup(
            event.eventId, event.name, event.expiresAtMillis, event.heartbeatMinutes, zone, event.zones[zone.value], atWall,
            entrance.verifyKey, entrance.wristKey, beacon, pass = sign.sign(BeaconSigning.pass(event.eventId, beacon)), signature = ByteArray(BeaconKeys.SIGNATURE_BYTES),
        )
        return unsigned.copy(signature = sign.sign(unsigned.signedBytes()))
    }

    /** Everything a phone needs to become a beacon, with keys of its own. */
    fun newBeacon(zone: ZoneId, atWall: Long): Beacon = BeaconKeyring.newKeys().let { Beacon(setup(it.public, zone, atWall), it) }

    /** [setup], to travel by radio: only [beacon] can read it. */
    fun setupMessage(beacon: BeaconKeys, zone: ZoneId, atWall: Long): BeaconSetupMessage =
        BeaconSetupMessage(beacon.id, BeaconKeyring.sealer(beacon).encrypt(setup(beacon, zone, atWall).encode(), setupContext(beacon)))

    /** Which beacon reports what; null unless it is one of this event's beacons and says so itself. */
    fun open(report: BeaconReport): Pair<BeaconKeys, TeamMessage>? = try {
        val eventId = team.event.eventId
        BeaconReportContent.decode(open.decrypt(report.ciphertext, reportContext(eventId)))?.let { content ->
            verify.verify(content.pass, BeaconSigning.pass(eventId, content.beacon))
            BeaconKeyring.verifier(content.beacon).verify(content.signature, BeaconSigning.report(eventId, content.message))
            TeamCodec.decode(content.message)?.let { content.beacon to it }
        }
    } catch (_: GeneralSecurityException) {
        null
    }
}

/** Seals and signs what a beacon tells the team; the beacon itself cannot read other beacons' reports. */
class BeaconReporter(private val beacon: Beacon) {
    private val sign = BeaconKeyring.signer(beacon.keys)
    private val seal: HybridEncrypt = EventKeys.public(beacon.setup.wristKey).getPrimitive(EventKeys.config, HybridEncrypt::class.java)

    fun report(message: TeamMessage, shortLived: Boolean): BeaconReport {
        val setup = beacon.setup
        val plain = TeamCodec.encode(message)
        val content = BeaconReportContent(setup.beacon, setup.pass, sign.sign(BeaconSigning.report(setup.eventId, plain)), plain)
        return BeaconReport(shortLived, seal.encrypt(content.encode(), reportContext(setup.eventId)))
    }
}

private fun setupContext(beacon: BeaconKeys): ByteArray = ByteBuffer.allocate(12).put("FLBS".encodeToByteArray()).putLong(beacon.id).array()

private fun reportContext(eventId: EventId): ByteArray = ByteBuffer.allocate(8).put("FLBT".encodeToByteArray()).putInt(eventId.value).array()
