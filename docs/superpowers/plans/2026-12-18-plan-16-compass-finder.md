# Compass Finder Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The Find screen points towards the calling guest: a compass sweep for every phone, near/medium/far in words, and a UWB arrow and distance when both phones have UWB; warm/cold stays as the fallback.

**Architecture:** Pure direction and distance logic lives in `:core` (tested on the JVM). The app adds a heading source (rotation-vector sensor), extends `FindViewModel` into one Find state, and draws arrow, sweep step and words on `FindScreen`. UWB uses `androidx.core.uwb`: the team phone (controller) sends a signed handshake to the guest phone (controlee) over the existing GATT sync exchange, then both range until the Find screen closes or the call ends.

**Tech Stack:** Kotlin, Jetpack Compose, Android sensors, `androidx.core.uwb:uwb:1.0.0` (stable, minSdk 23), existing BLE GATT sync, Tink signing, Robolectric + JUnit.

**Spec:** `docs/superpowers/specs/2026-12-18-plan-16-compass-finder-design.md`

## Global Constraints

- minSdk 26 stays; UWB only behind `PackageManager.FEATURE_UWB`, Android 12+ (S) and `UWB_RANGING` granted; every other part works on every supported phone.
- Words, never metres, for distance from Bluetooth signal: "Near", "Nearby", "Far away" (DE "Nah", "In der Nähe", "Weit weg"); metres only from UWB.
- A sweep without a clear result shows no arrow.
- UWB: one team phone (controller) per guest phone (controlee); the first finder keeps it; the guest phone answers "busy" to others; a finder retries every 5 s while busy.
- The guest's call screen shows the quiet line "Someone from the team is finding you." / "Jemand aus dem Team sucht dich gerade." only while UWB ranging runs; no sound, vibration or brightness.
- UWB ranging on the guest phone stops when the call ends, after 10 s without a result, or after 10 minutes.
- Texts EN and DE ("du"), matching the app's tone; no spaced dashes.
- Each task: test first, `./gradlew check` green before its commit; commits in the repo style (one imperative sentence, optional body), no AI attribution.

## Review Focus

1. A noisy or magnetically disturbed compass (heading accuracy "unreliable") during a sweep: the sweep asks to calibrate and gives no arrow. Pinned in Task 1 and Task 4.
2. Sparse signal samples (the guest phone heard only every second or so): too few sectors covered means "no clear direction", never a guess. Pinned in Task 1.
3. A second finder opening Find while the first ranges by UWB: busy answer, sweep for the second, takeover after the first leaves. Pinned in Task 6 and Task 7.
4. The guest's call resolved, cancelled or timed out while UWB ranges: the guest phone stops ranging and hides the line; the team phone drops back to the sweep. Pinned in Task 6 and Task 7.
5. A UWB handshake from someone outside the team, or for a call that is not the guest's own open call: refused without starting UWB. Pinned in Task 3 and Task 6.

---

### Task 1: Direction sweep (core)

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/find/DirectionSweep.kt`
- Test: `core/src/test/kotlin/fairylight/core/find/DirectionSweepTest.kt`

**Interfaces:**
- Produces: `class DirectionSweep` with `fun sample(headingDegrees: Float, rssi: Int)`, `fun result(): SweepResult`, `val coveredSectors: Int`; `sealed interface SweepResult { data class Direction(val bearingDegrees: Float, val clear: Boolean) ; data object Unclear ; data object TooFew }`; `fun relativeBearing(target: Float, heading: Float): Float` (−180..180).

- [ ] **Step 1: Write the failing tests:** `a_full_turn_with_the_strongest_signal_east_points_east` (samples every 10° with RSSI −60 around 90° and −80 opposite → `Direction(90±15, clear = true)`); `a_flat_signal_all_round_gives_no_direction` (all −70 → `Unclear`); `half_a_turn_is_too_few` (only 0..170° → `TooFew`); `the_bearing_wraps_across_north` (strongest at 350° and 10° → bearing near 0°, never 180°); `a_margin_of_four_db_is_a_rough_direction` (`clear = false`); `relative_bearing_is_minus_180_to_180`.
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*DirectionSweepTest'` — Expected: FAIL (class missing).
- [ ] **Step 3: Implement:** 12 sectors of 30°; mean RSSI per sector; `TooFew` below 9 covered sectors; strongest minus weakest sector mean: ≥ 6 dB clear, ≥ 4 dB rough (`clear = false`), else `Unclear`; bearing = circular mean of the strongest sector and its stronger neighbour weighted by their excess over the weakest.
- [ ] **Step 4: Run** the same command — Expected: PASS.
- [ ] **Step 5: Commit** "Estimate a direction from signal strength over one turn"

