# Manual device checks

Automated tests run on the JVM (`./gradlew check`). These checks need real phones.
Record device model, Android version and app version for every run.

## Devices to cover

- Android 8 (API 26) and Android 11 (API 30): location step appears.
- Android 12 (API 31/32): Bluetooth "Nearby devices" permission.
- Android 13+ (API 33–37): notification permission.
- At least one Samsung and one Xiaomi/Redmi/POCO phone (vendor battery step).

## First start

- [ ] Splash shows the Fairylight icon on the night background; the launcher icon is not clipped (round, squircle and themed/monochrome icon).
- [ ] Welcome → Start setup → setup guide shows one sentence and one main button per step.
- [ ] Setup guide: swiping sideways shows the other steps, each marked Done or Still to do, and stops at the first and last step; "Go to step N" leads back to the current one. The dots under the title show one dot per step, filled when done, the wide one follows the finger; the count says "of 4" (or "of 3" on a phone without its own battery saver) and stays so; "You're ready" has no dot of its own and says "All steps done". With TalkBack, the step count offers Previous step / Next step, and after each one TalkBack says the new step, e.g. "Step 1 of 4, Nearby devices".
- [ ] Each step opens the right Android dialog or settings page and the guide moves on when you come back.
- [ ] Deny the permission twice: the guide offers "Open app settings" and explains why.
- [ ] Vendor step: the menu path shown matches the phone (paths are unverified assumptions; note corrections). "Open app settings" and the help link sit on the step's page; "I changed it" moves on. A Google phone never shows this step.
- [ ] "You're ready" leads to the start screen, which asks once **Take a quick tour?**; **Start tour** opens the guest tour, **Not now** never asks again (until a tour version is raised). The start screen only offers **Scan the code**; organizing is on the Profile page.
- [ ] Joining as a team member the first time (after setting the name) asks once for the **team tour**.
- [ ] Profile › Help and app › **Take a tour** starts the guest tour; on team phones it offers the **Guest tour** and the **Team tour**.

## Guest home

- [ ] Holding the text under the firefly works like holding the firefly. In the tour and for real, the firefly never moves from before an alert until after it (sent, the team got it, someone coming, wristband number sent, alert taken back, and the red status "Go to the help point: …" that can come right with it, though at 200 % that status may make it smaller). The status takes the place of "Hold for 2 seconds …"; that text never shows while holding does nothing.
- [ ] The page does not scroll in the usual states, upright and sideways, and at 200 % during an alert with the wristband field (also in the tour upright): more messages below the firefly make the firefly move up or get smaller instead. Held sideways, the event's name is above the firefly and the alert beside it; the wristband field sends with the arrow at its end. Where everything shows at once sideways, or the text is very large (200 % with a warning or the tour's guide card), that part scrolls instead of cutting text off.
- [ ] After alerting, the keyboard stays closed until the number or name field is tapped; then the screen does not move, only the field with its send arrow floats up just above the keyboard and drops back when it closes.
- [ ] Holding the light for 2 s sends; releasing at about 1.5 s does not. Sliding off cancels. Scrolling the screen over the light does not send.
- [ ] A confirm vibration is felt when sending; the screen stays dark and silent.
- [ ] Without other phones: a grey note says "Need help now? Go to the help point: …. The team can't be reached from here right now." at once. After alerting, the status is red, says the same and never "Sent."; below it "Your alert goes out by itself once there's a connection."
- [ ] Red shows only when something has to be done now; the battery hints are grey.
- [ ] The team marks the alert as resolved: about 5 s later (the undo time) the guest phone vibrates and shows "Resolved by the team. Still need help? Alert again.", also as a notification with the app closed. Holding the firefly sends a new alert that rings on the team phones; OK puts the note away. Undo on the team phone sends the guest nothing.
- [ ] Without an event no alert can be sent: the app shows the join screen, and the tile, the widget and the lock-screen call do not call.
- [ ] Two events side by side, a guest of event A alerts: the team of event A rings. A team phone of event B between them shows nothing on Alerts and does not ring; its Event history lists "Help alert · From another event", its debug log "alert of another event passed on".
- [ ] After 2 minutes without "Received": the hint "Go to the help point: <name>." appears with the help point the organizer picked; for an event without one it says "Look for someone from the team."
- [ ] Turning Bluetooth off shows the red banner; "Fix" opens the guide.
- [ ] Process death: with an alert open, turn on Developer options › "Don't keep activities" (or run `adb shell am kill fairylight.sunken.dev` with the app in the background), return to the app: it still shows "Sent", not the idle screen.
- [ ] Once the help point hint shows, the light can be held again to send a new alert.

## Tour (guest)

- [ ] The step guide is at the top, the "nothing is sent" note at the bottom; both stay visible while scrolling, at normal and at 200 % font size. Moving through the steps never moves the firefly or the buttons.
- [ ] Sent → Received (about 1.5 s) → Someone is coming (about 6 s), each with a distinct vibration (two short / long-short-long).
- [ ] Several alerts in a row are all answered.
- [ ] Closing the tour returns to where you came from; nothing practised appears on another phone.

## Event codes

