# Plan 17: Wi-Fi range extender Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Phones that can run Wi-Fi Aware also pass the mesh's messages over Wi-Fi beside Bluetooth, reaching further, with no extra step for anyone.

**Architecture:** A pure-Kotlin `AwareLink` in `:core` is a second `Radio` for the same `MeshNode`: presence and digests from small frames, pushes on `broadcast`, digest-and-pull with the existing `SyncScheduler` and `MeshNode.syncRequest/answerSync/applySync`, all in ≤ 255-byte Wi-Fi Aware messages behind an `AwarePort`. A `CombinedRadio` hands the node Bluetooth and Wi-Fi together. The app implements the port over `WifiAwareManager` and starts it with the mesh.

**Tech Stack:** Kotlin, coroutines, Android Wi-Fi Aware (`android.net.wifi.aware`, API 33+ here), JUnit 5 (core), Robolectric (app).

**Spec:** docs/superpowers/specs/2026-12-19-plan-17-wifi-range-extender-design.md

## Global Constraints

- Wi-Fi Aware runs only on Android 13+ (API 33), with `PackageManager.FEATURE_WIFI_AWARE`, `NEARBY_WIFI_DEVICES` granted, Wi-Fi Aware available, and the setting on; minSdk stays 26 and nothing else changes below API 33.
- No `INTERNET` or `CHANGE_NETWORK_STATE` permission, no Wi-Fi Aware data paths, no sockets: messages only.
- Manifest: `NEARBY_WIFI_DEVICES` with `android:usesPermissionFlags="neverForLocation"`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `<uses-feature android:name="android.hardware.wifi.aware" android:required="false"/>`. A missing Wi-Fi permission never blocks setup.
- Service name `fairylight-mesh`; match filter = one entry, the 2-byte big-endian `eventTag(ownEvent)`; service info = `Adverts.encode(PresenceAdvert)` (13 bytes); publish type unsolicited, subscribe type passive. No session runs while this phone has no event (tag 0).
- Frame: byte 0 = `0xA0 or kind` (PRESENCE 1, PUSH 2, REQUEST 3, RESPONSE 4), transfer id u16 big-endian, sequence u8, last u8 (1 = last frame), then data: header 5 bytes. A frame never exceeds the port's `maxMessageBytes` (`Characteristics.getMaxServiceSpecificInfoLength()`, 255 when unknown). Unknown first bytes are ignored.
- Timing and caps (in `AwareTiming`): `PRESENCE_EVERY_MILLIS = 25_000` (presence also goes out on every change), `NEIGHBOUR_TIMEOUT_MILLIS = 60_000` (its own constant), `SEND_ATTEMPTS = 3`, `SEND_TIMEOUT_MILLIS = 5_000`, `TRANSFER_TIMEOUT_MILLIS = 30_000`, `MAX_RESPONSE_BYTES = 4_096`, `MAX_PUSH_BYTES = 2_048`, `QUEUE_MAX_FRAMES = 64` per neighbour. Only urgent bodies (`Body.urgent`: calls, replies, cancels) are pushed; everything else travels by the pull a changed presence starts.
- Bluetooth behaviour unchanged; Find's signal readings stay Bluetooth only (`BleRadio.samples`).
- Setting "Wi-Fi range extender" default on. EN title "Wi-Fi range extender", summary "Phones also pass calls on over Wi-Fi and reach further. Uses a little more battery." DE title "WLAN-Reichweite", summary "Handys geben Rufe auch über WLAN weiter und erreichen so Handys, die weiter weg sind. Braucht etwas mehr Akku." ("du" where addressed, no spaced dashes.)

## Review Focus

1. A lossy Wi-Fi link (messages lost, duplicated, reordered, or acknowledged late): a push or pull either completes with the exact bytes or is dropped within the transfer timeout; never a corrupt envelope, never unbounded buffers. Pinned in Task 1 and Task 2.
2. Wi-Fi switched off, hotspot on, or Aware unavailable mid-transfer: the Wi-Fi link stops cleanly, its neighbours leave `peers`, Bluetooth keeps working, and it starts again when Aware is back. Pinned in Task 2 and Task 4.
3. A phone of another event (or with no event) in Wi-Fi range: never a neighbour, nothing pushed or pulled. Pinned in Task 2 and Task 4.
4. Twenty neighbours at once: per-neighbour queues stay ≤ 64 frames, presence frames do not pile up (only the newest waits), pulls run one at a time. Pinned in Task 2.
5. Android 12 or older, no Aware hardware, or `NEARBY_WIFI_DEVICES` denied: Wi-Fi silently off, setup never blocked, Bluetooth exactly as before. Pinned in Task 4 and Task 6.

