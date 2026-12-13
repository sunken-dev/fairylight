package fairylight.core

class FakeClock(var now: Long = 0L) : MonotonicClock {
    override fun nowMillis(): Long = now
    fun advance(millis: Long) {
        now += millis
    }
}

private var nextId = 1L

fun envelope(
    body: Body,
    origin: PeerId = PeerId(1),
    hops: Int = 0,
    ageMillis: Long = 0,
    eventId: EventId? = EventId(42),
    id: MessageId = MessageId(nextId++),
) = Envelope(id = id, eventId = eventId, origin = origin, hops = hops, ageMillis = ageMillis, body = body)

fun alert(origin: PeerId = PeerId(1)) = envelope(GuestAlert(zone = null), origin = origin)

fun reply(alertId: MessageId, kind: ReplyKind, signature: ByteArray = byteArrayOf(1)) =
    envelope(AlertReply(alertId, kind, signature), origin = PeerId(99))
