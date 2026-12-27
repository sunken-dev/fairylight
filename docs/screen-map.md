# Screen map

This map covers every screen and dialog of the Fairylight app and shows which button leads where. Each screen has a screenshot, a short description and a table of its buttons.

The screenshots come from the staging build on a Pixel 7 Pro emulator with the English UI, each once held upright and once held sideways. The test event is called "Sommernacht". Some zone names (Treffpunkt, Hauptraum) are German where the event was created with the app in German, which picks the default zones in that language. The team member is "Kim" and the guest has wristband number 0427. A few screens come from a second team phone in the event "Party on Sunday". The screenshots of alerts without an event code and of "Where are you now?" are older: their title reads "Team", they have a fourth tab "More" and a gear instead of the round icon.

The routes are defined in [Routes.kt](../app/src/main/kotlin/fairylight/sunken/dev/nav/Routes.kt) and wired in [FairylightNavHost.kt](../app/src/main/kotlin/fairylight/sunken/dev/nav/FairylightNavHost.kt). To update the map, re-check the button labels in [strings.xml](../app/src/main/res/values/strings.xml), retake the changed screenshots on the emulator, save them as 300 px wide WebP files named by screen in [screen-map](screen-map/) and the sideways ones as 600 px wide files named `<screen>-land.webp`, and fix the tables below.

The first-launch route is Welcome when setup is not done. Afterwards the route "GuestHome" draws one of four things: the join screen (no event), the guest home, the team home or the beacon screen. This map names them by what the user sees.

## Overview

Main screens only. Dialogs, system prompts and sub-states are in the sections below.

```mermaid
flowchart TD
  start([App start]) -->|setup not done| welcome[Welcome]
  start -->|no event| join[Join an event]
  start -->|guest| guest[Guest home]
  start -->|team| team[Team home]
  start -->|beacon| anchor[Beacon]
  welcome -->|Start setup| setup[Setup guide]
  setup -->|Continue, no event yet| join
  join -->|Scan the code| scan[Scan a code]
  join -->|round icon| settings[Profile]
  scan -->|valid code, Done| guest
  scan -->|valid team code, Done| team
  scan -->|in another event, Leave event and try again| leaveother[Leave the other event?]
  leaveother -->|Leave| scan
  guest -->|round icon| settings
  guest -->|Fix| setup
  guest -->|hold the firefly 2 s| alert[Alert sent states]
  settings -->|Code, guest phone| scan
  settings -->|Code, team phone| codes[Event codes]
  settings -->|Organize an event| newev[New event]
  settings -->|Make this phone a beacon| become[Make this phone a beacon]
  become -->|beacon code or team code| anchor
  settings -->|Beacons and network| net[Beacons and network]
  settings -->|This phone| phone[This phone]
  settings -->|Help and app| help[Help and app]
  phone -->|Setup guide| setup
  phone -->|Alert sound| sound[Alert sound]
  help -->|Take a tour| gtour[Guest tour]
  help -->|Take a tour, team phone| ttour[Team tour]
  help -->|Event history| hist[Event history]
  help -->|About, 7 taps| debug[Debug]
  help -->|Attribution| attribution[Attribution]
  net -->|Set up a beacon| setupbeacon[Set up a beacon]
  net -->|Use this phone as a beacon, leaves the event| anchor
  newev -->|Create event| codes
  codes -->|Go to event| team
  team -->|round icon| settings
  team -->|Find| find[Find the person]
  team -->|bottom bar| tabs[Chat, People tabs]
  anchor -->|Stop being a beacon| join
  tile([Quick Settings tile or widget]) -->|guest with event| lock[Lock-screen call]
  link([Deep link, share, NFC]) --> imp[Join this event?]
  imp -->|Join| scan
```

## Start and setup

### Welcome

<img src="screen-map/welcome.webp" width="220" alt="Welcome screen with the firefly and the Start setup button"> <img src="screen-map/welcome-land.webp" width="440" alt="Welcome screen with the firefly and the Start setup button, held sideways">

The first screen after install. It appears only while setup is not done.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Start setup" | [Setup guide](#setup-guide) |  |

### Setup guide

<img src="screen-map/setup-permissions.webp" width="220" alt="Setup step Nearby devices"> <img src="screen-map/setup-permissions-land.webp" width="440" alt="Setup step Nearby devices, held sideways"> <img src="screen-map/setup-bluetooth.webp" width="220" alt="Setup step Bluetooth"> <img src="screen-map/setup-bluetooth-land.webp" width="440" alt="Setup step Bluetooth, held sideways"> <img src="screen-map/setup-battery.webp" width="220" alt="Setup step Battery"> <img src="screen-map/setup-battery-land.webp" width="440" alt="Setup step Battery, held sideways"> <img src="screen-map/setup-ready.webp" width="220" alt="Setup step You're ready with Enjoy the party"> <img src="screen-map/setup-ready-land.webp" width="440" alt="Setup step You're ready with Enjoy the party, held sideways">