---

### Task 1: Wi-Fi frames (core)

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/aware/AwareFrames.kt`, `core/src/main/kotlin/fairylight/core/aware/AwareTiming.kt`
- Test: `core/src/test/kotlin/fairylight/core/aware/AwareFramesTest.kt`

**Interfaces:**
- Produces: `enum class FrameKind(val code: Int) { PRESENCE(1), PUSH(2), REQUEST(3), RESPONSE(4) }`; `class Frame(val kind: FrameKind, val transfer: Int, val seq: Int, val last: Boolean, val data: ByteArray)`; `object AwareFrames { const val HEADER = 5; fun split(kind: FrameKind, transfer: Int, payload: ByteArray, maxMessageBytes: Int): List<ByteArray>; fun parse(message: ByteArray): Frame? }`; `class FrameAssembly(private val maxBytes: Int) { fun add(frame: Frame): ByteArray? }` (one assembly per peer + kind + transfer); `object AwareTiming` with the Global Constraints' constants.

- [ ] **Step 1: Write the failing tests** — `split_and_parse_round_trip_a_payload_across_frames` (600 bytes at maxMessageBytes 255 → 3 frames, seq 0..2, only the last has last = true, every frame ≤ 255); `an_empty_payload_is_one_last_frame`; `parse_ignores_an_unknown_first_byte_and_a_short_message` (null for byte0 0x51 and for 4 bytes); `assembly_completes_with_frames_out_of_order_and_duplicated` (2,0,0,1 → payload once, on the frame that completes it); `assembly_drops_a_payload_over_its_cap` (returns null and keeps nothing); `split_rejects_more_than_256_frames` (IllegalArgumentException).
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*AwareFramesTest*'` — Expected: FAIL (unresolved references).
- [ ] **Step 3: Implement** `AwareFrames`, `FrameAssembly` (keeps frames by seq, completes when seq 0..last are all present, ignores a seq it holds, drops everything once the sum exceeds maxBytes), `AwareTiming`.
- [ ] **Step 4: Run** the tests — Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "Cut mesh payloads into small Wi-Fi Aware frames and put them back together"`

### Task 2: Wi-Fi link as a second radio (core)

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/aware/AwarePort.kt`, `core/src/main/kotlin/fairylight/core/aware/AwareLink.kt`
- Test: `core/src/test/kotlin/fairylight/core/aware/AwareLinkTest.kt`, `core/src/test/kotlin/fairylight/core/aware/FakeAwareAir.kt`

**Interfaces:**
- Consumes: Task 1; `Radio`, `Received`, `MeshNode.self/digest/syncRequest()/answerSync(request, maxBytes)/applySync(response, from)`, `SyncScheduler(clock).shouldSync/started/finished/forget`, `Adverts.encode/decode`, `PresenceAdvert`, `eventTag(EventId?)`, `EnvelopeCodec.encodeOrNull/decode`.
- Produces:
  - `interface AwarePort<R> { val maxMessageBytes: Int; val events: Flow<AwareEvent<R>>; suspend fun publish(serviceInfo: ByteArray, eventTag: Short); suspend fun send(to: R, message: ByteArray): Boolean; suspend fun stop() }` — `publish` starts or updates this phone's publish and subscribe sessions for that tag; `send` returns true once the peer acknowledged, false on failure.
  - `sealed interface AwareEvent<R> { class Discovered<R>(val from: R, val serviceInfo: ByteArray); class Message<R>(val from: R, val bytes: ByteArray) }`
  - `class AwareLink<R>(clock: MonotonicClock, scope: CoroutineScope, port: AwarePort<R>, ownEvent: () -> EventId?, ownAlertOpen: () -> Boolean, anchorZone: () -> ZoneId? = { null }, log: (String) -> Unit = {}) : Radio` with `fun attach(node: MeshNode)`, `fun start()`, `suspend fun stop()`, `val stats: StateFlow<AwareStats>`; `data class AwareStats(val running: Boolean = false, val neighbours: Int = 0, val framesSent: Int = 0, val framesFailed: Int = 0)`.
  - Test support: `FakeAwareAir` linking several fake ports (link/unlink, loss and duplication rates from a seeded Random, acknowledgement = delivery).

