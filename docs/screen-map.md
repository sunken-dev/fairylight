# Screen map

This map covers every screen and dialog of the Fairylight app and shows which button leads where. Each screen has a screenshot, a short description and a table of its buttons.

The screenshots come from the staging build on a Pixel 7 Pro emulator with the English UI. The test event is called "Sommernacht". Its zone names (Treffpunkt, Bar, Hauptraum) are German because the event was created with the app in German, which picks the default zones in that language. The team member is "Kim" with wristband number 0427.

The routes are defined in [Routes.kt](../app/src/main/kotlin/fairylight/sunken/dev/nav/Routes.kt) and wired in [FairylightNavHost.kt](../app/src/main/kotlin/fairylight/sunken/dev/nav/FairylightNavHost.kt). To update the map, re-check the button labels in [strings.xml](../app/src/main/res/values/strings.xml), retake the changed screenshots on the emulator, save them as 300 px wide WebP files named by screen in [screen-map](screen-map/), and fix the tables below.

The first-launch route is Welcome when setup is not done. Afterwards the route "GuestHome" draws one of four things: the join screen (no event), the guest home, the team home or the beacon screen. This map names them by what the user sees.

## Overview

Main screens only. Dialogs, system prompts and sub-states are in the sections below.

```mermaid
flowchart TD
  start([App start]) -->|setup not done| welcome[Welcome]
  start -->|no event| join[Join an event]
  start -->|guest| guest[Guest home]
  start -->|team| team[Team home]
  start -->|team phone as beacon| anchor[Beacon]
  welcome -->|Start setup| setup[Setup guide]
  setup -->|Continue, no event yet| join
  join -->|Scan the code| scan[Scan a code]
  join -->|gear icon| settings[Settings]
  scan -->|valid code, Done| guest
  scan -->|valid team code, Done| team
  guest -->|gear icon| settings
  guest -->|Fix| setup
  guest -->|hold the firefly 2 s| alert[Alert sent states]
  settings -->|Setup guide| setup
  settings -->|Guest tour| gtour[Guest tour]
  settings -->|Team tour| ttour[Team tour]
  settings -->|Scan a code| scan
  settings -->|Organize an event| newev[New event]
  settings -->|Show codes| codes[Event codes]
  settings -->|Alert sound| sound[Alert sound]
  settings -->|Event history| hist[Event history]
  settings -->|About, 7 taps| debug[Debug]
  settings -->|Use this phone as a beacon| anchor
  newev -->|Create event| codes
  codes -->|Go to event| team
  team -->|gear icon| settings
  team -->|Find| find[Find the person]
  team -->|bottom bar| tabs[Chat, People, More tabs]
  tabs -->|Show codes| codes
  tabs -->|Assign beacon zone| assign[Assign beacon zone]
  tabs -->|Network| net[Network]
  anchor -->|Stop being a beacon| team
  tile([Quick Settings tile or widget]) -->|guest with event| lock[Lock-screen call]
  link([Deep link, share, NFC]) --> imp[Join this event?]
  imp -->|Join| scan
```

## Start and setup

### Welcome

<img src="screen-map/welcome.webp" width="220" alt="Welcome screen with the firefly and the Start setup button">

The first screen after install. It appears only while setup is not done.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Start setup" | [Setup guide](#setup-guide) |  |

### Setup guide

<img src="screen-map/setup-permissions.webp" width="220" alt="Setup step Nearby devices"> <img src="screen-map/setup-bluetooth.webp" width="220" alt="Setup step Bluetooth"> <img src="screen-map/setup-battery.webp" width="220" alt="Setup step Battery"> <img src="screen-map/setup-ready.webp" width="220" alt="Setup step You're ready">

