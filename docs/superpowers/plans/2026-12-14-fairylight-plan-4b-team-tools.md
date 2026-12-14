# Fairylight PoC – Plan 4b: Team tools, public alert, integrity and team practice

> **For agentic workers:** REQUIRED SUB-SKILL: executing-plans. Steps use checkbox syntax.

**Goal:** Complete the team features of the spec – broadcast, status, missing persons, public alert to guests, the old-team-code banner and team practice – and make every team message tamper-proof, including its time.

**Architecture:** `:core` extends the team channel (all team messages carry their creation time inside the AEAD; `TeamPayload` names the team code version in clear so older phones can be detected) and adds a `TeamBoard` (broadcasts, statuses, missing persons) plus a signed `PublicAlert` envelope body. `:app` extends `TeamSession`, adds the Team tab and the public alert screen, shows verified public alerts to guests, and adds a team practice run on in-memory air with a simulated guest.

**Spec:** `docs/superpowers/specs/2026-12-13-fairylight-poc-design.md` (Team, Guest "public alerts", Practice mode). User decision 2026-12-14: "make sure the timestamp of sightings can not be manipulated; in general data integrity is important".

## Global Constraints
- All earlier constraints hold; texts short and plain, EN + DE.
- Every `TeamMessage` carries `atWall` (epoch ms, the sender's clock) inside the encryption. Receivers ignore messages whose time lies outside [event created − 1 h, event expiry + 1 h] or more than 10 min after the receiver's own clock. Shown times come from `atWall`, never from the relayed age.
- `TeamPayload(keyVersion: Int, ciphertext)`; wire: u16 version + u16 length + ciphertext.
- Broadcast text ≤ 200 characters; missing-person note ≤ 120; public alert text ≤ 200.
- Status: FREE/BUSY per team member (member id = hash of an install secret and the event), newest wins by `atWall`; sent on change and every 15 min (review: more often crowds out older reports); "last heard" = newest message time from that member.
- Public alert: envelope body type 5, urgent; Ed25519 signature with the event signing key over "FLP1" | eventId | message id | atWall | UTF-8 text. Guests show only verified ones, newest first, as full-width cards with "This never replaces the evacuation procedure." Confirm dialog before sending.
- Old code banner (only on phones that held the older code): a team phone that receives a `TeamPayload` of its event with a lower key version that really opens with that older key shows "Someone is still on an old team code" for 10 minutes after the last such message.

## Review Focus
1. A relay changing the envelope age must not change any shown team time.
2. A replayed or forged public alert (other event, changed text, wrong key) must never show on a guest phone.
3. Status from two phones with the same name must not overwrite each other (member id).
4. Missing persons stay open across team code versions until marked found.
5. Team practice must never put anything into the real mesh.

## Tasks
1. Core integrity: `atWall` in every team message, version in `TeamPayload`, receiver time window (tests: codec round trip, window rejects, relay age has no effect).
2. Core team messages and `TeamBoard`: Broadcast, Status, Missing, Found, AlertZone (for plan 5) – codec + board state (tests: newest status wins per member, missing open until found, broadcasts newest first, limits).
3. Core public alert: body, codec, signing bytes, guest-side `PublicAlertLog` verified via `PublicAlertVerifier` (tests: verify/ignore, dedupe).
4. App session: `TeamSession` sends/receives the new messages, member id + periodic status, old-code detection; Tink signer/verifier for public alerts; guest container shows verified public alerts (tests on in-memory air with real keys).
5. App UI: Team tab (broadcast, status, missing), public alert screen in More with confirm, guest public alert cards, old-code banner (Compose tests).
6. Team practice: practice run of the team home with a simulated guest, coach marks (alert arrives → I'm coming → report a sighting); nothing reaches the real mesh (tests).
7. Docs: manual test Team tools section, spec notes; final whole-branch review.