Behaviour: a neighbour is a peer whose presence (from `Discovered` service info or a PRESENCE frame) carries this phone's non-zero event tag and another peer id; it is kept with the newest reference it was heard from and leaves after `NEIGHBOUR_TIMEOUT_MILLIS` without any frame. While started with an event: publish the own presence (again whenever digest, alert flag, anchor zone or event change), and send a PRESENCE frame to each neighbour every `PRESENCE_EVERY_MILLIS` and on change (only the newest presence waits in a queue). `broadcast`: an urgent envelope (`Body.urgent`) of ≤ `MAX_PUSH_BYTES` encoded is queued as PUSH frames to every neighbour; other and larger ones are left to pulls. Each neighbour has one sender: one frame in flight, up to `SEND_ATTEMPTS` attempts with `SEND_TIMEOUT_MILLIS` each, a failed frame drops the rest of its transfer, the queue holds ≤ `QUEUE_MAX_FRAMES` (a transfer that does not fit is not queued). Pull: one at a time, to a neighbour whose digest differs and `SyncScheduler.shouldSync` allows: REQUEST frames with a new transfer id, wait ≤ `TRANSFER_TIMEOUT_MILLIS` for the RESPONSE of that id from that peer, then `applySync` and `finished`. A complete REQUEST is answered with `answerSync(request, MAX_RESPONSE_BYTES)` as RESPONSE frames of the same id. A complete PUSH becomes `Received(envelope, peer)` on `incoming`. Partial assemblies older than `TRANSFER_TIMEOUT_MILLIS` are dropped. `stop` cancels everything, clears neighbours (`peers` becomes empty) and calls `port.stop()`.

- [ ] **Step 1: Write the failing tests** (virtual time, two or more `MeshNode`s each on its own link over `FakeAwareAir`): `a_message_sent_on_one_phone_reaches_a_wifi_neighbour_by_push`; `phones_that_meet_catch_up_by_pull_when_digests_differ`; `a_phone_of_another_event_is_never_a_neighbour`; `a_phone_without_event_publishes_nothing`; `a_neighbour_leaves_after_60_seconds_of_silence`; `a_lost_frame_is_resent_up_to_three_times_then_the_transfer_is_dropped`; `duplicated_and_reordered_frames_still_deliver_each_envelope_once`; `a_pull_without_answer_ends_after_30_seconds_and_counts_as_failed`; `an_envelope_over_2_kb_is_not_pushed_but_arrives_by_pull`; `a_neighbours_queue_never_holds_more_than_64_frames`; `presence_goes_out_every_25_seconds_and_on_a_digest_change`; `twenty_neighbours_are_pulled_one_at_a_time`; `stop_empties_peers_and_stops_the_port`; `with_40_percent_loss_everything_still_arrives_eventually`.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*AwareLinkTest*'` — Expected: FAIL (unresolved references).
- [ ] **Step 3: Implement** `AwarePort`, `AwareEvent`, `AwareLink` as described.
- [ ] **Step 4: Run** the tests, then `./gradlew :core:test` — Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "Pass mesh messages to Wi-Fi Aware neighbours by push and pull"`

### Task 3: Both radios for one node (core)

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/CombinedRadio.kt`
- Test: `core/src/test/kotlin/fairylight/core/CombinedRadioTest.kt`

**Interfaces:**
- Produces: `class CombinedRadio(radios: List<Radio>, scope: CoroutineScope) : Radio` — `peers` = union of all (a peer heard on both counts once), `incoming` = all merged, `broadcast` = to every radio; a radio that throws does not stop the others; it throws only when every radio threw.

