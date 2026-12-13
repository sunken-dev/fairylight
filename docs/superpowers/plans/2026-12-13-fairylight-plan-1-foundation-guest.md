# Fairylight PoC – Plan 1: Foundation and guest experience (practice)

> **For agentic workers:** REQUIRED SUB-SKILL: Use subagent-driven-development (recommended) or executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A buildable, tested Android app with the reworked logo, the dark Fairylight theme, the setup guide, the guest home with the hold-to-call bulb, and the practice tutorial running the full guest flow against a simulated team phone.

**Architecture:** Two Gradle modules. `:core` is pure Kotlin/JVM and owns the mesh store, the message model, the in-memory radio and the guest alert state machine. `:app` is a single-activity Compose app (Navigation 3) that wires `:core` through one `AppContainer`. Real Bluetooth, codes/crypto and team features follow in Plans 2–4; in this plan the real (non-practice) guest home runs on a radio with no peers and therefore truthfully shows "No phone with the app nearby".

**Tech Stack:** Kotlin 2.5.0, AGP 9.5.3 (built-in Kotlin), Gradle 9.9.4 wrapper, JDK 21 via Gradle toolchains (foojay), Compose BOM 2026.12.00, Material 3, Navigation 3 1.2.2, DataStore 1.3.0, kotlinx-coroutines 1.11.0, kotlinx-serialization 1.13.0, JUnit 5 (`:core`), JUnit 4 + Robolectric 4.18.1 (`:app`).

**Spec:** `docs/superpowers/specs/2026-12-13-fairylight-poc-design.md`

**Follow-up plans (written after this one is done):** Plan 2 – event codes, QR, Tink crypto, organizer, team-mode unlock, wipe. Plan 3 – BLE transport, foreground service, meter, debug screen, heartbeat gap detection. Plan 4 – team features, anchor mode, team/organizer practice.

## Global Constraints

- Package / applicationId / namespace: `fairylight.sunken.dev`; `:core` package root `fairylight.core`.
- minSdk 26, compileSdk 37, targetSdk 37. AGP 9.5 supports at most API 37 (verified in AGP 9.5 release notes).
- Versions above are the latest stable on Maven Central / Google Maven / services.gradle.org as of 2026-12-13. Do not use alpha/beta/rc artifacts.
- Built-in Kotlin: do **not** apply `org.jetbrains.kotlin.android`. Pin KGP 2.5.0 by declaring `org.jetbrains.kotlin.jvm` and `org.jetbrains.kotlin.plugin.compose` 2.5.0 in the root `plugins {}` with `apply false` (see "Choose a Kotlin Gradle plugin version" on developer.android.com/build/migrate-to-built-in-kotlin; confirm that AGP then reports KGP 2.5.0 in `./gradlew :app:dependencies --configuration kotlinCompilerClasspath`).
- Nothing is installed outside the repo. Android SDK lives in gitignored `.android-sdk/`. Nix only via ephemeral `nix run` / `nix shell`.
- Project check command: `./gradlew check` (unit tests of both modules + Android Lint with warnings as errors). Every commit leaves it green.
- Dark-only theme, no dynamic color. Brand colors: night `#0E1020` background, firefly yellow `#FFD866` primary, cream `#F6F0E2` on-background, outline black `#131210`. Every text/background pair used must reach WCAG contrast ≥ 4.5:1 (≥ 3:1 for large text and icons).
- Accessibility: touch targets ≥ 48 dp; every icon-only control has a content description; state is never conveyed by color alone; status changes are announced (live region); layouts survive 200 % font scale; animations respect `Settings.Global.ANIMATOR_DURATION_SCALE == 0` (Compose: `LocalReducedMotion` helper defined in Task 4).
- Strings only in resources; English (`values/`) and German (`values-de/`) for every string. Per-app language via `androidResources { generateLocaleConfig = true }` and `res/resources.properties` (`unqualifiedResLocale=en`).
- Edge-to-edge (`enableEdgeToEdge()`), predictive back enabled (`android:enableOnBackInvokedCallback="true"`).
- Guest copy (verbatim, en): bulb label "Hold for 2 seconds to call the awareness team"; states "Sent – waiting for the team to receive it", "Received – waiting for someone to answer", "Someone is coming"; no peers "No phone with the app nearby. Go to the bar or the meeting point."; fallback "No answer yet. Go to the bar or the meeting point."; practice banner "Practice – nothing is sent".
- Guest timings (spec): fallback hint 2 min after Sent without Received; 5 min after Received without Coming. Hold duration 2 s.
- Commits: small, one concern each, message style "Imperative summary" (repo has no other convention). No AI attribution.

