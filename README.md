# Seastone

Seastone is a free Android app that helps you put your phone down. You pick the apps that eat your time, and Seastone **seals** them: they stay shut. It can also make your phone quiet and simple at night.

**This is a test version.** It has not been tried on real phones yet. The screens in this version have not been tried on a virtual phone (a pretend phone that runs on a computer) either. Something may not work on your phone.

It works on Android 8.0 or newer. There is no account, and the app cannot use the internet. What it records is kept on your phone (if your phone backs itself up to Google, the backup may include it).

## Why this name?

- **What it means:** in One Piece, a story I love, seastone is a stone that switches off special powers. Someone touching it cannot use theirs.
- **Why it fits:** apps have a power over us. They pull us back again and again. This app switches that power off.
- **When:** we chose it in December 2026.
- **Before that:** the app was called FocusGuard, a plain name for guarding your focus.

## Get the app

1. On your phone, open the [download page](https://github.com/jose-antony-02/FocusGuard/releases). Pick the file called `Seastone.apk`. If you do not see one there yet, it has not been shared yet.
2. Tap `Seastone.apk`. That is the app.
3. Open the downloaded file and tap **Install**.

If your phone says no:

- **It says it cannot install apps from this source.** Tap **Settings** on that message, turn on **Allow from this source**, then go back.
- **Play Protect asks to scan the app.** This is Google checking apps from outside the Play Store. You can let it scan.
- **It still says no.** Some phones have an extra guard that stops all apps from outside the Play Store. On Samsung it is called **Auto Blocker**. On some other phones it is **Advanced Protection**. These guards keep you safe, so if this is not your own phone, ask its owner first. If you turn one off to install Seastone, turn it back on afterwards.

## First setup

Open Seastone. It may ask about **Usage access**. You can say no. Then do the three steps on the screen:

1. **Let it see the open app.** Tap **Do step 1**, then **Open Settings**. Choose **Seastone** and switch it on.
   - If the phone will not let you: tap **My phone says no. Help me**. It opens the app's own settings page. Tap the three dots at the top, choose **Allow restricted settings**, then try again.
2. **Let it lock the screen.** Tap **Do step 2**, then agree.
3. **Pick your apps.** Tap **Do step 3** and tick them. Then give each one a daily limit, and choose your Emergency apps.

If your phone often closes apps to save battery, set Seastone's battery setting to unrestricted.

The first time you seal anything, Seastone asks **Protect Seastone while sealed?** If you tap **Protect**, it sends you back to the home screen when you try to switch it off while something is sealed. It may also ask to send you reminders.

## Using it

The home screen shows your apps as stones. The dark edge of a stone grows as you use up its limit. Tap a stone to change its limit. **Add app** picks more.

### Daily limits

For each app you can set minutes a day, how many times you can open it, and **Pause first** (a 10 second wait before it opens). When it is used up, the app is sealed until midnight. Making a limit stricter works at once. Making it easier starts tomorrow.

### Seal all

**Hold the green stone** to seal every picked app until 10 PM. **There is no stop button.** If you do it after 10 PM, it runs until 10 PM tomorrow, so read the time it shows you first. You can change that time in **Settings**. While apps are sealed you can add more, but you cannot take any off.

### Seal for a short time

Good for homework. Choose 15, 25 or 60 minutes, or your own length. You can add time, or end it early.

### Night seal

Every night from 10 PM to 10 AM, the phone only does the important things: calls, emergency calls, the keyboard and alarms. Its screen shows **Call**, **Emergency** and **Lock phone**. If you leave it alone, it locks itself.

- **Try it first:** in **Settings**, tap **Try it for 5 minutes**. It is the real Night seal, and it ends by itself.
- Tap **Turn Night seal on** to use it every night.
- Tap **Change the times** to pick other hours. You cannot change them or turn it off while it is running.

### Your week

Tap **Week** to see how long you used your picked apps. One stone is 30 minutes. Fewer is better. It needs **Usage access**. Android only keeps a few days of records, so some days may show a dash.

### Widget

You can add a small Seastone box to your phone's home screen. It shows what is sealed and can seal all. It can never open anything that is sealed.

## In an emergency

- **Calls and emergency calls always work.** Seastone never blocks your phone app.
- Need something else? Tap **Emergency**. Wait 60 seconds. Then only your **Emergency apps** open, for 30 minutes. You can do this 3 times a day.
- A short timer can simply be ended early.

## Why it asks for permissions

| Permission | Why |
|---|---|
| Accessibility (needed) | To see which app is open, so it can close a sealed one. If you chose **Protect**, it also reads the words on Settings and uninstall screens while something is sealed. Nothing is saved or sent anywhere. |
| Device admin (needed) | To lock the screen at night, and so the app is not removed by accident. It asks for nothing else. |
| Notifications (your choice) | To remind you before a seal starts or ends. |
| Usage access (your choice) | To show how long you use your apps, and as a backup if accessibility stops. |

## What it cannot do

Seastone makes distraction harder. It cannot make it impossible.

- Someone who knows phones well can get round it, for example by restarting in safe mode (a repair mode that switches added apps off), resetting the phone, using another user profile, or using a computer.
- If you did not choose **Protect**, it can be switched off or removed in Settings.
- **Protect** may miss some screens on some phones or languages.
- Changing the phone's clock or time zone can end or move a seal. Android 13 and newer can often catch a clock change, but not always.
- Some phones stop apps running in the background. Then sealing stops too.

If Seastone ever traps you by mistake, restart your phone in safe mode. Turn off its **device admin** permission, then uninstall it. The steps are below.

## Update or remove it

**If you have the old FocusGuard app:** Seastone is a new app, not an update. Your old list and settings do not move over. Wait until nothing is locked, remove FocusGuard, then set up Seastone.

**To update Seastone:** wait until nothing is sealed. Download the new file and install it over the old one. Your list and settings stay.

**To uninstall:**

1. Wait until nothing is sealed.
2. In your phone's Settings, search for **device admin**, choose **Seastone** and turn it off.
3. Uninstall Seastone like any other app.

## Questions or problems

[Open an issue](https://github.com/jose-antony-02/FocusGuard/issues) on GitHub. Say which phone and Android version you have, and what happened. Do not include private information, because everyone can read it.

## For developers

Building, tests and exact limits are in [docs/FOR_DEVELOPERS.md](docs/FOR_DEVELOPERS.md). Seastone is shared under the [MIT licence](LICENSE). Its fonts, Barlow and Big Shoulders Display, are under the [SIL Open Font Licence](app/src/main/assets/licenses).
