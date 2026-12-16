# Lock-screen call, "I'm okay", escalation, guest mode switch, battery and heartbeat interval — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Features chosen on 2026-12-16: a team member can switch to guest mode and back without losing the team code (and leaves the People list meanwhile); a guest can call from the lock screen and can tell the team "I'm okay now"; unanswered calls escalate; team phones and beacons report their battery (switchable off); the organizer chooses the heartbeat interval (1–10 min, default 5).

**Architecture:** Wire changes stay additive and verifiable without new keys: a guest cancels a call by revealing the secret whose hash *is* the alert's id, so the alert format does not change. Battery rides on the existing network heartbeat. Escalation is decided on each team phone from the alert's age, with no new message. The guest-mode switch is local state in the event repository; the team code stays stored.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Robolectric, kotlin.test, Tink (already in use), Android TileService.

**Spec:** `docs/superpowers/specs/2026-12-13-fairylight-poc-design.md` plus the user decisions of 2026-12-16 in this plan (the spec is updated in Task 8).

## Global Constraints

- All user-visible text in English and German (`values/strings.xml`, `values-de/strings.xml`); short, plain wording; times on the 24-hour clock.
- No new third-party dependencies.
- `./gradlew check` green before every commit; small focused commits, no AI attribution.
- Older builds must not crash on new messages; they may ignore them (decoders already drop unknown types and trailing bytes).
- Nothing personal leaves the phone beyond what already does; battery is a number 0–100 plus a charging flag, only from team phones and beacons (never guests).
- Wipe-on-leave (`AppContainer`, `SettingsRepository.clearEventData`) also covers every new stored value.

## Review Focus

1. A stray touch must never send a call from the lock screen: a tile tap only opens the call screen, where a 2 s hold has to start within 3 s (user decision 2026-12-16, replacing the earlier two taps within 4 s); test the window and the hold.
2. Only the guest who sent a call can cancel it: a cancel with a wrong secret, for another alert, or for an alert with an older id scheme is ignored; test each.
3. Escalation must not ring a phone whose member already tapped "I'm coming" or that is in guest mode; it must still ring busy members after 2 minutes; test with a fake clock.
4. Switching to guest mode must stop ringing and team notifications at once, keep the team code, and wipe nothing; switching back must restore team mode without a scan; test both directions and that leaving the event still wipes everything.
5. A heartbeat without battery (older build) still decodes on the new build, and a new heartbeat is ignored, not mis-read, by the old decoder rules; test the codec both ways.
6. "I'm okay now" is optional and must never move the firefly or push status cards around: it lives inside the reserved status area; a layout test checks the firefly's position with and without it.
7. An event code with the default heartbeat (5 min) stays byte-identical to today's format, so older builds keep reading it; test that encoding.

---

### Task 1: Switch between team and guest mode without losing the team code

**Files:**
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/event/EventRepository.kt`, `app/src/main/kotlin/fairylight/sunken/dev/event/EventStore.kt`
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/ui/settings/SettingsScreen.kt`, `app/src/main/kotlin/fairylight/sunken/dev/nav/FairylightNavHost.kt`
- Modify: `core/src/main/kotlin/fairylight/core/team/TeamMessage.kt`, `TeamCodec.kt`, `TeamBoard.kt` (status "guest mode")
- Test: `app/src/test/kotlin/fairylight/sunken/dev/event/EventRepositoryTest.kt`, `SettingsScreenTest.kt`, `core/src/test/kotlin/fairylight/core/team/TeamCodecTest.kt`, `TeamBoardTest.kt`

**Interfaces:**
- Produces: `EventMode.Guest(entrance: EntranceCode, keptTeam: TeamCode? = null)`; `EventRepository.switchToGuest(): Boolean` (only from `EventMode.Team`), `EventRepository.switchToTeam(): Boolean` (only from `Guest` with `keptTeam`); the choice is persisted in `EventStore` so a restart keeps it.
- Produces: `TeamMessage.Status(..., offDuty: Boolean = false)` encoded as status byte `3`; `TeamBoard` keeps the member out of `statuses` while off duty (user decision 2026-12-16: a teammate in guest mode is removed from the People list, not shown with a pill).
- Produces: `SettingsScreen(onSwitchToGuest: (() -> Unit)?, onSwitchToTeam: (() -> Unit)?)` — rows "Switch to guest mode" (team) / "Back to team mode" (guest with kept team code).

