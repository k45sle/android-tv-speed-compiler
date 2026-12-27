# Device matrix

This page lists what has been checked on real hardware. Each device has its own section, named by model and Android version only.

If you try Speed Compile on another TV or box, please fill in the [Device report form](https://github.com/k45sle/android-tv-speed-compiler/issues/new?template=device-report.yml).

## Box R 4K Plus, Android 14

Amlogic S905X4 (4x Cortex-A55), 3.5 GB RAM, Wi-Fi. Checked in October 2026 with release builds.

| Check | Result |
| --- | --- |
| Setup and pairing (release build, R8) | Works. Paired through the phone page, with no missing-class errors in logcat. |
| Optimize now | Works. Nuvio at `speed-profile` in about 25 s, at `speed` in 81-86 s. |
| Self compile | Works. Speed Compile compiles itself once. |
| Update detection | Works. A reinstalled app was detected and compiled after the TV went to standby. |
| Update with the screen on (1.1.1) | Works. Nuvio was reinstalled over itself with the TV on, the launcher in front and nothing playing. Speed Compile compiled it to `speed-profile` 35 s after the install finished, without the TV going idle, and Nuvio's page lists the run as Automatic. |
| Gate "When the TV is idle" | Works. Nothing ran for 10 minutes while the TV was awake. The job ran after standby. |
| Gate "When nothing is playing" | Works. While audio played in VLC, Home said "Waiting for playback to stop". The job ran about 2 minutes after playback stopped. |
| `speed-profile` before the app's first launch | The compile prints Success but the app stays at `verify`. Speed Compile shows "Waiting for you to open the app once". After one launch it compiles normally. |
| Debug builds | ART keeps a debuggable app at `verify`, whatever filter you ask for. |
| Collision with Android's own background compile | Once, right after standby, our compile ran at the same moment as Android's and was refused ("Failure"). Speed Compile now retries once after 15 minutes. I couldn't reproduce it on demand. |
| Activity Retry with the D-pad | Works. RIGHT focuses Retry, OK queues the app again. |
| Reset | Works. The app goes back to the TV's own compile choice. |
| Compile while playing an arcade game | Compile time unchanged (22-23 s against 23-24 s idle). The game had 0-0.4% janky frames, 90th percentile 11 ms. |
| Reboot (`adb reboot`, twice) | Works. Speed Compile reconnected by itself 69 s and 72 s after the reboot (30-35 s after boot finished), without being opened. Home then showed Connected. |
| Standby (TV switched off, box sleeps over HDMI-CEC) | Works. Speed Compile kept its connection while the box slept, and two queued apps had compiled within 11 minutes of it going to sleep. A wake-up key event sent over adb woke it. |
| Screensaver opened by the launcher | The AT4K launcher opens Aerial Views as a normal app that holds a screen-on wake lock, and Android stayed awake for the 60 minutes observed. Two apps reinstalled just before stayed uncompiled for that hour, and at the end of it Home showed them queued with "Waiting for the TV to be idle". |
| Screensaver opened by the launcher, after the app counts it as idle | Works. Unlike the check above (jobs waited an hour), with the screensaver counted as idle a queued Nuvio Arc job compiled while the Aerial Views activity was in front. |
| Shipped profile before the app has run (INSTALL_PROFILE broadcast) | Works. After an app update, Nuvio Arc reached `speed-profile` about 4 minutes after its queued job was forced, with a 7.1 MB profile dump and no launch in between. Cold start with only that profile: median 2993 ms (5 runs). |
| Refresh after use | Works once Speed Compile stays running. After about 2 minutes of use the profile grew from 7.1 to 12.8 MB. Turning the screen off recompiled the app within 32 seconds, and the cold-start median fell to 1192 ms (5 runs). |
| Screen-off while Speed Compile is in the background | Works since 1.0.0. A small helper process with a foreground-service notification ("Watching for idle time") receives the screen-off and forwards it to the main app, which may be cached. A sleep key with the main app cached started a queued compile within 10 seconds. The helper uses about 10 MB of memory (`dumpsys meminfo`, TOTAL PSS 9.9-10.0 MB, release build). |
| Frame sampler and advice line | The sampler read and stored frame counts once a minute for the app in front. Nuvio and Nuvio Arc scrolled about 9 minutes each ran 15-19% slow frames, which is between "runs smoothly" (under 15%) and "still choppy" (25% or more), so no advice line showed. A cold start of Nuvio Arc was far above the "choppy" line (92% slow frames in the first 20 seconds), but the 9-minute sessions stayed under it. With the 1.0.0 advice lines, Nuvio scrolled 4 minutes shows "Mostly smooth, with some stutter (20% of frames)". Killing Speed Compile's cached main process mid-session (`am kill`) didn't stop sampling. The helper started it again on the next tick. |
| Real power-off, Keep trusting off | Not checked yet. |
| Ethernet, Wi-Fi network change, router restart | Not checked yet. |

Cold start, size and compile time per app are in the README under "Does it help?".

## Sony Bravia KD-43X81J, Android TV 12

Reported by a user in November 2026, with photos of Settings. Not tested by the developer.

| Check | Result |
| --- | --- |
| Software | Android TV OS 12, security patch from August 2026. |
| Developer options | Has ADB debugging (on) and Revoke USB debugging authorisations. There is no Wireless debugging entry and no separate network-debugging switch. |
| Setup with Wireless debugging | Fails. Setup stops at the pairing step, because there is no Wireless debugging to pair with. |
| Other ADB apps | Launcher Manager and ATVTools connect without a pairing code. |
| Setup with ADB debugging (1.1.0 pre-release) | Works. The ADB debugging switch opens the network ADB port (5555). The TV asked to allow debugging, and optimizing worked. |
| Standby from the remote | The connection stays. |
| Full restart (1.1.0 pre-release) | ADB debugging stays on, but the TV shows the "Allow USB debugging?" prompt again even though Always allow was chosen. Pressing Allow brings the connection back. Asked whether Launcher Manager or ATVTools also ask again after a full restart, the user said only Speed Compile does. Likely cause, found on the Android 11 and 12 emulators: up to 1.1.0 the app made a new key each time it started (see the README, "Why the TV asks again after a restart"). Standby keeps the app running, so it kept its key. |
| Full restart (1.1.1) | Not checked on this TV yet. On the Android 12 and Android 14 TV emulators in ADB debugging mode, the key stayed the same across an app restart and a full restart, and the app reconnected without a prompt. Right after Allow the app checks whether the TV saved Always allow and says so on Home. If the TV drops the saved key at a restart, Home says so, and after a second time it says this TV forgets the app at every full restart (checked on the Android 12 TV emulator by revoking authorizations before restarts). Allow again uses a second connection. On the Android 12 TV emulator the TV showed its prompt for it while the first connection stayed open. |