### Task 2: Distance in words (core)

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/find/DistanceWords.kt`
- Test: `core/src/test/kotlin/fairylight/core/find/DistanceWordsTest.kt`

**Interfaces:**
- Produces: `enum class Distance { NEAR, NEARBY, FAR }`; `class DistanceWords { fun update(smoothedRssi: Int): Distance }`.

- [ ] **Step 1: Failing tests:** `strong_is_near_weak_is_far` (−50 → NEAR, −70 → NEARBY, −90 → FAR); `it_does_not_flicker_at_a_border` (alternating −62/−64 around the NEAR/NEARBY border stays on the first word until 4 dB past it).
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*DistanceWordsTest'` — Expected: FAIL.
- [ ] **Step 3: Implement:** borders −63 dBm (near/nearby) and −80 dBm (nearby/far), 4 dB hysteresis.
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** "Say how far a calling phone is in words"

### Task 3: UWB handshake format (core)

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/find/UwbHandshake.kt`
- Test: `core/src/test/kotlin/fairylight/core/find/UwbHandshakeTest.kt`

**Interfaces:**
- Produces: `object UwbHandshake { const val FORMAT: Byte = 0x55; fun request(r: UwbRequest): ByteArray; fun parseRequest(bytes: ByteArray): UwbRequest?; fun answer(a: UwbAnswer): ByteArray; fun parseAnswer(bytes: ByteArray): UwbAnswer?; fun signingBytes(eventId: EventId, r: UwbRequest): ByteArray }`; `data class UwbRequest(val alertId: MessageId, val controllerAddress: ByteArray, val channel: Int, val preambleIndex: Int, val sessionId: Int, val sessionKey: ByteArray, val signature: ByteArray)` (`equals`/`hashCode` by content); `sealed interface UwbAnswer { data class Accepted(val controleeAddress: ByteArray) ; data object Busy ; data object Refused }`.
- Consumes: the first byte of a sync request distinguishes it: `SyncProtocol.FORMAT` (2) is a pull, `UwbHandshake.FORMAT` a UWB request.

- [ ] **Step 1: Failing tests:** `a_request_and_each_answer_round_trip`; `malformed_bytes_are_null_never_a_throw` (every truncation and one extra byte); `the_signed_bytes_name_the_event_and_every_field_but_the_signature` (changing any field changes `signingBytes`, changing the signature does not); `a_pull_request_is_no_uwb_request` (`parseRequest(SyncProtocol.request(...)) == null`).
- [ ] **Step 2: Run** `./gradlew :core:test --tests '*UwbHandshakeTest'` — Expected: FAIL.
- [ ] **Step 3: Implement** with `ByteBuffer`: format | alertId(8) | address length(1) + bytes | channel(1) | preamble(1) | sessionId(4) | key length(1) + bytes | signature length(1) + bytes. Answer: format | kind(1: 1 accepted, 2 busy, 3 refused) [| address length + bytes]. Signing bytes: ASCII "fairylight-uwb-1" | eventId | every request field but the signature.
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** "Define the UWB handshake between a team phone and a guest phone"

### Task 4: Heading and the Find state (app)

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/find/Heading.kt` (interface `HeadingSource { val headings: Flow<Heading> }`, `data class Heading(val degrees: Float, val reliable: Boolean)`, `SensorHeadingSource(context)` on `TYPE_ROTATION_VECTOR`, falling back to accelerometer + magnetometer; reliable unless accuracy is `SENSOR_STATUS_UNRELIABLE`/`LOW`)
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/ui/team/FindViewModel.kt`
- Test: `app/src/test/kotlin/fairylight/sunken/dev/ui/team/FindViewModelTest.kt`

**Interfaces:**
- Consumes: Task 1 `DirectionSweep`, Task 2 `DistanceWords`.
- Produces: `FindUi` gains `distance: Distance?`, `sweep: SweepState` (`Idle | Sweeping(progress: Float) | Done(result: SweepResult, atMillis: Long)`), `arrowDegrees: Float?` (relative to the phone's heading), `calibrate: Boolean`, `uwb: UwbState?` (Task 7); `fun startSweep()`; constructor gains `headings: Flow<Heading>` and `uwb: Flow<UwbState?> = flowOf(null)` (wired in Task 7).

- [ ] **Step 1: Failing tests (fake headings and samples, virtual time):** `a_sweep_turning_once_ends_with_an_arrow_relative_to_the_current_heading`; `an_unreliable_compass_asks_to_calibrate_and_gives_no_arrow`; `a_sweep_that_does_not_finish_a_turn_within_20_seconds_ends_too_few`; `the_distance_words_follow_the_signal`; `a_sweep_older_than_60_seconds_suggests_a_new_one`; the existing tests keep passing.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*FindViewModelTest'` — Expected: FAIL.
- [ ] **Step 3: Implement:** samples of the followed peer go to the sweep with the latest heading while `Sweeping`; the sweep ends when `coveredSectors` reaches 12 or after 20 s; the arrow is `relativeBearing(bearing, heading)` updated with every heading; NavHost passes `SensorHeadingSource`.
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** "Turn heading and signal into a direction on the Find screen's state"