- [ ] Organizer: Profile › Organize an event › three steps: name and end time (dates from today up to a month ahead can be picked), zones, team › Create event. **How the team is notified** on **Silent**: team phones only vibrate; **Use the Fairylight sound** (greyed out while silent) on: team phones ring with the Fairylight sound whatever they chose. A phone without screen lock is refused with a way to set one.
- [ ] New event: **Name** is ticked and on the left; ticking **Wristband number** too gives guests one field for either. **Messages to all guests** is off by default. Leave the guide and come back: everything entered is still there. A tap beside a field closes the keyboard. Create the event, leave it and organize another: name, time of day of the end, zones and every other choice are those of the last event; an untouched "Party on …" follows the new weekday. The back arrow and system back turn to the step before and leave only from step 1; **Next** stays on a step with a problem and says which. A zone typed but not added is added by **Next**. Adding zones never moves the input; **Next** and **Create event** stay at the bottom; at 20 zones adding stops; zone names stop at 20 characters. **Help point** starts at **Bar** (or the first zone when Bar is removed); picking another zone or **None** is read by TalkBack as an item of the list that opens; removing the chosen zone moves the choice back to Bar or the first zone.
- [ ] Codes screen keeps the screen on and at full brightness; it returns to normal brightness when leaving it.
- [ ] Codes screen: swipe left on the buttons or the text: the team page follows the finger, upright and sideways, and the tabs stay put. Its code is covered; a tap anywhere on the cover ("Tap to show the team code") shows it.
- [ ] Codes screen: tap the "Team code" tab: the code is covered too. Show it, swipe back right: the guest code. Swipe again: the team code is covered again. Show it, tap **Go to event**, open Profile › **Code** again (or switch to another app and back): covered again.
- [ ] Codes screen: a sideways swipe that starts on a code changes nothing. Scrolling up and down still works.
- [ ] Codes screen with "Remove animations" on: tapping a tab shows the other code without sliding.
- [ ] Guest code: Share as image works; a printed poster is read by the phone camera (opens the download link) and by the app scanner, also in a dark room.
- [ ] Team code: shown on screen; another phone reads it off the screen; team mode needs a screen lock.
- [ ] **Share or print the team code**: the warning is shown; **Slide to share**: dragging the handle all the way to the end shares; letting go earlier springs it back and a tap does nothing (TalkBack double-tap shares); the share sheet offers print/chat with the QR image only; a second phone imports the shared image as the team code.
- [ ] A guest who scans the guest code then sees replies advance (once Bluetooth arrives) and can add a wristband number; without the code the wristband field is replaced by a hint.
- [ ] New team code version: the guest code stays the same picture and its tab shows only when it expires. The warning says old team phones are cut off from team messages and that it cannot be undone; only sliding **Slide to make a new version** to the end creates it. Other team phones accept it; scanning the old version afterwards is refused as older.
- [ ] A second entrance or team code for the same event with different keys is refused ("does not match tonight's event").
- [ ] Wrong phone clock (set it a day early) shows the clock warning after scanning.
- [ ] After the expiry time the event is gone (the Profile page shows no "Leave event"); with an alert open it stays at most an hour longer.
- [ ] Leave event asks for confirmation and removes the codes; the app is back without the event at once, and the Fairylight notification disappears at once on guest phones and after about 3 s on team phones (their goodbye status goes out first; teammates see them leave). Help and app offers no **Event history** any more, and after joining again it is empty, the debug screen's log starts fresh, and the beacon zone and busy choice are gone; name and alert sound settings stay.
- [ ] After the expiry time the notification disappears within a minute; joining a new event starts it again.
- [ ] Scanner: first time asks for camera permission; after "Don't allow" it explains and offers app settings; TalkBack reads the result after scanning.
- [ ] Scanning a code while the phone is in another event: the refusal offers **Leave event and try again** (asks "Leave <event>?", a team phone is told the team code goes too; then the scanner opens again) and **Cancel** (back to where the scan started).
- [ ] Phone without camera (or emulator without one): the scanner explains instead of showing a black screen.

## Stored event (debug build)

The key for stored data is wrapped by the Android Keystore, which Robolectric cannot run. `run-as` works on debug builds only.

- [ ] Join an event, force-stop the app and open it again: the event is still there.
- [ ] `adb shell run-as fairylight.sunken.dev cat files/event.bin` shows no readable code (no "FLT1:" and no "fairylight.sunken.dev/e#").
- [ ] Lost key: with an event joined, `adb shell run-as fairylight.sunken.dev rm shared_prefs/fairylight_keys.xml`, then force-stop and open the app: it starts without the event and does not crash; joining again works and survives another restart.

## Radio (two or more phones)

Use the debug screen (Profile › Help and app › tap "About" 7 times, on any phone) and tap **Share report** after each run: it shares everything on the screen and the technical log as one text file. The headings follow the phone's language; the technical lines under them stay in English on every phone, so all reports read the same.

