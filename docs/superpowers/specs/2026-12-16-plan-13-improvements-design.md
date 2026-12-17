# Plan 13: quicker leave, loud alarms, NFC invite, wristband number up front — design

Date: 2026-12-16. Approved by the user in chat on 2026-12-16 ("go").

## Intent
Small improvements found while testing on phones: leaving feels slow, report groups look rough, organizers want
the opposite of silent alarms, guests should not have to type their wristband number in an emergency, and inviting
should work by holding two phones together.

## Decisions
1. **Leave is instant.** The event is removed at once; a team phone first queues its "left" status, and the mesh
   service stays up for 3 s (LEAVE_GRACE) after the event is gone, only to send it. The UI never waits.
2. **Report groups** open and close animated (size change + rotating arrow); the tap effect is clipped to the card
   shape (no rectangular highlight).
3. **Loud alarms** (organizer switch below "Silent alarms"): "Loud alarms" / "Phones ring at full volume, even in
   silent mode." — DE "Laute Rufe" / "Handys klingeln mit voller Lautstärke, auch im Lautlos-Modus." Silent and loud
   exclude each other (switching one on switches the other off). New code flag 32; older apps ignore it. On team
   phones it overrides the member's choice: alarm sound at full volume, also when the phone is silenced. Settings ›
   Alerts shows the rule like it does for silent alarms.
4. **Default event name** "Party on <weekday>" / "Party am <Wochentag>" (weekday of today, the phone's language).
5. **Build info** in About: "Version 0.1.0 · Build 1 · <git sha7>" (versionName, versionCode, commit).
6. **NFC invite.** While Event codes is open, the phone emulates an NFC Forum Type 4 tag (host card emulation)
   holding the code on screen: the entrance link as a URI record, the team code as a MIME record
   (application/vnd.dev.sunken.fairylight) so it never opens a browser. Fairylight on the other phone opens with
   the code like a scanned one (NDEF_DISCOVERED); without the app, the link opens the /e page. Nothing is offered
   when the screen is closed. The setup guide mentions NFC as optional.
7. **Debug screen**: seven taps on About open it on every phone (user decision 2026-12-16; supersedes the PoC spec's
   "team phones only").
8. **What guests can tell** defaults to "Wristband number"; "Name" can still be added.
9. **Wristband number up front.** After joining an event that asks for numbers (wristband or name-or-number), the
   guest is asked for it (optional, skippable). While the event runs, Settings has a "Tonight's event" section with
   "Wristband number". It is stored per event and wiped when the event is left or ends. A call sends a saved number
   automatically (sealed, as today); the field after calling is pre-filled/marked as sent.

## Out of scope
Verified app links (assetlinks.json), localized default zone names, German string fixes in the organizer form.
