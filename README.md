# ScreenTame

An Android app that limits how long you can use your apps each day.

- **Per-app limit**: for example 30 minutes of Instagram a day.
- **Daily total limit**: for example 3 hours across all apps.
- **Block screen**: when a limit is reached, a "Time's up" screen covers the app until tomorrow.
- **Extensions**: each app (and the daily total) gets 5-minute extensions, 3 a day by default. You set the number per app.
- **No easy cheating**: making a limit stricter works immediately; making it looser (higher limit, more extensions, removing it) only takes effect tomorrow. A newly created limit can be corrected freely for 10 minutes.
- The phone app is "always allowed" by default. You can mark other apps (maps, banking) the same way.

Everything stays on the phone. The app has no internet permission.

## Build the APK

**Option A: Android Studio**

1. Install Android Studio, choose *Open*, and pick this folder.
2. Wait for the Gradle sync to finish.
3. Connect your phone (USB debugging on) and press *Run*, or use *Build > Build APK(s)* and copy `app/build/outputs/apk/debug/app-debug.apk` to the phone.

**Option B: GitHub, no tools to install**

1. Create a new GitHub repository and upload the contents of this folder.
2. Open the *Actions* tab. The "Build APK" workflow runs on its own.
3. When it finishes, download the `ScreenTame-apk` artifact, unzip it, and install `app-debug.apk` on the phone.

## First-time setup on the phone

1. Open ScreenTame and tap **Turn on**. In Accessibility settings, find ScreenTame under installed/downloaded apps and switch it on.
   - On Android 13 and later, the switch may be greyed out for apps installed from an APK. Go to *Settings > Apps > ScreenTame*, tap the three-dot menu, choose **Allow restricted settings**, then try again.
2. Set battery use for ScreenTame to **Unrestricted** (*Settings > Apps > ScreenTame > Battery*). On Xiaomi, Oppo, Vivo, Realme and OnePlus phones also turn on **Autostart**, otherwise the system may stop the service.
3. Tap **Set daily limit** for the total, and tap any app in the list to give it its own limit.

## Good to know

- Usage is counted by ScreenTame itself from the moment the service is on; it does not import earlier usage from the system.
- Limits reset at midnight.
- You can still defeat it by switching off the accessibility service or uninstalling the app. It is a firm speed bump, not a lock.

## Project layout

| File | Role |
| --- | --- |
| `TrackerService.java` | Accessibility service: detects the app on screen, counts time, triggers the block screen |
| `Store.java` | Limits, extensions and today's usage (SharedPreferences) |
| `MainActivity.java` | Total card, app list, limit dialogs |
| `BlockActivity.java` | "Time's up" screen with the extension button |