### Task 5: Find screen: arrow, sweep step, words (app)

**Files:**
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/ui/team/FindScreen.kt`, `FairylightNavHost.kt` (Find entry), `values/strings.xml`, `values-de/strings.xml`
- Test: `app/src/test/kotlin/fairylight/sunken/dev/ui/team/FindScreenTest.kt`

**Interfaces:**
- Consumes: Task 4 `FindUi`.

- [ ] **Step 1: Failing tests:** `before_a_sweep_it_offers_find_the_direction`; `while_sweeping_it_says_turn_slowly_once` (progress shown); `a_clear_sweep_shows_an_arrow_and_says_the_way_in_words` ("Ahead", "A little to the left", "To your right", "Behind you"); `a_rough_sweep_says_rough_direction`; `no_clear_direction_shows_no_arrow_and_offers_again`; `calibrate_asks_for_a_figure_eight`; `the_distance_words_and_the_warm_cold_ring_stay`; `with_reduced_motion_the_arrow_turns_without_animation`; `the_way_in_words_is_announced_only_when_it_changes`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*FindScreenTest'` — Expected: FAIL.
- [ ] **Step 3: Implement:** the ring keeps its place; the arrow is drawn inside the ring (rotated by `arrowDegrees`); one button "Find the direction" / "Richtung finden" (again: "Find again" / "Nochmal suchen"); words from the relative bearing (±20° ahead, ±20–60° "a little", ±60–135° "to your left/right", else behind); a haptic tick when the arrow enters ±15°; distance words under the trend.
- [ ] **Step 4: Run** — Expected: PASS.
- [ ] **Step 5: Commit** "Point the way on the Find screen after one slow turn"

### Task 6: UWB on the guest phone (app)

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/find/UwbResponder.kt`, `app/src/main/kotlin/fairylight/sunken/dev/find/UwbPort.kt` (interface over `androidx.core.uwb`: `suspend fun controlee(): UwbControlee?` where `UwbControlee` has `address: ByteArray` and `fun range(params: UwbRangingParams): Flow<UwbReading>`; `data class UwbReading(val metres: Float?, val azimuthDegrees: Float?)`; `UwbRangingParams(sessionId, sessionKey, channel, preambleIndex, peerAddress)`; real implementation `AndroidUwbPort`)
- Modify: `SyncServerSessions.kt`/`GattSyncServer.kt` (`answer` becomes `suspend`), `BleRadio.kt` (dispatch by first byte), `AppContainer.kt`, `GuestAlertTracker.kt` (`beingFound: Boolean`)
- Test: `app/src/test/kotlin/fairylight/sunken/dev/find/UwbResponderTest.kt`, `SyncServerSessionsTest` (suspend answer)

**Interfaces:**
- Consumes: Task 3 `UwbHandshake`, the event's reply-verification key (as `TinkReplyVerifier`).
- Produces: `class UwbResponder(port: UwbPort?, verify: (signingBytes: ByteArray, signature: ByteArray) -> Boolean, ownOpenCalls: () -> Set<MessageId>, onBeingFound: (Boolean) -> Unit, scope, clock) { suspend fun answer(request: ByteArray): ByteArray }`.

- [ ] **Step 1: Failing tests (fake port, virtual time):** `a_signed_request_for_the_own_open_call_is_accepted_and_ranging_starts`; `a_request_with_a_bad_signature_or_another_call_is_refused_without_uwb`; `a_second_finder_gets_busy_while_the_first_ranges`; `the_second_finder_is_accepted_once_the_first_stopped`; `ranging_stops_when_the_call_ends`; `ranging_stops_after_10_seconds_without_a_result_and_after_10_minutes`; `being_found_is_true_only_while_ranging`; `without_uwb_every_request_is_refused`.
- [ ] **Step 2: Run** `./gradlew :app:testDebugUnitTest --tests '*UwbResponderTest' --tests '*SyncServerSessionsTest'` — Expected: FAIL.
- [ ] **Step 3: Implement;** `AndroidUwbPort` wraps `UwbManager.createInstance(context).controleeSessionScope()` and `prepareSession(RangingParameters(CONFIG_UNICAST_DS_TWR, sessionId, 0, sessionKey, null, UwbComplexChannel(channel, preamble), listOf(UwbDevice(UwbAddress(controllerAddress))), RANGING_UPDATE_RATE_FREQUENT))`, only when FEATURE_UWB, API ≥ 31 and `UWB_RANGING` granted.
- [ ] **Step 4: Run** — Expected: PASS; also `./gradlew check`.
- [ ] **Step 5: Commit** "Let a guest's phone range with the team phone that finds it"

### Task 7: UWB on the team phone (app)

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/find/UwbFinder.kt`
- Modify: `UwbPort.kt` (`suspend fun controller(): UwbController?` with `address`, `channel`, `preambleIndex`, `azimuthSupported`, `fun range(params): Flow<UwbReading?>`), `BleRadio.kt` (`suspend fun exchange(peer: PeerId, request: ByteArray): ByteArray?` via `GattSyncClient.sync`), `FindViewModel.kt`, `FindScreen.kt`, strings
- Test: `app/src/test/kotlin/fairylight/sunken/dev/find/UwbFinderTest.kt`, `FindViewModelTest`, `FindScreenTest`

