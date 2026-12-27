# Installing Wayside

You need an Android phone (Android 8 or newer) and a car with Android Auto.

1. Download the Wayside APK from [Releases](https://github.com/dallasjanssen/wayside/releases).
2. Install it with **AAAI**, **AA Enabler**, **UnknownAuto** or **KingInstaller**. Tapping the APK also installs it, but
   Android Auto then hides it.
3. Open Wayside on the phone once and follow the setup steps.
4. In Android Auto's settings, open *Customize launcher* and check that Wayside is ticked.
5. Connect to the car and open Wayside.

## It doesn't show up in the car

Android Auto checks two things about how Wayside was installed: Google Play must be recorded as the installer, and
Android's own installer screen must have started the install. The phone's normal installer, F-Droid, Obtainium's default
mode and `adb install` all fail one of the two. The "Unknown sources" switch in Android Auto doesn't help apps like this one.

**Android 15 and newer: Fix with Shizuku**

1. Install [Shizuku](https://shizuku.rikka.app) and start it with *Wireless debugging*. Shizuku shows the steps.
2. In Wayside, tap **Fix with Shizuku** and allow Wayside in Shizuku.
3. Android asks whether to update Wayside. Tap **Update**, and **Install anyway** if Play Protect asks.
4. Open Wayside again. *Setup check* should say **Installed the right way**.
5. Force stop Android Auto (*Settings > Apps > Android Auto*), then tick Wayside in *Customize launcher*.

**Older Android, or if that fails:** install the APK with KingInstaller, with its Shizuku switch on.

**Setup check is fine but Wayside is still missing:** clear Android Auto's cache in
*Settings > Apps > Android Auto > Storage*, restart the phone and look in *Customize launcher* again.

## Updating

Every install writes that record again, so one ordinary update hides Wayside. Update with the card inside Wayside while
Shizuku is running, or with the same installer app as before. If F-Droid updates Wayside, run **Fix with Shizuku** again.

Google can block apps like this in any Android Auto update.