- [ ] Fast path: phone A sends an alert with both screens off; phone B's debug screen lists it within a few seconds. Note the time.
- [ ] Sync path: phone A holds a message while B is out of range; bring B into range; B receives it through a sync (debug: "synced … seconds ago"). Note the time.
- [ ] Three phones in a line (A–B–C, A and C out of range of each other): an alert from A reaches C.
- [ ] Ten hours in a pocket with the screen off: the service still runs (notification present), heartbeats continue in the log, battery use noted (Settings › Battery).
- [ ] Discovery: time until another phone appears in "Devices in range" after both apps start.
- [ ] Meter: follow a peer in the debug screen and walk towards and away from it; "Warmer"/"Colder" match, TalkBack reads the change.
- [ ] Bluetooth off and on while running: the banner shows; the radio resumes; no crash.
- [ ] "Off until the event ends" in the notification: the radio stops and stays off after toggling Bluetooth; opening the app turns it back on.
- [ ] Revoke "Nearby devices" while running: no crash; banner shows; setup guide asks again.
- [ ] Airplane mode with Bluetooth on: still works.
- [ ] Samsung and Xiaomi: after a night, the log shows no heartbeat gap; if it does, the setup guide shows the maker's battery step again.
- [ ] Android 8–11 phone: works with location on; refuses to scan with location off.

## Event history

- [ ] Profile › Help and app › **Event history** (during an event) lists every message the phone received, newest first with the time: alerts for help with their zone, replies, messages to all guests. On a guest phone team messages say "Encrypted · team only"; on a team phone they show what they say (report, chat, status, …). A chat message shows its latest text marked "(edited)", or "message deleted" once its sender deleted it, never the deleted text; edits and deletes have no rows of their own. The list updates while open.

## Guest mode, "I'm okay now", escalation, battery, interval, tile (plan 12)

- [ ] Team phone: Profile › **Guest mode** → confirm; it stops ringing at once, the other phones drop it from People and show "… is in guest mode"; the guest home appears without a scan. Back to team mode restores it; leaving the event afterwards wipes everything.
- [ ] Guest: alert, then "I'm okay now" › "I'm okay": the team sees "Cancelled by the guest", ringing stops. Alert twice (after the 2 min hint), then "I'm okay now": both alerts close. Kill the app right after it: the cancel still arrives after restart.
- [ ] Nobody answers for 2 min: every team phone rings again at full volume, also busy members and phones on silent; with "How the team is notified" on **Silent** only vibration. A new alert during an escalation still rings. Check with the screen off and the phone in a pocket.
- [ ] Battery: People and Beacons and network show "34% · charging"; under 20 % red. Profile › This phone › Share battery level off: after the next report (also right after a restart) the battery disappears on the other phones.
- [ ] New event with "Network report every minute": phones report about every minute; a phone switched off shows as silent after about 4.5 min. An older build refuses this team code with "Update the app".
- [ ] Tile: add "Alert the team" in Quick Settings. Lock the phone, open Quick Settings, tap the tile: the alert screen opens over the lock screen. Without a hold it closes after 3 s; a hold started in time alerts after 2 s. Note per phone whether Android asks to unlock first, and whether the screen shows over the lock screen.
- [ ] Tile with Bluetooth off: lock the phone, switch Bluetooth off, open the alert screen from the tile. It says "Bluetooth is off. Turn it on in Quick Settings." and stays open; after a hold it says "Not sent yet. Bluetooth is off. …". Switch Bluetooth on in Quick Settings without unlocking: the warning goes and the alert goes out (vibration, "Sent" or later). With the mesh switched off but Bluetooth on, an alert from the tile says "Not sent yet. Open Fairylight." on the screen and the tile.
- [ ] Widget: add "Alert the team" on the home screen (about 2 × 2, also resized larger) and, on Android versions with lock-screen widgets, on the lock screen. As a guest it shows the firefly, "Alert the team" and "Tap, then hold the firefly". Tap it, then hold the firefly within 3 s: the alert goes out after 2 s; without a hold the alert screen closes after 3 s. From the lock screen the alert screen opens without unlocking. Without an event it looks clearly different (outlined, a scan icon, "Join an event", "Scan the code") and a tap opens the code scanner in the app (after unlocking); on a team phone it says "Only on guest phones" and a tap does nothing. During an alert it shows the status like the tile ("Sent", "Someone is coming", …) and changes with it without opening the app. TalkBack reads "Alert the team" with the status.

## Sharing the app

- [ ] Profile › Help and app › **Share the app** opens the share sheet with "Fairylight-<version>.apk"; sent to another phone (e.g. Nearby Share or a chat), it installs there after allowing installs from that app.

## Accessibility

- [ ] TalkBack: walk welcome → setup → tour → guest home. Every control is announced with a name; the light is "Alert the awareness team, button"; double tap opens the confirmation; status changes are announced, in the tour prefixed with "Tour".
- [ ] Switch Access: the light can be selected and confirmed.
- [ ] Hardware keyboard or D-pad: Tab reaches the light, a focus ring is visible, Enter opens the confirmation.
- [ ] Font size and display size at maximum: nothing is cut off; everything is reachable by scrolling.
- [ ] "Remove animations" on: the glow does not pulse; holding still takes 2 s.
- [ ] Dark room: text is readable at lowest brightness; nothing flashes.
- [ ] German system language (or per-app language on Android 13+): all text is German.

### TalkBack announcements

One pass with TalkBack on, on a guest phone and a team phone; note what is said, word for word where it differs.

