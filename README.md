<p align="center">
  <img src="logo.svg" alt="Fairylight logo: a firefly with rainbow wings" width="180">
</p>

<h1 align="center">Fairylight</h1>

Fairylight helps guests at parties and events reach the awareness team quietly – even where there is no mobile reception.

Guests scan the event's code once. If they need help, they hold the firefly on their screen: the alert travels from phone to phone over Bluetooth until it reaches a team member, who sees where help is needed and can reply "Someone is coming". Nobody nearby notices.

## What it offers

- **For guests:** a discreet alert for help and a reply when someone is on the way.
- **For the awareness team:** alerts that ring until someone answers, reports, a team chat, and a view of who is reachable.
- **For organizers:** an event set up in a minute, with codes for guests and for the team.

Everything stays on the phones of the event and is deleted when it ends. No account, no server.

## Install

Download the app from [fairylight.sunken.dev](https://fairylight.sunken.dev) and open it on an Android phone (Android 8 or newer). Android asks once to allow installing apps from that source.

## For developers

```sh
./scripts/bootstrap-android-sdk.sh   # once: Android SDK into .android-sdk/
./gradlew check                      # tests and lint
```

The website in `site/` is deployed by the *Website* workflow. The design lives in `docs/superpowers/specs/`.

### Versions and releases

`main` carries a snapshot version, `fairylight.version=X.Y.Z-SNAPSHOT` in `gradle.properties`: a snapshot of the next version; the release itself is computed from the newest tag. Test builds show it in About. The version code follows from it: major × 10000 + minor × 100 + patch (minor and patch up to 99).

To release, run the *Release* workflow on `main` and choose *patch*, *minor* or *major*. It raises that part of the newest release tag, so *minor* after v0.1.0 gives 0.2.0; before the first release, it takes the snapshot's numbers as they are. It then checks, builds and signs that version, publishes it as tag `vX.Y.Z` and updates the website download. Then it commits the next patch snapshot, `X.Y.(Z+1)-SNAPSHOT`, to `main`. It refuses to release a commit the newest release already covers. If `main` is protected against pushes from the workflow, the release is still published but its *next-snapshot* job fails; then commit the snapshot by hand.