## Review Focus

1. **Holding with TalkBack / Switch Access:** the custom accessibility action must trigger the same confirm-then-send path; a TalkBack user must never be stuck. Test in Task 6.
2. **Releasing the bulb at 1.9 s or the finger sliding off:** must cancel with no message sent and no haptic "sent" pattern. Test in Task 6.
3. **Process death / rotation while an alert is open:** the guest must still see the current state, not Idle. Tracker state lives in the `AppContainer` (process) and is restored from `SavedStateHandle` for the alert id; test in Task 7.
4. **A reply for a different alert, or a forged reply:** must not advance the state. Test in Task 3.
5. **Practice traffic leaking into the real node:** practice and real nodes must be separate instances with separate radios. Test in Task 8.

---

### Task 1: Toolchain and empty, green project

**Files:**
- Create: `scripts/bootstrap-android-sdk.sh`, `.gitignore`, `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradle/wrapper/*`, `gradlew`, `gradlew.bat`, `gradle/gradle-daemon-jvm.properties`
- Create: `core/build.gradle.kts`, `core/src/main/kotlin/fairylight/core/Placeholder.kt` (deleted in Task 2), `core/src/test/kotlin/fairylight/core/SmokeTest.kt`
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/kotlin/fairylight/sunken/dev/MainActivity.kt`, `app/src/main/res/values/strings.xml`, `app/src/main/res/values-de/strings.xml`, `app/src/main/res/resources.properties`
- Create: `README.md` (how to bootstrap and build)

**Interfaces:**
- Produces: `./gradlew check` green; `./gradlew :app:assembleDebug` produces an APK; version catalog aliases used by later tasks: `libs.plugins.android.application`, `libs.plugins.kotlin.jvm`, `libs.plugins.kotlin.compose`, `libs.plugins.kotlin.serialization`, `libs.compose.bom`, `libs.androidx.material3`, `libs.androidx.navigation3.runtime`, `libs.androidx.navigation3.ui`, `libs.androidx.lifecycle.viewmodel.navigation3`, `libs.androidx.datastore.preferences`, `libs.kotlinx.coroutines.core`, `libs.kotlinx.coroutines.test`, `libs.robolectric`, `libs.androidx.compose.ui.test.junit4`.

- [ ] **Step 1: SDK bootstrap script.** `scripts/bootstrap-android-sdk.sh` downloads `commandlinetools-{mac,linux}-15641748_latest.zip` from `https://dl.google.com/android/repository/`, verifies SHA-1 (mac `b62a5d8cf63ded173b47be867be4ee058ceda6df`, linux `63523a02a975a81102238566f2a16c057d52301e`), unpacks to `.android-sdk/cmdline-tools/latest`, accepts licenses, installs `platform-tools`, `platforms;android-37`, `build-tools;37.0.0`, and writes `local.properties` with `sdk.dir`. Idempotent; `set -euo pipefail`.
- [ ] **Step 2: Run it.** `scripts/bootstrap-android-sdk.sh` → `.android-sdk/platforms/android-37` exists.
- [ ] **Step 3: Wrapper.** `nix run nixpkgs#gradle -- wrapper --gradle-version 9.9.4 --distribution-type bin`, then add `distributionSha256Sum` from `https://services.gradle.org/distributions/gradle-9.9.4-bin.zip.sha256`. Then `./gradlew updateDaemonJvm --jvm-version=21` so the daemon JDK is auto-provisioned. `settings.gradle.kts` applies `org.gradle.toolchains.foojay-resolver-convention` 1.0.0; both modules use `kotlin { jvmToolchain(21) }`.
- [ ] **Step 4: Modules.** `:core` = `kotlin("jvm")` with JUnit 5 (`kotlin-test-junit5`); `:app` = `com.android.application` + compose plugin + serialization plugin, Compose enabled, `testOptions.unitTests.isIncludeAndroidResources = true`, `lint { warningsAsErrors = true; abortOnError = true; disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion") }` (version-update checks need network and are not defects). `MainActivity` calls `enableEdgeToEdge()` and shows the app name.
- [ ] **Step 5: Smoke test** `SmokeTest.core_module_runs` asserting `1 + 1 == 2` (deleted in Task 2 once real tests exist).
- [ ] **Step 6: Verify.** `./gradlew check :app:assembleDebug` → BUILD SUCCESSFUL; KGP check from Global Constraints shows 2.5.0. If Robolectric 4.18.1 rejects SDK 37, add `app/src/test/resources/robolectric.properties` with `sdk=36` and note it in README.
- [ ] **Step 7: Commit** "Set up Gradle build with core and app modules".

