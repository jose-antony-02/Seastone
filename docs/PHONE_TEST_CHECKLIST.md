# Phone test checklist (Seastone 1.0)

Seastone has been tried on a virtual phone (a pretend phone on a computer). It has **not** been tried on a real phone. This list is for that.

Do the steps in order. Keep another phone or a clock nearby. If you get stuck, restart in safe mode, turn off Seastone's device admin permission, then uninstall it. Write down your phone model, Android version and language.

## A. Install

1. Download the APK on the phone and tap it. If the phone says it cannot install from this source, turn on **Allow from this source**. If Play Protect offers a scan, let it scan. The app installs and opens.
2. On Android 13 or newer: switch on Seastone's accessibility service. If you see **App was denied access** (or cannot switch it on): open **App info** for Seastone, tap the three dots, choose **Allow restricted settings**, and try again. It works the second time.
3. Open Seastone. It offers usage access once, with **Skip**. It does not offer it again.
4. **Settings** shows Night seal, the Seal all end time, Emergency apps, protection and four permission lines. A release version has no **Debug info** button.

## B. The new look

5. The icon is a green stone. With themed icons on (Android 13 or newer), it takes the theme colour.
6. Do the three setup steps. Each one gets a tick. **My phone says no. Help me** shows only while step 1 is not done.
7. Look at every screen. Nothing is cut off and no word is broken. Then set the phone's font size to the largest and look again: screens scroll and show plain lists instead of stones.
8. Turn on TalkBack. Every button and stone is read out. Double-tap and hold the green stone: it asks before sealing.
9. Open a sealed app, a paused app and the Night seal screen. Each appears quickly, with no white flash.

## C. Blocking

10. Pick two apps. In **Settings**, set the Seal all end time a few minutes ahead.
11. Hold the green stone and tap **Seal all**. The first time, it asks about protection: tap **Protect**. On Android 13 or newer it then asks about notifications: allow them.
12. Open a sealed app five times: from its icon, from recent apps and from a notification. Each time you end up on the sealed message or home screen.
13. While sealed, tap **Add app** at the top. A picked app cannot be unticked. Ticking a new app works.
14. Put one picked app on **Settings > Emergency apps** before sealing. Use **Emergency** and wait 60 seconds. Only that app opens; the other blocked app stays closed. You still cannot take apps off the list.
15. Restart the phone during Seal all. Sealing carries on without opening Seastone.
16. At the end time, the seal stops by itself.
17. The app list shows built-in apps such as YouTube, Messages, Calendar and Google. It does not show Settings, Phone, Camera or WebView. With everything picked and sealed, Settings, Phone, Camera and emergency information still open.
18. Open a sealed app from closed, ten times. It should disappear almost at once. Then open it by tapping a link ten times. Write down how long it takes each way.
19. Switch quickly between sealed and allowed apps. An allowed app is never closed. Pulling down notifications, typing, or a pop-up over an allowed app does nothing.
20. Pick the Clock app, seal all and let an alarm ring. You can stop it.
21. With Seastone open in split screen, switch accessibility on. Step 1 gets its tick by itself.

## D. Widget

22. With nothing sealed, the widget's **Seal all** button seals. Then it says **Open Seastone**, which only opens the app, and cannot stop it. Check its font and colours.
23. With nothing sealed, switch accessibility off. The widget says **Open Seastone**, not **Seal all**. Switch it back on.
24. The widget shows a timer, Night seal and "Emergency apps open until". Notifications show the small stone icon.

## E. Protection (start a short seal of 15 minutes)

25. Each of these sends you to the home screen: Seastone's accessibility page, its device admin page, its App info page, long-press the icon then uninstall, and uninstall from the Play Store if the app is listed there.
26. Each of these still works: Wi-Fi, display, the accessibility list, another accessibility service's page (such as TalkBack), another app's App info, the app list and emergency information.
27. Use **Emergency** if Seal all or Night seal is on, and repeat one item from step 25. It is still blocked.
28. The protection switch cannot be turned off while something is sealed. It can afterwards.
29. Write down any page that behaved differently. If you use a second language, repeat step 25 in it.

## F. Night seal

30. In **Settings**, tap **Try it for 5 minutes**. Only **Call**, **Emergency** and **Lock phone** are offered. Other apps and Settings are blocked. Use emergency access: the Emergency apps open from the home screen, everything else stays blocked, and so does an app you install now.
31. During the test: take a phone call, open the emergency call screen (do not dial), type with the keyboard, and let an alarm ring and stop it.
32. Set Night seal to start in 15 minutes. A reminder comes 10 minutes before. Change the start time and check that the reminder moves.
33. Leave it on overnight and restart once. It still locks, and it ends on time. The next evening it reminds you and locks again. **Week** counts the night.

## G. Time and your week

34. On Android 13 or newer, with internet: start a short seal and set the clock two hours ahead. The seal stays. Set the clock back to automatic. It still ends on time.
35. Change the time zone during a short seal. The time left stays the same.
36. After a few days, compare **Week** with the phone's own screen time screen for your picked apps. Write down the difference. Without Usage access, **Week** says so in plain words.
37. Turn notifications off. Seals still work, and Settings shows Reminders as "Not allowed".

## H. Uninstall

38. With nothing sealed, turn off device admin, then uninstall. It removes normally.

## I. Daily limits (needs the accessibility service)

39. **Emergency apps** (Settings): check which apps are already ticked. Write down which of gallery, email, maps and messages were found. No browser is ticked. Tap **Done**, then tap **Add an app** and tick another app: it says **Starts tomorrow**.
40. Give an app 7 minutes. Use it: at 2 minutes a reminder says 5 minutes are left. At 7 minutes it closes and says "You used all 7 minutes today." Check it stays closed from the icon, recent apps and a notification.
41. Use a limited app for 2 minutes, lock the screen for 10 minutes, come back. The pause screen or limit screen shows about 2 minutes used, not 12.
42. While using a limited app, pull down notifications and type. Nothing changes.
43. Turn on **Pause first**. Opening the app shows the countdown. **Never mind** goes Home. **Open** works only after 10 seconds. Leave and return within 30 seconds: no pause. Wait a minute: pause again. Try opening from a notification too.
44. Give an app 2 openings. Open it twice (more than 30 seconds apart). The third time it is closed.
45. Raise a limit: it says **Starts tomorrow**, and **Cancel** works. Lower it: it applies at once.
46. Seal all with a limited app that has minutes left: it is sealed.
47. Use emergency access 3 times in a day. The fourth is refused. Phone calls still work.
48. Leave a limited app open across midnight. It counts for the new day and a used-up app opens again.
49. Restart the phone, or force stop Seastone with protection off: used minutes are still there.
50. Android 13 or newer, with internet: after an app is used up, set the clock one day ahead, then one day back. It stays closed both times.
51. During a call made inside a limited app (for example a chat app), let the limit run out. The call is not cut off. During an ordinary phone call, a sealed app stays shut.
52. Split screen and a floating video window: note what gets counted.
53. With Usage access allowed, the limit screen shows the average minutes a day, and the app list shows the most used first.
54. After a day with limits, look at the battery use of Seastone and write it down.