The setup guide has one page per step. The guide jumps to the first unfinished step. It opens on first start after "Start setup". Later it opens from Settings or from any "Fix" button on a warning banner. The steps shown depend on the phone: the "Location" step appears only on Android 11 or older, and the "Your phone's battery setting" step only on Samsung, Xiaomi, Huawei, Oppo and Vivo phones. There are no screenshots of those two steps.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Swipe sideways (screen reader: "Previous step", "Next step") | Another page of the guide |  |
| "Go to step N" | The current step page | Shown when another page is in view |
| "Allow" (Nearby devices) | System permission prompt. After a permanent refusal the button reads "Open app settings" and opens the system app details. |  |
| "Turn on location" (Location step) | System location settings | Android 11 or older |
| "Turn on Bluetooth" | System Bluetooth prompt |  |
| "Allow" (Battery) | System battery dialog | Falls back to the app details |
| "Open app settings" (phone battery step) | System app details | Samsung, Xiaomi, Huawei, Oppo, Vivo |
| "More help on dontkillmyapp.com" | External browser | Same phone makers |
| "I changed it" | Next step, or "You're ready" when done | Same phone makers |
| "Continue" (You're ready), first start | [Join an event](#join-an-event) while no event is joined, else [Guest home](#guest-home) (back stack replaced). The [Dialog: Take a quick tour (guest)](#dialog-take-a-quick-tour-guest) appears. | First start |
| "Continue", opened from Settings or "Fix" | The previous screen |  |
| "Back" arrow or system back | The previous screen | Only when opened on top of another screen; absent on first start |

### Join an event

<img src="screen-map/join-event.webp" width="220" alt="Join tonight's event screen">

"Join tonight's event". The home screen of a phone that has no event. The [Dialog: Take a quick tour (guest)](#dialog-take-a-quick-tour-guest) appears by itself on the first start.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Scan the code" | [Scan a code](#scan-a-code) |  |
| Gear icon "Settings" | [Settings](#settings) |  |
| A code is joined | [Guest home](#guest-home) or [Team home: Alerts](#team-home-alerts) | The mode of the code decides |

## Guest

### Guest home

<img src="screen-map/guest-warning.webp" width="220" alt="Guest home with a Bluetooth warning banner">

The home of a guest phone: "Welcome to <event>", the firefly and the line "Hold for 2 seconds to alert the awareness team". Status lines and warning banners sit below the firefly. The screenshot shows an answered alert, the sent wristband number and the Bluetooth warning together.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Hold the firefly for 2 seconds | [Guest alert sent](#guest-alert-sent) | The finger must stay on the firefly |
| Screen reader activation of the firefly ("Alert the awareness team") | [Dialog: Alert the awareness team?](#dialog-alert-the-awareness-team) | Screen reader only |
| Gear icon "Settings" | [Settings](#settings) |  |
| "Fix" on a warning banner | [Setup guide](#setup-guide) | Only for setup problems (Bluetooth off, missing permission and so on) |
| Tap the one-line team message | The message expands to cards. Tap a card ("Show less") to fold it. | Only when the team sent a message to all guests |
| The event ends or you leave it | [Join an event](#join-an-event) |  |

#### Guest alert sent

<img src="screen-map/guest-alert-open.webp" width="220" alt="Guest home with an open alert">

Shown after the 2-second hold: "Sent. Waiting for the team." and then "The team got your alert.". A wristband or name field and "I'm okay now" appear. After a while without an answer the screen adds "No answer yet. Go to the help point: <name>." and the firefly works again.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Send number" / "Send name" / "Send" | The same screen. The field turns into "Wristband number sent", "Name sent" or "Sent to the team". | The field appears only while an alert is open. Its label depends on what the event asks for |
| "I'm okay now" | [Dialog: Tell the team you're okay?](#dialog-tell-the-team-youre-okay) | While the alert can still be taken back |
| A team member taps "I'm coming" | [Guest alert: someone is coming](#guest-alert-someone-is-coming) |  |

#### Guest alert: someone is coming

<img src="screen-map/guest-alert-coming.webp" width="220" alt="Guest home: Someone is coming">

The status line reads "Someone is coming." after a team member taps "I'm coming".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "I'm okay now" | [Dialog: Tell the team you're okay?](#dialog-tell-the-team-youre-okay) |  |

#### Guest alert taken back

<img src="screen-map/guest-alert-withdrawn.webp" width="220" alt="Guest home: Alert taken back">

The status line reads "Alert taken back." after "I'm okay".

| Button or gesture | Leads to | Condition |
|---|---|---|
| Hold the firefly again | [Guest alert sent](#guest-alert-sent) |  |

#### Guest being found

<img src="screen-map/guest-being-found.webp" width="220" alt="Guest home: Someone from the team is finding you">

The line "Someone from the team is finding you." appears while a team member has Find open for this guest.


#### Guest warning banner

<img src="screen-map/guest-warning.webp" width="220" alt="Guest home with a warning banner">

A red banner such as "Bluetooth is off. Alerts cannot be passed on." appears whenever a setup step is missing. See the open questions about when it appears.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Fix" | [Setup guide](#setup-guide) | Setup problems only |

#### Dialog: Tell the team you're okay?

<img src="screen-map/dialog-confirm-okay.webp" width="220" alt="Dialog: Tell the team you're okay?">

Opens from "I'm okay now".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "I'm okay" | [Guest alert taken back](#guest-alert-taken-back) |  |
| "Keep alert" | [Guest alert sent](#guest-alert-sent) |  |

#### Dialog: Alert the awareness team?

No screenshot. This confirm dialog appears only when a screen reader activates the firefly. A normal touch uses the 2-second hold.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Alert now" | [Guest alert sent](#guest-alert-sent) |  |
| "Cancel" | [Guest home](#guest-home) |  |

#### Messages to all guests (guest view)

No screenshot (the test event had the switch off). When the team sends a message to all guests, a one-line "Message from the team" appears on the guest home. The line can show "+N" for more messages.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Tap the line | Expanded cards; swipe sideways between messages |  |
| Tap a card ("Show less") | One line again |  |

#### Dialog: Take a quick tour (guest)

<img src="screen-map/dialog-tour-offer-guest.webp" width="220" alt="Dialog: Take a quick tour?">

"Take a quick tour?" appears by itself on the join screen or guest home on the first start after setup.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Start tour" | [Guest tour](#guest-tour) |  |
| "Not now" or tap outside | [Guest home](#guest-home) or [Join an event](#join-an-event) |  |

### Guest tour

<img src="screen-map/guest-tour-hold.webp" width="220" alt="Guest tour step 1: hold the firefly"> <img src="screen-map/guest-tour-watch.webp" width="220" alt="Guest tour step 2: watch the status"> <img src="screen-map/guest-tour-done.webp" width="220" alt="Guest tour done">

A practice run of the guest screen. Nothing is sent. A coach mark guides four steps: "Hold the firefly for 2 seconds.", "Watch the status…", "Add your wristband number so the team finds you." and "You're ready". No screenshot exists for the wristband step. The guide moves on by itself when you do the step, or with "Next".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Next" | The next step |  |
| "Skip" (steps 1 to 3) | The previous screen (Settings) or [Guest home](#guest-home) |  |
| "Finish" | The previous screen (Settings) or [Guest home](#guest-home) |  |
| "Keep trying" | The free sandbox with the guide hidden |  |
| "Close tour" (X, top left) or system back | The previous screen (Settings) or [Guest home](#guest-home) |  |

## Team

A phone that joined with the team code shows the team home. It has the bottom bar "Alerts", "Chat" (only when the event has team chat), "People" and "More". A horizontal swipe also cycles the tabs. The gear icon "Settings" is on every tab.

### Team home: Alerts

<img src="screen-map/team-home-alerts.webp" width="220" alt="Alerts tab with a ringing alert card"> <img src="screen-map/team-home-alerts-coming.webp" width="220" alt="Alerts tab after I'm coming">

The default tab. It shows alert cards, "Your zone: …", the buttons "Report" and "Alert the team", and the filter chips "All", "Alerts" and "Reports". The second screenshot shows the card after "I'm coming".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Alert the team" | [Dialog: Alert the team](#dialog-alert-the-team) |  |
| "Report" | [Dialog: Report someone](#dialog-report-someone) |  |
| "Change" (beside "Your zone") | [Dialog: Where are you now?](#dialog-where-are-you-now) |  |
| "Find" on an open alert card | [Find the person](#find-the-person) | Alerts of others only; not in the tour |
| "I'm coming" | The same tab. The card shows "You are coming." | Urgent alerts only |
| "Resolved" | The same tab. The card moves under "Earlier". A snackbar "Marked as resolved." offers "Undo". |  |
| "Mute 1 min" | The same tab. The card shows "Muted here". | Only where this phone rings |
| "Found" on a "Missing: …" card | The same tab. A snackbar "Marked as found." offers "Undo". | Missing persons on |
| Filter chips, tap a report card | The same tab, filtered or folded |  |
| Bottom bar "Chat", "People", "More" | [Team home: Chat](#team-home-chat), [Team home: People](#team-home-people), [Team home: More](#team-home-more) | "Chat" only with team chat on |
| Gear icon "Settings" | [Settings](#settings) |  |
| Banner "Fix" | [Setup guide](#setup-guide) | A setup step is missing |
| Banner "Open app settings" | System notification settings | Notifications are off |
| Banner "Set a screen lock" | System security settings | The phone has no screen lock |
| Banner "Show codes" | [Event codes](#event-codes) | "Someone still uses an old team code" |
| The member has no name yet | [Dialog: Your name (first team start)](#dialog-your-name-first-team-start) | Shown by itself |

#### Dialog: Alert the team

<img src="screen-map/dialog-alert-team.webp" width="220" alt="Alert the team sheet">

A full-screen sheet to alert the other team members.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Alert now" | [Team home: Alerts](#team-home-alerts) | Your own "You alerted the team" card appears |

#### Dialog: Report someone

<img src="screen-map/dialog-report-someone.webp" width="220" alt="Report someone sheet">

A full-screen sheet to report a person without an alarm.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Send" | [Team home: Alerts](#team-home-alerts) | The report card appears under "Earlier" |

#### Dialog: Where are you now?

<img src="screen-map/dialog-my-zone.webp" width="220" alt="Where are you now dialog">

Pick the zone where you stand.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Pick a zone | [Team home: Alerts](#team-home-alerts) |  |

#### Dialog: Your name (first team start)

No screenshot. "Your name" with a "Save" button and no "Cancel". It appears by itself on the team home when the member has no name. After "Save" the [Dialog: Take a quick tour (team)](#dialog-take-a-quick-tour-team) follows.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Save" | [Team home: Alerts](#team-home-alerts) |  |

#### Dialog: Take a quick tour (team)

No screenshot. "Take a quick tour?" with the team text. It appears once per tour version after the member has a name.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Start tour" | [Team tour](#team-tour) |  |
| "Not now" or tap outside | [Team home: Alerts](#team-home-alerts) |  |

### Team home: Chat

<img src="screen-map/team-home-chat-empty.webp" width="220" alt="Empty team chat"> <img src="screen-map/team-home-chat.webp" width="220" alt="Team chat with messages">

The team chat. It exists only when the event has team chat on. A pinned bar, a reply bar and an edit bar appear on top of the input when used.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Long-press a message | [Popup: Message actions](#popup-message-actions) |  |
| Swipe a message towards the middle | The reply bar |  |
| Tap the reactions pill ("Show who reacted") | [Sheet: Reactions](#sheet-reactions) |  |
| "Send to the team" | The same tab |  |
| Tap the pinned bar ("Show the pinned message") | The same tab, scrolled to the message |  |
| "More options" (⋮), "Search" | [Chat search](#chat-search) |  |

#### Popup: Message actions

<img src="screen-map/dialog-chat-actions.webp" width="220" alt="Message actions popup">

The reaction emojis and the actions of one message.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Reply" | The reply bar |  |
| "Edit" | The edit bar | Own message within 5 minutes |
| "Copy", "Pin", "Unpin" | The same tab |  |
| Reaction emoji | The same tab with the reaction |  |
| "+" ("More reactions") | [Sheet: Choose a reaction](#sheet-choose-a-reaction) |  |
| "Delete" | [Dialog: Delete this message?](#dialog-delete-this-message) | Own message within 5 minutes |

#### Chat search

No screenshot. A search bar on top of the chat with the arrows "Older match" and "Newer match".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Close search" (back arrow) or system back | [Team home: Chat](#team-home-chat) |  |

#### Sheet: Reactions

No screenshot. A bottom sheet "Reactions" that lists who reacted. It has "Take back".


#### Sheet: Choose a reaction

No screenshot. A bottom sheet "Choose a reaction".


#### Dialog: Delete this message?

No screenshot. "Delete this message?" with "Delete" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Delete" or "Cancel" | [Team home: Chat](#team-home-chat) |  |

### Team home: People

<img src="screen-map/team-home-people.webp" width="220" alt="People tab">

"My status", missing persons and the teammates.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Free" / "Busy" | The same tab |  |
| "Report a missing person" | [Dialog: Report a missing person](#dialog-report-a-missing-person) | Missing persons on |

#### Dialog: Report a missing person

<img src="screen-map/dialog-missing-report.webp" width="220" alt="Report a missing person sheet">

A full-screen sheet.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Send" | [Team home: Alerts](#team-home-alerts) | A snackbar says "Missing person reported. See it under Alerts." |

### Team home: More

<img src="screen-map/team-home-more.webp" width="220" alt="More tab">

The event info (name, team code version and expiry, help point, what guests can add, zones) and the team tools.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Show codes" | [Event codes](#event-codes) |  |
| "Assign beacon zone" | [Assign beacon zone](#assign-beacon-zone) |  |
| "Network" | [Network](#network) |  |
| "Message to all guests" | [Dialog: Message to all guests](#dialog-message-to-all-guests) | Only if the event allows messages to all guests |
| "Remove" beside a shown message | [Dialog: Remove from all guest phones?](#dialog-remove-from-all-guest-phones) | Under "Showing on guest phones" |

#### Dialog: Message to all guests

No screenshot. A text field with "Next" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Next" | [Dialog: Send to all guests?](#dialog-send-to-all-guests) | The text is not empty |

#### Dialog: Send to all guests?

No screenshot. "Send to all guest phones?" with "Send to all guests" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Send to all guests" | [Team home: More](#team-home-more) | The message is listed under "Showing on guest phones" |

#### Dialog: Remove from all guest phones?

No screenshot. "Remove from all guest phones?" with "Remove" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Remove" or "Cancel" | [Team home: More](#team-home-more) |  |

### Find the person

<img src="screen-map/find-person.webp" width="220" alt="Find the person screen">

Helps to walk to the guest by signal strength and direction.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Find the direction" / "Find again" | The same screen (a new compass sweep) |  |
| Back arrow or system back | [Team home: Alerts](#team-home-alerts) |  |

### Assign beacon zone

<img src="screen-map/assign-beacon.webp" width="220" alt="Assign beacon zone screen">

Scan the QR code on a beacon phone with the camera, then choose its zone in "Where is this beacon?".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Assign zone" | [Team home: More](#team-home-more) | A toast says "Zone sent to the beacon." |
| "Scan another beacon" | The camera again |  |
| Camera refused | [Dialog: Camera needed](#dialog-camera-needed) |  |
| Back arrow or system back | [Team home: More](#team-home-more) |  |

### Network

<img src="screen-map/network.webp" width="220" alt="Network screen">

Shows the phones in the mesh.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Back arrow or system back | [Team home: More](#team-home-more) |  |

### Beacon

<img src="screen-map/team-anchor.webp" width="220" alt="Beacon screen">

A team phone that stays in one zone as a beacon. It opens after you choose a zone in [Dialog: Where does this phone stay?](#dialog-where-does-this-phone-stay).

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Stop being a beacon" | [Team home: Alerts](#team-home-alerts) |  |
| Banner "Fix" | [Setup guide](#setup-guide) | A setup step is missing |

### Team tour

<img src="screen-map/team-tour.webp" width="220" alt="Team tour">

A practice run of the team home. Nothing is sent. A guide walks through: wait for an alert, "I'm coming", "Report", done. The buttons "Show codes", "Assign beacon zone", "Network", "Find" and the gear icon do nothing in the tour. It opens from Settings or the team tour offer.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Skip" / "Finish" on the guide | The previous screen (Settings) |  |
| "Close tour" (X, top left) | The previous screen (Settings) |  |
| The tabs and the other buttons | As in [Team home: Alerts](#team-home-alerts) |  |

## Organizing and codes

### Scan a code

<img src="screen-map/scan-camera.webp" width="220" alt="Scan a code camera screen">

The camera. It scans the guest code or the team code. If the camera permission is refused, [Dialog: Camera needed](#dialog-camera-needed) opens. There is no screenshot of the live camera.

| Button or gesture | Leads to | Condition |
|---|---|---|
| A valid code is read | [Scan result: joined](#scan-result-joined) |  |
| Another code, an old code or a code from another event | [Scan result: refused](#scan-result-refused) |  |
| Back arrow or system back | The previous screen |  |

#### Scan result: joined

<img src="screen-map/scan-joined.webp" width="220" alt="Scan result: joined">

"You joined <event>" for a guest code, or "Team mode is on for <event>" for a team code. A wristband field appears when the event asks for a number or name.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Done" | [Guest home](#guest-home) or [Team home: Alerts](#team-home-alerts) |  |

#### Scan result: refused

<img src="screen-map/scan-refused.webp" width="220" alt="Scan result: refused">

A refusal text, for example "This is not a Fairylight code." or "This phone is in another event. Leave it in Settings first.".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Try again" | [Scan a code](#scan-a-code) |  |
| "Set a screen lock" | System security settings | Only for "Team mode needs a screen lock" |

#### Dialog: Camera needed

No screenshot. "Camera needed" after the camera prompt was refused. A phone without a camera gets only "Back".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Allow camera" | System camera prompt |  |
| "Open app settings" | System app details |  |
| "Back" | The previous screen |  |

### Join this event?

<img src="screen-map/import-code.webp" width="220" alt="Join this event dialog">

"Join this event?" with the event name and the mode ("As a guest"). It appears when a code arrives from outside the app. See [From outside the app](#from-outside-the-app).

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Join" | [Scan result: joined](#scan-result-joined) or [Scan result: refused](#scan-result-refused) |  |
| "Cancel" or system back | The previous screen |  |

### New event

<img src="screen-map/new-event.webp" width="220" alt="New event screen">

The form to create an event. It opens only while no event is joined.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Create event" | [Event codes](#event-codes) | The inputs are valid and the phone has a screen lock; otherwise an error shows above the button |
| Date or time button under "Event ends" | [Date and time pickers](#date-and-time-pickers) |  |
| Back arrow or system back | [Settings](#settings) |  |

#### Date and time pickers

No screenshot. The date picker and the time picker for "Event ends", each with "OK" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "OK" or "Cancel" | [New event](#new-event) |  |

### Event codes

<img src="screen-map/codes.webp" width="220" alt="Event codes, guest code tab">

"Event codes" with the tabs "Guest code" and "Team code". The guest code tab shows the QR code, "Share" and "Sharing by NFC". "NFC is off" comes with "Turn on".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Share" | System share sheet with the QR picture and the link |  |
| "Sharing by NFC" | The same screen. The label shows that NFC sharing is on. | NFC phone |
| "Turn on" (NFC is off) | System NFC settings |  |
| Tab "Team code" or swipe | [Team code tab](#team-code-tab) |  |
| "Go to event" | [Team home: Alerts](#team-home-alerts) | Back stack replaced |
| Back arrow or system back | The previous screen |  |

#### Team code tab

No screenshot. The app blocks screenshots on this tab on purpose. The code is hidden until "Tap to show the team code".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Share or print the team code" | [Dialog: Share the team code?](#dialog-share-the-team-code) |  |
| "Share by NFC" | [Dialog: Share the team code by NFC?](#dialog-share-the-team-code-by-nfc) | NFC phone, NFC off |
| "New team code version" | [Dialog: Create a new team code version?](#dialog-create-a-new-team-code-version) |  |

#### Dialog: Share the team code?

No screenshot (screenshots are blocked). "Share the team code?" with "Slide or hold to share" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Slide or hold to share" | System share sheet |  |

#### Dialog: Share the team code by NFC?

No screenshot (screenshots are blocked). Same pattern as the share dialog.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Slide or hold | The guest code tab with NFC sharing on |  |

#### Dialog: Create a new team code version?

No screenshot (screenshots are blocked). "Slide or hold to make a new version" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| Slide or hold | [Event codes](#event-codes) | The new code is shown |

## Settings and help

### Settings

<img src="screen-map/settings-no-event.webp" width="220" alt="Settings before joining an event"> <img src="screen-map/settings-guest.webp" width="220" alt="Settings of a guest phone, top"> <img src="screen-map/settings-guest-2.webp" width="220" alt="Settings of a guest phone, bottom"> <img src="screen-map/settings-team.webp" width="220" alt="Settings of a team phone, top"> <img src="screen-map/settings-team-2.webp" width="220" alt="Settings of a team phone, bottom">

The gear icon on the join screen, guest home and team home opens it. The rows change with the mode: "You", "Alerts", "Event" and "Help" groups, plus "App". The screenshots show the phone without an event, a guest phone and a team phone (each top and bottom).

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Your name" | [Dialog: Your name](#dialog-your-name) |  |
| Wristband number (or "Name", "Name or wristband number") in the event row | [Dialog: Wristband number](#dialog-wristband-number) | Guest phone whose event asks for a number |
| "Alert sound" | [Alert sound](#alert-sound) |  |
| "Scan a code" | [Scan a code](#scan-a-code) |  |
| "Organize an event" | [New event](#new-event) | No event joined |
| "Share the code" | System share sheet with the QR picture and the link | With an event |
| "Show codes" | [Event codes](#event-codes) | Team phone |
| "Switch to guest mode" | [Dialog: Switch to guest mode?](#dialog-switch-to-guest-mode) | Team phone |
| "Back to team mode" | [Guest home](#guest-home), which shows the team home. No confirm dialog. | Guest-mode phone with a kept team code |
| "Share battery level", "Wi-Fi range extender" (switches) | The same screen | Battery: team phone. Wi-Fi: phones with Wi-Fi Aware |
| "Use this phone as a beacon" | [Dialog: Where does this phone stay?](#dialog-where-does-this-phone-stay) | Team phone |
| "Leave event" | [Dialog: Leave the event?](#dialog-leave-the-event) | With an event |
| "Guest tour" | [Guest tour](#guest-tour) |  |
| "Team tour" | [Team tour](#team-tour) | Team phone |
| "Setup guide" | [Setup guide](#setup-guide) |  |
| "Language" | System app language settings | Android 13 or newer |
| "Event history" | [Event history](#event-history) |  |
| "Share the app" | System share sheet with the APK |  |
| "About", tapped 7 times | [Debug](#debug) | Hidden; a toast says "Debug screen opened" |
| Back arrow or system back | The previous screen |  |

#### Dialog: Your name

<img src="screen-map/dialog-profile.webp" width="220" alt="Your name dialog">

Edit your name.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Save" / "Cancel" | [Settings](#settings) |  |

#### Dialog: Wristband number

<img src="screen-map/dialog-wrist.webp" width="220" alt="Wristband number dialog">

Add the number the team uses to find you.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Save" / "Cancel" | [Settings](#settings) |  |

#### Dialog: Leave the event?

<img src="screen-map/dialog-leave.webp" width="220" alt="Leave the event dialog">

Asks before the phone forgets the event.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Leave" | [Settings](#settings) | The back stack ends at the join screen |
| "Cancel" | [Settings](#settings) |  |

#### Dialog: Switch to guest mode?

<img src="screen-map/dialog-guest-mode.webp" width="220" alt="Switch to guest mode dialog">

Asks before a team phone becomes a guest phone.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Switch" | [Guest home](#guest-home) | Back stack replaced |
| "Cancel" | [Settings](#settings) |  |

#### Dialog: Where does this phone stay?

<img src="screen-map/dialog-beacon-zone.webp" width="220" alt="Where does this phone stay dialog">

Pick the zone the beacon phone stays in.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Pick a zone | [Beacon](#beacon) |  |
| "Cancel" | [Settings](#settings) |  |

### Alert sound

<img src="screen-map/alert-settings.webp" width="220" alt="Alert sound screen">

Sound, volume and silent mode for alerts. The organizer can fix some options for the event. Those options are then disabled with a note "For tonight's event…".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Other sound…" | System ringtone picker |  |
| "Full volume", "Alarm volume", "Vibrate only", "Fairylight sound", "Phone's alarm sound", "Ring in silent mode" | The same screen |  |
| Back arrow or system back | [Settings](#settings) |  |

### Event history

<img src="screen-map/event-history.webp" width="220" alt="Event history screen">

The events this phone joined before.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Back arrow or system back | [Settings](#settings) |  |

### Debug

<img src="screen-map/debug.webp" width="220" alt="Debug screen">

A hidden screen for developers. It lists the devices in range and the last messages.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Share report" | System share sheet |  |
| A "Device …" row ("follow with the meter") | The same screen with a meter card |  |
| Back arrow or system back | [Settings](#settings) |  |

## From outside the app

Entry points from outside the app. A tapped notification or widget clears the back stack to the home screen and discards any open sub-screen or dialog. It is ignored while first-start setup is in front.

| Entry | Leads to | Notes |
|---|---|---|
| Deep link `https://fairylight.sunken.dev/e…` (guest or team entrance link) | [Join this event?](#join-this-event) | App Link in [AndroidManifest.xml](../app/src/main/AndroidManifest.xml). Opens on top of the current stack |
| Share target "Join with Fairylight" (QR picture or text with the link) | [Join this event?](#join-this-event) | A toast "No Fairylight code found." appears if there is no code |
| NFC tag or phone tap | [Join this event?](#join-this-event) | A phone that shows [Event codes](#event-codes) with NFC sharing on sends the code |
| Launcher icon | App start | Welcome, join screen, guest home, team home or beacon, as in the overview |
| Quick Settings tile "Alert the team" | [Lock-screen call](#lock-screen-call) | Guest phone with an event. Otherwise the subtitle reads "Scan the code first" or "Only on guest phones" and a tap does nothing |
| Widget "Alert the team" (home and lock screen) | [Lock-screen call](#lock-screen-call) on a guest phone with an event; [Scan a code](#scan-a-code) over the guest home when it reads "Join an event"; nothing on a team phone | |
| Notification "Event is running" | The home of the phone's mode | The action "Off until the event ends" (non-team phones) stops the mesh and opens no screen |
| Notifications "Someone needs help", "<name> needs backup", "Missing: …", "Reported: …" | [Team home: Alerts](#team-home-alerts) | |
| Notification of a team chat message | [Team home: Chat](#team-home-chat) | |
| Notification "<name> joined the team", "is free", "is busy", "left", "is in guest mode" | [Team home: People](#team-home-people) | |
| Notifications on guest phones (team message, "The team got your alert.", "Someone is coming.", "The event has ended") | The home of the phone's mode | |

### Lock-screen call

<img src="screen-map/lock-screen-call.webp" width="220" alt="Lock-screen call">

A separate activity with only the firefly and "Hold for 2 seconds to alert the awareness team". It shows over the lock screen. It closes by itself when no hold starts in time, unless an alert is open or a screen reader keeps it open.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Hold the firefly for 2 seconds | The same screen with the status ("Sent" and so on) |  |
| "Close" (X), time-out or system back | Closes; back to what was open before |  |

## Open questions

Read from the code and not verified on a device:

- The team tour draws the "More" buttons but they do nothing there. Not run.
- Chat: not every state of [ChatTab.kt](../app/src/main/kotlin/fairylight/sunken/dev/ui/team/ChatTab.kt) was traced (edit bar, reply bar, pinned bar).
- The "Alert the awareness team?" dialog needs a screen reader. Not tried with TalkBack.
- The lock-screen call has no way into the main app.
- Which setup steps appear depends on the Android version and the phone maker.
- The screens listed as "No screenshot" are described from the code only.

Verified on the emulator:

- The guest's Bluetooth warning appears only after the app is reopened. Turning Bluetooth off while the screen is open shows no warning.