- [ ] **Step 1: Write the failing tests** — `peers_are_the_union_without_duplicates`; `incoming_merges_both_radios`; `broadcast_reaches_every_radio_even_when_one_throws`; `broadcast_throws_only_when_all_radios_throw`; `a_mesh_node_on_a_combined_radio_delivers_from_either` (InMemoryAir radio + a second InMemoryAir radio).
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*CombinedRadioTest*'` — Expected: FAIL.
- [ ] **Step 3: Implement** `CombinedRadio`.
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "Give one mesh node several radios at once"`

### Task 4: Wi-Fi Aware on Android (app)

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/wifi/AndroidAwarePort.kt`, `app/src/main/kotlin/fairylight/sunken/dev/wifi/WifiAwareRunner.kt`
- Test: `app/src/test/kotlin/fairylight/sunken/dev/wifi/WifiAwareRunnerTest.kt`, `app/src/test/kotlin/fairylight/sunken/dev/wifi/PendingSendsTest.kt`

**Interfaces:**
- Consumes: Task 2 (`AwarePort`, `AwareEvent`, `AwareLink`).
- Produces:
  - `fun wifiAwareUsable(sdkInt: Int, hasFeature: Boolean, permissionGranted: Boolean, settingOn: Boolean): Boolean` (true only for sdkInt ≥ 33 and all others true) and `fun hasWifiAware(pm: PackageManager): Boolean`.
  - `class AwareRef internal constructor(...)` (opaque: the discovery session and `PeerHandle` a message goes back through).
  - `class AndroidAwarePort(context: Context, log: (String) -> Unit) : AwarePort<AwareRef>`: attach on first `publish`; publish (`PUBLISH_TYPE_UNSOLICITED`) and subscribe (`SUBSCRIBE_TYPE_PASSIVE`) on `fairylight-mesh` with `setMatchFilter(listOf(tagBytes))` and `setServiceSpecificInfo`; `updatePublish` when only the info changes, new sessions when the tag changes; `sendMessage(handle, id, bytes)` resolved by `onMessageSendSucceeded/Failed` through `PendingSends` with `SEND_TIMEOUT_MILLIS`; `maxMessageBytes` from `getCharacteristics()?.maxServiceSpecificInfoLength`, 255 when null. Verify each call against the official reference pages before writing it (PublishConfig.Builder, SubscribeConfig.Builder, DiscoverySessionCallback, WifiAwareSession) and note the page.
  - `internal class PendingSends` (pure: `fun next(): Pair<Int, CompletableDeferred<Boolean>>`, `fun resolve(id: Int, ok: Boolean)`, ids unique while pending).
  - `class WifiAwareRunner(context, link: AwareLink<AwareRef>, port: AndroidAwarePort, setting: Flow<Boolean>, scope, log)` with `fun start()` / `fun stop()` (called with the mesh) and `val state: StateFlow<String>` for the debug screen ("off", "not supported", "no permission", "unavailable", "running"): runs the link only while `wifiAwareUsable(...)` and `WifiAwareManager.isAvailable()`; listens to `ACTION_WIFI_AWARE_STATE_CHANGED` (registered with `ContextCompat.registerReceiver(..., RECEIVER_NOT_EXPORTED)`) to stop the link when unavailable and start it again when available.

- [ ] **Step 1: Write the failing tests** — `wifi_aware_needs_android_13_hardware_permission_and_the_setting` (table over the four inputs); `pending_sends_resolve_by_id_and_time_out_false`; `the_runner_stays_off_without_the_feature_or_below_android_13` (Robolectric, `ShadowPackageManager` feature and SDK via `ReflectionHelpers` as `AndroidUwbPortTest` does); `the_runner_stops_the_link_when_the_setting_turns_off`; `the_runner_restarts_the_link_when_aware_becomes_available_again` (fake availability source injected into the runner).
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*wifi*'` — Expected: FAIL.
- [ ] **Step 3: Implement** the four pieces (inject an availability seam into the runner so tests do not need a real `WifiAwareManager`).
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** `git commit -m "Run the Wi-Fi link over Android's Wi-Fi Aware while the mesh runs"`

### Task 5: Wiring, setting and debug line (app)

