# Seastone for developers

The plain guide for users is the [README](../README.md). Design notes are in [TECHNICAL_ARCHITECTURE.md](../TECHNICAL_ARCHITECTURE.md). The on-phone test list is in [PHONE_TEST_CHECKLIST.md](PHONE_TEST_CHECKLIST.md).

- Kotlin 1.9.22, Android 8.0 (API 26) or newer, compiled and targeted at API 35
- Screens are Jetpack Compose (no Material library); the widget is a RemoteViews layout
- Screen designs are in [design](design). The app and the repository were called FocusGuard before; the app id is `com.joseantony.seastone`
- [MIT licence](../LICENSE)
- No account and no internet permission; data is stored on the phone. `allowBackup` is on, so Android backup may copy it off the phone

## Behaviour in detail

Words on screen and in code differ a little: **Night seal** is Night Lock, a **short seal** is a session.

- **One choice per app:** Sealed, set times, daily limit or open. The rules are in `focus/SealRules.kt`, with no Android code.
  - A new rule starts at once. An old one stops at the next local midnight, and both apply until then.
  - Sealing keeps the earlier rule underneath; unsealing brings it back.
  - Set times may cross midnight; the day is the day they start. From and To must differ, with at least one day.
  - A set time waits while a call inside an app is on or something is ringing. A manual seal and the short timer do not.
  - **Undo** works for 60 seconds after sealing, measured with time since boot, and never removes a seal that was already there.
- **Seal all** (hold, then confirm) seals every picked app and every app with a limit or set times. There is no end time.
- **Short seals** offer 15, 25 and 60 minutes or 5 to 180 minutes, can be extended, and can be ended early from their screen.
- **Daily limits:** minutes a day, openings a day and **Pause first**, each optional, per app.
  - Only time with the app in front and the screen on counts. One reminder a day at 5 minutes left.
  - When the minutes or openings are used up the app is closed until local midnight. There is no "more time" button.
  - Coming back within 30 seconds is the same opening. A keyboard, the notification shade or a system dialog does not end a visit.
  - **Pause first** is a 10 second countdown with **Never mind** (goes Home) and **Open**. "Never mind" taps are counted per day.
  - Stricter changes apply at once. Looser ones (more minutes or openings, no limit, pause off, a new Emergency app) start at the next midnight and can be cancelled before then.
  - Apps that are always open cannot be sealed or given limits.
- **Night seal** (default 22:00 to 10:00) allows the phone app, calls, emergency calls, the keyboard, system dialogs, ringing alarms and emergency access.
- **Emergency access** is a 60 second wait, then 30 minutes, at most 3 times a day. It opens **only the Emergency apps** (at night every home screen stays shut). Calls never count and are never limited.
  - At night the night screen stays open and shows the Emergency apps; anything else, including every home screen and Seastone's other pages, leads back to it. No 20 second lock on that page.
  - At night it also lets through system parts with no launcher icon (photo picker, file picker and the like), so that the Emergency apps work fully. A system app with an icon (Settings, browser, camera, store) and any added app without one stay shut. A home screen is never one of these parts, though it has no icon.
  - While Night seal is on, every app window is checked, not only the one in use (split screen, floating, picture in picture). A stranger seen on two looks gets the night screen, then Home, then a lock (at most 4 locks a minute). A picture in picture stranger is first asked to close (`ACTION_DISMISS`); the other steps follow only if it is still there two looks later, and it is locked for only once while it stays. Android 16 (tested on the emulator) does not offer `ACTION_DISMISS` to accessibility services, so there the lock is what closes it. While the phone app is in use, only that closing is done.
  - If the night screen twice cannot be shown within 5 minutes, a weaker guard runs for 10 minutes: the home screen, the phone app and Seastone stay usable and other apps are sent Home. Only an error switches the guard off.
- **Emergency apps** (Settings) start as the phone's gallery, email, maps and messages apps, where found. Browsers are never picked automatically. During first setup an app is added at once. First setup ends for good at the first of: **Done** on that screen, a seal, timer or night starting outside the first walk through the picked apps, or a seal or limit first closing an app.
- **App list** shows every app with a launcher icon, plus anything already picked, most used first when Usage access is allowed. Seastone, phone, contacts, camera, Settings, the home screen, keyboards and emergency apps cannot be picked. A clock app opens while its alarm rings. The Google app can be sealed. A sealed app cannot be removed from the list.
- **Your time** reads Android's usage events off the main thread. A visit under 3 seconds is not an opening (the daily limit's own count is unchanged); coming back within 30 seconds is the same opening. A shutdown ends a visit, and a startup with no shutdown (flat battery) ends it at the last recorded event. The guess is asked once a day from 15 minutes, and home hides the total until then. "Usual" is the average of the earlier full days (up to 7) that the phone still has records for; within 5 minutes is "Same as usual". Other apps are the top 5 with a launcher icon.
- **Last 7 days** is today and the 6 days before it. One stone is 30 minutes, rounded to the nearest. It also counts "Never mind" taps, scheduled nights and emergency uses.
- **Update from 1.0:** if Seal all was running, the picked and limited apps become Sealed, once. The stored end time and reset time are removed.