- [ ] **Step 1: Failing tests** — `EventRepositoryTest.switching_to_guest_keeps_the_team_code_and_back_needs_no_scan` (mode becomes Guest with `keptTeam == team`, then `switchToTeam()` gives `Team(team)`; a fresh repository on the same store restores the guest choice); `leaving_in_guest_mode_removes_the_kept_team_code`; `TeamCodecTest` round-trips `Status(offDuty = true)`; `TeamBoardTest.a_member_in_guest_mode_leaves_the_list_and_comes_back_on_switching_back`, `TeamNotesTest.switching_to_guest_mode_is_announced_like_leaving_and_back_like_joining`; `SettingsScreenTest.team_phones_can_switch_to_guest_mode_and_back`.
- [ ] **Step 2: Run** `./gradlew :core:test :app:testDebugUnitTest` — expect compile failures for the new names.
- [ ] **Step 3: Implement.** Switching is not an event change: `AppContainer` must not wipe (same `eventId`). The team session closes (ringing and team notifications stop through the existing flows); before closing, `TeamSession` sends a status with `offDuty = true` (reuse the 3 s grace of `leaveEvent`). Switching back opens a new session, which re-reads held messages (`node.held()`). The People list drops off-duty members; their phones still relay messages for everyone. Confirmation dialog on switching: "This phone stops ringing for calls until you switch back. The team code stays on it."
- [ ] **Step 4: Run** the tests above and `./gradlew check` — expect PASS.
- [ ] **Step 5: Commit** "Let team members switch to guest mode and back without rescanning".

### Task 2: "I'm okay now" — cancel proof and team side

**Files:**
- Modify: `core/src/main/kotlin/fairylight/core/Message.kt` (new `GuestCancel`), `core/src/main/kotlin/fairylight/core/wire/EnvelopeCodec.kt` (type `8`), `core/src/main/kotlin/fairylight/core/MeshStore.kt` (budget `OTHER`)
- Create: `core/src/main/kotlin/fairylight/core/CancelProof.kt`
- Modify: `core/src/main/kotlin/fairylight/core/team/TeamAlertInbox.kt` (phase `CANCELLED`)
- Test: `core/src/test/kotlin/fairylight/core/CancelProofTest.kt`, `EnvelopeCodecTest.kt`, `team/TeamAlertInboxTest.kt`

**Interfaces:**
- Produces: `object CancelProof { fun newSecret(random): ByteArray /*16 bytes*/; fun alertIdFor(secret): MessageId /*first 8 bytes of SHA-256(secret)*/; fun proves(alertId, secret): Boolean }`.
- Produces: `class GuestCancel(val alertId: MessageId, val secret: ByteArray) : Body`.
- Produces: `TeamAlertPhase.CANCELLED`; `TeamAlert.cancelledByGuest` (via phase); `rings == false` for it.

- [ ] **Step 1: Failing tests** — `CancelProofTest`: `proves(alertIdFor(s), s)`; a different secret or alert id does not prove. `EnvelopeCodecTest`: `GuestCancel` round-trips; a secret that is not 16 bytes is malformed. `TeamAlertInboxTest`: `a_proven_cancel_closes_the_alert_and_stops_ringing`; `a_cancel_with_a_wrong_secret_is_ignored`; `a_cancel_arriving_before_its_alert_is_applied_when_the_alert_comes` (use the existing `Pending` mechanism).
- [ ] **Step 2: Run** `./gradlew :core:test` — expect failures.
- [ ] **Step 3: Implement.** The guest's alert id *is* `alertIdFor(secret)`, so nothing in `GuestAlert` changes and old builds still read every alert. Ignore cancels for alerts that are already resolved.
- [ ] **Step 4: Run** `./gradlew :core:test` — PASS.
- [ ] **Step 5: Commit** "Let a guest's phone prove and send that a call is cancelled".

