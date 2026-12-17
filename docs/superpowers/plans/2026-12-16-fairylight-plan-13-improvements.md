# Plan 13 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The nine improvements of the plan-13 design, each a working, tested commit.

**Architecture:** Changes stay in the existing layers: core (event code flag), settings repository (per-event wristband
number), view models (new-event form, guest call), Compose screens, MeshService (farewell grace), and a new host card
emulation service for NFC with a pure Type 4 tag/NDEF encoder that unit tests can drive.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), DataStore, Robolectric, Android HCE (HostApduService).

**Spec:** docs/superpowers/specs/2026-12-16-plan-13-improvements-design.md

## Global Constraints
- Texts match the existing ones in length and style, in English and German (values/ and values-de/).
- One concern per commit; `./gradlew check` green before each commit.
- No new dependencies.
- Event code flag for loud alarms: 32; older app versions must still decode codes with it (they ignore unknown flags only if KNOWN_FLAGS allows — verify and keep decoding working).

## Review Focus
1. Leaving while an alert rings or while offline: the UI returns at once and the "left" status still goes out when the radio is up.
2. A code with both silent and loud set (hand-made): decoding must not ring loud and silent at once — silent wins.
3. NFC while the codes screen is not visible: the service must answer "not found" and offer nothing.
4. Joining an event that asks only for names: no wristband prompt; leaving wipes the saved number.
5. A saved number is sent once per call, also for calls from the lock-screen tile.

---

### Task 1: Default event name "Party on <weekday>"
**Files:** ui/organizer/NewEventViewModel.kt, nav host factory, values(-de)/strings.xml; test NewEventViewModelTest.
- [ ] Test: `partyName("Party on %1$s", <Wednesday millis>, zone, Locale.ENGLISH) == "Party on Wednesday"` and German "Party am Mittwoch".
- [ ] Implement `fun partyName(template: String, now: Long, zone: ZoneId, locale: Locale): String` (weekday "EEEE", cut at MAX_NAME_LENGTH); nav host passes the localized template.
- [ ] Commit "Name new events after the weekday's party".

### Task 2: Guests tell their wristband number by default
- [ ] Test: `NewEventState` default identity is WRIST_NUMBER. Implement. Commit "Ask guests for their wristband number by default".

### Task 3: Debug screen from About on every phone
- [ ] Remove the team/debug-build condition in FairylightNavHost; update the PoC spec line. Commit "Open the debug screen from About on every phone".

### Task 4: Build info in About
- [ ] buildConfigField GIT_SHA from `git rev-parse --short=7 HEAD` via providers.exec (fallback "dev"); settings_version "Version %1$s · Build %2$d · %3$s". Test SettingsScreen shows it. Commit "Show the build number and commit in About".

### Task 5: Loud alarms
**Files:** core EventInfo.kt, CodeFormat.kt (+test), team/AlertPrefs.kt (+test), NewEventViewModel/Screen (+test), nav host alert rule, strings.
- [ ] Tests: code round trip keeps loudAlarms; AlertPrefs.within(loud) = full volume + ringWhenSilent; silent wins if both; turning one on turns the other off in the form.
- [ ] Implement; switch below "Silent alarms" with the same row style. Commit "Let organizers make every team phone ring loud".

### Task 6: Report groups open with an animation
- [ ] FeedCardLayout takes onClick and uses Card(onClick) (ripple clipped to the shape); folded reports in AnimatedVisibility (expand/shrink) with a rotating arrow. Existing fold test stays green. Commit "Animate opening report groups and clip their tap effect".

### Task 7: Leaving is instant
- [ ] Test: after leaveEvent() returns, mode is None without waiting LEAVE_GRACE_MILLIS (virtual time); the leaving status was sent.
- [ ] Implement: announce, then leave at once; AppContainer.farewellUntil; MeshService waits until then before shutting down. Commit "Leave events at once and send the goodbye in the background".

### Task 8: Wristband number up front
**Files:** settings/SettingsRepository.kt (+test), ui/guest/GuestHomeViewModel.kt (+test), scan result / guest home prompt, SettingsScreen "Tonight's event" section, nav host, strings.
- [ ] Tests: number stored per event, wiped by clearEventData, ignored for another event; a call sends the saved number once (WristNumber message) and marks it sent.
- [ ] Implement prompt after joining (dialog with number field, Save/Skip), the settings section and dialog. Commit "Ask guests for their wristband number when they join".

### Task 9: NFC invite
**Files:** nfc/Type4Tag.kt (+test), nfc/NfcInviteService.kt, res/xml/nfc_invite_aid.xml, manifest, CodesScreen.kt, incoming/SharedCode.kt (+test), setup guide, strings.
- [ ] Tests: NDEF URI record for the entrance link (prefix 0x04), MIME record for the team code; Type 4 tag APDU flow (SELECT AID → OK, SELECT CC → CC bytes, SELECT NDEF → READ BINARY returns NLEN + message); nothing offered → 6A82.
- [ ] Implement; CodesScreen offers the visible code while shown; MainActivity reads NDEF_DISCOVERED. Commit "Hand over event codes by holding phones together".

### Task 10: Docs and phone
- [ ] manual-test.md checks for all items; install the staging build on the phone.
