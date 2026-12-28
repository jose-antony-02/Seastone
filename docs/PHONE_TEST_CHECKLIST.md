# Phone test checklist (Seastone 1.2.1)

Version 1.0 was installed on a OnePlus Nord CE4 with Android 16. Tapping the file did not work there; installing by USB (`adb install -r Seastone.apk`) did. Version 1.1 was tried on an Android 16 emulator and is installed on the same OnePlus, but this whole list has **not** been done on a real phone yet. Version 1.2 was installed on the same OnePlus, where the home screen could still be used during Emergency. Version 1.2.1 shuts it. It was tried on an Android 16 emulator and is installed on the same OnePlus, where its owner says it works well.

Do the steps in order. Keep another phone or a clock nearby. If you get stuck, restart in safe mode, turn off Seastone's device admin permission, then uninstall it. Write down your phone model, Android version and language.

## A. Install

0. Updating: install 1.1 over 1.0 (with Seal all running, if you can). Your apps, limits, Emergency apps and night times are still there, and the apps that were under Seal all now say **Sealed**.
1. Download the APK on the phone and tap it. If the phone says it cannot install from this source, turn on **Allow from this source**. If Play Protect offers a scan, let it scan. The app installs and opens.
2. On Android 13 or newer: switch on Seastone's accessibility service. If you see **App was denied access** (or cannot switch it on): open **App info** for Seastone, tap the three dots, choose **Allow restricted settings**, and try again. It works the second time.
3. Open Seastone. It offers usage access once, with **Skip**. It does not offer it again.
4. **Settings** shows a Night seal row, Emergency apps, protection and four permission lines. A release version has no **Debug info** button.

## B. The new look

5. The icon is a green stone. With themed icons on (Android 13 or newer), it takes the theme colour.
6. Do the three setup steps. Each one gets a tick. **My phone says no. Help me** shows only while step 1 is not done.
7. Look at every screen. Nothing is cut off and no word is broken. Then set the phone's font size to the largest and look again: screens scroll and show plain lists instead of stones.
8. Turn on TalkBack. Every button and stone is read out. Double-tap and hold the green stone: it asks before sealing.
9. Open a sealed app, a paused app and the Night seal screen. Each appears quickly, with no white flash.

## C. Sealing

10. Tap an app's stone and tap **Sealed**. The first time, it asks about protection: tap **Protect**. On Android 13 or newer it then asks about notifications: allow them.
11. Tap **Undo** within a minute: the app is as it was. Seal it again, wait a minute: the button says **Unseal at midnight**.
12. Open the sealed app five times: from its icon, from recent apps and from a notification. Each time you end up on the sealed message or home screen.
13. Tap **Unseal at midnight**. The page says what comes back. **Keep it sealed** cancels. Ask again and leave it: after midnight it opens without any press.
14. Give a second app **Sealed at set times** starting a few minutes ahead, with that app open. It closes promptly when the time starts, and opens again at the end without any press. Try one that crosses midnight.
15. Start a call inside a chat app that has set times about to start: the call is not cut off.
16. Hold the green stone and confirm. Every stone says **Sealed**, the green stone says **ALL SEALED**, and **Undo** counts down.
17. Restart the phone. Everything is still sealed without opening Seastone, and **Undo** is gone.
18. Set the clock a day ahead while unsealing is waiting (with internet, Android 13 or newer). Nothing opens early.
19. While sealed, tap **Add app**. A sealed app cannot be unticked.
20. Put one app on **Settings > Emergency apps**, seal all, use **Emergency** and wait 60 seconds. Only that app opens.
21. The app list shows built-in apps such as YouTube, Messages, Calendar and Google. It does not show Settings, Phone, Camera or WebView. With everything sealed, Settings, Phone, Camera and emergency information still open.
22. Open a sealed app from closed, ten times. It should disappear almost at once. Then open it by tapping a link ten times. Write down how long it takes each way.
23. Switch quickly between sealed and allowed apps. An allowed app is never closed. Pulling down notifications, typing, or a pop-up over an allowed app does nothing.
24. Pick the Clock app, seal all and let an alarm ring. You can stop it. (Do this last: a sealed app stays until midnight.)
25. With Seastone open in split screen, switch accessibility on. Step 1 gets its tick by itself.

## D. Widget

26. With something left to seal, the widget's **Seal all** button opens Seastone and asks you to confirm. After that it says **Open Seastone**. Check its font and colours.
27. With nothing sealed, switch accessibility off. The widget says **Open Seastone**, not **Seal all**. Switch it back on.
28. The widget shows a timer, Night seal and "Emergency apps open until", and updates when a set time starts or ends. Notifications show the small stone icon.

## E. Protection (start a short seal of 15 minutes)

29. Each of these sends you to the home screen: Seastone's accessibility page, its device admin page, its App info page, long-press the icon then uninstall, and uninstall from the Play Store if the app is listed there.
30. Each of these still works: Wi-Fi, display, the accessibility list, another accessibility service's page (such as TalkBack), another app's App info, the app list and emergency information.
31. Use **Emergency** while something is sealed, and repeat one item from step 29. It is still blocked.
32. The protection switch cannot be turned off while something is sealed, including an app that is **Sealed** or inside its set times. It can afterwards.
33. Write down any page that behaved differently. If you use a second language, repeat step 29 in it.