### Task 3: "I'm okay now" — guest button, tracker and team UI

**Files:**
- Modify: `core/src/main/kotlin/fairylight/core/GuestAlertTracker.kt` (keeps the secret; `cancel()`), `app/src/main/kotlin/fairylight/sunken/dev/guest/OpenAlertStore.kt` (persists the secret)
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/ui/guest/GuestHomeViewModel.kt`, `GuestHomeScreen.kt`
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/ui/team/AlertsTab.kt`, `team/TeamNotes.kt`, `team/NotePoster.kt`
- Test: `GuestAlertTrackerTest`, `OpenAlertStoreTest`, `GuestHomeScreenTest`, `TeamHomeScreenTest`, `TeamNotesTest`

**Interfaces:**
- Consumes: Task 2 `CancelProof`, `GuestCancel`, `TeamAlertPhase.CANCELLED`.
- Produces: `GuestHomeViewModel.onImOkay()`; `GuestHomeScreen(onImOkay: () -> Unit)`; the open alert's secret survives process death.

- [ ] **Step 1: Failing tests** — `GuestHomeScreenTest.im_okay_does_not_move_the_firefly` (firefly bounds equal with and without the button, at 360 dp and at 200 % font); `GuestHomeScreenTest.an_open_call_offers_im_okay_and_asks_first` (button "I'm okay now" visible in SENT/RECEIVED/COMING, a confirm dialog "Tell the team you are okay?", then `onImOkay` once); `GuestAlertTrackerTest.cancelling_returns_to_idle_and_keeps_a_note`; `OpenAlertStoreTest.the_secret_survives_a_restart`; `TeamHomeScreenTest.a_cancelled_call_says_so_and_has_no_buttons` ("Cancelled by the guest"); `TeamNotesTest.a_cancelled_alert_note_goes`.
- [ ] **Step 2: Run** — expect failures.
- [ ] **Step 3: Implement.** Optional for the guest: a text button inside the reserved status area (no new card, nothing required to continue). `onBulbTriggered` sends with `id = CancelProof.alertIdFor(secret)`. After "I'm okay now" the guest sees a short card "The team knows you're okay" (fades after 10 s) and can call again at once. Practice mode supports it with the simulated team.
- [ ] **Step 4: Run** `./gradlew check` — PASS.
- [ ] **Step 5: Commit** "Let guests tell the team they are okay".

### Task 4: Escalate unanswered calls

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/team/Escalation.kt`
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/service/MeshService.kt` (`ringWhileNeeded`), `team/AlertRinger.kt`, `ui/team/AlertsTab.kt`
- Test: `app/src/test/kotlin/fairylight/sunken/dev/team/EscalationTest.kt`, `AlertRingerTest.kt`, `TeamHomeScreenTest.kt`

**Interfaces:**
- Produces: `const val ESCALATE_AFTER_MILLIS = 120_000L`; `fun ringPlan(alerts: List<TeamAlert>, monoNow: Long, busy: Boolean): RingPlan?` with `data class RingPlan(val alert: TeamAlert, val escalated: Boolean)`.
- Produces: `AlertRinger.update(alertId, place, teammate, escalated: Boolean = false)` — escalated re-posts (even for the same alert) and forces full alarm volume unless the event's silent-alarms rule applies.

- [ ] **Step 1: Failing tests** — `EscalationTest`: a busy member is not rung for a new call; after 2 min without "I'm coming" everyone is rung and `escalated == true`; a call someone is coming to never escalates; cancelled/resolved never ring. `AlertRingerTest.an_escalation_rings_again_at_full_volume`. `TeamHomeScreenTest.an_unanswered_call_says_for_how_long` ("Nobody coming for 2 min").
- [ ] **Step 2: Run** — failures.
- [ ] **Step 3: Implement.** `ringWhileNeeded` combines alerts, the session's busy flag and a 10 s tick into `ringPlan`. User decision 2026-12-16: busy members are only rung once a call escalates.
- [ ] **Step 4: Run** `./gradlew check` — PASS.
- [ ] **Step 5: Commit** "Ring everyone louder when nobody answers a call within 2 minutes".

