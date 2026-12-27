# Seastone architecture

## How it works

Think of Seastone as a doorkeeper for your phone.

1. You give it a list of apps and say when they should stay closed.
2. It writes down each rule, so a restart does not make it forget. A sealed app has no end; a timer and a night have one.
3. Android tells it when an app opens on screen (through the accessibility service).
4. If that app is shut right now, Seastone sends you to the home screen and shows a "sealed" message.
   - An app can also have a daily allowance, like screen-time pocket money. When it is spent, the app stays closed until midnight.
5. At night, Night seal turns this round: only the important things, like calls and alarms, are let through.

The rest of this page is for developers.

## Overview

```
UI (Compose screens, widget) ─┐
Accessibility service ────────┼──> FocusState ──> SharedPreferences
Alarm receivers ─────────┘        │
                                  └──> FocusLog (AppDatabase: block list, statistics)
Accessibility service, screens ──> Limits ──> SharedPreferences ("SeastoneLimits")
Accessibility service, screens ──> Seals ───> SharedPreferences ("SeastoneSeals")
```

There is no server and no database library. Everything is stored in SharedPreferences.

## State (`focus/`)

`FocusState` is the source of truth for the short timer, Night seal, emergency access and protection, `Seals` for sealed apps and set times, and `Limits` for daily limits, Emergency apps and emergency uses. Everything is stored as a flag, an end time or a recurring window, so it is correct after a restart without any service having to run.

| File | Job |
|---|---|
| `FocusState` | Short timer, emergency access, Night Lock and protection settings; clock correction; update from 1.0 |
| `SealRules` | Pure rules for one app: sealed, set times, what stops at midnight, undo |
| `Seals` | Stores those rules; seal, unseal, Seal all and undo |
| `Limits` | Limits, pending changes, time and openings counted, Emergency apps, 3 uses a day |
| `AppRules` | Pure decision for one app: allow, locked, used up or pause |
| `Deadline` | "Until midnight" that cannot last more than one real day |
| `UsageHistory` | Android's usage records: per day minutes and openings, averages and missed time |
| `DefaultEmergencyApps` | The starting Emergency list |
| `NightLock` | The daily window of Night seal |
| `NightRules` | Pure decision: allow, show the Night screen or lock; fail-safe limits |
| `TamperRules` | Pure decision: does this screen switch Seastone off |
| `Blocker` | Which packages are blocked and how the block screen is shown |
| `DeviceSignals` | Calls, alarms, clock apps, device admin |
| `SystemLookups` | Keyboards, launcher and dialers, cached briefly |
| `FocusAlarms` | Alarms for the next state change and the Night seal reminder |
| `FocusController` | Brings alarms, the monitor service and the widget in line with the state |

`AppDatabase.setBlockedApps` is the single writer of the block list. It never drops a sealed app, and refuses removals while a timer or night is on.

## Enforcement

`SeastoneAccessibilityService` handles window changes and also checks the active window once a second while something is shut or a limited app is in front, and every 2 seconds while limits exist. With no limits there is no extra work.

Asking for the active window (`getRootInActiveWindow`) waits up to 5 seconds for a reply from the front app's UI thread ([client](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/accessibility/AccessibilityInteractionClient.java), [controller](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/AccessibilityInteractionController.java)), which is slow while an app is starting. So:

- A fresh event (under 1 s old, newer than the last one) whose class is an activity of its package is acted on at once.
- Dialogs, popups, overlays and late events are checked against the active window, on a background thread.
- A window answer is dropped if another activity has opened since it was asked for.
- If the window has not caught up with an event, it is asked again several times over about 2 seconds.
- Keyboard, launcher, home app and dialer lookups are cached for 5 seconds.

Order of checks:

1. Night Lock: only the phone, keyboard, system dialogs and ringing alarm apps are allowed; during emergency access also the Emergency apps, system parts without an icon (`NightRules.isHelper`, never a home screen). Every app window is checked, not only the active one; a picture in picture is closed first, and nothing else is done while the phone app is in use. The service only ever opens the night screen, and the screen only closes itself when the night is over.
2. Protection: go Home from a page that would disable Seastone.
3. The app (`AppRules`): always open or an Emergency app during emergency access, then sealed, set times or timer, then (unless a call inside an app is on, or something is ringing) used up, then pause.
4. Locked or used up: go Home, then show `BlockActivity`. Pause: show `PauseActivity` over the app. Otherwise, time the app if it has a limit.

A seal stays on during emergency access; the access is decided app by app. A set time waits for a call inside an app or a ringing clock to finish. An error while reading a seal lets the app open.

Never blocked, whatever the list says (`Blocker.neverBlocked`): Seastone, the launcher, keyboards, dialers, contacts, camera, system UI, emergency apps and Settings. The Settings exception keeps Wi-Fi, accessibility and emergency settings reachable. The Google app can be blocked. A clock app is let through while an alarm rings.

`AppMonitorService` is a fallback using usage access, active only while the accessibility service is not connected.

Night Lock limits its own screen locking, sends apps Home instead when its screen repeatedly cannot be shown, and suspends itself after an error, so a fault cannot leave the phone unusable.

## Design decisions

**Clock changes.** When a lock is set up while nothing else is locked, the difference between the phone clock and Android's network time is stored. If the clock later runs further ahead of network time than that (more than 5 minutes), the extra is subtracted. Corrections towards network time, time zone travel and restarts change nothing, so a lock is never extended past its true end. Without network time the phone clock is trusted. Android documents that [`currentNetworkTimeClock`](https://developer.android.com/reference/android/os/SystemClock) is not suitable for security, so this only deters. `elapsedRealtime` alone was rejected because it cannot span a restart.

**New now, old until midnight.** `SealPlan` keeps what is on and what is waiting to end, each ending as a `Deadline` at the next local midnight checked against the corrected clock, so changing the phone's clock or restarting wins nothing. Undo is the one exception to "no way back": 60 seconds of time since boot, and only for the sealing itself.

**Limit time.** Time is measured with `elapsedRealtime` between sightings of the app, never from the wall clock. A gap over 15 seconds counts as at most 15. It is saved every 5 seconds, so a killed process loses little. Screen off or lock screen stops the count. Time across midnight is split, and the new day starts fresh even if the app stayed open.

**Limit days and the clock.** "Today" and "starts tomorrow" are stored as deadlines at the next local midnight, checked against the corrected time above. Once limits exist, the stored clock difference can only move towards network time, so moving the clock and then sealing does not win a new day. If a deadline is more than 25 hours away (the clock was set far back), it ends after 24 real hours instead.

**First setup marker.** A stored flag, `setup_finished`, set once and never removed by the app. Only clearing the app's data resets it, and that removes the limits too.

**Failing open.** An error in the limit code lets the app open. Calls, the dialer, keyboards, system parts, emergency apps and a clock with a ringing alarm are never limited.

**Protection.** Matching is deliberately narrow and allows when unsure: Seastone's own accessibility or admin text; its name together with a force stop, uninstall or clear data button (labels read from the Settings app, so they follow the phone's language); or an uninstall screen naming it. Lists and other apps' pages are not matched. It is off unless chosen.

**Device admin.** Only `force-lock` is declared. The documentation does not say what happens to an already active admin when an update drops the other policies; check on a phone (see the checklist).

**A new app id.** Seastone is `com.joseantony.seastone`, so nothing moves over from FocusGuard. Version 1.1 of Seastone installs over 1.0 and keeps its data.

**Words.** Screens say Sealed, Seal all and Night seal; some classes still say Focus and Night Lock.

## Screens

Activities hold the behaviour and give a composable plain values, so that each screen can be drawn in a test with example data. Shared parts are in `ui/theme`. The screens the service opens over other apps have their own window colour, so nothing white flashes before Compose draws.

## Tests

Robolectric and JUnit in `app/src/test`. Journeys (`JourneyTest`) drive the real service, activities and receivers. Real Settings screens, OEM behaviour, restarts and alarms need a phone.