The setup guide has one page per step. Each step shows its icon in a circle, "Still to do" or a "Done" tick, and its text with each sentence on its own line. The guide jumps to the first unfinished step. The last page, "You're ready", shows the "Done" tick and "Enjoy the party.". It opens on first start after "Start setup". Later it opens from [This phone](#this-phone) or from any "Fix" button on a warning banner. The steps shown depend on the phone: the "Location" step appears only on Android 11 or older, and the "Your phone's battery setting" step only on Samsung, Xiaomi, Huawei, Oppo and Vivo phones. There are no screenshots of those two steps.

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
| "Continue", opened from This phone or "Fix" | The previous screen |  |
| "Back" arrow or system back | The previous screen | Only when opened on top of another screen; absent on first start |

### Join an event

<img src="screen-map/join-event.webp" width="220" alt="Join tonight's event screen"> <img src="screen-map/join-event-land.webp" width="440" alt="Join tonight's event screen, held sideways">

"Join tonight's event". The home screen of a phone that has no event. The [Dialog: Take a quick tour (guest)](#dialog-take-a-quick-tour-guest) appears by itself on the first start.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Scan the code" | [Scan a code](#scan-a-code) |  |
| Round icon "Profile" (top right) | [Profile](#profile) |  |
| A code is joined | [Guest home](#guest-home) or [Team home: Alerts](#team-home-alerts) | The mode of the code decides |

## Guest

### Guest home

<img src="screen-map/guest-home.webp" width="220" alt="Guest home"> <img src="screen-map/guest-home-land.webp" width="440" alt="Guest home, held sideways">

The home of a guest phone: "Welcome to <event>", the firefly and the line "Hold for 2 seconds to alert the awareness team". Once an alert is sent, a large status takes the place of that line. A warning sits at the bottom of the screen: red when alerts cannot leave this phone, grey for a hint that can wait. Without a connection it reads "Need help now? Go to the help point: <name>. The team can't be reached from here right now." Held sideways, the firefly is on the left and the status and the warnings on the right.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Hold the firefly for 2 seconds | [Guest alert sent](#guest-alert-sent) | The finger must stay on the firefly |
| Screen reader activation of the firefly ("Alert the awareness team") | [Dialog: Alert the awareness team?](#dialog-alert-the-awareness-team) | Screen reader only |
| Round icon "Profile" (top right) | [Profile](#profile) |  |
| "Fix" on a warning banner | [Setup guide](#setup-guide) | Only for setup problems (Bluetooth off, missing permission and so on) |
| Tap the one-line team message | The message expands to cards. Tap a card ("Show less") to fold it. | Only when the team sent a message to all guests |
| The event ends or you leave it | [Join an event](#join-an-event) |  |

#### Guest alert sent

<img src="screen-map/guest-alert-open.webp" width="220" alt="Guest home with an open alert"> <img src="screen-map/guest-alert-open-land.webp" width="440" alt="Guest home with an open alert, held sideways">

Shown after the 2-second hold, large under the firefly: "Sent." with "Waiting for the team.", then "The team got your alert.". The button "I'm okay now" and a wristband or name field appear at the bottom. With a saved wristband number the line "Wristband number sent" shows instead of the field.

When the guest should not wait any longer, the status turns red and says first where to go: "Go to the help point: <name>." The reason stands below it:

| Reason | When |
|---|---|
| "No answer yet." | Sent, and no answer for a while |
| "No one is coming yet." | The team got the alert, but nobody has said they are coming for a while |
| "The team can't be reached from here right now." | Sent without a connection, or while Bluetooth, location or a permission is missing. Without a connection the screen adds "Your alert goes out by itself once there's a connection." |

After a while without an answer the firefly works again: "Hold the firefly for 2 seconds to alert again."

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Send number" / "Send name" / "Send" | The same screen. The field turns into "Wristband number sent", "Name sent" or "Sent to the team". | The field appears only while an alert is open. Its label depends on what the event asks for |
| "I'm okay now" | [Dialog: Are you okay?](#dialog-are-you-okay) | While the alert can still be taken back |
| A team member taps "I'm coming" | [Guest alert: someone is coming](#guest-alert-someone-is-coming) |  |

#### Guest alert: someone is coming

<img src="screen-map/guest-alert-coming.webp" width="220" alt="Guest home: Someone is coming"> <img src="screen-map/guest-alert-coming-land.webp" width="440" alt="Guest home: Someone is coming, held sideways">

The status turns green and reads "Someone is coming." after a team member taps "I'm coming".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "I'm okay now" | [Dialog: Are you okay?](#dialog-are-you-okay) |  |

#### Guest alert resolved

The status reads "Resolved by the team. Still need help? Alert again." after a team member marked the alert as resolved.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "OK" | [Guest home](#guest-home) |  |
| Hold the firefly again | [Guest alert sent](#guest-alert-sent) |  |

#### Guest alert taken back

<img src="screen-map/guest-alert-withdrawn.webp" width="220" alt="Guest home: Alert taken back"> <img src="screen-map/guest-alert-withdrawn-land.webp" width="440" alt="Guest home: Alert taken back, held sideways">

The status line reads "Alert taken back." for a few seconds after "I'm okay".

| Button or gesture | Leads to | Condition |
|---|---|---|
| Hold the firefly again | [Guest alert sent](#guest-alert-sent) |  |

#### Guest being found

<img src="screen-map/guest-being-found.webp" width="220" alt="Guest home: Someone from the team is finding you"> <img src="screen-map/guest-being-found-land.webp" width="440" alt="Guest home: Someone from the team is finding you, held sideways">

The line "Someone from the team is finding you." appears above "I'm okay now" while a team member has Find open for this guest.


#### Guest warning banner

<img src="screen-map/guest-warning.webp" width="220" alt="Guest home with a warning banner"> <img src="screen-map/guest-warning-land.webp" width="440" alt="Guest home with a warning banner, held sideways">

A red banner such as "Bluetooth is off. Alerts are not passed on." appears when alerts cannot leave this phone, also as soon as Bluetooth or location is switched off. Hints about battery saving are grey.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Fix" | [Setup guide](#setup-guide) | Setup problems only |

#### Dialog: Are you okay?

<img src="screen-map/dialog-confirm-okay.webp" width="220" alt="Dialog: Are you okay?"> <img src="screen-map/dialog-confirm-okay-land.webp" width="440" alt="Dialog: Are you okay?, held sideways">

Opens from "I'm okay now". It says "Your alert ends and nobody comes looking for you."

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

No screenshot (the test event had the switch off). When the team sends a message to all guests, a one-line "Message from the team" appears under the event's name, above the firefly (held sideways at the top beside it). The line can show "+N" for more messages.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Tap the line | Expanded cards; swipe sideways between messages |  |
| Tap a card ("Show less") | One line again |  |

#### Dialog: Take a quick tour (guest)

<img src="screen-map/dialog-tour-offer-guest.webp" width="220" alt="Dialog: Take a quick tour?"> <img src="screen-map/dialog-tour-offer-guest-land.webp" width="440" alt="Dialog: Take a quick tour?, held sideways">

"Take a quick tour?" appears by itself on the join screen or guest home on the first start after setup.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Start tour" | [Guest tour](#guest-tour) |  |
| "Not now" or tap outside | [Guest home](#guest-home) or [Join an event](#join-an-event) |  |

### Guest tour

<img src="screen-map/guest-tour-hold.webp" width="220" alt="Guest tour step 1: hold the firefly"> <img src="screen-map/guest-tour-hold-land.webp" width="440" alt="Guest tour step 1: hold the firefly, held sideways"> <img src="screen-map/guest-tour-watch.webp" width="220" alt="Guest tour step 2: watch the status"> <img src="screen-map/guest-tour-watch-land.webp" width="440" alt="Guest tour step 2: watch the status, held sideways"> <img src="screen-map/guest-tour-wristband.webp" width="220" alt="Guest tour step 3: your wristband"> <img src="screen-map/guest-tour-wristband-land.webp" width="440" alt="Guest tour step 3: your wristband, held sideways"> <img src="screen-map/guest-tour-done.webp" width="220" alt="Guest tour done"> <img src="screen-map/guest-tour-done-land.webp" width="440" alt="Guest tour done, held sideways">

A practice run of the guest screen. Nothing is sent. A coach mark guides four steps, each with a title above its text: "Hold the firefly", "Watch the status", "Your wristband number" and "You're ready". The guide moves on by itself when you do the step, or with "Next". Held sideways, the coach mark sits on the right of the firefly.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Next" | The next step |  |
| "Skip" (steps 1 to 3) | The previous screen (Help and app) or [Guest home](#guest-home) |  |
| "Finish" | The previous screen (Help and app) or [Guest home](#guest-home) |  |
| "Keep trying" | The free sandbox with the guide hidden |  |
| "Close tour" (X, top left) or system back | The previous screen (Help and app) or [Guest home](#guest-home) |  |

## Team

A phone that joined with the team code shows the team home. It has the bottom bar "Alerts", "Chat" (only when the event has team chat) and "People". A horizontal swipe also cycles the tabs. The title is the event's name; a name of several words that does not fit is shortened to its initials. Below it stands the zone this phone is in, or "Set your zone"; it changes to the zone of a beacon that comes near; a tap on the title or the zone opens [Dialog: Where are you now?](#dialog-where-are-you-now). The tour shows no zone. The round icon "Profile" is on every tab. It shows the first letter of the name, with a green dot while free; while busy it is only an outline with a purple dot.

### Team home: Alerts

<img src="screen-map/team-home-alerts.webp" width="220" alt="Alerts tab with a ringing alert card"> <img src="screen-map/team-home-alerts-land.webp" width="440" alt="Alerts tab with a ringing alert card, held sideways"> <img src="screen-map/team-home-alerts-coming.webp" width="220" alt="Alerts tab after I'm coming"> <img src="screen-map/team-home-alerts-coming-land.webp" width="440" alt="Alerts tab after I'm coming, held sideways"> <img src="screen-map/team-home-alerts-nocode.webp" width="220" alt="Alerts tab with greyed-out alerts without an event code"> <img src="screen-map/team-home-alerts-nocode-land.webp" width="440" alt="Alerts tab with greyed-out alerts without an event code, held sideways"> <img src="screen-map/team-home-alerts-message.webp" width="220" alt="Alerts tab with a message shown to guests"> <img src="screen-map/team-home-alerts-message-land.webp" width="440" alt="Alerts tab with a message shown to guests, held sideways">

The default tab. It shows open alerts first, then one list of closed alerts, reports and the messages now showing on guest phones, newest first, and the buttons "Report" and "Alert the team". The filter icon beside "Profile" shows only "Alerts", "Reports" or "Public" (messages to all guests); an active filter stands as a chip above the list, and open alerts always show. A report's note takes one line; a longer one ends in "…" and a tap on the card shows all of it. The second screenshot shows the card after "I'm coming". An alert that came without an event code this phone can read is greyed out and says "Sent without an event code. It may not be from tonight."; the third screenshot shows two of them on a phone in another event. The last screenshot shows a message to all guests in the list. Held sideways, the tabs move to a rail on the left.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Alert the team" | [Dialog: Alert the team](#dialog-alert-the-team) |  |
| "Report" | [Dialog: Report someone](#dialog-report-someone) |  |
| Title or zone below it | [Dialog: Where are you now?](#dialog-where-are-you-now) | Not in the tour |
| "Find" on an open alert card | [Find the person](#find-the-person) | Alerts of others only; not in the tour |
| "I'm coming" | The same tab. The card shows "You are coming." | Urgent alerts only |
| "Resolved" | The same tab. The card moves into the list. A snackbar "Marked as resolved." offers "Undo". | Someone is coming |
| Crossed-out bell ("Mute 1 min") | The same tab. The bell shows the time left. | Only where this phone rings |
| "Found" on a "Missing: …" card | The same tab. A snackbar "Marked as found." offers "Undo". | Missing persons on |
| Icon "Filter" (top right) | A menu with "All", "Alerts", "Reports" and "Public", each with how many there are | "Public" only when the event allows messages to all guests |
| Chip of the active filter | The same tab, showing everything again | A filter is active |
| Tap a report card | The same tab, its reports folded in or out |  |
| "Remove" beside a message that says "Shown to guests" | [Dialog: Remove from all guest phones?](#dialog-remove-from-all-guest-phones) | A message to all guests is showing |
| Bottom bar "Chat", "People" | [Team home: Chat](#team-home-chat), [Team home: People](#team-home-people) | "Chat" only with team chat on |
| Round icon "Profile" (top right) | [Profile](#profile) |  |
| Banner "Fix" | [Setup guide](#setup-guide) | A setup step is missing |
| Banner "Open app settings" | System notification settings | Notifications are off |
| Banner "Set a screen lock" | System security settings | The phone has no screen lock |
| Banner "Show codes" | [Event codes](#event-codes) | "Someone still uses an old team code" |
| The member has no name yet | [Dialog: Your name (first team start)](#dialog-your-name-first-team-start) | Shown by itself |

#### Dialog: Alert the team

<img src="screen-map/dialog-alert-team.webp" width="220" alt="Alert the team sheet"> <img src="screen-map/dialog-alert-team-land.webp" width="440" alt="Alert the team sheet, held sideways">

A full-screen sheet to alert the other team members.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Alert now" | [Team home: Alerts](#team-home-alerts) | Your own "You alerted the team" card appears |

#### Dialog: Report someone

<img src="screen-map/dialog-report-someone.webp" width="220" alt="Report someone sheet"> <img src="screen-map/dialog-report-someone-land.webp" width="440" alt="Report someone sheet, held sideways">

A full-screen sheet to report a person without an alarm.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Send" | [Team home: Alerts](#team-home-alerts) | The report card appears in the list |

#### Dialog: Where are you now?

<img src="screen-map/dialog-my-zone.webp" width="220" alt="Where are you now dialog"> <img src="screen-map/dialog-my-zone-land.webp" width="440" alt="Where are you now dialog, held sideways">

Pick the zone where you stand. The zones are left-aligned pills, one per line, three per line held sideways, as in every zone choice ("Alert the team", "Report someone", "Where does this phone stay?").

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

<img src="screen-map/team-home-chat-empty.webp" width="220" alt="Empty team chat"> <img src="screen-map/team-home-chat-empty-land.webp" width="440" alt="Empty team chat, held sideways"> <img src="screen-map/team-home-chat.webp" width="220" alt="Team chat with messages"> <img src="screen-map/team-home-chat-land.webp" width="440" alt="Team chat with messages, held sideways">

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

<img src="screen-map/dialog-chat-actions.webp" width="220" alt="Message actions popup"> <img src="screen-map/dialog-chat-actions-land.webp" width="440" alt="Message actions popup, held sideways">

The reaction emojis and the actions of one message, in one bar beside the message.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Reply" | The reply bar |  |
| "Edit" | The edit bar | Own message within 5 minutes |
| "Copy", "Pin", "Unpin" | The same tab |  |
| Reaction emoji | The same tab with the reaction |  |
| "+" ("More reactions") | [Sheet: Choose a reaction](#sheet-choose-a-reaction) |  |
| "Delete" | [Dialog: Delete this message?](#dialog-delete-this-message) | Own message within 5 minutes |

#### Chat search

<img src="screen-map/chat-search.webp" width="220" alt="Chat search with one match"> <img src="screen-map/chat-search-land.webp" width="440" alt="Chat search with one match, held sideways">

A search bar on top of the chat with the arrows "Older match" and "Newer match".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Close search" (back arrow) or system back | [Team home: Chat](#team-home-chat) |  |

#### Sheet: Reactions

<img src="screen-map/sheet-reactions.webp" width="220" alt="Reactions sheet"> <img src="screen-map/sheet-reactions-land.webp" width="440" alt="Reactions sheet, held sideways">

A bottom sheet "Reactions" that lists who reacted. It has "Take back".


#### Sheet: Choose a reaction

<img src="screen-map/sheet-choose-reaction.webp" width="220" alt="Choose a reaction sheet"> <img src="screen-map/sheet-choose-reaction-land.webp" width="440" alt="Choose a reaction sheet, held sideways">

A bottom sheet "Choose a reaction" with a search field and the emoji groups.


#### Dialog: Delete this message?

<img src="screen-map/dialog-delete-message.webp" width="220" alt="Delete this message dialog"> <img src="screen-map/dialog-delete-message-land.webp" width="440" alt="Delete this message dialog, held sideways">

"Delete this message?" with "Delete" and "Cancel". A deleted message stays in the chat as "This message was deleted".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Delete" or "Cancel" | [Team home: Chat](#team-home-chat) |  |

### Team home: People

<img src="screen-map/team-home-people.webp" width="220" alt="People tab"> <img src="screen-map/team-home-people-land.webp" width="440" alt="People tab, held sideways">

Two action tiles and the teammates with their status.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Missing person" | [Dialog: Report a missing person](#dialog-report-a-missing-person) | Missing persons on |
| "Message to all guests" | [Dialog: Message to all guests](#dialog-message-to-all-guests) | Only if the event allows messages to all guests |

#### Dialog: Report a missing person

<img src="screen-map/dialog-missing-report.webp" width="220" alt="Report a missing person sheet"> <img src="screen-map/dialog-missing-report-land.webp" width="440" alt="Report a missing person sheet, held sideways">

A full-screen sheet.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Send" | [Team home: Alerts](#team-home-alerts) | A snackbar says "Missing person reported. See it under Alerts." |

#### Dialog: Message to all guests

No screenshot. A text field with "Next" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Next" | [Dialog: Send to all guests?](#dialog-send-to-all-guests) | The text is not empty |

#### Dialog: Send to all guests?

No screenshot. "Send to all guest phones?" with "Send to all guests" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Send to all guests" | [Team home: Alerts](#team-home-alerts) | A snackbar says "Message sent. See it under Alerts."; the message is in the list and says "Shown to guests" |

#### Dialog: Remove from all guest phones?

No screenshot. "Remove from all guest phones?" with "Remove" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Remove" or "Cancel" | [Team home: Alerts](#team-home-alerts) |  |

### Find the person

<img src="screen-map/find-person.webp" width="220" alt="Find the person screen"> <img src="screen-map/find-person-land.webp" width="440" alt="Find the person screen, held sideways">

Helps to walk to the guest by signal strength and direction. The ring fills with the signal strength and shows the trend as one word, for example "Steady". Below the hint a word such as "Ahead" gives the direction. Held sideways, the direction is not shown and the screen asks to hold the phone upright.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Find the direction" / "Find again" | The same screen (a new compass sweep) |  |
| Back arrow or system back | [Team home: Alerts](#team-home-alerts) |  |

### Set up a beacon

<img src="screen-map/set-up-beacon.webp" width="220" alt="Set up a beacon screen"> <img src="screen-map/set-up-beacon-land.webp" width="440" alt="Set up a beacon screen, held sideways">

First the beacon's zone, then one of two ways: a code for a phone that becomes the beacon, or a scan of the code on a beacon, which then gets its zone by radio. The code for a phone is secret; the page blocks screenshots. Once the beacon reports, a toast says that it is running and the page closes.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Show the code for a phone" | The code, on the same page | A zone is picked |
| "Scan the code on a beacon" | The camera, then "Waiting for the beacon in …" | A zone is picked |
| The beacon reports | [Beacons and network](#beacons-and-network) |  |
| Camera refused | [Dialog: Camera needed](#dialog-camera-needed) |  |
| Back arrow or system back | The zones, from there [Beacons and network](#beacons-and-network) |  |

### Beacons and network

<img src="screen-map/network.webp" width="220" alt="Beacons and network screen"> <img src="screen-map/network-land.webp" width="440" alt="Beacons and network screen, held sideways">

Sets up beacons and shows the phones in the mesh.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Set up a beacon" | [Set up a beacon](#set-up-a-beacon) |  |
| "Use this phone as a beacon" | [Dialog: Where does this phone stay?](#dialog-where-does-this-phone-stay) |  |
| "Change zone" on a beacon's card | The zones in a dialog, then a toast says "Zone sent to the beacon." | A beacon has reported |
| Back arrow or system back | [Profile](#profile) |  |

### Make this phone a beacon

<img src="screen-map/become-beacon.webp" width="220" alt="Make this phone a beacon, the phone's own code"> <img src="screen-map/become-beacon-land.webp" width="440" alt="Make this phone a beacon, the phone's own code, held sideways">

Opens with the camera, for the beacon code on a team phone or the team code. With the team code, the zone is picked next; the team code is not kept. The screenshots show the phone's own code, which a team phone scans instead.

| Button or gesture | Leads to | Condition |
|---|---|---|
| A beacon code is scanned | [Beacon](#beacon) |  |
| The team code is scanned, a zone picked, "Make it a beacon" | [Beacon](#beacon) |  |
| "Show this phone's code" | The code; [Beacon](#beacon) once a team phone sent the setup |  |
| Camera refused | [Dialog: Camera needed](#dialog-camera-needed) |  |
| Back arrow or system back | The camera, from there [Profile](#profile) |  |

### Beacon

<img src="screen-map/team-anchor.webp" width="220" alt="Beacon screen"> <img src="screen-map/team-anchor-land.webp" width="440" alt="Beacon screen, held sideways">

A phone that stays in one zone as a beacon. It passes messages on and tells the team its zone, but holds no team code and cannot read what the team writes.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Stop being a beacon", then "Leave" | [Join an event](#join-an-event) | The phone leaves the event |
| Banner "Fix" | [Setup guide](#setup-guide) | A setup step is missing |

### Team tour

<img src="screen-map/team-tour.webp" width="220" alt="Team tour step I'm coming"> <img src="screen-map/team-tour-land.webp" width="440" alt="Team tour step I'm coming, held sideways"> <img src="screen-map/team-tour-report.webp" width="220" alt="Team tour step Report someone"> <img src="screen-map/team-tour-report-land.webp" width="440" alt="Team tour step Report someone, held sideways"> <img src="screen-map/team-tour-done.webp" width="220" alt="Team tour done"> <img src="screen-map/team-tour-done-land.webp" width="440" alt="Team tour done, held sideways">

A practice run of the team home. Nothing is sent. A guide walks through: wait for an alert, "I'm coming", "Report someone", "You're ready". Each step has a title above its text. After "Send" the practice report scrolls into view above the buttons, signed with the member's name. The tour has no "Find" button and no profile icon. It opens from [Help and app](#help-and-app) or the team tour offer.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Skip" / "Finish" on the guide | The previous screen (Help and app) |  |
| "Close tour" (X, top left) | The previous screen (Help and app) |  |
| The tabs and the other buttons | As in [Team home: Alerts](#team-home-alerts) |  |

## Organizing and codes

### Scan a code

<img src="screen-map/scan-camera.webp" width="220" alt="Scan a code camera screen"> <img src="screen-map/scan-camera-land.webp" width="440" alt="Scan a code camera screen, held sideways">

The camera. It scans the guest code or the team code. If the camera permission is refused, [Dialog: Camera needed](#dialog-camera-needed) opens. The screenshot shows the emulator's virtual camera.

| Button or gesture | Leads to | Condition |
|---|---|---|
| A valid code is read | [Scan result: joined](#scan-result-joined) |  |
| Another code, an old code or a code from another event | [Scan result: refused](#scan-result-refused) |  |
| Back arrow or system back | The previous screen |  |

#### Scan result: joined

<img src="screen-map/scan-joined.webp" width="220" alt="Scan result: joined"> <img src="screen-map/scan-joined-land.webp" width="440" alt="Scan result: joined, held sideways">

A green tick in a circle with "You joined <event>" for a guest code, or "Team mode is on for <event>" for a team code. A wristband field appears when the event asks for a number or name. Held sideways, the icon sits on the left and the text, field and "Done" on the right.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Done" | [Guest home](#guest-home) or [Team home: Alerts](#team-home-alerts) |  |

#### Scan result: refused

<img src="screen-map/scan-refused.webp" width="220" alt="Scan result: refused"> <img src="screen-map/scan-refused-land.webp" width="440" alt="Scan result: refused, held sideways">

A warning sign in a red circle and a refusal text, for example "This is not a Fairylight code." or "This phone is in another event.".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Try again" | [Scan a code](#scan-a-code) | All refusals except "This phone is in another event." |
| "Leave event and try again" | [Dialog: Leave the other event?](#dialog-leave-the-other-event) | "This phone is in another event." |
| "Cancel" | The screen the scan started from | "This phone is in another event." |
| "Set a screen lock" | System security settings | Only for "Team mode needs a screen lock" |

#### Dialog: Leave the other event?

<img src="screen-map/dialog-leave-other.webp" width="220" alt="Dialog: Leave Party on Sunday?"> <img src="screen-map/dialog-leave-other-land.webp" width="440" alt="Dialog: Leave Party on Sunday?, held sideways">

"Leave <event>?" names the event the phone is in. On a team phone the text says that it stops ringing and leaves the team chat.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Leave" | [Scan a code](#scan-a-code), without the old event |  |
| "Cancel" | [Scan result: refused](#scan-result-refused) |  |

#### Dialog: Camera needed

<img src="screen-map/dialog-camera.webp" width="220" alt="Camera needed dialog"> <img src="screen-map/dialog-camera-land.webp" width="440" alt="Camera needed dialog, held sideways">

"Camera needed" after the camera prompt was refused. A phone without a camera gets only "Back".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Allow camera" | System camera prompt | The system may still ask |
| "Open app settings" | System app details | Instead of "Allow camera" after a permanent refusal |
| "Back" | The previous screen |  |

### Join this event?

<img src="screen-map/import-code.webp" width="220" alt="Join this event dialog"> <img src="screen-map/import-code-land.webp" width="440" alt="Join this event dialog, held sideways">

"Join this event?" with the event name and the mode ("As a guest"). It appears when a code arrives from outside the app. See [From outside the app](#from-outside-the-app).

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Join" | [Scan result: joined](#scan-result-joined) or [Scan result: refused](#scan-result-refused) |  |
| "Cancel" or system back | The previous screen |  |

### New event

<img src="screen-map/new-event.webp" width="220" alt="New event, step 1: the event"> <img src="screen-map/new-event-zones.webp" width="220" alt="New event, step 2: zones"> <img src="screen-map/new-event-team.webp" width="220" alt="New event, step 3: the team"> <img src="screen-map/new-event-land.webp" width="440" alt="New event, step 1, held sideways">

A guide in three steps to create an event: its name, end and how guests are identified; the help point, whether reporters can change the zone, and the zones; how the team is notified and works. It opens only while no event is joined.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Next" or swiping | The next step | "Next" stays on a step with a problem and shows it |
| "Create event" | [Event codes](#event-codes) | On the last step. With invalid inputs it turns to the first problem; without a screen lock an error shows above the button |
| Date or time button under "Event ends" | [Date and time pickers](#date-and-time-pickers) |  |
| Back arrow or system back | The step before, or [Profile](#profile) from the first step |  |

#### Date and time pickers

<img src="screen-map/date-picker.webp" width="220" alt="Date picker"> <img src="screen-map/date-picker-land.webp" width="440" alt="Date picker, held sideways"> <img src="screen-map/time-picker.webp" width="220" alt="Time picker"> <img src="screen-map/time-picker-land.webp" width="440" alt="Time picker, held sideways">

The date picker and the time picker for "Event ends", each with "OK" and "Cancel". Held sideways, the date picker shows only the calendar, without the big date title: the month, the weekdays and the weeks up to the chosen day; later weeks scroll into view. The time picker is titled "Event ends" and uses a 24-hour dial; held sideways, the time fields sit beside the dial.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "OK" or "Cancel" | [New event](#new-event) |  |

### Event codes

<img src="screen-map/codes.webp" width="220" alt="Event codes, guest code tab"> <img src="screen-map/codes-land.webp" width="440" alt="Event codes, guest code tab, held sideways">

"Event codes" with the tabs "Guest code" and "Team code". The guest code tab shows the QR code, "Share" and "Sharing by NFC". While NFC is off the NFC button reads "Turn on NFC" instead. A phone without NFC shows no NFC button at all; the screenshots come from such a phone.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Share" | System share sheet with the QR picture and the link |  |
| "Sharing by NFC" | The same screen. The label shows that NFC sharing is on. | NFC phone, NFC on |
| "Turn on NFC" | System NFC settings | NFC phone, NFC off |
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

No screenshot (screenshots are blocked). "Share the team code?" with "Slide to share" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Slide to share" | System share sheet |  |

#### Dialog: Share the team code by NFC?

No screenshot (screenshots are blocked). Same pattern as the share dialog.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Slide to the end | The guest code tab with NFC sharing on |  |

#### Dialog: Create a new team code version?

No screenshot (screenshots are blocked). "Slide to make a new version" and "Cancel".

| Button or gesture | Leads to | Condition |
|---|---|---|
| Slide to the end | [Event codes](#event-codes) | The new code is shown |

## Profile, settings and help

### Profile

<img src="screen-map/settings-team.webp" width="220" alt="Profile page of a team phone"> <img src="screen-map/settings-team-land.webp" width="440" alt="Profile page of a team phone, held sideways"> <img src="screen-map/settings-guest.webp" width="220" alt="Profile page of a guest phone that kept its team code"> <img src="screen-map/settings-guest-land.webp" width="440" alt="Profile page of a guest phone that kept its team code, held sideways"> <img src="screen-map/settings-no-event.webp" width="220" alt="Profile page before joining an event"> <img src="screen-map/settings-no-event-land.webp" width="440" alt="Profile page before joining an event, held sideways">

The round icon on the join screen, guest home and team home opens it. The name is at the top, on a team phone with the switch between "Free" and "Busy" and a line saying when the phone rings. Below are the current event with its end and help point, its actions as tiles, and under "Settings" two tiles with pages of their own. The screenshots show a team phone, a guest phone that kept its team code and a phone without an event.

| Button or gesture | Leads to | Condition |
|---|---|---|
| The name | [Dialog: Your name](#dialog-your-name) |  |
| "Free" / "Busy" | The same screen | Team phone |
| "Back to team mode" | [Guest home](#guest-home), which shows the team home. No confirm dialog. | Guest-mode phone with a kept team code |
| "Code" | [Event codes](#event-codes) on a team phone, [Scan a code](#scan-a-code) on a guest phone | With an event |
| "Guest mode" | [Dialog: Switch to guest mode?](#dialog-switch-to-guest-mode) | Team phone |
| "Beacons and network" | [Beacons and network](#beacons-and-network) | Team phone |
| "Wristband number" (or "Name", "Name or wristband number") | [Dialog: Wristband number](#dialog-wristband-number) | Guest phone whose event asks for it |
| "Organize an event" | [New event](#new-event) | No event joined |
| "Make this phone a beacon" | [Make this phone a beacon](#make-this-phone-a-beacon) | No event joined |
| "Leave event" | [Dialog: Leave the event?](#dialog-leave-the-event) | With an event |
| "This phone" | [This phone](#this-phone) |  |
| "Help and app" | [Help and app](#help-and-app) |  |
| Back arrow or system back | The previous screen |  |

#### Dialog: Your name

<img src="screen-map/dialog-profile.webp" width="220" alt="Your name dialog"> <img src="screen-map/dialog-profile-land.webp" width="440" alt="Your name dialog, held sideways">

Edit your name and pick pronouns from left-aligned pills in two equal columns (three held sideways, beside the name). The keyboard opens only when you tap the field.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Save" / "Cancel" | [Profile](#profile) |  |

#### Dialog: Wristband number

<img src="screen-map/dialog-wrist.webp" width="220" alt="Wristband number dialog"> <img src="screen-map/dialog-wrist-land.webp" width="440" alt="Wristband number dialog, held sideways">

Add the number the team uses to find you.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Save" / "Cancel" | [Profile](#profile) |  |

#### Dialog: Leave the event?

<img src="screen-map/dialog-leave.webp" width="220" alt="Leave the event dialog"> <img src="screen-map/dialog-leave-land.webp" width="440" alt="Leave the event dialog, held sideways">

Asks before the phone forgets the event.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Leave" | [Profile](#profile) | The back stack ends at the join screen |
| "Cancel" | [Profile](#profile) |  |

#### Dialog: Switch to guest mode?

<img src="screen-map/dialog-guest-mode.webp" width="220" alt="Switch to guest mode dialog"> <img src="screen-map/dialog-guest-mode-land.webp" width="440" alt="Switch to guest mode dialog, held sideways">

Asks before a team phone becomes a guest phone.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Switch" | [Guest home](#guest-home) | Back stack replaced |
| "Cancel" | [Profile](#profile) |  |

#### Dialog: Where does this phone stay?

<img src="screen-map/dialog-beacon-zone.webp" width="220" alt="Where does this phone stay dialog"> <img src="screen-map/dialog-beacon-zone-land.webp" width="440" alt="Where does this phone stay dialog, held sideways">

Pick the zone the beacon phone stays in.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Pick a zone | [Dialog: Leave the event to be a beacon?](#dialog-leave-the-event-to-be-a-beacon) |  |
| "Cancel" | [Beacons and network](#beacons-and-network) |  |

#### Dialog: Leave the event to be a beacon?

<img src="screen-map/dialog-become-beacon.webp" width="220" alt="Leave the event to be a beacon dialog"> <img src="screen-map/dialog-become-beacon-land.webp" width="440" alt="Leave the event to be a beacon dialog, held sideways">

Says that the phone leaves the event and forgets the team code.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Make it a beacon" | [Beacon](#beacon) | Back stack replaced |
| "Cancel" | [Beacons and network](#beacons-and-network) |  |

### This phone

<img src="screen-map/this-phone.webp" width="220" alt="This phone page of a team phone"> <img src="screen-map/this-phone-land.webp" width="440" alt="This phone page of a team phone, held sideways">

What is set for this phone alone.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Alert sound" | [Alert sound](#alert-sound) | Team phone |
| "Share battery level", "Wi-Fi range extender" (switches) | The same screen | Battery: team phone. Wi-Fi: phones with Wi-Fi Aware |
| "Setup guide" | [Setup guide](#setup-guide) |  |
| "Language" | System app language settings | Android 13 or newer |
| Back arrow or system back | [Profile](#profile) |  |

### Help and app

<img src="screen-map/help-and-app.webp" width="220" alt="Help and app page"> <img src="screen-map/help-and-app-land.webp" width="440" alt="Help and app page, held sideways">

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Take a tour" | [Guest tour](#guest-tour); on a team phone [Dialog: Take a tour](#dialog-take-a-tour) |  |
| "Share the app" | System share sheet with the APK |  |
| "Event history" | [Event history](#event-history) | With an event |
| "Attribution" | [Attribution](#attribution) |  |
| "About", tapped 7 times | [Debug](#debug) | Hidden; a toast says "Debug screen opened" |
| Back arrow or system back | [Profile](#profile) |  |

### Attribution

<img src="screen-map/attribution.webp" width="220" alt="Attribution page"> <img src="screen-map/attribution-land.webp" width="440" alt="Attribution page, held sideways">

Who makes the app, the licenses, and every third-party component with its version and license. The build writes the list from the libraries it packs.

| Button or gesture | Leads to | Condition |
|---|---|---|
| A license | Its text on a page of its own | Texts shipped with the app |
| "ML Kit Terms of Service", "Android Software Development Kit License" | External browser | Needs internet |
| Back arrow or system back | [Help and app](#help-and-app) |  |

#### Dialog: Take a tour

<img src="screen-map/dialog-tour-choice.webp" width="220" alt="Take a tour dialog"> <img src="screen-map/dialog-tour-choice-land.webp" width="440" alt="Take a tour dialog, held sideways">

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Guest tour" | [Guest tour](#guest-tour) |  |
| "Team tour" | [Team tour](#team-tour) |  |
| "Cancel" | [Help and app](#help-and-app) |  |

### Alert sound

<img src="screen-map/alert-settings.webp" width="220" alt="Alert sound screen"> <img src="screen-map/alert-settings-land.webp" width="440" alt="Alert sound screen, held sideways">

Sound, volume and silent mode for alerts. The organizer can fix some options for the event. Those options are then disabled with a note "For tonight's event…".

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Other sound…" | System ringtone picker |  |
| "Full volume", "Alarm volume", "Vibrate only", "Fairylight sound", "Phone's alarm sound", "Always vibrate", "Ring in silent mode" | The same screen |  |
| "Open Do Not Disturb" | System Do Not Disturb settings | Do Not Disturb blocks alarms |
| Back arrow or system back | [This phone](#this-phone) |  |

### Event history

<img src="screen-map/event-history.webp" width="220" alt="Event history screen"> <img src="screen-map/event-history-land.webp" width="440" alt="Event history screen, held sideways">

The events this phone joined before.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Back arrow or system back | [Help and app](#help-and-app) |  |

### Debug

<img src="screen-map/debug.webp" width="220" alt="Debug screen"> <img src="screen-map/debug-land.webp" width="440" alt="Debug screen, held sideways">

A hidden screen for developers. It lists the devices in range and the last messages.

| Button or gesture | Leads to | Condition |
|---|---|---|
| "Share report" | System share sheet |  |
| A "Device …" row ("follow with the meter") | The same screen with a meter card |  |
| Back arrow or system back | [Help and app](#help-and-app) |  |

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

<img src="screen-map/lock-screen-call.webp" width="220" alt="Lock-screen call"> <img src="screen-map/lock-screen-call-land.webp" width="440" alt="Lock-screen call, held sideways">

A separate activity with only the firefly and "Hold for 2 seconds to alert the awareness team". It shows over the lock screen. Held sideways, the firefly is on the left and the text on the right. Once an alert is sent, how it is going takes the place of the text. It closes by itself when no hold starts in time, unless an alert is open or a screen reader keeps it open.

| Button or gesture | Leads to | Condition |
|---|---|---|
| Hold the firefly for 2 seconds | The same screen with the status ("Sent" and so on) |  |
| "Close" (X), time-out or system back | Closes; back to what was open before |  |

## Open questions

Read from the code and not verified on a device:

- Chat: not every state of [ChatTab.kt](../app/src/main/kotlin/fairylight/sunken/dev/ui/team/ChatTab.kt) was traced (edit bar, reply bar, pinned bar).
- The "Alert the awareness team?" dialog needs a screen reader. Not tried with TalkBack.
- The lock-screen call has no way into the main app.
- Which setup steps appear depends on the Android version and the phone maker.
- The screens listed as "No screenshot" are described from the code only.
