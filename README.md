<p align="center">
  <img src="logo.svg" alt="Fairylight logo: a firefly with rainbow wings" width="180">
</p>

<h1 align="center">Fairylight</h1>

Fairylight helps guests at parties and events reach the awareness team quietly – even where there is no mobile reception.

Guests scan the event's code once. If they need help, they hold the firefly on their screen: the call travels from phone to phone over Bluetooth until it reaches a team member, who sees where help is needed and can reply "Someone is coming". Nobody nearby notices.

## What it offers

- **For guests:** a discreet call for help and a reply when someone is on the way.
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

Releases are built by the *Release* workflow from the version in `gradle.properties` (`fairylight.version`; the version code follows from it); the website in `site/` is deployed by the *Website* workflow. The design lives in `docs/superpowers/specs/`.
