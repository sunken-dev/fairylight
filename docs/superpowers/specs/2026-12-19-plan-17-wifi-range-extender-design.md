# Plan 17: Wi-Fi range extender — design

Date: 2026-12-19. Asked by the user on 2026-12-18: "I would like to connect to phones also with device to device wifi mesh if possible. I know this might be more complicated on ios interop but we can still try to make it happen as good as possible and also still use bluetooth it just also acts as a range extender so to say." The user said to do it after the compass finder ("do both, start with 1 then 2") and on 2026-12-19 "implement the rest", so the calls below are the builder's, listed for the user to correct.

## Intent

Calls, replies, chat and statuses should reach phones that are out of Bluetooth range of each other but within Wi-Fi range. Bluetooth stays the base and works exactly as today; Wi-Fi is a second path that the same mesh uses whenever both phones can.

## What research found (2026-12-18/19; official Android docs read 2026-12-19)

- **Wi-Fi Aware (NAN)** is the only Android device-to-device Wi-Fi that needs no access point and no user pairing: API 26+, optional hardware (`PackageManager.FEATURE_WIFI_AWARE`), `WifiAwareManager.isAvailable()` and the non-sticky broadcast `ACTION_WIFI_AWARE_STATE_CHANGED` (all sessions die when it turns unavailable).
- Permissions: targeting Android 13+, `NEARBY_WIFI_DEVICES` with `usesPermissionFlags="neverForLocation"` is enough; before Android 13 Aware needs `ACCESS_FINE_LOCATION`. Also `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`. Aware may be unavailable while Wi-Fi or location is off, or while hotspot, tethering or Wi-Fi Direct runs (device dependent).
- Discovery: publish/subscribe on a service name (on air as a 6-byte hash), with a match filter and up to about 255 bytes of service specific info (`Characteristics.getMaxServiceSpecificInfoLength()`).
- Messages (`DiscoverySession.sendMessage`): up to the same ~255 bytes; "not guaranteed delivery", may arrive out of order or more than once; the sender learns success (`onMessageSendSucceeded`) or failure after retries (`onMessageSendFailed`). Meant for lightweight messaging.
- Data paths (NDP): real sockets over an Aware network; need `INTERNET` and `CHANGE_NETWORK_STATE`, a network request per link, and devices support only a few at a time.
- `PeerHandle` is not a stable identity; own ids belong in the service info or the messages.
- Battery: while sessions are active the phone keeps in sync with an Aware cluster, which "consumes resources and battery". Background and screen-off behaviour is not stated in the docs (ASSUMPTION, unverified: works from the mesh foreground service; to be checked on the phones).
- **iPhone:** iOS 26 has Wi-Fi Aware only with user pairing through Apple's own framework, and there is no iOS app. iPhones are out of scope; this design documents its wire format so an iOS app could join later if Apple allows unpaired use.

## Goals

1. Every phone that can (Android 13+, Aware hardware, Wi-Fi on, permission granted, setting on) runs a Wi-Fi Aware link beside Bluetooth while the mesh runs, with no extra step for anyone.
2. Urgent messages (calls, replies to calls, cancels) reach Wi-Fi neighbours at once (pushed); everything else follows by the same digest-and-pull sync Bluetooth uses, started as soon as a neighbour's presence shows a new digest. Phones that just met catch up the same way.
3. Bluetooth behaves exactly as today; Find (signal strength) stays Bluetooth only.
4. A phone setting "Wi-Fi range extender" (on by default) lets anyone switch it off; a missing permission or hardware never blocks setup.

## Non-goals

- iPhones; Android 12 and older (they would need the location permission); Wi-Fi data paths and sockets; internet; Wi-Fi ranging (RTT).

## Anti-goals

- The app gaining the `INTERNET` permission or any path to the internet (the site promises "never through the internet").
- Anything that makes Bluetooth worse when Wi-Fi is off, unavailable or flaky.
- Phones of other events exchanging anything.
- Unbounded traffic or memory with many neighbours or a lossy link.

## Approaches considered

1. **Aware discovery + small messages (chosen):** presence in the service info, pushes and pull syncs cut into ≤ 255-byte frames, sent one at a time per neighbour and resent until acknowledged. No sockets, no `INTERNET`, no data-path limits; throughput is low, which fits calls, chat and statuses; large catch-ups are capped per pull and repeated, Bluetooth still carries them too.
2. Aware data paths with sockets: fast, but needs `INTERNET`, network requests, few concurrent links and more battery.
3. Bluetooth LE long range (Coded PHY): stays in Bluetooth, but support is patchy and it is not Wi-Fi as asked; may come later.

## Decided parts of the how

- **Core (pure Kotlin, tested):** a frame format; an `AwareLink` that is a second `Radio` for the same `MeshNode` (neighbours from presence frames, push on `broadcast`, digest-and-pull with the existing `SyncScheduler`, answering pulls with `MeshNode.answerSync`), behind a small platform port; a `CombinedRadio` that gives the node both radios.
- **App:** an Android port over `WifiAwareManager` (attach, unsolicited publish + passive subscribe on service "fairylight-mesh" with the event tag as match filter and the 13-byte presence advert as service info, `updatePublish` on change, `sendMessage` with its callbacks), started and stopped with the mesh, restarted when Aware becomes available again; the setting; the permission; a line on the debug screen.
- **Wire format (for any future client):** service name `fairylight-mesh`; match filter = the 2-byte event tag (big-endian, as in the Bluetooth adverts); service info = the 13-byte presence advert; message = frame header `0xA0|kind` (1 presence, 2 push, 3 sync request, 4 sync response), transfer id u16, sequence u8, last u8, then data; payloads are the existing presence advert, envelope codec and sync protocol bytes.

## Left to the builder

Exact timings and caps (presence on change and every 25 s, neighbour gone after 60 s, 3 attempts of 5 s per frame, transfers dropped after 30 s, pull answers ≤ 4 KB, pushes only for urgent messages (calls, replies, cancels) and ≤ 2 KB, everything else by the pull a changed presence starts, ≤ 64 queued frames per neighbour), names, and the debug line's wording.
