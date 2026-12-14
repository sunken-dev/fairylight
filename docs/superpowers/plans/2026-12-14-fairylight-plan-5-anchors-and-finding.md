# Fairylight PoC – Plan 5: Anchors, automatic zones and finding the person

> **For agentic workers:** REQUIRED SUB-SKILL: executing-plans.

**Goal:** Old phones at fixed spots (anchors) tell everyone their zone, guest alerts get the zone of the strongest anchor automatically (or one added by the first anchor or team phone that hears them), and a team member can follow the warmer/colder meter to the guest who called.

**Spec:** `docs/superpowers/specs/2026-12-13-fairylight-poc-design.md` (Roles: Anchor; Finding the person) and build plan "Anchors and zones without buying hardware": "A guest phone adds the zone of the strongest anchor it hears to its alert; otherwise the first anchor or team phone to receive it does. Team members tap their zone; guests never choose one."

## Global Constraints
- Anchor = team phone sub-mode, set in Settings in team mode: choose a zone once; stored per event; shows a dim status screen (zone, phones in range, battery) and keeps the screen awake only while charging.
- Presence advert: the reserved byte becomes the anchor zone (0 = not an anchor, else zone + 1), flag bit 2 = anchor. All phones run one build (see spec).
- Guest alert zone = zone of the strongest anchor heard within the last 30 s (smoothed RSSI), else none.
- An alert without zone gets an `AlertZone` team message from the first anchor (its zone) or team phone (its last known zone) that heard it directly (hops ≤ 1), after a random 0–1 s pause unless someone else already added one. Authenticated (team message); anchor adverts themselves are unauthenticated hints, like guest alerts.
- Meter: "Find" on an open alert follows the guest's phone (alert origin) with the existing `Meter`: trend text, icon and a haptic tick on change, never colour alone; "Not heard directly – go to <zone>" when lost.

## Review Focus
1. A fake anchor advert must not change a zone already set by a team message or the alert.
2. Two team phones must not both add different zones (first wins, consistently on all phones).
3. Anchor mode must not keep the screen on while on battery.
4. The meter must stop sampling when its screen closes.
5. A guest phone without anchors still sends alerts unchanged.

## Tasks
1. Core: presence advert anchor zone; `PeerTable.strongestAnchor(maxAgeMillis)`; tests.
2. Core: `TeamAlert.origin` + `heardDirectly`; inbox keeps the first zone; tests.
3. App: anchor setting + anchor screen; radio advertises the anchor zone; session adds alert zones; guest alerts use the strongest anchor; tests.
4. App: Find meter on alert cards; tests.
5. Docs; final review; merge.