## F. Night seal

34. Tap the Night seal bar on the home screen, then **Try it for 5 minutes**. Only **Call**, **Emergency** and **Lock phone** are offered. Use emergency access: one calm **Emergency** page appears and stays, with no flashing. Its stones open the Emergency apps. Everything else (Settings, browser, camera, Seastone's other pages) brings the page back, and so does an app you install now.
34a. In an Emergency app, attach a photo and a file, so that the photo and file pickers open. Nothing flashes. Note any part that is closed.
34b. Wait on the Emergency page for a minute: the phone does not lock by itself (the normal screen timeout still works).
34c. Let the 30 minutes end, once on the page and once inside an Emergency app: the usual night screen appears, and locks when left alone.
34d. During Emergency, press Home many times, open recent apps, and press Back out of an Emergency app. Each time you land on the Emergency page. Settings, the browser and games never open.
34e. During Emergency, try split screen, a floating window and picture in picture (for example a video or maps) with an app that is not on the list. It is shut within a few seconds, or the phone locks. Do the same without Emergency.
34g. Start a video in picture in picture (for example in Chrome) before Night seal begins. It closes by itself, or the phone locks once and the video is gone after you unlock (this is what Android 16 does on the emulator). It must not lock again and again.
34h. During a call or in the dialer, with a floating window or video beside it: the phone app stays in front. Touch the floating window: it is shut.
34f. Press Home while the 60 second wait is counting. Nothing opens; tap **Emergency** again and the count starts from 60.
35. During the test: take a phone call, open the emergency call screen (do not dial), type with the keyboard, and let an alarm ring and stop it.
36. Set Night seal to start in 15 minutes. A reminder comes 10 minutes before. Change the start time and check that the reminder moves. While it runs, nothing on its page can be changed.
37. Leave it on overnight and restart once. It still locks, and it ends on time. The next evening it locks again. **Last 7 days** counts the night.

## G. Your time

38. Without Usage access, the home screen shows awake and sealed counts, and **See your time for each app** explains what to allow. No guess is asked.
39. With access and at least 15 minutes used today, home says **How long today?** and shows no total. **Guess your time** asks in 15 minute steps. Afterwards the green line shows the difference. The second look does not ask.
40. Compare the minutes with the phone's own screen time screen for your apps. Write down the difference. Leave an app and return within 30 seconds: the openings count stays the same. Open a sealed app: it does not count as opened. Let the battery die with an app open: no hours are counted.
41. Tap one of your apps: its page opens. Tap another app: it offers to add it.
42. **See the last 7 days**: tap each day. Write down how many days have records.
43. Change the phone to 24 hour time. Set times and Night seal show 24 hour times.
44. Turn notifications off. Seals still work, and Settings shows Reminders as "Not allowed".

## H. Uninstall

45. With Protect on and an app **Sealed**, the app cannot be removed. Unseal everything, wait past midnight, turn off device admin, then uninstall. It removes normally.

## I. Daily limits (needs the accessibility service)

46. **Emergency apps** (Settings): check which apps are already ticked. Write down which of gallery, email, maps and messages were found. No browser is ticked. Tap **Done**, then tap **Add an app** and tick another app: it says **Starts tomorrow**.
47. Give an app 7 minutes. Use it: at 2 minutes a reminder says 5 minutes are left. At 7 minutes it closes and says "You used all 7 minutes today." Check it stays closed from the icon, recent apps and a notification.
48. Use a limited app for 2 minutes, lock the screen for 10 minutes, come back. The pause screen or limit screen shows about 2 minutes used, not 12.
49. While using a limited app, pull down notifications and type. Nothing changes.
50. Turn on **Pause first**. Opening the app shows the countdown. **Never mind** goes Home. **Open** works only after 10 seconds. Leave and return within 30 seconds: no pause. Wait a minute: pause again. Try opening from a notification too.
51. Give an app 2 openings. Open it twice (more than 30 seconds apart). The third time it is closed.
52. Raise a limit: it says **Starts tomorrow**, and **Cancel** works. Lower it: it applies at once.
53. Seal all with a limited app that has minutes left: it is sealed.
54. Use emergency access 3 times in a day. The fourth is refused. Phone calls still work.
55. Leave a limited app open across midnight. It counts for the new day and a used-up app opens again.
56. Restart the phone, or force stop Seastone with protection off: used minutes are still there.
57. Android 13 or newer, with internet: after an app is used up, set the clock one day ahead, then one day back. It stays closed both times.
58. During a call made inside a limited app (for example a chat app), let the limit run out. The call is not cut off. During an ordinary phone call, a sealed app stays shut.
59. Split screen and a floating video window: note what gets counted.
60. With Usage access allowed, the limit screen shows the average minutes a day, and the app list shows the most used first.
61. After a day with limits, look at the battery use of Seastone and write it down.