### Task 5: Battery in the network heartbeat

**Files:**
- Modify: `core/src/main/kotlin/fairylight/core/team/TeamMessage.kt` (`Neighbors.battery: Int?`, `charging: Boolean`), `TeamCodec.kt`, `NetworkMap.kt`
- Create: `app/src/main/kotlin/fairylight/sunken/dev/team/BatteryReader.kt`
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/team/TeamSession.kt` (`sendHeartbeat`), `AppContainer.kt`
- Test: `TeamCodecTest`, `NetworkMapTest`, `BatteryReaderTest`, `TeamSessionTest`

**Interfaces:**
- Produces: `NetworkDevice.battery: Int?`, `NetworkDevice.charging: Boolean`; `TeamSession(battery: () -> BatteryLevel?)` with `data class BatteryLevel(val percent: Int, val charging: Boolean)`.
- Produces: `SettingsRepository.shareBattery: Flow<Boolean>` (default on) and `setShareBattery(Boolean)`; Settings › "Share battery level" switch (team phones and anchors). Off: heartbeats carry "unknown" (255) and the others show no battery for this phone.

- [ ] **Step 1: Failing tests** — codec: `Neighbors` with battery 34/charging round-trips; bytes of a heartbeat without battery (built by hand in the test) still decode with `battery == null`. `NetworkMapTest.the_newest_report_carries_the_battery`. `TeamSessionTest.heartbeats_carry_the_battery`; `TeamSessionTest.with_battery_sharing_off_heartbeats_say_unknown`; `SettingsRepositoryTest.battery_sharing_is_on_by_default_and_can_be_switched_off`; `SettingsScreenTest.team_phones_can_stop_sharing_their_battery`. `BatteryReaderTest` (Robolectric `ShadowBatteryManager`).
- [ ] **Step 2: Run** — failures.
- [ ] **Step 3: Implement.** Encode battery after `heard` as one byte (0–100, 255 = unknown) plus one byte charging; the decoder accepts both lengths. Guests never send heartbeats, so guest batteries are never reported.
- [ ] **Step 4: Run** `./gradlew check` — PASS.
- [ ] **Step 5: Commit** "Report the battery of team phones and beacons in their heartbeat".

### Task 6: Battery in People, the network list and the graph

**Files:**
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/ui/team/TeamToolsTab.kt` (People rows), `NetworkScreen.kt`, `NetworkGraph.kt`, `TeamUi.kt`, `TeamViewModel.kt`
- Test: `TeamHomeScreenTest`, `NetworkScreenTest`

**Interfaces:**
- Consumes: Task 5 `NetworkDevice.battery/charging`.
- Produces: `TeamUi.batteries: Map<Long, BatteryLevel>` (by member id, from the newest network report).

- [ ] **Step 1: Failing tests** — People row shows "34 %" with a battery icon and "charging" when charging; under 20 % and not charging it is in the error colour with TalkBack text "Battery low, 15 %"; the network list and graph label show the same for beacons ("Bar · 15 %").
- [ ] **Step 2: Run** — failures.
- [ ] **Step 3: Implement** with Material Symbols battery icons as vector drawables (same approach as `ic_kind_*`).
- [ ] **Step 4: Run** `./gradlew check` — PASS.
- [ ] **Step 5: Commit** "Show the battery of teammates and beacons".

### Task 7: Heartbeat interval chosen by the organizer