- [ ] Guest: hold the firefly. "Sent" is announced on its own, then "Received", then "Someone is coming" (at once, not after the current speech), each once.
- [ ] Team phone on **Alerts**: switch Bluetooth off. The warning is announced once, the warning text said once (not again with its fix). Explore by touch straight onto the fix button: after its name, the hint names the warning it fixes. Repeat on a small phone with the largest font size, on **Alerts** and on **People** with the warnings scrolled out of view: the warning is still announced.
- [ ] Tour (guest and team): each new step of the guide is announced when it changes.
- [ ] New event: tap **Create event** while it cannot be created (e.g. no screen lock): the problem is announced. With fewer than two zones and step 3 reached by swiping, it turns back to the zones and says what is missing.
- [ ] New event held sideways: the question and the step count share the title row; while typing the title row is gone and the field is in full view above the keyboard.
- [ ] Chat open: a teammate's message is announced once as "Message from &lt;name&gt;: &lt;text&gt;"; the same words sent again are announced again; your own messages are not announced.
- [ ] Swipe through each screen above (guest home, Alerts, People, Chat, tour, new event): every message area (alert status, warnings, tour step, chat messages) is reached exactly once, and there is no extra silent or repeated stop after the chat list.

## Team (plan 4a)

Needs two or three phones on the same build: one guest phone, one or two team phones (scan the team code from Profile › **Code** on the organizer phone; a screen lock is required).

