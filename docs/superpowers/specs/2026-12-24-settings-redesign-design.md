# Settings redesign: design

Date: 2026-12-24. Status: approved by the user on 2026-12-24. Asked by the user on 2026-12-24: "there is too much going on on the screens they need to be simpler and more intuitive". For settings they asked for an account icon at the top right, sensible groups such as the current event, maybe tiles, no duplicate entries, and the most-used things at the top. The state before this work is tagged `v0.3.1-SNAPSHOT`.

![Mockup of the team, guest and no-event settings and the pages behind the tiles](2026-12-24-settings-redesign/mockup.png)

The mockup shows layout and order. Colours, type and shapes come from the app's theme. The page is drawn at full height; on a phone it scrolls.

## Intent

One place for everything that is not part of handling an alert, with tonight's event first. Today a team phone has two such places: Settings, with up to 17 entries, and the More tab.

## Goals

1. The account icon at the top right opens the page from the join, guest and team homes.
2. Three groups: **Current event** with its actions directly on the page, and **This phone** and **Help and app** as tiles that open a page of their own.
3. Each action has one entry on this page and its subpages.
4. The People tab is two action tiles and the teammates, nothing else.
5. The team home has the tabs Alerts, Chat (when the event has team chat) and People.

## Non-goals

- Simplifying Chat, the guest home, or Alerts beyond the messages to guests added there. Each needs its own design.
- Sign-in, profile pictures, or measuring what people use.
- Changes to what the settings do, to the mesh or to stored data.
- The beacon phone's home, which has no settings icon today and gets none.

## Anti-goals

- An action from today's Settings or More tab that can no longer be reached, unless the table below lists it as dropped.
- Anything that slows down calling the team or answering an alert.
- Tiles that jump when their state loads, or text cut off in German or at large font sizes.

## Approaches