## Permissions

| Permission | Needed | Why |
|---|---|---|
| Accessibility service | Yes | Sees which apps are on screen, to close sealed ones. With protection on, also reads the text of Settings and uninstall screens while something is sealed. Times apps that have a limit. |
| Device admin (lock screen only) | Yes | Locks the screen for Night seal on Android 8, and stops casual uninstalling. |
| Notifications | Optional | Reminders. Asked when you first seal something (Android 13+). |
| Usage access | Optional | Backup blocking (seals and timers, not limits) if the accessibility service stops. Shows Your time and average use, and fills in limited-app time the service missed. |

If the phone will not let you switch on the accessibility service: **App info** > three dots > **Allow restricted settings**. The app has a **My phone says no. Help me** button with these steps.

## Build

1. Install [Android Studio](https://developer.android.com/studio), which includes a suitable JDK (17 or newer) and the Android SDK. Install SDK platform 35.
2. Get the code:

   ```bash
   git clone https://github.com/jose-antony-02/Seastone.git
   cd Seastone
   ```
3. Tell Gradle where the SDK is, either with the `ANDROID_HOME` environment variable or a `local.properties` file containing `sdk.dir=...` (Android Studio writes it for you).
4. Build. On Windows use `gradlew.bat` instead of `./gradlew`.

   ```bash
   ./gradlew assembleDebug
   ```
5. Turn on USB debugging on the phone, connect it, and install:

   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## Make a signed release

`assembleRelease` makes an unsigned APK, which phones will not install. These Windows scripts sign it:

1. `scripts\create-key.bat` creates the signing key, once. The key goes in `FocusGuard-key` in your user folder, outside the project. It never replaces an existing key.
2. `scripts\build-release.bat` runs the tests, builds the app, signs it and checks the signature. The result is `app/build/outputs/apk/release/Seastone.apk`. It needs SDK Build-Tools 35.0.0.

Both ask for the password and never save it. To keep the key somewhere else, set `FOCUSGUARD_KEY` to its full path.

Back up the key and its password. Phones accept an update only if it is signed with the same key, so a lost key means everyone must uninstall first. Never commit the key. Raise `versionCode` for every release. The key, its alias and `FOCUSGUARD_KEY` keep the old name, so that nothing about the key had to change.

If you build your own copy, use your own key. It cannot update a copy signed with a different one.

## Test

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

`ScreenshotTest` draws every screen, at normal and very large text, into `app/build/screenshots`.

## Limitations

- Safe mode, `adb`, a factory reset or a second user profile get past it.
- Without protection, Settings can switch off the accessibility service, stop the app or uninstall it.
- Protection is best effort. It recognises pages by their text and class names. Phone makers change these, so some pages or languages may be missed, as may other routes such as accessibility shortcuts or battery restrictions.
- A forward clock change is detected only on Android 13+, once the phone has obtained network time since its last restart. Otherwise (including all of Android 8 to 12) the phone clock is trusted and moving it forward ends locks early.
- Limits need the accessibility service. While it is off nothing is limited, and only Usage access lets the missed time be filled in afterwards.
- Split screen and picture in picture: only the active window is timed and limited. A video in a small floating window is not counted.
- A limit is per app. The same site in a browser is not covered.
- On Android 8 to 12, or with no network time, moving the clock forward starts a new day for limits and emergency uses. Changing the time zone far enough east can reach midnight early on any version.
- Clearing Seastone's data removes all limits and counts.
- Night seal follows the phone's local time, so changing the time zone moves it.
- A short seal can be ended early.
- The monitor service checks every 500 ms only while the accessibility service is not connected, else every 30 seconds, so its notification can stay up to 30 seconds longer than needed.
- The daily limit page shows the average from Android's usage totals, while the app page uses usage events, so the two numbers can differ a little.
- Protect plus a Sealed app means the app cannot be removed until it is unsealed and midnight has passed (safe mode still works).
- Some phones stop background services; blocking stops with them.

## Publishing on Google Play

Not prepared for Play. It would need an in-app accessibility disclosure with consent and a declaration form ([policy](https://support.google.com/googleplay/android-developer/answer/10964491)), justification for `QUERY_ALL_PACKAGES`, and probably the removal of `USE_EXACT_ALARM`. Protection also needs checking against the [device and network abuse policy](https://support.google.com/googleplay/android-developer/answer/16273414).