**Interfaces:**
- Consumes: Task 3, Task 6 (answers), Task 4 (`uwb` flow).
- Produces: `class UwbFinder(port: UwbPort?, exchange: suspend (PeerId, ByteArray) -> ByteArray?, sign: (ByteArray) -> ByteArray, eventId, random) { fun find(peer: PeerId, alertId: MessageId): Flow<UwbState> }`; `sealed interface UwbState { data object Unavailable; data object Busy; data class Ranging(val metres: Float?, val azimuthDegrees: Float?) }` (in `find/UwbState.kt`, created in Task 4 so `FindViewModel` can consume it before Task 7 fills it).

- [ ] **Step 1: Failing tests:** `an_accepted_handshake_ranges_and_reports_metres_and_angle`; `busy_retries_every_5_seconds_and_takes_over_once_accepted`; `refused_or_no_answer_is_unavailable`; `without_uwb_on_this_phone_nothing_is_sent`; `the_angle_is_used_only_when_this_phone_measures_it`; Find: `uwb_metres_replace_the_distance_words`, `a_uwb_angle_replaces_the_sweep_arrow`, `busy_says_another_team_member_is_finding_precisely`.
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3: Implement;** session id and key random per find; the request is signed with the event's reply-signing key over `UwbHandshake.signingBytes`.
- [ ] **Step 4: Run** — Expected: PASS; `./gradlew check`.
- [ ] **Step 5: Commit** "Find a guest's phone by UWB when both phones have it"

### Task 8: Permission, manifest, guest line, docs

**Files:**
- Modify: `app/build.gradle.kts` + `gradle/libs.versions.toml` (`androidx-core-uwb = "1.0.0"`), `AndroidManifest.xml` (`UWB_RANGING`, `<uses-feature android:name="android.hardware.uwb" android:required="false"/>`), `setup/SetupStatus.kt` (`UWB_RANGING` only when the phone has UWB and API ≥ 31, never blocking setup), `ui/guest/GuestHomeScreen.kt` (quiet line), strings, `docs/manual-test.md`
- Test: `SetupStatusTest`, `GuestHomeScreenTest`

- [ ] **Step 1: Failing tests:** `uwb_ranging_is_asked_only_on_phones_with_uwb`; `a_missing_uwb_permission_never_blocks_setup`; `while_being_found_the_guest_sees_the_quiet_line` (and it is gone otherwise; no live-region flood).
- [ ] **Step 2: Run** — Expected: FAIL.
- [ ] **Step 3: Implement;** manual-test entries: sweep on two phones, calibrate prompt, UWB with two UWB phones (if available), busy/takeover with three phones.
- [ ] **Step 4: Run** `./gradlew check` — Expected: PASS.
- [ ] **Step 5: Commit** "Ask for UWB where phones have it and tell the guest they are being found"
