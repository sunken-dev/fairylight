package fairylight.sunken.dev.crypto

import fairylight.core.EventId
import fairylight.core.event.EventInfo

fun eventInfo(id: Int = 7) = EventInfo(
    eventId = EventId(id),
    name = "Test party",
    createdAtMillis = 1_000,
    expiresAtMillis = 2_000,
    version = 1,
    zones = listOf("Bar", "Main room"),
)