1. **Event actions as tiles on the page, the other two groups as tiles with their own pages, More tab folded in (proposed).** The page has 7 things to tap on a team phone. The things used during an event stay one tap away, and switches keep their explanations on their page. Cost: alert sound, the switches, the setup guide, the tours and the event history take one more tap. Message to all guests moves to the People tab and stays two taps away.
2. **The same page, but the More tab stays.** Less change, but two event menus remain, which is the clutter this is meant to remove.
3. **Every group is a tile with its own page, the current event too** (the user's idea on 2026-12-24, which approach 1 takes up for two of the three groups). The calmest page, but Codes takes three taps instead of two.
4. **Every entry on one page,** tiles for the event and rows for the rest. Nothing is hidden, but a team phone's page is nearly two screens long.

The user picked 1 by approving the design on 2026-12-24.

## The account icon

- A circle with the first letter of the name; a person icon while no name is set. It replaces the gear in the same place, with a touch target of at least 48 dp.
- The page and the icon's screen reader label are called **Profile** (German: **Profil**), as the page now holds the name, the status and the mode; the two group tiles sit under the heading **Settings**. "Account" would suggest a sign-in, which the app does not have.
- On a team phone the icon carries a status dot at its lower corner, on every tab: green while free, purple while busy, the colours of the statuses in the teammates list (the user chose the dot over a do-not-disturb sign, and purple over red, on 2026-12-24). While busy the circle around the initial is only a solid purple outline without a fill (asked by the user on 2026-12-24), so free and busy also differ by shape. The dot is always there, so it reads as a status and not as "something new". It uses the bright tones of those two colours (`tertiary`, `secondary`), because the pills' dark fills would hardly show at this size. Screen readers hear "Profile, free" or "Profile, busy". A busy phone does not ring for a new alert until it escalates, so a forgotten "busy" must be visible outside the profile page. Guest phones and phones without an event have no dot.
- The tours show no icon, as today. In Chat the search menu stays to its left.
- The People tab has an account icon today; it gets a group icon so the two differ.

## The team home's title

The title is the event's name and "Team", separated by a middle dot: **Sommernacht · Team**, on every tab (asked by the user on 2026-12-24). "· Team" and the icons always stay whole. When the full name does not fit:

- **Two words or more:** the first letter of every word, in capitals (the user chose this over shortening two-word names on 2026-12-24): "Summer closing party in the garden" becomes **SCPITG · Team** (asked by the user on 2026-12-24). "Mittsommernacht Gartenfest" becomes **MG · Team**. A hyphenated word counts as one. Numbers stay whole ("Summer closing party 2026" becomes "SCP 2026"), and signs such as "&" or "–" are left out.
- **One word, or initials that do not fit either:** shortened with an ellipsis.

Whether it fits is decided once for all tabs, by the room beside Chat's two icons when the event has chat, so the title never changes from tab to tab. Screen readers always hear the full name. The tour keeps its title "Tour".

## The page

**Name card.** Name and pronouns; a tap opens the existing name dialog. On a team phone the choice **Free / Busy** sits beside the name (asked by the user on 2026-12-24); it does what it does today on the People tab and switches at once. It is one filled pill without an outline (the user found an outline out of place on 2026-12-24), a tone lighter than the card; inside it the chosen side is a pill in the colours of that status in the teammates list. A line under it says what that means: "Rings for new alerts." while free, "Rings only if nobody responds." while busy. It is always there, so nothing moves when switching. With a long name or large text the choice moves below the name. Guest phones, also in guest mode, do not show it.

**Current event · \<name\>**, with a line "Until \<date and time\> · Help point: \<name\>" (the help point only if there is one). Tiles, in this order:

| Tile | Team | Guest | Second line | Opens |
|---|---|---|---|---|
| Back to team mode | | with a kept team code | Ring for alerts again | Switches at once, as today |
| Wristband number (or the label the event uses) | | if the event asks for a number | The number, or "Not given yet" | Existing dialog |
| Code | yes | | Share with guests or the team | Existing codes screen |
| Code | | yes | Scan a code | Existing scanner |
| Guest mode | yes | | Take a break from the team | Existing confirm dialog |
| Beacons and network | yes | | | Network screen, extended below |

With an odd number of tiles the first one is full width upright.

**Leave event** is a text button under the tiles, with the existing confirm dialog.

Without an event the group is called **Event** and has one full-width tile, **Organize an event**. Scan a code is left out there because it is the main button of the join screen behind it.

**Settings** heads two tiles that open pages. They have an outline and an arrow, unlike the action tiles, and their second line names what is inside: **This phone** ("Sound, battery, Wi-Fi, setup, language", naming only what this phone offers) and **Help and app** ("Tour, history, about"; without an event "Tour, share the app, about").

## The group pages

**This phone** (rows): Alert sound (team phones), Share battery level (team phones), Wi-Fi range extender (phones that support it), Setup guide, Language (Android 13 or newer).

**Help and app** (rows): Take a tour, Share the app, Event history (during an event), About (seven taps still open the debug screen). On a team phone, Take a tour opens a small dialog with Guest tour and Team tour; elsewhere it starts the guest tour.

Warning banners still open the setup guide directly.

## Codes, beacons and the People tab

- **Code tile:** one name and the QR icon on every phone (decided by the user on 2026-12-24). A team phone shares: the tile opens today's codes screen, unchanged. A guest phone scans: the tile opens today's scanner, unchanged. Guests cannot pass on the code from the app any more.
- **New team code version:** team mode has no scanner, so a teammate switches to guest mode and scans the new team code with the Code tile there, which already puts the phone back in team mode with the new code. The dialog that creates a new version says so, because teammates who don't do it lose the team's messages. Handing the code over by NFC still works too.
- **Slide to confirm:** the button always reads "Slide to ...", never "Slide or hold to ..." (asked by the user on 2026-12-24): "Slide to share" (team code, also by NFC) and "Slide to make a new version", in German "Zum Teilen schieben" and "Zum Neuerstellen schieben". Holding the handle keeps working without being mentioned, for people who cannot drag (WCAG 2.5.7).
- **People tab:** two action tiles side by side at the top, **Missing person** and **Message to all guests**, then the teammates (asked by the user on 2026-12-24). Each tile shows only if the event allows it; one alone is full width, and with neither the teammates come first. They open today's dialogs. After sending a message the Alerts tab opens with a short notice, as it does today after reporting a missing person.
- **Alerts tab:** the messages now showing on guest phones are listed under **Shown to guests**, each with its text, time, Remove and today's confirmation. Any team member can remove any message, as today. The section comes after all open alerts and before Earlier, so a message never pushes an alert down. It does not count in the tab's number and is absent while nothing is showing. The filter does not apply to it.
- **Beacons and network:** today's network screen under a new title, with two buttons at the top: Assign beacon zone, and Use this phone as a beacon (the existing zone dialog). Picking a zone returns to the home, which then shows the beacon screen.

## Where today's entries go

| Today | New place |
|---|---|
| Settings: Your name | Name card |
| Settings: Show codes; More: Show codes | Code tile |
| Settings: Share the code (team) | Dropped; the guest code tab in Codes has Share |
| Settings: Scan a code (no event) | Dropped; main button of the join screen |
| Settings: Scan a code (team) | Dropped; a new team code version is scanned in guest mode |
| Settings: Scan a code (guest) | Code tile |
| Settings: Share the code (guest) | Dropped; guests never need to pass on a code |
| Settings: Use this phone as a beacon; More: Assign beacon zone, Network | Beacons and network tile |
| More: Message to all guests and the messages showing | Sending: tile on the People tab. Showing and removing: Alerts tab |
| People: My status | Name card on the profile page |
| People: Report a missing person | Tile on the People tab |
| More: event name, expiry, help point | Heading of the event group |
| More: team code version | Dropped; Codes shows it |
| More: zones, what guests can add | Dropped as a list. Zones still appear in every zone choice. What guests can add is not shown after the event is created |
| Settings: Guest tour, Team tour | Help and app: Take a tour |
| Settings: Share the app, About | Help and app |
| Settings: Alert sound (team), Share battery level, Wi-Fi range extender, Setup guide, Language | This phone |
| Settings: Alert sound (guest, no event) | Dropped; only team phones ring |
| Settings: Event history (during an event) | Help and app |
| Settings: Event history (no event) | Dropped; leaving an event clears it, so it is empty then |

The warning banner "Someone still uses an old team code" keeps its Show codes button: it is a shortcut at the moment it is needed.

## Layout and accessibility

- Two tile columns upright, three sideways (the two group tiles share the width). At large font sizes the columns drop to as many as fit without cutting words, down to one.
- Tiles in one row are equally tall and grow with their text. A second line that depends on loaded state keeps its space, so nothing moves.
- Each tile is one button for screen readers, reading title and second line. Group titles are headings.
- All new texts exist in English and German.

## Testing

- Compose tests for the entries and their order on a team phone, a guest phone, a guest phone with a kept team code, and a phone without an event; for the icon with and without a name; for the team title with a name that fits, a long name of several words, one with a number, one long word, and the same title on every tab; for the three pages behind tiles; for the People tab with both tiles, one and none; for Free / Busy on the profile page and the status dot on every tab; for messages to guests on the Alerts tab, always below open alerts, and removing them there; for the Code tile opening the codes screen on a team phone and the scanner on a guest phone; for the tour choice.
- Window tests upright and sideways, at font scale 1 and 1.5, in English and German: every entry can be reached and no text is cut.
- The accessibility checks cover the settings page, the three pages behind its tiles, the Alerts tab and the People tab.
- **Existing tests that change:** those that look for the More tab, the old groups or the separate tour rows move to the new places. `the_alert_sound_page_is_always_offered` becomes a test that only team phones get it. No behaviour that stays loses its test.
- A run through on the Pixel 7 Pro emulator, upright and sideways. The screen map, its screenshots and the manual test list are updated.

## Left to the builder

Tile and icon drawing details, how the code is split, and the order of commits, as long as every commit builds and passes the checks.

## Decisions confirmed with the design

1. **The More tab goes.** Its content moves as listed above.
2. **Event actions stay on the front page;** only This phone and Help and app get pages of their own.
3. **Alert sound only on team phones.** This reverses commit `e8f6b85f` ("Offer the alert sound page on every phone", 2026-12-15). The catch: nobody can set their sound before scanning the team code.
4. **The page is called Profile**, with the heading Settings over the two group tiles.
5. **What guests can add is no longer shown** to the team after the event is created.