### Task 2: Reworked logo, app icon and splash

**Files:**
- Create: `branding/logo.svg` (master), `branding/README.md` (how exports are produced)
- Modify: `logo.svg`, `logo.png` (regenerated from master, 1254×1254, transparent)
- Create: `app/src/main/res/drawable/ic_logo.xml`, `app/src/main/res/drawable/ic_launcher_foreground.xml`, `app/src/main/res/drawable/ic_launcher_monochrome.xml`, `app/src/main/res/mipmap-anydpi/ic_launcher.xml`, `app/src/main/res/values/colors.xml` (`ic_launcher_background` = night)
- Modify: `AndroidManifest.xml` (icon, roundIcon, splash theme via `androidx.core:core-splashscreen` 1.2.0)

- [ ] **Step 1: Draw the master** by hand in SVG primitives (no tracing), viewBox `0 0 1254 1254`, same motif as the original: two antennae, round head, heart-shaped thorax notch, two wings with six rainbow stripes, yellow abdomen, eleven rays below. Black `#131210` strokes with a cream `#F6F0E2` outer contour so it reads on dark and light. Stripe colors sampled from the original `logo.png`. Target < 15 kB.
- [ ] **Step 2: Export** with `nix run nixpkgs#librsvg -- -w 1254 -h 1254 branding/logo.svg -o logo.png`; copy master to `logo.svg`. Look at both renders (Read the PNG) at full size and at 48 px.
- [ ] **Step 3: Vector drawables** from the same geometry: `ic_logo` (full), adaptive foreground scaled so the artwork fits the 66 dp safe zone of the 108 dp canvas, monochrome = single-color silhouette.
- [ ] **Step 4: Verify** `./gradlew check :app:assembleDebug` green.
- [ ] **Step 5: Commit** "Redraw logo as clean vector and add adaptive app icon".