- [ ] Profile › the name at the top: name (at most 15 characters with at least one letter, digits as in "Kim 2" are fine, emojis and signs cannot be typed; own pronouns at most 10) and pronouns (bordered pills with a radio dot) are saved; while own pronouns are typed on a small screen nothing moves and **Save** stays above the keyboard (held sideways it follows the field when scrolled); the keyboard opens only when the name field is tapped, and held sideways the dialog is wide and shows the field, every pronoun and **Save** without scrolling at normal text size. In team mode without a name the dialog appears once; with a name nothing is asked. Changing it later: tap the name on the Profile page.
- [ ] Zone choices (report, alert, **Where are you now?**, **Where does this phone stay?**) are bordered pills with a radio dot, one per line upright and three per line held sideways; no zone name breaks mid-word and every pill is easy to tap. Held sideways, **Where are you now?** and **Where does this phone stay?** take most of the screen width, so the pills need few rows; no pill is cut, and the list scrolls when they still do not fit. A tap on the zone under the title, on any tab, sets the last known zone; reporting from a zone updates it. Without a beacon in range that zone is marked "Last zone" (sideways only its symbol). Near a beacon the zone under the title changes to the beacon's within about 10 seconds, also while the app is closed (with the screen off it may take longer; note how long), and only that zone is marked, "Beacon nearby"; another zone picked by hand stays until a different beacon is the nearest, or the same one was out of range and is back. The list opens with that zone in view, also with 20 zones.
- [ ] Organizer turns **Reporters can change the zone** off: the report dialog shows the last zone fixed. Organizer turns **Team chat** off: team phones of that event have no Chat tab.
- [ ] Organizer turns **Missing persons** off: team phones of that event have no **Missing person** tile on **People**, and nothing about missing persons shows on Alerts, in notifications or in the event history. The team tour still shows missing persons.
- [ ] An app from before the **Missing persons** option asks to update when it scans a team code of an event that has them off; with the option on, older apps still read the code.
- [ ] Guest holds the firefly. Within a few seconds each team phone shows the alert under **Alerts** (zone, "just now", "Nobody answered yet.") and **rings**: alarm sound and vibration, repeating.
- [ ] Ringing with the screen off and the phone locked: the heads-up notification shows "Someone needs help · Zone"; tapping it opens the team home on **Alerts**, also when another tab or screen was open. Tapping "The team got your alert." opens the guest screen and the notification goes away; so does "The event has ended" (opens the start screen). Tapping "Event is running · Fairylight passes on alerts at <event>." opens the app's home.
- [ ] Ringing in **silent mode** (ringer off) – record whether the alarm sound plays (ASSUMPTION: alarm usage plays; Do Not Disturb is not bypassed). Profile › This phone › **Alert sound**: **Fairylight sound** plays with the play button and rings for alerts on every phone the same; **Phone's alarm sound** and **Other sound…** (the phone's picker) also ring; with **Ring in silent mode** off, a silenced phone only vibrates; **Vibrate only** never plays a sound; **Full volume** rings at full alarm volume and the alarm volume is back to its old level after **I'm coming**.
- [ ] Guest shows **Received** without any team action (only one team phone confirms).
- [ ] Team taps **I'm coming**: all team phones stop ringing, the guest shows **Someone is coming**, the tapping phone shows "You are coming".
- [ ] **Mute 1 min** (the crossed-out bell) on a ringing alert card, or on the ringing notification (also on the lock screen): only this phone goes quiet and the crossed-out bell shows the time left counting down beside it; TalkBack says "Muted here" once, with the time it rings again, and not at every step of the countdown; the other team phones ring on. The notification stays, without sound or vibration, and says it is muted, the zone and when it rings again. After a minute, with the screen off, it rings again if nobody is coming yet; if someone tapped **I'm coming** or **Resolved** meanwhile, it stays quiet. A new alert during the minute rings as usual.
- [ ] Guest adds a wristband number or name: the team card shows it; a name is marked "not checked".
- [ ] An open alert shows its place in large text and its buttons in one row, wrapped with large text; a missing person has **Found** beside the name; **Resolved** appears once someone is coming. It closes the alert on every team phone with the name of who closed it.
- [ ] **Alert the team** › **Alert now** on one team phone: the others ring with "<name> needs backup · <zone>"; **I'm coming** on one stops the ringing everywhere and the guest sees "<name> is coming."; **Find** leads to the guest's phone.
- [ ] With 20 zones, **Report someone** and **Alert the team** show one zone per line and every zone can be scrolled to; the large **Send**/**Alert now** button stays visible, also with the keyboard open; held sideways with the keyboard open the button follows the fields instead, and the field, its label, every zone and **Send** can be scrolled to above the keyboard. **Report someone** opens no keyboard until a field is tapped; a note of up to 200 characters can be added to a sighting and shows on the other phone. A note longer than a line ends in "…" with an arrow; a tap on the card shows all of it, another tap closes it again.
- [ ] Event without public alerts: **People** has no **Message to all guests** tile; guest phones ignore public alerts.
- [ ] **Report › Report someone**: own zone is preselected; send a wristband number (or name) and zone; **Send** stays off until someone is named (there is no "Unknown"). The other team phone shows it with time and reporter. Report the same person again in another zone: the new card is highlighted with "Seen 1 time before" and the earlier time and zone. Tapping a report folds all reports of that person (same number, or same name if there is no number) into one card listing time, zone and reporter of each; tapping again unfolds them.
- [ ] Guests never see sightings or resolutions (check the guest's debug screen: messages arrive as TeamPayload but nothing is shown).
- [ ] Organizer creates **New team code version**; team phones scan it: open alerts and sightings stay.
- [ ] Leaving team mode (Profile › Leave event) stops ringing immediately.

## Notifications

- [ ] With the team app in the background on phone B: a new report, a chat message, a missing person, a teammate turning busy/free, joining or leaving each show a notification on B (not for B's own actions); tapping opens the right tab (Alerts, Chat, People).
- [ ] A guest alert rings; once someone is coming the alarm stops and a quiet "Someone needs help · Zone – Kim is coming." stays until **Resolved**, then disappears by itself. The same for a teammate's backup alert.
- [ ] A missing person's notification disappears when someone taps **Found**. Opening **Alerts** removes the notifications about alerts, reports and missing persons, **Chat** the one about the chat, **People** those about teammates; the dot on the app's icon goes with the last of them. A phone switched to guest mode and back does not list itself under **People**.
- [ ] Nothing pops up for the tab that is open on screen, and no burst of old news appears on joining or after a restart.
- [ ] Team home: swipe left and right anywhere on a tab: it follows the finger to the next or previous tab, upright and sideways, and goes round (left from **People** is **Alerts**, right from **Alerts** is **People**). In the chat, swiping a message towards the middle still replies; the other way turns the tab. Without team chat, swiping skips it.
- [ ] Guest phone: a message to all guests shows a notification; **Remove** on a team phone makes it disappear. Leaving the event removes all of them.

## Team tools (plan 4b)

- [ ] Profile page: switch to **Busy** beside the name – nothing on the page moves, the line below says "Rings only if nobody responds.", the icon turns into an outline with a purple dot on every tab, and the other team phone lists you on **People** under **Teammates** with the pronouns next to the name, "Busy" and "updated just now"; status is re-sent every 15 minutes, so "updated" stays under about 15 min. Reports, "Resolved by" and "Found by" show the name without pronouns. Restart the app while busy: it still shows **Busy** and the other phone keeps showing "Busy". Profile › **Leave event** on a team phone: within a few seconds the others show it as **Has left** (empty pill, dotted red outline).
- [ ] Change your name or pronouns on the Profile page: the other team phone shows the new ones within a few seconds.
- [ ] The icon at the top right shows the first letter of your name, or a person while none is set; TalkBack reads "Profile", on a team phone "Profile, free" or "Profile, busy".
- [ ] The team home's title is the event's name on every tab. An event name of several words that does not fit is shortened to its initials, one long word is cut with "…"; TalkBack reads the whole name.
- [ ] Profile page upright, sideways, in English and German, with the largest text: every tile is whole, no word is cut, and turning the phone keeps the page usable. On a guest phone that kept its team code the first tile is **Back to team mode**.
- [ ] A new team code version: teammates switch to guest mode and scan the new team code with the **Code** tile, which puts them back in team mode.
- [ ] **Chat**: send "Meet at the bar" – it shows on the right on this phone and on the left with name and pronouns on the other team phone, newest at the bottom, time small under the text; the input rises with the keyboard; guests never see it.
- [ ] Report a missing person – red card on **Alerts** of all team phones, and a notification that opens **Alerts**, until **Found** is tapped on one of them. **People** has the report button but does not list missing persons; after **Send** the app switches to **Alerts** and says the report was made.
- [ ] **People › Message to all guests**: write (it stops at 100 characters and counts them), **Next**, read the evacuation reminder, **Send to all guests** – guest phones of the event show the message on the red card. The Alerts tab opens and lists it as **Shown to guests**, below open alerts; **Remove** there takes it off the guest phones. The filter icon › **Public** shows only these messages; an event without messages to all guests has no **Public** filter. The icon is there also with nothing listed, and each filter shows how many there are, open alerts included.
- [ ] Send three public alerts: the guest page shows the newest in one red line under the event's name, above the firefly (held sideways at the top beside it), with "+2", also during an alert; the firefly does not move, on a small phone or with large text it may get smaller from its top. A tap opens the cards: one at a time, newest first, with page dots; swiping shows the older ones; a new one jumps back to the first card; nothing below the cards moves while swiping. Every card shows its whole message with a megaphone icon and the time; a tap on a card closes them to the one line again. TalkBack reads the whole newest message on the line.
- [ ] The message is listed under **Showing on guest phones** on every team phone; **Remove** › confirm on one of them takes it off all guest phones and all team lists.
- [ ] Organizer makes a **New team code version**; one team phone that had the old code scans it, the other doesn't: the updated phone shows "Someone still uses an old team code" while the old one keeps sending.
- [ ] Change the phone clock by +1 hour on one team phone and report a sighting: the other team phones do not show it (times outside the event or far ahead are refused). Reset the clock afterwards.
- [ ] Profile › Help and app › Take a tour › **Team tour**: the simulated alert arrives after a few seconds; I'm coming → report a sighting → "You're ready". Nothing appears on the other phones. Held sideways, the sent report scrolls fully into view above **Report** and **Alert the team**, beside the guide.

## Beacons, zones and finding (plan 5)

- [ ] **Team phone becomes a beacon:** Profile › Beacons and network › **Use this phone as a beacon** › pick a zone. It asks "Leave the event?"; **Make it a beacon** shows "Beacon · Zone", devices in range, and "Plug in the charger…"; plugged in, the screen stays on; on battery it may go dark. The team sees the phone leave.
- [ ] **New phone with a code from a team phone:** in no event: Profile › **Make this phone a beacon**. On a team phone: Beacons and network › **Set up a beacon** › zone › **Show the code for a phone**. Scan it: the new phone is the beacon at once, and the team phone says "The beacon in … is running."
- [ ] **New phone with the team code:** the same scanner takes the team code and asks for the zone. The guest code and another beacon's code are refused with a reason.
- [ ] **By radio:** the new phone taps **Show this phone's code**; the team phone picks a zone › **Scan the code on a beacon**. The new phone becomes the beacon and the team phone says so.
- [ ] The beacon shows no alerts, chat or people, and after a restart it is still the beacon. **Stop being a beacon** asks first and leaves the event.
- [ ] A guest next to the beacon holds the firefly: the team alert shows the beacon's zone right away.
- [ ] Without beacons nearby, a guest alert first shows "Zone unknown"; within about a second the first beacon or team phone that heard it adds its zone, and all team phones show the same zone.
- [ ] Beacons never confirm "Received" and never ring; a team member does.
- [ ] Another zone for a running beacon: on a team phone, **Change zone** on its card in Beacons and network, or **Set up a beacon** › zone › **Scan the code on a beacon** with the code on its screen: within seconds the beacon shows the new zone. Scanning any other QR code says it is no beacon code.
- [ ] Profile › **Beacons and network** after 10 minutes with two team phones and one beacon: every device is listed with whom it hears (strong/okay/weak) and how many other phones; switch one phone's Bluetooth off: after three missed heartbeats (about 17 minutes) it is flagged as silent, greyed out in the graph, and its links are drawn as broken (dotted grey with a red cross); carry a beacon out of range: it is flagged as hearing no other device.
- [ ] **Find** on an open alert: the centre of the ring shows one word and nothing else: walk towards the guest phone – "Warmer", away – "Colder", with a tick; standing still – "Same"; out of range or before the first signal – "Not heard", with "Not heard directly. Go to <zone>." below. There is no distance line under the ring. With the largest text the word shrinks to stay inside the ring, upright and sideways, in English and German. TalkBack reads the word and the closeness as one item, e.g. "Warmer, Closeness: 80%". Leaving the screen stops it.

## Plan 13: quicker leaving, loud alarms, NFC, wristband number up front

- [ ] Profile › Help and app › About shows "Version … · Build … · <commit>"; seven taps on it open the debug screen with no event, as guest and as team.
- [ ] Profile › Help and app › **Attribution** names the people and lists the third-party software; a license opens its text, the two Google terms open in the browser.
- [ ] New event: the name is "Party on <weekday>" ("Party am <Wochentag>" in German); "Wristband number" is selected under "How guests are identified".
- [ ] New event: "How the team is notified" is one choice of **Silent**, **Personal** (at first) and **Loud**. With **Loud**, a team phone on silent rings at full volume; Alert sound names the organizer's rule.
- [ ] **Always vibrate** (Alert sound, or the third step of a new event for every phone; fixed on with **Silent**): a guest alert vibrates until someone comes with the phone on silent, on vibrate and in Do Not Disturb with alarms allowed, with the screen off too. **Mute 1 min** on the notification and on the alert card stops it for a minute. With Do Not Disturb on total silence the phone stays quiet and Alert sound says so.
- [ ] A guest on an older build that scans a guest code of this build is told to update the app; a guest code printed by an older build still works on this one.
- [ ] Team: tap a person's report with earlier reports: the card opens smoothly with an arrow pointing up; the tap effect stays inside the rounded card. Tap again: it closes.
- [ ] Leave event on a team phone: the app is back without the event at once; a teammate sees the member leave within seconds.
- [ ] Join as guest an event that asks for wristband numbers: the result screen asks for it; enter 17 › Done. the **Wristband number** tile on the Profile page shows 17. Hold the firefly: the team sees wristband number 17 without typing; the alert screen says the number was sent. Leave the event: the number is gone.
- [ ] Event codes open on phone A, NFC on: hold phone B back to back: B opens Fairylight and joins (guest tab), also on Android 16 and 17, with no browser and no "open link" notice. B must have opened Fairylight at least once since it was installed and not been force-stopped since: Android 17 hands NFC reads to no app in that state. On Android 16 and later, B asks the first time whether Fairylight may be opened by NFC: allow it (Settings › Apps › Special app access › Launch via NFC). Without Fairylight on B, no browser opens either: B scans the guest code instead. With the codes screen closed, holding the phones together does nothing.
- [ ] Guest tab: "Sharing by NFC" with the NFC icon sits directly below "Share", as wide, and is light at once, upright and sideways. There is no bar at the bottom.
- [ ] Tap it: it reads "Share by NFC" as an outlined button of the same size, and holding the phones together does nothing. Tap again: it shares again. Nothing else moves.
- [ ] Leave Event codes and open it again: sharing by NFC is on again.
- [ ] TalkBack, guest tab: it reads "Share by NFC" with "On" or "Off"; a double tap says the new state.
- [ ] TalkBack, team tab: on "Share by NFC" it says double tap to read the warning. Slide to share: the button then says "On".
- [ ] NFC off in the quick settings: the NFC button reads "Turn on NFC" with the NFC icon, as an outlined button of the same size in the same place, whether sharing is on or off, on both tabs. There is no "NFC is off" line, and nothing else moves. TalkBack reads it as a button, not as a switch.
- [ ] "Turn on NFC" opens the NFC panel over the app (the NFC settings before Android 10). Switching NFC on, also from the quick settings, turns the button back into "Sharing by NFC" or "Share by NFC"; switching it off turns it into "Turn on NFC" again.
- [ ] Team tab: holding the phones together does nothing until "Share by NFC", its warning and a full slide. Then the button reads "Sharing by NFC" and B becomes a team phone.
- [ ] Team tab while sharing: tapping the button or going to the guest tab ends it.

## Plan 15: chat, widget, event page, releases

Needs two team phones (A and B) of one event and a guest phone; for the last check a fork of the repository.

- [ ] Chat: on A swipe B's message towards the middle: the quote shows above the input; the reply shows the quote on both phones, and tapping the quote scrolls to the original. Long press an own message within 5 minutes: Edit and Delete are offered; edit it: both phones show the new text with "edited". Delete another one: both phones show "This message was deleted", replies to it quote "Message deleted", and the event history on both says "message deleted" without its text.
- [ ] Chat after 5 minutes: Edit and Delete are gone from the long press and from TalkBack's actions without leaving the chat. Start an edit at about 4:50, save after 5:00: the snackbar says "Too late to change this. Messages can only be changed for 5 minutes.", the new text stays in the input and Send sends it as a new message.
- [ ] Chat with a late sync: switch Bluetooth off on B. On A send a message, edit it, send another and delete it. Switch Bluetooth on on B: B shows the edited text marked "edited" and the deleted one as deleted, never the old or the deleted text, and no notification for the deleted one.
- [ ] Chat after a restart: on A send a message, react to it and pin it; send one from B as well. Switch Bluetooth off on B, then force-stop and open the app on A: the chat shows both messages with the reaction and the pin, and no notification comes for them. Leave the event on A and scan B's team code again while B's Bluetooth stays off: the chat on A is empty.
- [ ] Everything after a restart: with an open alert nobody is coming to, a missing person, a report and a message to all guests on A, switch Bluetooth off on every other phone, then force-stop and open the app on A: all of it is there, also in the event history, the message to guests can still be removed, and A rings for the alert after 15 seconds. Do it again, but tap "I'm coming" on B while A is stopped and leave B's Bluetooth on: A does not ring.
- [ ] Chat search and highlight: search a word: every match is marked light with dark text, readable on both bubble colours; the current match has a border. Tap a teammate's message: their messages get a green edge at the start and keep their colour; tap again: it goes.
- [ ] Guest page: the firefly stays in one place while the alert goes from sent to someone coming, also with large text; when warnings and messages to all guests do not fit below it, it moves up or gets smaller (held upright) and comes back once they are gone. With Bluetooth on but no other phone nearby, after 2 minutes without an answer: one red status "Go to the help point: …" with "The team can't be reached from here right now.", and "Hold the firefly for 2 seconds to alert again."; with Bluetooth off as well, one warning with Fix at the bottom.
- [ ] Release workflow dry run on a fork: set the signing secrets of the fork, run *Release* with *patch* on the fork's `main`: it lists the tags, releases the next version, publishes tag and APK and commits the next snapshot to the fork's `main`. Run it again on the same commit: it refuses. Run it on another branch: it refuses. With `main` of the fork protected: the release is published and the *next-snapshot* job fails with a clear message.

## Plan 16: compass finder

Needs a team phone and a guest phone with an open alert; for the UWB checks two phones with UWB (Android 12 or later), for the last check a third phone.

- [ ] Sweep on two phones without UWB: open **Find** on the team phone, tap "Find the direction" and turn slowly on the spot, once all the way around. The result shows an arrow towards the guest ("Ahead", "To your left", …). Put the guest phone in a bag or turn too fast: the sweep says "No clear direction yet. Turn once more, slowly." and shows no arrow, never a guess.
- [ ] Calibrate prompt: hold the team phone next to a magnet or a speaker, then sweep: the screen says "The compass is unsure. Move the phone in a figure eight." and shows no arrow. After calibrating, a new sweep gives an arrow again.
- [ ] UWB with two UWB phones: the first start asks for "Nearby devices" (UWB ranging); Setup stays ready if you deny it. With the permission on both phones, **Find** shows an arrow within a few seconds; walk around and the arrow follows. Lay the team phone flat, or hold it upright in landscape: the UWB arrow goes (a fresh sweep's arrow may stay) and the screen says "Hold your phone upright in portrait to see where they are."; hold it upright in portrait again: the UWB arrow comes back. The guest phone shows the quiet line "Someone from the team is finding you." ("Jemand aus dem Team sucht dich gerade.") without sound, vibration or a change in brightness, and TalkBack does not announce it. Leaving **Find** or ending the alert on the team phone: the line goes.
- [ ] UWB stops: resolve the alert on another team phone while the team phone is ranging: the team phone drops back to the sweep with warm/cold at once, and the guest line goes within about 10 seconds. Cancel the alert on the guest phone: the line goes at once and the team phone drops back as well. Switch UWB off on the guest phone: after about 10 seconds without a reading the line goes.
- [ ] A phone without UWB (or Android 11 and older) never asks for the UWB permission, and every other check above still works.
- [ ] Held sideways: **Find** shows the ring on the start side and everything else beside it, without scrolling at normal text size; with the largest text the side beside the ring scrolls and every line is whole. Turn the phone while a sweep result shows: the arrow and the followed phone stay. In both orientations nothing jumps while lines come and go (busy, calibrate, the way in words, the sweep progress, "Find again"), and in the flat phone held sideways "ahead" is the top edge of the screen as you see it.
- [ ] Busy and takeover with three phones (A and B team phones, C guest with UWB): A opens **Find** on C and ranges. B opens **Find** on C: B shows "Another team member is finding precisely." and the sweep, retries every 5 seconds, C keeps ranging with A. A leaves **Find**: within about 15 seconds B takes over with the arrow.

## Plan 17: Wi-Fi range extender

Needs two phones with Android 13 or later and Wi-Fi Aware (on others the debug screen's **Wi-Fi Aware** part says "state: not supported"), both in one event with the setting "Wi-Fi range extender" on (it is on by default); for some checks a phone of another event, and where at hand a phone of another make and five or more phones. Use the debug screen (Profile › Help and app › tap "About" 7 times) and its **Wi-Fi Aware** part.

- [ ] Both phones: Profile › This phone shows **Wi-Fi range extender** ("WLAN-Reichweite" in German), on, as guest and as team. On a phone without Wi-Fi Aware or older than Android 13 the setting is not shown. On both phones the debug screen shows "state: running" and "neighbours: 1" within about a minute.
- [ ] Out of Bluetooth range but within Wi-Fi range (or switch Bluetooth off on one phone): the debug screen still shows "neighbours: 1". A guest alert, a chat message and a status change on one phone still arrive on the other.
- [ ] Both screens off and Bluetooth off on one phone, phones within Wi-Fi range: a guest alert from one phone still arrives on the other, over Wi-Fi alone. Note how long it takes.
- [ ] Bluetooth off on one phone and the phones out of Wi-Fi range of each other (or the setting off on one of them): send a chat message on one phone. Bring the phones together (or switch the setting on again): the message arrives within about 10 seconds of the debug screen showing the neighbour.
- [ ] Switch Wi-Fi off on one phone: its debug screen says "state: unavailable" and Bluetooth still carries alerts, chat and status. Switch Wi-Fi on: the state returns to "running" and the neighbour is back within about a minute.
- [ ] "Nearby devices" is one permission group for Bluetooth and Wi-Fi, so denying it in the system settings takes Bluetooth away as well; the state "no permission" comes only on a phone where the tester revoked the Wi-Fi part alone (`adb shell pm revoke fairylight.sunken.dev android.permission.NEARBY_WIFI_DEVICES`) or on a phone updated from a version without the range extender, before the one-time ask. There the state says "no permission", setup is never blocked and Bluetooth still carries alerts, chat and status.
- [ ] Switch the setting off on one phone: its state says "off", the neighbour count on the other phone drops to 0 within about a minute and nothing is sent over Wi-Fi. Switch it on again: the neighbour comes back.
- [ ] Both phones in Bluetooth range: time a guest alert from sending until the team phone rings, once with the setting on on both phones and once with it off on both. With the setting on it is no slower.
- [ ] A phone of another event next to these phones never shows up as a neighbour, and none of its alerts or messages arrive.
- [ ] If a phone of another make is at hand (for example a Pixel and a Samsung): repeat the first four checks with that pair.
- [ ] If five or more phones are at hand, all in one event and side by side for ten minutes: every debug screen counts the others as neighbours, "transfers dropped" stays at 0 or close to it, and a guest alert from one phone reaches every team phone about as fast as with two phones.
- [ ] Battery over one hour, screen off, phones side by side: note the drop with the setting on and with it off. The difference stays small, as the summary says ("Uses a bit more battery.").
