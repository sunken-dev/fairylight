# Plan 18: Settings redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** One Profile page behind an account icon, tonight's event first, instead of Settings plus the More tab; simpler People and Alerts tabs.

**Architecture:** The existing settings route becomes the Profile page: name card, event tiles, and two tiles leading to new pages (This phone, Help and app). The More tab's parts move one task at a time, and the tab goes last, so every commit is a working app. Mesh, stored data and what each setting does stay as they are.

**Tech Stack:** Kotlin, Jetpack Compose Material 3, Navigation 3, Robolectric Compose tests.

**Spec:** docs/superpowers/specs/2026-12-24-settings-redesign-design.md (mockup beside it)

## Global Constraints

- Paths below: `MAIN` = `app/src/main/kotlin/fairylight/sunken/dev`, `TEST` = `app/src/test/kotlin/fairylight/sunken/dev`.
- Every new text in `values/strings.xml` and `values-de/strings.xml`, with the exact copy given here. German says "du".
- `./gradlew check` is green before every commit. One logical change per commit, in the repository's message style (`git log -5`). No attribution to an LLM or agent anywhere.
- Comments describe the steady state, never the change.
- A test is moved or rewritten only where its behaviour moved; none is skipped. The spec's table "Where today's entries go" lists the only things that are dropped.
- Touch targets at least 48 dp. Nothing jumps when state loads. No text cut at font scale 1.5, in English or German, upright or sideways.
- Code names stay (`Route.Settings`, `SettingsScreen`, `SettingsViewModel`, `settings_*`); only what people read says Profile.
- Remove strings, parameters and functions that a task leaves without a use, in that same task.

## Review Focus

1. A name that starts with an emoji or a space: the icon shows the whole first character, never half of one. Pinned in Task 6.
2. An event name of one 60-letter word, or of signs only: the title stays on one line with "· Team" whole. Pinned in Task 2.
3. Several long messages to guests while an alert is open: the alert stays on top and every message can be reached. Pinned in Task 3.
4. The profile page opened before the team session runs: Free / Busy keeps its place, cannot be tapped, and nothing crashes. Pinned in Task 7.
5. The phone leaves the event or changes mode while a group page is open: team-only rows disappear and nothing crashes. Pinned in Task 4.

---

### Task 1: "Slide", not "Slide or hold"

**Files:**
- Modify: both `strings.xml` (`team_share_slide`, `codes_new_version_slide`)
- Test: `TEST/ui/organizer/CodesScreenTest.kt`, `TEST/ui/common/SlideToConfirmTest.kt`

- [ ] **Step 1:** Replace the label in both test files: "Slide to share", "Slide to make a new version". Run `./gradlew :app:testDebugUnitTest --tests '*CodesScreenTest*'`. Expected: FAIL, no such node.
- [ ] **Step 2:** Set the strings. EN "Slide to share", "Slide to make a new version". DE "Zum Teilen schieben", "Zum Neuerstellen schieben". `SlideToConfirm` itself stays: holding still works, and its hold tests stay as they are.
- [ ] **Step 3:** Update the wording in `docs/manual-test.md` and `docs/screen-map.md`. Run `./gradlew check`: PASS. Commit.

### Task 2: The event's name in the team title

**Files:**
- Create: `MAIN/ui/team/TeamTitle.kt`
- Modify: `MAIN/ui/team/TeamHomeScreen.kt`, both `strings.xml`
- Test: create `TEST/ui/team/TeamTitleTest.kt`; modify `TeamHomeScreenTest.kt`, `TeamHomeWindowSizesTest.kt`, `ChatTabTest.kt`

**Interfaces:**
- Produces: `internal fun eventInitials(name: String): String?` (null with fewer than two words); `internal fun fittingEventName(name: String, fits: (String) -> Boolean): String`; `@Composable internal fun TeamTitle(eventName: String)`.

- [ ] **Step 1: Failing tests** in `TeamTitleTest`:

```kotlin
assertEquals("SCPITG", eventInitials("Summer closing party in the garden"))
assertEquals("MG", eventInitials("Mittsommernacht Gartenfest"))
assertEquals("SCP 2026", eventInitials("Summer closing party 2026"))
assertEquals("R 2026 G", eventInitials("Rave 2026 Garden"))
assertEquals("SB", eventInitials("Sommer & Bass"))
assertEquals("SC", eventInitials("Summer Closing-Celebration"))
assertNull(eventInitials("Sommernacht"))
assertNull(eventInitials("– &"))
assertEquals("Rave Night", fittingEventName("Rave Night") { true })
assertEquals("RN", fittingEventName("Rave Night") { it.length <= 4 })
assertEquals("Mitt…", fittingEventName("Mittsommernacht") { it.length <= 5 })
assertEquals("…", fittingEventName("Mittsommernacht") { false })
```

- [ ] **Step 2:** Run `--tests '*TeamTitleTest*'`: FAIL, unresolved references.
- [ ] **Step 3:** Implement. Words are split at whitespace and stripped of leading signs; empty ones drop out. A word starting with a digit stays whole, set apart by spaces; of every other word the first letter counts, in capitals. `fittingEventName` tries the full name, then the initials, then the initials (or the single word) cut from the end with "…".
- [ ] **Step 4: Failing screen tests.** `the_title_names_the_event_on_every_tab`: "Kellerparty · Team" is shown on each tab with equal bounds. `a_long_event_name_becomes_its_initials_and_is_read_out_in_full`: at `w360dp`, "Summer closing party in the garden" shows "SCPITG · Team" and the node's content description is the full name plus " · Team". `one_very_long_word_keeps_team_whole`: 60 letters, font scale 1.5, one line, text ends with "… · Team". Existing assertions on "Team" as the title change to the new title.
- [ ] **Step 5:** Implement `TeamTitle`: string `team_title_event` = "%1$s · Team" in both languages, `BoxWithConstraints` in the bar's `titleContent` (its `maxWidth` is the room the bar leaves), `rememberTextMeasurer` for `fits`. So the room is the same on every tab, the other tabs keep an empty 48 dp place where Chat has its menu, if the event has chat. The bar's and the chat search's pane title use the full name. The tour keeps "Tour".
- [ ] **Step 6:** `./gradlew check`: PASS. Commit.

### Task 3: People tab with two tiles, messages to guests on Alerts

**Files:**
- Create: `MAIN/ui/common/Tiles.kt`, `MAIN/ui/team/GuestMessages.kt` (`PublicAlertDialog` and the remove dialog move here from `MoreTab.kt`)
- Modify: `TeamToolsTab.kt`, `AlertsTab.kt`, `MoreTab.kt`, `TeamHomeScreen.kt`, `MAIN/team/TeamPracticeSession.kt`, both `strings.xml`
- Create: `app/src/main/res/drawable/ic_group.xml` (Material "group", for the People tab)
- Test: create `TEST/ui/common/TilesTest.kt`; modify `TeamHomeScreenTest.kt`, `TeamHomeWindowSizesTest.kt`

**Interfaces:**
- Produces:

```kotlin
data class TileSpec(val icon: Painter, val title: String, val summary: String?, val opensPage: Boolean = false, val onClick: () -> Unit)
/** Equal heights per row; with an odd count in two columns the first tile is full width. */
@Composable fun TileGrid(tiles: List<TileSpec>, modifier: Modifier = Modifier)
@Composable internal fun ShownToGuests(messages: List<ShownPublicAlert>, onRemove: (MessageId) -> Unit)
```