### Task 3: Core – messages, mesh store, guest alert tracker

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/Ids.kt`, `Message.kt`, `MeshStore.kt`, `GuestAlertTracker.kt`, `ReplyVerifier.kt`, `MonotonicClock.kt`
- Test: `core/src/test/kotlin/fairylight/core/MeshStoreTest.kt`, `GuestAlertTrackerTest.kt`
- Delete: `Placeholder.kt`, `SmokeTest.kt`

**Interfaces:**
- Produces:
  - `@JvmInline value class MessageId(val value: Long)`, `EventId(val value: Int)`, `PeerId(val value: Int)`, `ZoneId(val value: Int)`; `fun randomMessageId(random: java.security.SecureRandom): MessageId`.
  - `data class Envelope(val id: MessageId, val eventId: EventId?, val origin: PeerId, val hops: Int, val ageMillis: Long, val body: Body)`
  - `sealed interface Body { val urgent: Boolean }` with `data class GuestAlert(val zone: ZoneId?)` (urgent), `data class AlertReply(val alertId: MessageId, val kind: ReplyKind, val signature: ByteArray)` (urgent; equals/hashCode use `contentEquals`), `data class WristNumber(val alertId: MessageId, val ciphertext: ByteArray)` (not urgent). `enum class ReplyKind { RECEIVED, COMING }`.
  - `fun interface MonotonicClock { fun nowMillis(): Long }`
  - `class MeshStore(clock: MonotonicClock, maxHops: Int = 8, alertsPerOriginPerMinute: Int = 3)` with `fun offer(envelope: Envelope): Boolean` (true = new and accepted), `fun current(id: MessageId): Envelope?` (age = carried age + time held), `fun ids(): Set<MessageId>`, `fun missingFor(theirIds: Set<MessageId>): List<Envelope>` (urgent first, then oldest first), `fun forwardable(env: Envelope): Envelope?` (hops+1, null when `hops + 1 > maxHops`).
  - `fun interface ReplyVerifier { fun verify(reply: AlertReply, eventId: EventId?): Boolean }`
  - `class GuestAlertTracker(clock: MonotonicClock, verifier: ReplyVerifier?)` with `val state: StateFlow<GuestAlertState>`, `fun onSent(alert: Envelope)`, `fun onReceived(env: Envelope)`, `fun onPeersChanged(count: Int)`, `fun tick()`, `fun restore(alertId: MessageId, phase: GuestPhase, sentAtMillis: Long)`.
  - `enum class GuestPhase { IDLE, SENT, RECEIVED, COMING }`; `data class GuestAlertState(val phase: GuestPhase, val alertId: MessageId?, val noPeersNearby: Boolean, val showFallback: Boolean, val hasEventCode: Boolean)`.

- [ ] **Step 1: Failing MeshStore tests:**
  - `duplicate_offer_is_rejected`: second `offer` of same id → false, `ids().size == 1`.
  - `age_grows_while_held`: offer with `ageMillis = 1_000`, advance fake clock 4_000 → `current(id)!!.ageMillis == 5_000`.
  - `missing_lists_urgent_first`: store a WristNumber then a GuestAlert; `missingFor(emptySet())` → GuestAlert first.
  - `fourth_alert_from_same_origin_within_a_minute_is_dropped`; `alert_after_a_minute_is_accepted`.
  - `forwarding_stops_at_max_hops`: `forwardable(env.copy(hops = 8)) == null`.
- [ ] **Step 2:** `./gradlew :core:test` → FAIL (unresolved references).
- [ ] **Step 3:** Implement `Ids.kt`, `Message.kt`, `MonotonicClock.kt`, `MeshStore.kt` (map by id; per-origin sliding window of alert timestamps).
- [ ] **Step 4:** `./gradlew :core:test` → PASS.
- [ ] **Step 5: Failing tracker tests:**
  - `sent_then_valid_received_then_coming`: phases SENT → RECEIVED → COMING.
  - `reply_for_other_alert_is_ignored`; `reply_failing_verification_is_ignored`; `coming_without_received_goes_straight_to_coming` (a valid COMING implies received).
  - `without_verifier_stays_sent_and_reports_no_event_code`: verifier null → `hasEventCode == false`, any reply ignored.
  - `fallback_after_two_minutes_without_received` (tick at 119_999 → false, 120_000 → true); `fallback_five_minutes_after_received_without_coming`; `fallback_cleared_by_coming`.
  - `no_peers_flag_follows_peer_count`.
  - `restore_resumes_phase_and_timers`.
- [ ] **Step 6:** FAIL → implement `GuestAlertTracker` → PASS.
- [ ] **Step 7: Commit** "Add core mesh store and guest alert tracker".

### Task 4: Core – mesh node and in-memory radio

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/Radio.kt`, `MeshNode.kt`, `InMemoryRadio.kt`
- Test: `core/src/test/kotlin/fairylight/core/MeshNodeTest.kt`

