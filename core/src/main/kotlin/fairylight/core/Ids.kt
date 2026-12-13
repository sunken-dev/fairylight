package fairylight.core

import java.security.SecureRandom

@JvmInline
value class MessageId(val value: Long)

@JvmInline
value class EventId(val value: Int)

/** Random per-event identity of a phone; never derived from hardware addresses. */
@JvmInline
value class PeerId(val value: Int)

@JvmInline
value class ZoneId(val value: Int)

fun randomMessageId(random: SecureRandom): MessageId = MessageId(random.nextLong())