- [ ] **Step 1: Failing tests for `TileGrid`:** two tiles share a row at equal height even when one title wraps; three tiles at `w411dp` put the first alone at full width; three tiles at `w891dp-h411dp` share one row; at font scale 2 and `w320dp` there is one column and no word is cut (use the helpers in `Overflow.kt`); each tile is one button whose merged text is title and summary; `opensPage` draws an outline and an arrow.
- [ ] **Step 2:** Run them: FAIL. Implement `Tiles.kt`: filled tiles `surfaceContainerHigh`, `MaterialTheme.shapes.card`, `IconBadge` colours as in settings rows; columns = 3 when wider than tall, else 2, reduced until the longest word of every title fits. Run: PASS.
- [ ] **Step 3: Failing tests for the tabs.**
  - People shows the tiles "Missing person" and "Message to all guests" above "Teammates"; with `missingPersons = false` or `publicAlerts = false` the other is full width; with both off "Teammates" comes first.
  - Sending a message calls `sendPublicAlert`, opens Alerts and shows "Message sent. See it under Alerts."
  - Alerts shows "Shown to guests" below an open alert and above "Earlier"; Remove asks first and calls `withdrawPublicAlert`; without messages the heading is absent; the filter leaves the section alone; the tab's badge does not count messages.
  - With three 200-letter messages and an open alert at `w360dp-h640dp`, "I'm coming" is in view on opening and each message can be scrolled to.
  - The existing public alert and missing person tests move from "More" to the new places.
- [ ] **Step 4:** Implement. `ShownToGuests` goes into `AlertsTab`'s header after the open alerts (`PinnedHeaderList` already scrolls everything when the header is too tall). `TeamToolsTab` gains `onSentToGuests: () -> Unit`, handled like `onReportedMissing`. The tour's event gets `publicAlerts = false`, because nothing can be sent there. "My status" stays until Task 7.

| String | EN | DE |
|---|---|---|
| `missing_tile` | Missing person | Vermisste Person |
| `missing_tile_summary` | Report to the team | Dem Team melden |
| `public_alert_showing` | Shown to guests | Für Gäste sichtbar |
| `public_alert_sent` | Message sent. See it under Alerts. | Nachricht gesendet. Du siehst sie unter Alarme. |

- [ ] **Step 5:** `./gradlew check`: PASS. Commit in two steps: `TileGrid` with its tests, then the tabs.

### Task 4: The pages "This phone" and "Help and app"

**Files:**
- Create: `MAIN/ui/settings/ThisPhoneScreen.kt`, `MAIN/ui/settings/HelpAndAppScreen.kt`, `MAIN/ui/settings/SettingsRows.kt` (the row composables move here from `SettingsScreen.kt`, now `internal`)
- Modify: `SettingsScreen.kt`, `MAIN/nav/Routes.kt`, `MAIN/nav/FairylightNavHost.kt`, both `strings.xml`
- Test: create `TEST/ui/settings/ThisPhoneScreenTest.kt`, `HelpAndAppScreenTest.kt`; modify `SettingsScreenTest.kt`, `AccessibilityChecksTest.kt`

**Interfaces:**
- Consumes: `TileSpec`, `TileGrid` (Task 3).
- Produces: `Route.ThisPhone`, `Route.HelpAndApp` (data objects), and

```kotlin
@Composable fun ThisPhoneScreen(ui: SettingsUi, onBack: () -> Unit, onAlertSettings: () -> Unit, onShareBattery: (Boolean) -> Unit, onWifiRangeExtender: (Boolean) -> Unit, onSetupGuide: () -> Unit)
@Composable fun HelpAndAppScreen(event: EventSettingsState, onBack: () -> Unit, onGuestTour: () -> Unit, onTeamTour: () -> Unit, onShareApp: () -> Unit, onEventHistory: () -> Unit, onAboutTapped: () -> Unit)
```

- [ ] **Step 1: Failing tests.** This phone, in order: Alert sound, Share battery level, Wi-Fi range extender, Setup guide, Language for a team; a guest and a phone without an event have neither of the first two (this replaces `the_alert_sound_page_is_always_offered`); changing `ui` from TEAM to NONE while shown removes them. Help and app, in order: Take a tour, Share the app, Event history, About; no Event history without an event; on a team phone "Take a tour" opens a dialog with "Guest tour" and "Team tour", elsewhere it starts the guest tour at once. The battery, Wi-Fi, badge colour, row alignment, share and About tests move here.
- [ ] **Step 2:** Run `--tests '*ui.settings*'`: FAIL. Implement both pages with the moved rows. Each route builds the same `SettingsViewModel` through one shared function in the nav host. Settings loses those rows and ends with the heading "Settings" and two `opensPage` tiles.
- [ ] **Step 3:** The tile summaries name only what the phone offers, with a capital first letter: team "Sound, battery, Wi-Fi, setup, language"; guest without Wi-Fi Aware "Setup, language". Test both.