**Interfaces:**
- Consumes: Task 3 types.
- Produces:
  - `interface Radio { val peers: StateFlow<Set<PeerId>>; val incoming: Flow<Envelope>; suspend fun broadcast(envelope: Envelope) }` (implemented by `InMemoryRadio` here and the BLE radio in Plan 3).
  - `class InMemoryAir` – a shared medium: `fun radioFor(peer: PeerId): Radio`, `fun link(a: PeerId, b: PeerId)`, `fun unlink(a: PeerId, b: PeerId)`; delivery only between linked peers.
  - `class MeshNode(val self: PeerId, private val radio: Radio, private val store: MeshStore, scope: CoroutineScope)` with `val delivered: SharedFlow<Envelope>` (each new message once), `val peers: StateFlow<Set<PeerId>>`, `suspend fun send(body: Body, eventId: EventId?): Envelope`. Every newly accepted message is re-broadcast via `store.forwardable`.

- [ ] **Step 1: Failing tests** (`runTest`, `StandardTestDispatcher`):
  - `message_reaches_node_never_in_range_of_sender`: A–B–C linked as a line; A sends GuestAlert; C's `delivered` emits it with `hops == 2`.
  - `duplicates_delivered_once`: triangle A–B–C; C receives exactly one copy.
  - `peers_reflect_links`: link/unlink updates `peers`.
- [ ] **Step 2:** FAIL → implement → PASS (`./gradlew :core:test`).
- [ ] **Step 3: Commit** "Add mesh node with in-memory radio".