**Files:**
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/AppContainer.kt` (~122-146: node gets `CombinedRadio(listOf(radio, wifiLink), appScope)` and both `attach` it), `service/MeshService.kt` (start/stop the runner beside `radio.start/stop`), `settings/SettingsRepository.kt` (`wifiRangeExtender: Flow<Boolean>` default true, `setWifiRangeExtender`), `ui/settings/SettingsViewModel.kt`, `ui/settings/SettingsScreen.kt` (toggle beside the phone-level toggles, shown only when `hasWifiAware` and API ≥ 33, for guest and team), `nav/FairylightNavHost.kt` (binding), `ui/debug/DebugViewModel.kt` + `DebugScreen.kt` (line "wifi: <state> · neighbours n · sent s · failed f"), `res/values/strings.xml`, `res/values-de/strings.xml`
- Test: `AppContainerTest`, `SettingsRepositoryTest`, `SettingsScreenTest`, `DebugScreenTest` (whichever exist; add cases)

- [ ] **Step 1: Write the failing tests** — `the_mesh_node_hears_bluetooth_and_wifi` (container's node peers include a fake Wi-Fi neighbour: inject the Wi-Fi port through a new `AppContainer` constructor parameter with the Android port as default); `wifi_range_extender_is_on_by_default_and_can_be_switched_off`; `the_settings_show_the_wifi_toggle_only_where_wifi_aware_exists`; `the_debug_screen_shows_the_wifi_line`.
- [ ] **Step 2: Run** the named tests — Expected: FAIL.
- [ ] **Step 3: Implement** the wiring, setting, toggle (strings from the Global Constraints) and debug line.
- [ ] **Step 4: Run** `./gradlew check` — Expected: BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `git commit -m "Let the mesh use Wi-Fi beside Bluetooth, with a setting to switch it off"`

### Task 6: Permission (app)

**Files:**
- Modify: `app/src/main/AndroidManifest.xml`, `app/src/main/kotlin/fairylight/sunken/dev/setup/SetupStatus.kt` (`requiredPermissions(sdkInt, hasUwb, hasWifiAware = false)` adds `NEARBY_WIFI_DEVICES` on 33+ when `hasWifiAware`; never in `meshPermissions` or `missingPermissions`), `setup/SetupChecker.kt` (`permissionsToAsk` includes it), `ui/setup/AskForUwb.kt` → generalize to ask every missing optional radio permission (UWB, Wi-Fi) once at the event home, each with its own asked flag in `SettingsRepository`, `nav/FairylightNavHost.kt`
- Test: `SetupCheckerTest`, `SetupStatusTest`, `AskForUwbTest` (rename if the composable is renamed), `SettingsRepositoryTest`

- [ ] **Step 1: Write the failing tests** — `nearby_wifi_is_asked_on_android_13_with_wifi_aware`; `nearby_wifi_is_never_asked_below_android_13_or_without_the_feature`; `a_missing_wifi_permission_never_blocks_setup`; `the_event_home_asks_for_missing_optional_radio_permissions_once` (UWB and Wi-Fi in one request when both are missing; neither again once asked).
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3: Implement** manifest entries (Global Constraints), setup lists, and the generalized one-time ask.
- [ ] **Step 4: Run** `./gradlew check` — Expected: BUILD SUCCESSFUL (lint included).
- [ ] **Step 5: Commit** `git commit -m "Ask once for nearby Wi-Fi devices where Wi-Fi Aware exists, never blocking setup"`

### Task 7: Docs

**Files:**
- Modify: `docs/manual-test.md` (new "Plan 17: Wi-Fi range extender" section in the file's style: two Android 13+ Aware phones; debug line shows running and one neighbour; walk out of Bluetooth range but within Wi-Fi range (or switch Bluetooth off on one phone) and a call, chat message and status still arrive; Wi-Fi off → line says unavailable and Bluetooth still works; setting off → stops; another event's phone never appears; battery over one hour with and without the setting), `site/index.html` and `site/de/index.html` (the "No server" tile: "over Bluetooth" → "over Bluetooth and Wi-Fi" / "über Bluetooth" → "über Bluetooth und WLAN")
- [ ] **Step 1: Write** the entries and wording.
- [ ] **Step 2: Commit** `git commit -m "Describe the Wi-Fi range extender in the manual test and on the site"`