| String | EN | DE |
|---|---|---|
| `settings_group_settings` | Settings | Einstellungen |
| `settings_this_phone` | This phone | Dieses Handy |
| `settings_part_*` | sound / battery / Wi-Fi / setup / language | Ton / Akku / WLAN / Einrichtung / Sprache |
| `settings_help_app` | Help and app | Hilfe und App |
| `settings_help_app_summary` | Tour, history, about | Tour, Verlauf, Info |
| `settings_help_app_summary_no_event` | Tour, share the app, about | Tour, App teilen, Info |
| `settings_tour` | Take a tour | Tour starten |
| `settings_tour_summary` (team) | Guest or team. Nothing is sent. | Gäste oder Team. Es wird nichts gesendet. |

- [ ] **Step 4:** Add both pages to the accessibility checks. `./gradlew check`: PASS. Commit.

### Task 5: Beacons and network

**Files:**
- Modify: `MAIN/ui/team/NetworkScreen.kt`, `MAIN/ui/team/NetworkViewModel.kt`, `FairylightNavHost.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt`, `MoreTab.kt`, both `strings.xml`
- Test: `NetworkScreenTest.kt`, `NetworkViewModelTest.kt`, `SettingsViewModelTest.kt`, `TeamHomeScreenTest.kt`

**Interfaces:**
- Produces: `NetworkScreen(event, devices, wallNow, onBack, onAssignBeacon: () -> Unit, onUseAsBeacon: (zoneIndex: Int) -> Unit)`; `NetworkViewModel` gains `saveBeaconZone: suspend (EventId, ZoneId) -> Unit`, `writes: CoroutineScope` and `fun serveAsBeacon(zoneIndex: Int)`, taken over from `SettingsViewModel` with its test.

- [ ] **Step 1: Failing tests.** The title is "Beacons and network"; "Assign beacon zone" and "Use this phone as a beacon" stand above the device count; the second opens the zone dialog ("Where does this phone stay?") and picking the second zone calls `onUseAsBeacon(1)`.
- [ ] **Step 2:** Run `--tests '*Network*'`: FAIL. Implement; the zone dialog moves from the nav host's settings entry into `NetworkScreen`. After picking, the nav host calls `backStack.replaceAll(Route.GuestHome)`, which then shows the beacon screen. `network_title` becomes "Beacons and network" / "Beacons und Netzwerk". Settings loses its beacon row and `SettingsUi.beaconZones`, More loses "Assign beacon zone"; More's "Network" button leads here.
- [ ] **Step 3:** `./gradlew check`: PASS. Commit.

### Task 6: The Profile page and its icon

**Files:**
- Create: `MAIN/ui/common/AccountIcon.kt`
- Modify: `SettingsScreen.kt`, `SettingsViewModel.kt`, `TeamHomeScreen.kt`, `MAIN/ui/guest/GuestHomeScreen.kt`, `MAIN/ui/join/JoinEventScreen.kt`, `FairylightNavHost.kt`, both `strings.xml`
- Test: create `TEST/ui/common/AccountIconTest.kt`; modify `SettingsScreenTest.kt`, `SettingsViewModelTest.kt`, and every test that finds the "Settings" button (`ChatTabTest`, `TeamHomeWindowSizesTest`, `GuestHomeScreenTest`), `AccessibilityChecksTest.kt`

**Interfaces:**
- Consumes: `TileGrid` (Task 3), the two routes (Task 4), `Route.Network` (Task 5).
- Produces:

```kotlin
internal fun initialOf(name: String?): String?
@Composable fun AccountIcon(name: String?, modifier: Modifier = Modifier, size: Dp = 32.dp)
@Composable fun AccountButton(name: String?, onClick: () -> Unit)
@Composable fun SettingsScreen(ui: SettingsUi, onBack: () -> Unit, actions: SettingsActions)
data class SettingsActions(val editProfile: () -> Unit = {}, val switchToTeam: () -> Unit = {}, val setWristNumber: (String) -> Unit = {}, val showCodes: () -> Unit = {}, val scan: () -> Unit = {}, val switchToGuest: () -> Unit = {}, val openNetwork: () -> Unit = {}, val leaveEvent: () -> Unit = {}, val organize: () -> Unit = {}, val openThisPhone: () -> Unit = {}, val openHelpAndApp: () -> Unit = {})
```

`SettingsUi` gains `info: EventInfo?` (`mode.event`) and loses `entrance`. `TeamHomeScreen` and `JoinEventScreen` gain `myName: String? = null`; `GuestHomeScreen` has it already.

- [ ] **Step 1: Failing tests for the icon.** `initialOf("kim")` is "K", `initialOf(" Kim")` is "K", `initialOf("👩‍🎤 Kim")` is the whole emoji, `initialOf("")` and `initialOf(null)` are null. The button is described as "Profile" and is at least 48 dp each way; without a name it shows the person icon.
- [ ] **Step 2:** Implement (`android.icu.text.BreakIterator` for the first character). Replace the gear on the three homes; its place at the edge does not change.
- [ ] **Step 3: Failing tests for the page.** Tiles in reading order: team Code, Guest mode, Beacons and network; guest with a number to give: Wristband number, Code; guest with a kept team code: Back to team mode, Wristband number, Code; guest without a number: Code alone; no event: Organize an event under the heading "Event", and no Leave event. "Code" calls `showCodes` on a team phone and `scan` on a guest phone. The heading is "Current event · Kellerparty", with "Until <date> · Help point: Bar" below it, and without the help point when the event has none (taken over from the More tests). "Share the code" is gone. Guest mode, leaving and the wristband number keep today's dialogs and tests. At font scales 1 and 1.5, upright and sideways, English and German, every entry can be scrolled into full view (reuse the helpers of `TeamHomeWindowSizesTest`).
- [ ] **Step 4:** Run: FAIL. Implement: name card (icon, name, pronouns; a tap edits), event heading and line, `TileGrid`, "Leave event" as a text button in the error colour, then the "Settings" tiles.
- [ ] **Step 5:** The new team code dialog says how teammates get the code; assert the sentence in `CodesScreenTest`.

| String | EN | DE |
|---|---|---|
| `settings_title` | Profile | Profil |
| `settings_current_event` | Current event · %1$s | Aktuelle Veranstaltung · %1$s |
| `settings_event_until` | Until %1$s | Bis %1$s |
| `settings_code` | Code | Code |
| `settings_code_share` | Share with guests or the team | Mit Gästen oder dem Team teilen |
| `settings_guest_mode` | Guest mode | Gäste-Modus |
| `codes_new_version_text`, instead of "Every teammate has to scan it." | Every teammate has to scan it: switch to guest mode, then tap Code. | Alle aus dem Team müssen ihn scannen: zum Gäste-Modus wechseln, dann auf Code tippen. |

- [ ] **Step 6:** `./gradlew check`: PASS. Commit in two steps: icon, then page.

### Task 7: Free / Busy on the Profile page, with its dot on the icon

**Files:**
- Modify: `AccountIcon.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt`, `TeamToolsTab.kt`, `TeamHomeScreen.kt`, `TeamUi.kt`, `TeamViewModel.kt`, `FairylightNavHost.kt`, both `strings.xml`
- Test: `AccountIconTest.kt`, `SettingsScreenTest.kt`, `SettingsViewModelTest.kt`, `TeamHomeScreenTest.kt`, `TeamViewModelTest.kt`

**Interfaces:**
- Produces: `AccountIcon(name, modifier, size, busy: Boolean? = null)`, `AccountButton(name, onClick, busy: Boolean? = null)` (null: no dot); `TeamUi.busy` becomes `Boolean?`, null without a session; `SettingsUi.status: MemberChoice?` with `data class MemberChoice(val busy: Boolean?)` (null: no team phone; `busy` null: no session yet); `SettingsViewModel` gains `session: StateFlow<TeamSession?>` and `fun setBusy(busy: Boolean)`; `SettingsActions.setBusy: (Boolean) -> Unit`.