**Files:**
- Modify: `core/src/main/kotlin/fairylight/core/event/EventInfo.kt` (`heartbeatMinutes: Int = 5`, 1..10), `CodeFormat.kt`
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/ui/organizer/NewEventViewModel.kt`, `NewEventScreen.kt`, `team/TeamSession.kt` (heartbeat loop), `ui/team/NetworkScreen.kt` (silent after 3 intervals)
- Test: `CodeFormatTest`, `NewEventViewModelTest`, `NewEventScreenTest`, `TeamSessionTest`, `NetworkScreenTest`

**Interfaces:**
- Produces: `EventInfo.heartbeatMinutes`; `silentAfterMillis(event)` = 3 × (interval + 30 s jitter) replacing the constant `SILENT_AFTER_MILLIS`.

- [ ] **Step 1: Failing tests** — codec: 1..10 round-trip; a code with 5 encodes byte-identical to the current format (older builds keep reading default codes); 0 and 11 are malformed. View model: default 5, set 1..10, clamps out-of-range. Screen: a slider "Network check: every 5 min" with steps 1–10 and the hint "Shorter shows problems sooner but uses more battery. 5 min suits most events." Session: heartbeats follow the event's interval. Network: a device is silent after three missed intervals of the event.
- [ ] **Step 2: Run** — failures.
- [ ] **Step 3: Implement.** In the code, the interval goes into a new format version only when it is not 5 (format 4: one byte after the flags); format 3 codes mean 5.
- [ ] **Step 4: Run** `./gradlew check` — PASS.
- [ ] **Step 5: Commit** "Let the organizer choose how often team phones and beacons report".

### Task 8: Call from the lock screen (Quick Settings tile)

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/guest/GuestCaller.kt` (shared by the guest home and the tile), `app/src/main/kotlin/fairylight/sunken/dev/guest/CallTileService.kt`
- Modify: `ui/guest/GuestHomeViewModel.kt` (uses `GuestCaller`), `AppContainer.kt`, `AndroidManifest.xml`
- Test: `GuestCallerTest`, `CallTileTest` (pure state machine)

**Interfaces:**
- Produces: `GuestCaller.call(): Boolean` (false when not in guest mode, a call is open, or setup is not done); `sealed interface TileState { Unavailable; Ready; Armed(untilMillis); Sent(phase) }` with `fun next(state, tapAt): TileState`.

- [ ] **Step 1: Verify** against the official `TileService` documentation that `onClick` runs on a locked phone without `unlockAndRun` and that `requestListeningState` updates a locked tile; record the result in the plan's ledger (mark ASSUMPTION if unverifiable).
- [ ] **Step 2: Failing tests** — first tap arms ("Tap again to call"), a second tap within 4 s calls once, after 4 s it disarms; the tile is unavailable without a guest code ("Scan the guest code first") and in team mode; while a call is open it shows its status.
- [ ] **Step 3: Implement.** Accidental calls (user question 2026-12-16): a tile only supports tap (long-press opens app settings), so no hold is possible; the guard is two taps within 4 s, a short vibration on arming, the confirmation vibration on sending, and "I'm okay now" to take a call back. Hardware keys are not used: apps get no power-button events, volume keys only reach a foreground app or an accessibility service (Play policy restricts those to accessibility use), and repeated power presses are Android's own Emergency SOS. Nothing appears on the lock screen beyond the tile text (discretion).
- [ ] **Step 4: Run** `./gradlew check` — PASS; install on both phones and add the tile by hand.
- [ ] **Step 5: Commit** "Let guests call the team from the lock screen".

### Task 9: Spec and device checklist

**Files:** Modify `docs/superpowers/specs/2026-12-13-fairylight-poc-design.md`, `docs/manual-test.md`.

- [ ] **Step 1:** Spec: guest mode switch (removed from People, nothing wiped), cancel proof (alert id = hash of the guest's secret), escalation (2 min; busy members only then), battery in heartbeats (team phones and beacons only; can be switched off), heartbeat interval (1–10 min, default 5, in the code), lock-screen tile (two taps; no hardware keys, and why).
- [ ] **Step 2:** Manual checks for each feature on two or three phones, including a locked phone in a pocket.
- [ ] **Step 3: Commit** "Describe calls from the lock screen, cancelling, escalation, guest mode and battery".

---

## Not in this plan (decided 2026-12-16)

- Categories for a guest call ("what kind of help") — dropped.
- Report after the event — dropped.
- On/off duty states — replaced by the guest-mode switch (Task 1).