### Task 5: App – theme, container, settings store, navigation shell

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/FairylightApp.kt` (`Application`, holds `AppContainer`), `AppContainer.kt`
- Create: `.../ui/theme/Color.kt`, `Theme.kt` (`FairylightTheme`), `Type.kt`, `ReducedMotion.kt`
- Create: `.../settings/SettingsRepository.kt`
- Create: `.../nav/Routes.kt`, `.../nav/FairylightNavHost.kt`
- Create: `.../ui/settings/SettingsScreen.kt`
- Test: `app/src/test/kotlin/fairylight/sunken/dev/ui/theme/ContrastTest.kt`, `.../settings/SettingsRepositoryTest.kt`

**Interfaces:**
- Produces:
  - `fun contrastRatio(foreground: Color, background: Color): Double` (WCAG 2.x relative luminance) in `Color.kt`.
  - `@Composable fun FairylightTheme(content: @Composable () -> Unit)`; `val LocalReducedMotion: ProvidableCompositionLocal<Boolean>`.
  - `class SettingsRepository(dataStore: DataStore<Preferences>)` with `val setupDone: Flow<Boolean>`, `val tutorialDone: Flow<Boolean>`, `val vendorStepConfirmed: Flow<Boolean>`, and `suspend fun setSetupDone(v: Boolean)`, `setTutorialDone`, `setVendorStepConfirmed`.
  - `class AppContainer(context: Context)` exposing `settings: SettingsRepository`, `realNode: MeshNode` (no-peer radio until Plan 3), `realTracker: GuestAlertTracker` (verifier null until Plan 2). Task 8 adds `fun newPracticeSession(scope: CoroutineScope): PracticeSession`.
  - `@Serializable sealed interface Route : NavKey` with `Welcome`, `Setup`, `Practice`, `GuestHome`, `Settings`. Start: `Welcome` if `!setupDone`, else `GuestHome`.
  - Settings rows: "Practice", "Setup guide", "Language" (opens `Settings.ACTION_APP_LOCALE_SETTINGS` on API 33+, hidden below), "About" (version).
- [ ] **Step 1: Failing tests:** `ContrastTest.all_theme_text_pairs_reach_aa` iterates every (onX, X) pair in the color scheme and the practice-banner pair and asserts ≥ 4.5; `contrast_of_black_on_white_is_21`. `SettingsRepositoryTest.flags_default_false_and_persist` (temp-file DataStore).
- [ ] **Step 2:** FAIL → implement → PASS (`./gradlew :app:testDebugUnitTest`).
- [ ] **Step 3:** Wire `MainActivity` → `FairylightTheme { FairylightNavHost() }`; screens not yet built are placeholders with a title. `./gradlew check` green.
- [ ] **Step 4: Commit** "Add theme, settings store and navigation shell".

### Task 6: Hold-to-call bulb

**Files:**
- Create: `app/src/main/kotlin/fairylight/sunken/dev/ui/guest/BulbButton.kt`
- Test: `app/src/test/kotlin/fairylight/sunken/dev/ui/guest/BulbButtonTest.kt` (Robolectric + `createComposeRule`, `mainClock.autoAdvance = false`)

**Interfaces:**
- Produces: `@Composable fun BulbButton(onTriggered: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier, holdMillis: Long = 2_000)`. Pointer: press starts a progress ring; release or pointer leaving bounds before `holdMillis` cancels; reaching it calls `onTriggered` once and performs `HapticFeedbackConstants.CONFIRM` (API 30+) / `LONG_PRESS`. Semantics: `role = Role.Button`, content description = bulb label, `customActions = listOf(CustomAccessibilityAction(label = "Call the awareness team"))` which opens a confirm dialog (confirm → `onTriggered`). Size ≥ 200 dp; the glow pulses only when `!LocalReducedMotion.current`.
- [ ] **Step 1: Failing tests:** `hold_two_seconds_triggers_once`; `release_at_1900ms_does_not_trigger`; `moving_out_of_bounds_cancels`; `accessibility_action_asks_for_confirmation_then_triggers`; `disabled_bulb_ignores_input`.
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3: Commit** "Add hold-to-call bulb with accessible alternative".

### Task 7: Guest home

**Files:**
- Create: `.../ui/guest/GuestHomeScreen.kt`, `GuestHomeViewModel.kt`, `GuestStatusCard.kt`, `WristNumberField.kt`, `.../haptics/ReplyHaptics.kt`
- Test: `.../ui/guest/GuestHomeViewModelTest.kt`, `GuestHomeScreenTest.kt`

**Interfaces:**
- Consumes: `MeshNode`, `GuestAlertTracker` (Tasks 3–4), `BulbButton` (Task 6), `SetupBanner` slot (Task 9 fills it; here a `@Composable () -> Unit` parameter defaulting to empty).
- Produces: `class GuestHomeViewModel(node: MeshNode, tracker: GuestAlertTracker, sealer: WristNumberSealer, savedState: SavedStateHandle, haptics: ReplyHaptics)` with `val ui: StateFlow<GuestUi>`, `fun onBulbTriggered()`, `fun onWristNumberSubmitted(number: String)`; `data class GuestUi(val alert: GuestAlertState, val wristNumberSent: Boolean)`. `GuestHomeScreen(viewModel, practiceBanner: Boolean, setupBanner: @Composable () -> Unit)`. `interface ReplyHaptics { fun received(); fun coming() }` – vibration only (received: two 80 ms pulses; coming: 300-100-300 ms), no sound, no screen wake.
- Behavior: status card shows icon + verbatim state text, `liveRegion = LiveRegionMode.Polite` (Assertive for COMING); no-peers and fallback hints as separate cards; wrist number field appears after SENT, numeric keyboard, optional, sends `WristNumber(alertId, sealer.seal(number))` where `fun interface WristNumberSealer { fun seal(number: String): ByteArray }` (Plan 1 implementation `Utf8Sealer`; Plan 2 replaces it with HPKE to the team public key); the VM takes the sealer as a constructor parameter; a second press of the bulb while an alert is open does not create a new alert.
- [ ] **Step 1: Failing tests:** VM – `trigger_sends_one_alert_and_enters_sent`; `second_trigger_while_open_is_ignored`; `received_reply_vibrates_once`; `restores_alert_from_saved_state` (Review Focus 3); `wrist_number_sent_after_alert`. Screen – `shows_state_text_for_each_phase`; `no_peers_card_visible_when_alone`; `renders_at_font_scale_2` (no node with text clipped: assert `assertIsDisplayed` on the bulb label with `Density(fontScale = 2f)`).
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3: Commit** "Add guest home with alert states and wrist number".

### Task 8: Practice session and guest tutorial

**Files:**
- Create: `core/src/main/kotlin/fairylight/core/practice/SimulatedTeamPhone.kt`, `PracticeSession.kt`
- Modify: `app/src/main/kotlin/fairylight/sunken/dev/AppContainer.kt` (add `newPracticeSession`)
- Create: `app/src/main/kotlin/fairylight/sunken/dev/ui/practice/PracticeScreen.kt`, `TutorialStep.kt`, `CoachMark.kt`
- Test: `core/src/test/kotlin/fairylight/core/practice/PracticeSessionTest.kt`, `app/src/test/.../ui/practice/PracticeScreenTest.kt`

**Interfaces:**
- Consumes: Tasks 3–4, 7.
- Produces:
  - `class SimulatedTeamPhone(node: MeshNode, scope: CoroutineScope, receivedAfterMillis: Long = 1_500, comingAfterMillis: Long = 6_000)` – answers each `GuestAlert` with RECEIVED then COMING replies signed by `PracticeKeys.sign`.
  - `object PracticeKeys { val verifier: ReplyVerifier; fun sign(alertId: MessageId, kind: ReplyKind): ByteArray }` – fixed practice signature (HMAC-SHA256 over alertId+kind with a constant practice key, via `javax.crypto`); real keys never used.
  - `class PracticeSession(scope: CoroutineScope)` – own `InMemoryAir`, guest `MeshNode` + tracker (verifier = `PracticeKeys.verifier`), one linked `SimulatedTeamPhone`; `val guestNode`, `val tracker`, `fun close()`.
  - `enum class TutorialStep { HOLD_BULB, WATCH_STATES, WRIST_NUMBER, DONE }`; `PracticeScreen` reuses `GuestHomeScreen` with `practiceBanner = true`, overlays a `CoachMark` per step (text + "Skip" + "Next", focus moved to the coach text for TalkBack), and on DONE sets `tutorialDone` and offers "Keep practising" or "Finish".
- [ ] **Step 1: Failing tests:** `guest_sees_received_then_coming_from_simulated_team` (virtual time 1_500 / 6_000); `practice_traffic_never_reaches_real_node` (real node on separate radio gets nothing – Review Focus 5); `close_stops_simulation`. Screen: `tutorial_advances_through_steps`; `skip_finishes_tutorial`; `practice_banner_always_visible`.
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3: Commit** "Add practice session and guest tutorial".

### Task 9: Welcome, setup guide and health banner

**Files:**
- Create: `.../setup/SetupStatus.kt` (pure), `SetupChecker.kt` (Android), `VendorBattery.kt`
- Create: `.../ui/welcome/WelcomeScreen.kt`, `.../ui/setup/SetupScreen.kt`, `SetupBanner.kt`
- Modify: `AndroidManifest.xml` (permissions below), `GuestHomeScreen` call site passes `SetupBanner`
- Test: `.../setup/SetupStatusTest.kt`, `.../ui/setup/SetupScreenTest.kt`

**Interfaces:**
- Produces:
  - `fun requiredPermissions(sdkInt: Int): List<String>`: 26–30 → `ACCESS_FINE_LOCATION`; 31–32 → `BLUETOOTH_SCAN, BLUETOOTH_ADVERTISE, BLUETOOTH_CONNECT`; ≥ 33 → those + `POST_NOTIFICATIONS`.
  - `data class SetupStatus(val missingPermissions: List<String>, val bluetoothOn: Boolean, val locationOn: Boolean, val batteryUnrestricted: Boolean, val vendorStepNeeded: Boolean)`.
  - `enum class SetupStep { PERMISSIONS, LOCATION, BLUETOOTH, BATTERY, VENDOR, READY }`; `fun nextStep(status: SetupStatus, sdkInt: Int): SetupStep` (order as listed; LOCATION only for sdk ≤ 30).
  - `fun vendorNeedsExtraStep(manufacturer: String): Boolean` – true for samsung, xiaomi, redmi, poco, huawei, honor, oppo, oneplus, realme, vivo (case-insensitive).
  - `class SetupChecker(context: Context, settings: SettingsRepository)` with `fun status(): SetupStatus`, `val statusFlow: Flow<SetupStatus>` (re-checked on `ON_RESUME` and every 60 s while started).
  - Manifest: `BLUETOOTH`/`BLUETOOTH_ADMIN` `maxSdkVersion=30`; `ACCESS_FINE_LOCATION` `maxSdkVersion=30`; `BLUETOOTH_SCAN` with `usesPermissionFlags="neverForLocation"` (spec risk: revisit in Plan 3 if anchor zones count as location); `BLUETOOTH_ADVERTISE`, `BLUETOOTH_CONNECT`, `POST_NOTIFICATIONS`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; `<uses-feature android:name="android.hardware.bluetooth_le" android:required="true"/>`.
- Screens: one sentence + one primary button per step; BLUETOOTH uses `BluetoothAdapter.ACTION_REQUEST_ENABLE`; BATTERY uses `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` with fallback `ACTION_APPLICATION_DETAILS_SETTINGS` when no activity resolves; VENDOR shows maker-specific steps (simple vector illustrations, text equivalent for each) with "Open settings", a dontkillmyapp.com link and "Done" (sets `vendorStepConfirmed`); READY is green with check icon and "You're ready". Permanently denied permissions route to app settings with an explanation. `SetupBanner`: red card with icon, text naming the gap and a "Fix" button → Setup.
- Flow: Welcome (logo, one-sentence purpose, "Start") → Setup → Practice (tutorial; "Skip" allowed) → GuestHome; `setupDone` set at READY.
- [ ] **Step 1: Failing tests:** `permissions_by_sdk` (26, 30, 31, 33, 37); `next_step_order`; `location_step_only_up_to_api_30`; `ready_when_everything_ok`; `vendor_list_case_insensitive`; screen: `each_step_has_one_primary_action`; `banner_visible_when_gap_and_fix_navigates`.
- [ ] **Step 2:** FAIL → implement → PASS.
- [ ] **Step 3:** `./gradlew check :app:assembleDebug` green.
- [ ] **Step 4: Commit** "Add welcome flow, setup guide and health banner".

### Task 10: German strings, accessibility pass, manual test doc

**Files:**
- Modify: `app/src/main/res/values-de/strings.xml` (every key present – enforced by Lint `MissingTranslation` as error)
- Create: `docs/manual-test.md` (per-device checklist: TalkBack walk-through of welcome → setup → practice → guest home; Switch Access trigger; 200 % font; dark-room readability; vibration patterns distinguishable; setup guide on API 26/30/31/33/37 and on a Samsung and a Xiaomi)
- Test: `app/src/test/.../a11y/AccessibilityChecksTest.kt` – runs each screen with `enableAccessibilityChecks()` (Compose UI test ATF integration, `androidx.compose.ui:ui-test` in BOM 2026.12.00; if not available on Robolectric, fall back to asserting touch-target ≥ 48 dp and non-empty content descriptions on all clickable nodes via semantics tree traversal).
- [ ] **Step 1:** Failing accessibility test → fix findings → PASS.
- [ ] **Step 2:** `./gradlew check` green with `MissingTranslation` error-level.
- [ ] **Step 3: Commit** "Add German translation and accessibility checks", then separately "Add manual device test checklist".
