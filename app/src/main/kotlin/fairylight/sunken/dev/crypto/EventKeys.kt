package fairylight.sunken.dev.crypto

import com.google.crypto.tink.Aead
import com.google.crypto.tink.Configuration
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.PublicKeySign
import com.google.crypto.tink.PublicKeyVerify
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.config.TinkConfig2026
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.hybrid.PredefinedHybridParameters
import com.google.crypto.tink.signature.PredefinedSignatureParameters
import fairylight.core.event.EntranceCode
import fairylight.core.event.EventInfo
import fairylight.core.event.TeamCode
import java.security.GeneralSecurityException

/**
 * Creates and derives the keys of an event (plan: "Event setup and security"):
 * a team key for team messages, a signing key for replies and public alerts, and a key
 * pair for sealing wrist numbers. Keysets travel as serialised Tink keysets.
 */
object EventKeys {
    /** Tink's fixed 2026 primitive set; avoids the deprecated global registry. */
    internal val config: Configuration = TinkConfig2026.get()

    fun newEvent(info: EventInfo): TeamCode = TeamCode(
        event = info,
        teamKey = newTeamKey(),
        signingKey = serialize(KeysetHandle.generateNew(PredefinedSignatureParameters.ED25519WithRawOutput, config)),
        wristPrivateKey = serialize(KeysetHandle.generateNew(PredefinedHybridParameters.HPKE_X25519_HKDF_SHA256_AES_128_GCM, config)),
    )

    /** A lost team phone: new team key and version, same signing and wrist keys (guests can't rescan). */
    fun nextTeamVersion(current: TeamCode): TeamCode = TeamCode(
        event = current.event.copy(version = current.event.version + 1),
        teamKey = newTeamKey(),
        signingKey = current.signingKey,
        wristPrivateKey = current.wristPrivateKey,
    )

    fun entranceFor(team: TeamCode): EntranceCode = EntranceCode(
        event = team.event.forGuests(),
        verifyKey = TinkProtoKeysetFormat.serializeKeysetWithoutSecret(secret(team.signingKey).publicKeysetHandle, config),
        wristKey = TinkProtoKeysetFormat.serializeKeysetWithoutSecret(secret(team.wristPrivateKey).publicKeysetHandle, config),
    )

    /** True when every key builds the primitive it is meant for; QR codes can carry anything. */
    fun isUsable(code: EntranceCode): Boolean = usable {
        public(code.verifyKey).getPrimitive(config, PublicKeyVerify::class.java)
        public(code.wristKey).getPrimitive(config, HybridEncrypt::class.java)
    }

    fun isUsable(code: TeamCode): Boolean = usable {
        secret(code.teamKey).getPrimitive(config, Aead::class.java)
        secret(code.signingKey).getPrimitive(config, PublicKeySign::class.java)
        secret(code.wristPrivateKey).getPrimitive(config, HybridDecrypt::class.java)
        isUsable(entranceFor(code)) || throw GeneralSecurityException("Public keys unusable")
    }

    private inline fun usable(build: () -> Unit): Boolean = try {
        build()
        true
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    internal fun secret(bytes: ByteArray): KeysetHandle =
        TinkProtoKeysetFormat.parseKeyset(bytes, InsecureSecretKeyAccess.get(), config)

    internal fun public(bytes: ByteArray): KeysetHandle = TinkProtoKeysetFormat.parseKeysetWithoutSecret(bytes, config)

    private fun newTeamKey(): ByteArray = serialize(KeysetHandle.generateNew(PredefinedAeadParameters.CHACHA20_POLY1305, config))

    private fun serialize(handle: KeysetHandle): ByteArray =
        TinkProtoKeysetFormat.serializeKeyset(handle, InsecureSecretKeyAccess.get(), config)
}
