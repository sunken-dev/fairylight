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
- [ ] Welcome → Start → setup guide shows one sentence and one main button per step.
- [ ] Each step opens the right Android dialog or settings page and the guide moves on when you come back.
- [ ] Deny the permission twice: the guide offers "Open app settings" and explains why.
- [ ] Vendor step: the menu path shown matches the phone (paths are unverified assumptions; note corrections).
- [ ] "You're ready" leads into practice; finishing practice leads to the guest home.

## Guest home

- [ ] Holding the light for 2 s sends; releasing at about 1.5 s does not. Sliding off cancels. Scrolling the screen over the light does not send.
- [ ] A confirm vibration is felt when sending; the screen stays dark and silent.
- [ ] Without other phones: "No phone with the app nearby" is shown at once.
- [ ] Without the event code: the alert stays at "Sent" and the scan hint is shown.
- [ ] After 2 minutes without "Received": the bar/meeting-point hint appears.
- [ ] Turning Bluetooth off shows the red banner; "Fix" opens the guide.
- [ ] Process death: with an alert open, turn on Developer options › "Don't keep activities" (or run `adb shell am kill fairylight.sunken.dev` with the app in the background), return to the app: it still shows "Sent", not the idle screen.
- [ ] Once the bar/meeting-point hint shows, the light can be held again to send a new call.

## Practice

- [ ] The practice banner stays visible while scrolling, at normal and at 200 % font size.
- [ ] Sent → Received (about 1.5 s) → Someone is coming (about 6 s), each with a distinct vibration (two short / long-short-long).
- [ ] Several calls in a row are all answered.
- [ ] Closing practice returns to where you came from; nothing practised appears on another phone.

## Accessibility

- [ ] TalkBack: walk welcome → setup → practice → guest home. Every control is announced with a name; the light is "Call the awareness team, button"; double tap opens the confirmation; status changes are announced, in practice prefixed with "Practice".
- [ ] Switch Access: the light can be selected and confirmed.
- [ ] Hardware keyboard or D-pad: Tab reaches the light, a focus ring is visible, Enter opens the confirmation.
- [ ] Font size and display size at maximum: nothing is cut off; everything is reachable by scrolling.
- [ ] "Remove animations" on: the glow does not pulse; holding still takes 2 s.
- [ ] Dark room: text is readable at lowest brightness; nothing flashes.
- [ ] German system language (or per-app language on Android 13+): all text is German.
