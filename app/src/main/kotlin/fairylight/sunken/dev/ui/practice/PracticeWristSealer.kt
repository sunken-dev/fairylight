package fairylight.sunken.dev.ui.practice

import fairylight.sunken.dev.crypto.WristNumberSealer

/** Practice never leaves the phone, so the number is kept as plain text. */
val PracticeWristSealer = WristNumberSealer { _, number -> number.encodeToByteArray() }
