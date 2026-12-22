# TH iLauncher

An iOS 17-style home screen for Android phones, by Techhelperz.
Working name, version 1.0.0. Phone only (no TV/tablet layout).

Icons are drawn programmatically in iOS style and wallpapers are generated
gradients or your own photos — no Apple artwork is used.

## Features

- **iOS 17 home screen** — 4-column paged grid, page dots + Search pill,
  translucent blurred-look dock (Phone / Messages / Browser / Camera,
  long-press a dock app to change it), squircle icons with labels.
- **iOS-style system icons** — Phone, Messages, Camera, Settings, Clock,
  Photos, Calendar, Maps, Music, Weather, Notes, Files and Safari (browser)
  get drawn iOS-style icons and names; other apps keep their real icon,
  clipped to the iOS squircle shape.
- **Widgets** on the first page — live Clock, Calendar, Battery %.
- **Spotlight** — swipe down on the home screen or tap the Search pill.
- **App Library** — last page, searchable A–Z list of every app
  (long-press to add back to Home).
- **Edit mode** — long-press an icon for jiggle animation and a menu:
  Add to Folder, Remove from Home, App Info, Uninstall. Folders show a mini
  icon grid and open as a blurred-look overlay; tap the folder name to rename.
  Hidden apps, folders and dock choices are saved.
- **Notification badges** — red iOS badge counts per app (needs Notification
  Access permission, see setup).
- **iOS 17 Settings** — the Settings icon opens an iOS-style Settings screen:
  profile header, grouped inset cards, coloured row icons, chevrons and green
  toggles showing real Wi-Fi / Bluetooth / Airplane state. Rows open the
  matching Android system page. TH iLauncher's own settings (badges, labels,
  dark mode, wallpaper, default home app, lockscreen) live inside too.
  The Android Settings app is hidden from the grid.
- **Full iOS lockscreen** — big time/date, wallpaper, stacked notification
  cards, working flashlight and camera buttons, home bar, swipe up to unlock,
  optional iOS passcode pad (passcode stored salted + SHA-256 hashed, never
  plain text), Emergency button opens the dialer.

## Setup

1. Install the APK (see build note below). Android may show a Play Protect
   warning because the APK is debug-signed — choose "Install anyway" if you
   trust the source.
2. Open TH iLauncher and accept **Set as Default** (or later:
   Settings icon > TH iLauncher > Default Home App) so the Home button
   opens this home screen.
3. For badges and lockscreen notifications: Settings icon > TH iLauncher >
   **Notification Access** and allow TH iLauncher.
4. Wallpaper: Settings icon > Wallpaper — pick a photo or a gradient.
5. **Full iOS lockscreen:**
   - Settings icon > Lockscreen > turn on **iOS Lockscreen**, set a passcode.
   - Allow notifications for TH iLauncher if asked, and on Android 14+
     allow **Full-Screen Alerts** (row on the Lockscreen settings page).
   - In Android Settings > Security, set **Screen lock to None or Swipe**.
     If you keep an Android PIN/fingerprint you will unlock twice
     (Android first, then the iOS screen).

## ⚠ Lockscreen security warning

With Android lock set to None, this lockscreen is a **look-and-feel lock,
not Android's secure lock**:

- Fingerprint/face unlock does not work on it.
- Some banking apps may warn that the phone has no secure lock.
- A determined person with the phone may bypass it (Recents, Safe Mode,
  clearing app data).

**To turn it off / recover:** open the Settings icon > Lockscreen and turn
off iOS Lockscreen, or clear TH iLauncher app data in Android
Settings > Apps. The Emergency button on the lockscreen always opens the
dialer.

## Limitations (Android platform)

- The system **status bar** and **Control Center / quick settings** cannot be
  changed by a launcher.
- The inside of **Android system Settings** pages cannot be restyled; iOS
  Settings rows open the matching Android page.
- Blur is approximated with translucent overlays (no live background blur).
- The lockscreen cannot replace Android's secure keyguard (see warning).
- Some phones (Xiaomi/HyperOS etc.) restrict background starts and
  full-screen intents; if the lockscreen does not appear on wake, allow
  TH iLauncher to autostart / run in background in system settings.

## Build

No local JDK/Gradle is required in this workspace: the included GitHub
Actions workflow (`.github/workflows/build.yml`) builds a debug APK with
Gradle 8.9 + JDK 17 (`gradle assembleDebug`) and uploads `TH-iLauncher.apk`
as an artifact. AGP 8.7.3, Kotlin 2.0.21, compileSdk/targetSdk 35, minSdk 26.

The debug APK is **not release-signed**; a Play Protect warning on install
is expected. v1.0.0 has not been device-tested yet — first build is for the
owner's personal test.
