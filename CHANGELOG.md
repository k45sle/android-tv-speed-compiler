# Changelog

What changed in each version of Speed Compile, in plain words. Newest first.

Speed Compile prepares the code of the apps you pick ahead of time. This is called compiling, and it can make an app open and scroll more smoothly.

## 1.2.1 (27 December 2026)

- Activity checks which apps are installed each time you come back to it. Before, if you uninstalled or reinstalled an app while Activity was open in the background, the Uninstalled mark stayed out of date until you reopened the screen.
- If Retry or Clear uninstalled was selected when you left Activity and is gone when you come back, the selection moves to Delete on the same row, or to the first job in History. Before, it jumped to the Back button at the top.
- Clearer wording in the app, the README and this changelog.

## 1.2.0 (27 December 2026)

- Activity keeps every finished job until you delete it. Before, it showed only the last 50 and dropped jobs older than 90 days.
- Activity marks apps that are no longer on the TV as Uninstalled and doesn't offer Retry for them. If you install the app again, the mark goes away. App detail no longer offers Reset for an uninstalled app.
- Each finished job in Activity has a Delete button. Clear uninstalled, next to History, asks first and then removes the finished jobs of all uninstalled apps.
- Fire TV: setup no longer stops at Turn on Developer options. Fire TV doesn't report Developer options the way Android TV does, so setup now also counts it as on when ADB debugging is on. The step also has an It's already on button. On Fire TV, setup shows the Fire TV menu names (My Fire TV > About) and starts with ADB debugging, because Fire TV has no Wireless debugging. Not yet tried on a real Fire TV, and newer Fire TV software may block the connection itself.
- App detail says when an app stutters while drawing the screen, which compiling can't change. It then stops suggesting Smoother mode, and if Smoother mode is on, it offers Back to normal mode. On the test TV this happens with AIOStreams, whose screens are a web page (about 18% of frames slow with any compile), and Nuvio Arc (63%). In both, drawing caused more than 8 in 10 of the slow frames.
- If an optimized app still spends its first minute compiling code, Speed Compile notices once you have used the app for about two minutes. Within about a minute after you leave the app, while the screen is on, it asks the TV to compile what you used, without waiting for the TV to be idle. Home lists it as a note under Recent activity. It does this at most once a day per app version, and never starts while the app is on screen. On the test TV, Nuvio Arc compiled from the profile it ships with spent 3% of its first minute this way. After the recompile that was 0.2%, and it opened in 1.4 s instead of 1.6-1.7 s in these runs. It stuttered as much as before, because that comes from drawing.
- The smoothness check now counts the first minute after an app opens, where compiling matters most. Before, it skipped each app's first reading, so it never saw that minute.
- After Speed Compile itself updates, its watcher starts again by itself. Before, Android 12 and newer could block that until you opened the app or restarted the TV, and until then it didn't notice app updates, the screen turning off, or how smoothly apps ran.

## 1.1.1 (18 November 2026)

- A watched app is now compiled within about a minute of its update, even while the TV is on, unless something is playing, automatic optimizing is paused, or you set hours that are closed. Before, it waited for the TV to be idle, so a new version could run uncompiled for its first evening.
- Android 11 and 12: the app no longer makes a new ADB key each time it starts. Android 11 and 12 hand the saved key back without some optional parts. The app took that as a broken key and made a new one. To the TV, a new key is a new device. So after every full restart it asked to allow debugging again in ADB debugging mode, and with Wireless debugging the app had to be paired again. This matches the Sony Bravia KD-43X81J report. After you update, the TV may ask one last time.
- ADB debugging mode: right after you allow the app, it checks whether the TV saved Always allow. If it didn't, Home says so on a line of its own, next to How to fix, and still shows whether the app is connected. How to fix explains what to do. Usually you choose Revoke USB debugging authorizations in Developer options, then Allow again. Allow again doesn't stop an optimization that is running.
- ADB debugging mode: if the TV saved Always allow but drops it at a full restart, Home says so. If that happens again after you allow the app once more, Home says this TV forgets the app at every full restart, and Fix connection brings it back after each one.
- Setup's Allow step and Reconnect wait for their own connection try, so they no longer show a refusal while the TV's prompt is still waiting, or when a background try fails.
- Switching between Wireless debugging and ADB debugging in Setup drops the old connection, so the app connects through the one you picked.
- An optimization cut off because the app was stopped no longer shows as running on Home until it runs again.
- ADB debugging mode: reconnecting after a restart, and background work, no longer make the TV show "Allow USB debugging?". If the TV refuses the app after a restart, Home shows Disconnected, and Fix connection asks the TV to allow debugging.

## 1.1.0 (17 November 2026)

- TVs without Wireless debugging can use ADB debugging instead. Choose No Wireless debugging? in setup and switch on ADB debugging. There is no pairing code. It needs a TV whose ADB debugging switch opens the network ADB port (5555). Some TVs ask to allow debugging again after a full restart.

## 1.0.0 (25 October 2026)

The first full release. The main differences from the test build:

- A new look. Every screen is styled like an arcade, and each app's banner sits in a game cartridge.
- Home has an Arcade button, so you can play a game at any time, not only while a job runs.
- In Apps you can pick several apps at once and watch or optimize them all together.
- Reset puts an app back the way the TV had it, if you change your mind.
- Apps are prepared in a lighter way that covers the parts you actually use. On our test TV, apps started faster this way and took half the storage or less.
- Automatic mode: Speed Compile loads the profile an app ships with, so most apps are ready right after an update, and refreshes them for a week. Apps without one wait for you to use them for about a minute. If you don't, they are fully compiled after 2 days. App detail has an Open button for that. Under Advanced in Settings, you can switch "How to optimize" to Full compile for every app.
- Speed Compile prepares its own code too.
- App detail now says whether an app runs smoothly, measured while you use it. If an app is still choppy, a Smoother mode button compiles it more fully. It says "Checking how smoothly it runs" until it has enough to go on. For apps in between, it says "Mostly smooth" and gives the share of stuttering frames. If Smoother mode doesn't help an app, a Back to normal mode button undoes it.
- A small helper keeps running in the background, with a quiet "Watching for idle time" notification, so Speed Compile notices at once when the screen turns off or the screensaver starts, and can measure smoothness while you use your apps. It takes about 10 MB of memory on our test TV.
- A new setting, "Keep Wireless debugging on", lets you choose whether Speed Compile turns Wireless debugging back on by itself when it gets switched off.
- Each download comes with a file you can use to check it is the real one. The README explains how under "Checking a download".
- Many smaller fixes from testing on a real TV.

## 0.9.0-test1 (22 October 2026)

The first test build, for people who wanted to try it early.

- Pick the apps to watch. Speed Compile prepares them ahead of time, and again after each update.
- Setup runs on the TV, and you pair it with your phone.
- It waits until nothing is playing, or for a time window you set.
- You can play a game while a job runs.