- [ ] **Step 1: Failing tests.** On a team phone "Free" and "Busy" are radio buttons beside the name; tapping Busy calls `setBusy(true)`. Below stands "Rings for new alerts." or "Rings only if nobody responds."; the first tile has the same bounds for both. With `MemberChoice(null)` neither can be tapped and the bounds are the same. A guest phone, also in guest mode, has no choice. A 20-letter name at `w360dp` and font scale 1.5 puts the choice below the name, uncut. View model: `setBusy(true)` reaches the session; without a session it does nothing.
- [ ] **Step 2: Failing tests for the dot.** On every team tab the button is described as "Profile, free" or "Profile, busy". In the native graphics mode, the dot is drawn in `tertiary` while free and in `secondary` while busy, and the circle is filled while free and a solid outline without a fill while busy; the icon's bounds are the same for both. A guest's icon and one without an event have no dot, and are described as "Profile". Before the session runs there is no dot either.
- [ ] **Step 3:** Implement. The dot sits at the icon's lower end corner, 14 dp with a 2 dp ring in `background`. While busy the circle has no fill, only a solid 2 dp outline in `secondary`, with the letter in `onSecondaryContainer`. The choice is a pill of its own, not `ChoiceChips`: track in `surfaceContainerHighest` with no outline and 4 dp padding, both sides at least 48 dp to touch, the unchosen side only text in `onSurfaceVariant`. Its chosen side is filled like the status pills in `TeammateRow`: free `tertiaryContainer` with `onTertiaryContainer`, busy `secondaryContainer` with `onSecondaryContainer`. The People tab loses "My status"; `TeamActions.setBusy` and `TeamViewModel.setBusy` go, their tests move to `SettingsViewModelTest`.

| String | EN | DE |
|---|---|---|
| `settings_title_free` | Profile, free | Profil, frei |
| `settings_title_busy` | Profile, busy | Profil, beschäftigt |
| `status_free_hint` | Rings for new alerts. | Klingelt bei neuen Alarmen. |
| `status_busy_hint` | Rings only if nobody responds. | Klingelt nur, wenn niemand reagiert. |

- [ ] **Step 4:** `./gradlew check`: PASS. Commit.

### Task 8: The More tab goes

**Files:**
- Delete: `MAIN/ui/team/MoreTab.kt`
- Modify: `TeamHomeScreen.kt`, `TeamUi.kt` (`assignBeacon`, `openNetwork`), `FairylightNavHost.kt`, both `strings.xml`
- Test: `TeamHomeScreenTest.kt`, `TeamHomeWindowSizesTest.kt`

- [ ] **Step 1:** Change the tests: tabs are Alerts, Chat, People; swiping goes round through these three, and through two without chat. The tests of the More tab's layout and codes button go, as their content is tested on the Profile page (Task 6). Run `--tests '*TeamHome*'`: FAIL.
- [ ] **Step 2:** Remove the tab and what only it used. `onShowCodes` stays for the old team code banner.
- [ ] **Step 3:** Go through the spec's table "Where today's entries go" and name, for each row, the test that shows its new place; add what is missing. `./gradlew check`: PASS. Commit.

### Task 9: On the emulator, and the documents

**Files:** `docs/screen-map.md` and `docs/screen-map/`, `docs/manual-test.md`

- [ ] **Step 1:** Install the staging build on the `Pixel_7_Pro` emulator. Walk through join, guest, guest mode and team, upright and sideways, at font sizes 1 and 1.5, in English and German. Check: no jumps when switching Free / Busy or tabs, nothing cut, the team's Profile page on one upright screen at font size 1 (if it scrolls, report it). Fix what is wrong, each with a test, in its own commit.
- [ ] **Step 2:** New screenshots for the changed screens; update the screen map's sections (Settings, People, Alerts, More, Network, title) and the manual test list. Commit.
- [ ] **Step 3:** Review of the whole branch, then `./gradlew check assembleStaging`: PASS.
