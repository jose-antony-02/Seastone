<p align="center"><img src="docs/logo.svg" width="110" alt="Seastone logo"></p>

# Seastone

Seastone is a free Android app that helps you put your phone down. You pick the apps that eat your time, and Seastone **seals** them: they stay shut. It can also make your phone quiet and simple at night.

**This is an early version.** Version 1.1 ran on one real phone (a OnePlus Nord CE4 with Android 16) and was tried on a pretend phone inside a computer. Version 1.2.1 has only been tried by automatic tests, not on any phone yet. Something may not work on yours.

It works on Android 8.0 or newer. There is no account, and the app cannot use the internet. What it records is kept on your phone (if your phone backs itself up to Google, the backup may include it).

## Why this name?

- **What it means:** in One Piece, a story I love, seastone is a stone that switches off special powers. Someone touching it cannot use theirs.
- **Why it fits:** apps have a power over us. They pull us back again and again. This app switches that power off.
- **When:** we chose it in December 2026.
- **Before that:** the app was called FocusGuard, a plain name for guarding your focus.

## Get the app

1. On your phone, open the [download page](https://github.com/jose-antony-02/Seastone/releases/latest). Pick the file called `Seastone.apk`.
2. Tap `Seastone.apk`. That is the app.
3. Open the downloaded file and tap **Install**.

If your phone says no:

- **It says it cannot install apps from this source.** Tap **Settings** on that message, turn on **Allow from this source**, then go back.
- **Play Protect asks to scan the app.** This is Google checking apps from outside the Play Store. You can let it scan.
- **It still says no.** Some phones have an extra guard that stops all apps from outside the Play Store. On Samsung it is called **Auto Blocker**. On some other phones it is **Advanced Protection**. These guards keep you safe, so if this is not your own phone, ask its owner first. If you turn one off to install Seastone, turn it back on afterwards.
- **Tapping the file still fails.** On a OnePlus Nord CE4 with Android 16, tapping did not work, but installing from a computer with a USB cable did. The command is in [docs/FOR_DEVELOPERS.md](docs/FOR_DEVELOPERS.md).

## First setup

Open Seastone. It may ask about **Usage access**. You can say no. Then do the three steps on the screen:

1. **Let it see the open app.** Tap **Do step 1**, then **Open Settings**. Choose **Seastone** and switch it on.
   - If the phone will not let you: tap **My phone says no. Help me**. It opens the app's own settings page. Tap the three dots at the top, choose **Allow restricted settings**, then try again.
2. **Let it lock the screen.** Tap **Do step 2**, then agree.
3. **Pick your apps.** Tap **Do step 3** and tick them. Then say what Seastone should do with each one, and choose your Emergency apps.

If your phone often closes apps to save battery, set Seastone's battery setting to unrestricted.

The first time you seal anything, Seastone asks **Protect Seastone while sealed?** If you tap **Protect**, it sends you back to the home screen when you try to switch it off while something is sealed. It may also ask to send you reminders.

## Using it

The home screen shows your apps as stones, and how long you spent on them today. **Add app** picks more.

### One app at a time

Tap a stone. You get four choices:

| Choice | What it does |
|---|---|
| **Sealed** | Shut day and night. It has no end. |
| **Sealed at set times** | Shut between two times you pick, on the days you pick. For example YouTube, 9 AM to 6 PM, Monday to Friday. It seals and opens by itself. |
| **Daily limit** | Some minutes a day, a number of openings, and **Pause first** (a 10 second wait). When it is used up, it is shut until midnight. |
| **Open** | No rule. |

One simple idea runs through all of them: **a new rule starts now, and an old rule stops at midnight.** So you can always be stricter at once, but never easier in a weak moment.

### Unseal

Tap the sealed app and tap **Unseal at midnight**. It stays shut until then, and afterwards the rule it had before comes back. Changed your mind? Tap **Keep it sealed**.

### Undo

Sealed something by mistake? For 60 seconds you can tap **Undo**. It puts things back exactly as they were. (Restarting the phone ends the chance.)

### Seal all

**Hold the green stone**, then confirm. Every app you picked is **sealed until you unseal it**. There is no end time.

### Seal for a short time

Good for homework. Choose 15, 25 or 60 minutes, or your own length. You can add time, or end it early. Apps you have **Sealed** stay shut when the timer ends.

### Night seal

Every night from 10 PM to 10 AM, the phone only does the important things: calls, emergency calls, the keyboard and alarms. Its screen shows **Call**, **Emergency** and **Lock phone**. If you leave it alone, it locks itself.

Tap the **Night seal** bar at the bottom of the home screen. There you can switch it on, change the two times, or **Try it for 5 minutes** (the real Night seal, which ends by itself). Nothing there can change while it is running.

If you use **Emergency** at night, you get one calm page with your Emergency apps and **Call**. It stays until the 30 minutes are over, and does not lock the phone by itself. Your normal home screen is shut too. If you press Home, go back, or open any other app, you land on this page again. That is also true for a second app in split screen or in a small floating window. A small video window of an app that is not on the list gets closed too. On some phones, Seastone has to lock the phone once to do that. While you are using the phone app, Seastone does not cover it.

### Your time

Tap **See your time for each app**. It needs **Usage access**.

- Once a day, when today's time on your apps reaches 15 minutes, Seastone asks you to **guess** it before it shows the real one. Until you answer or skip, the home screen hides the total.
- You see today's minutes and openings for each of your apps, how that compares with usual, and the other apps you used most.
- **See the last 7 days** shows one stone for every 30 minutes. Tap a day to see its apps. Android only keeps a few days of records, so some days may show a dash.

### Widget

You can add a small Seastone box to your phone's home screen. It shows what is sealed. Its **Seal all** button opens Seastone so you can confirm. It can never open anything that is sealed.

## In an emergency

- **Calls and emergency calls always work.** Seastone never blocks your phone app.
- Need something else? Tap **Emergency**. Wait 60 seconds. Then only your **Emergency apps** open, for 30 minutes, even if they are sealed. You can do this 3 times a day. At night, tap an app on the Emergency page to open it.
- A short timer can simply be ended early.

## Why it asks for permissions

| Permission | Why |
|---|---|
| Accessibility (needed) | To see which apps are on the screen, so it can close a sealed one. If you chose **Protect**, it also reads the words on Settings and uninstall screens while something is sealed. Nothing is saved or sent anywhere. |
| Device admin (needed) | To lock the screen at night, and so the app is not removed by accident. It asks for nothing else. |
| Notifications (your choice) | To remind you before Night seal starts, and when a daily limit is nearly used up. |
| Usage access (your choice) | To show how long you use your apps, and as a backup if accessibility stops. |

## What it cannot do

Seastone makes distraction harder. It cannot make it impossible.

- Someone who knows phones well can get round it, for example by restarting in safe mode (a repair mode that switches added apps off), resetting the phone, using another user profile, or using a computer.
- If you did not choose **Protect**, it can be switched off or removed in Settings.
- With **Protect** on and any app **Sealed**, you cannot remove Seastone until you unseal it and midnight has passed. That is on purpose.
- **Protect** may miss some screens on some phones or languages.
- Moving the phone's clock forward can end a wait early, and changing the time zone moves set times. Android 13 and newer can often catch a clock change, but not always.
- While you are on a call inside an app, a set time waits for the call to end before it shuts that app.
- Some phones stop apps running in the background. Then sealing stops too.

If Seastone ever traps you by mistake, restart your phone in safe mode. Turn off its **device admin** permission, then uninstall it. The steps are below.

## Update or remove it

**If you have the old FocusGuard app:** Seastone is a new app, not an update. Your old list and settings do not move over. Wait until nothing is locked, remove FocusGuard, then set up Seastone.

**To update Seastone:** download the new file and install it over the old one. Your list and settings stay. Updating from 1.0: if **Seal all** was running, those apps are now **Sealed** until you unseal them.

**To uninstall:**

1. Unseal everything and wait until midnight has passed.
2. In your phone's Settings, search for **device admin**, choose **Seastone** and turn it off.
3. Uninstall Seastone like any other app.

## Questions or problems

[Open an issue](https://github.com/jose-antony-02/Seastone/issues) on GitHub. Say which phone and Android version you have, and what happened. Do not include private information, because everyone can read it.

## For developers

Building, tests and exact limits are in [docs/FOR_DEVELOPERS.md](docs/FOR_DEVELOPERS.md). Seastone is shared under the [MIT licence](LICENSE). Its fonts, Barlow and Big Shoulders Display, are under the [SIL Open Font Licence](app/src/main/assets/licenses).
