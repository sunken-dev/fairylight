package fairylight.core.team

/** Encrypts team messages for team phones of one event; [open] returns null for anything it cannot read. */
interface TeamCipher {
    fun seal(plain: ByteArray): ByteArray

    fun open(sealed: ByteArray): ByteArray?
}
