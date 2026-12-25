# Alerts tab redesign

**Why:** the Alerts tab stacked a zone row, open alerts, messages to guests and "Earlier" with filter chips above the list, which left the list little room and put rarely used things above what needs someone now.

**Approved:** the zone under the title (chosen over a line above the bottom buttons), a filter for messages to guests, Resolved only once someone is coming.

## Design

- **Zone:** a small line under the title on every tab, "Bar ▾"; the title and the zone are one button that opens "Where are you now?". Without a zone it says "Set your zone". It stays visible, because a team phone adds its zone to guest alerts that come without one.
- **Filter:** an icon beside the profile icon, only on Alerts and only when there is something to filter. Its menu: All, Alerts, Reports, Guests (only when the event allows messages to guests). An active filter shows as one chip above the list; a tap on it shows everything again. Open alerts always show.
- **Messages to guests** are items of the list, by time, with Remove. There is no section of their own and no "Earlier" heading.
- **Open alert:** the place is the title, in large text; who calls stands below it. Buttons: I'm coming, then Find and Mute 1 min side by side. Resolved comes once someone is coming. An alert without an event code cannot be answered, so it keeps Resolved.

## Approaches considered

- Zone above Report and Alert the team: close to its use, but still a row.
- Zone in the profile: no space at all, but an outdated zone would send people to the wrong place.
- Filter chips: visible at once, but a row for something rarely used.
