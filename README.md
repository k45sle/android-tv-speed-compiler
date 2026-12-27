<p align="center">
  <img src="docs/media/icon.png" width="108" height="108" alt="Speed Compile icon: a pixel-art gold chevron ship over streaming cream dashes, on dark green">
</p>

<h1 align="center">Speed Compile</h1>

<p align="center">Compiles the Android TV apps you pick ahead of time, and again after each update. It runs on the TV, so you don't need a computer.</p>

<p align="center">
  <a href="https://github.com/k45sle/android-tv-speed-compiler/releases"><img src="https://img.shields.io/github/v/release/k45sle/android-tv-speed-compiler?include_prereleases&color=123524" alt="Latest release"></a>
  <a href="https://github.com/k45sle/android-tv-speed-compiler/actions/workflows/ci.yml"><img src="https://github.com/k45sle/android-tv-speed-compiler/actions/workflows/ci.yml/badge.svg" alt="CI status"></a>
  <img src="https://img.shields.io/badge/Android%20TV-11%2B-123524" alt="Android TV 11 or later">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-123524" alt="MIT license"></a>
</p>

<p align="center">
  <a href="https://github.com/k45sle/android-tv-speed-compiler/releases"><b>Download the APK</b></a>
  &nbsp;·&nbsp;
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/k45sle/android-tv-speed-compiler">Add to Obtainium</a>
</p>

<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/hero.png">
    <img src="docs/media/hero.gif" width="640" height="412" alt="Demo: from Apps, pick Nuvio and press Optimize now. The Working screen opens its arcade for a moment, the job finishes, and after Done, Home lists Nuvio as optimized">
  </picture>
  <br>
  <sub>Pick an app, press Optimize now, and it is done in about a minute. <a href="docs/media/demo.mp4">Watch the full demo (MP4)</a>.</sub>
</p>

Android normally compiles an app a bit at a time, based on how you use it. Speed Compile asks the TV to compile the apps you choose ahead of time, and does it again whenever one of them updates. It uses Android's `speed-profile` filter and falls back to `speed` (see [Does it help?](#does-it-help)). It talks to the TV through the TV's own Wireless debugging, or through ADB debugging on TVs without it.

Results vary by app and by TV. Some apps open or scroll more smoothly, and some show no difference. Each compiled app takes up a bit more storage.

I had Nuvio in mind, because people who sideload its GitHub build run `pm compile` by hand after every update. It works with any app you install on the TV.

## How it goes

<table>
  <tr>
    <td width="50%" valign="top">
      <picture>
        <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/setup.png">
        <img src="docs/media/setup.gif" width="100%" alt="Setup clip: the TV shows a QR code, the phone opens the pairing page and types the 6-digit code, and the TV moves on to the app picker">
      </picture>
      <b>Set it up once.</b> Turn on Wireless debugging, scan the QR code with your phone and type the pairing code.
    </td>
    <td width="50%" valign="top">
      <picture>
        <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/hero.png">
        <img src="docs/media/hero.gif" width="100%" alt="Picking Nuvio in Apps and pressing Optimize now">
      </picture>
      <b>Pick your apps.</b> Choose the ones that feel slow. Speed Compile watches them from then on.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <picture>
        <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/arcade.png">
        <img src="docs/media/arcade.gif" width="100%" alt="Arcade clip: while Nuvio compiles, the player walks up to a cabinet and plays a round of Alien Run">
      </picture>
      <b>Play while you wait.</b> A compile can take a few minutes, so there are three small games.
    </td>
    <td width="50%" valign="top">
      <picture>
        <source media="(prefers-reduced-motion: reduce)" srcset="docs/media/handsoff.png">
        <img src="docs/media/handsoff.gif" width="100%" alt="Hands-off clip: an app updates, Speed Compile queues it, waits until nothing is playing and compiles it again">
      </picture>
      <b>Then forget about it.</b> After an update it waits until nothing is playing, then compiles the app again. After a restart it reconnects by itself.
    </td>
  </tr>
</table>

## Screenshots

<table>
  <tr>
    <td width="50%"><picture><source media="(prefers-color-scheme: light)" srcset="docs/media/home-light.png"><img src="docs/media/home-dark.png" width="100%" alt="Home screen: auto-optimize is on and connected, two apps waiting, and a list of recently optimized apps"></picture><br><sub>Home: what's connected, what's waiting, what's done.</sub></td>
    <td width="50%"><picture><source media="(prefers-color-scheme: light)" srcset="docs/media/apps-light.png"><img src="docs/media/apps-dark.png" width="100%" alt="Apps screen: a searchable list of apps with their banners, each marked Optimized or Queued"></picture><br><sub>Apps: search and pick what to watch.</sub></td>
  </tr>
  <tr>
    <td><picture><source media="(prefers-color-scheme: light)" srcset="docs/media/appdetail-light.png"><img src="docs/media/appdetail-dark.png" width="100%" alt="App detail for Nuvio: optimized 20 minutes ago and still choppy, with Optimize now, Stop watching, Smoother mode and an auto-optimize switch"></picture><br><sub>App detail: how smoothly the app runs, and Smoother mode when it is still choppy.</sub></td>
    <td><picture><source media="(prefers-color-scheme: light)" srcset="docs/media/activity-light.png"><img src="docs/media/activity-dark.png" width="100%" alt="Activity screen: a queued app with a Cancel button, and a history of finished jobs, each with a Delete button. One failed with Connection lost and has a Retry button, one is marked Uninstalled, and Clear uninstalled sits next to History"></picture><br><sub>Activity: the queue and every finished job, with the reason when one fails. Delete the ones you don't need.</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/apps-select-dark.png" width="100%" alt="Apps in select mode: three apps checked, with Watch selected, Optimize selected and Select all watched"><br><sub>Apps: pick several and watch or optimize them together.</sub></td>
    <td><img src="docs/media/settings-advanced-dark.png" width="100%" alt="Settings: Keep Wireless debugging on, the connection status with Fix connection, and How to optimize set to Automatic"><br><sub>Settings: keep Wireless debugging on, and Automatic or Full compile.</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/help-dark.png" width="100%" alt="Help screen: a list of common setup problems, each with its fix"><br><sub>Help: the usual setup problems and their fixes.</sub></td>
    <td><img src="docs/media/diagnostics-dark.png" width="100%" alt="Diagnostics screen: a QR code and a short address for downloading a diagnostics file to the phone"><br><sub>Diagnostics: send a cleaned-up log file to your phone.</sub></td>
  </tr>
  <tr>
    <td><img src="docs/media/quickrepair-dark.png" width="100%" alt="Quick re-pair screen: a QR code to scan with the phone after the TV forgot the app"><br><sub>Quick re-pair: if the TV forgets the app, pairing again takes one scan.</sub></td>
    <td><img src="docs/media/phone-pair.png" width="100%" alt="The phone pairing page: a field for the 6-digit code and a Pair button"><br><sub>The pairing page as your phone shows it.</sub></td>
  </tr>
</table>

<p align="center">
  <img src="docs/media/presets.png" width="100%" alt="The colour presets side by side: the same screen in each accent colour">
  <br>
  <sub>Eight accent colours plus a custom one, in light or dark.</sub>
</p>

<p align="center"><sub>The Nuvio name and logo belong to the Nuvio project (GPL-3.0, <a href="https://github.com/NuvioMedia/NuvioTV">github.com/NuvioMedia/NuvioTV</a>) and the art is used only by the screenshot tests. Other apps in the screenshots are made up.</sub></p>

> [!NOTE]
> **Written by AI.** All the code, tests and docs were written by Claude (Anthropic's AI) in Claude Code, and the first logo art came from Google Gemini. I'm not a programmer. I had the idea, chose to build an app on the TV instead of a Docker service on a computer, approved every screen design before it was built, picked the name and the pixel look, kept the whole project under $1, and pushed back on anything that looked like AI slop.

## Does it help?

Measured on one Android 14 TV box (4x Cortex-A55, 3.5 GB RAM). Cold start is the median of 5 launches, before any compile (`verify`) and after each filter.

| App | `verify` | `speed-profile` (default) | `speed` |
| --- | --- | --- | --- |
| Nuvio | 2.07 s | 1.12 s | 1.45 s |
| SmartTube | 0.80 s | 0.63 s | 0.80 s |
| Jellyfin | 0.86 s | 0.72 s | 0.74 s |
| VLC | 0.75 s | 0.64 s | 0.71 s |
| Just Player | 0.57 s | 0.49 s | 0.58 s |
| Aerial Views | 0.31 s | 0.27 s | 0.32 s |

`speed-profile` started fastest in every app. Compared with `speed` it used half the storage or less (Nuvio 57 MB against 127 MB, SmartTube 31 MB against 82 MB, Jellyfin 56 MB against 120 MB) and compiled several times faster (Nuvio 22 s against 86 s, SmartTube 5 s against 37 s, Aerial Views 6 s against 17 s). While scrolling Nuvio's home rows, 58-68% of frames were janky at `verify`, 31-34% at `speed-profile` and 28-30% at `speed`.

`speed-profile` compiles the parts of an app you actually use, so it needs a usage profile. Many apps ship one. Speed Compile asks the app to load it before compiling, so those apps are ready right after an update. Over the next week it refreshes them whenever the TV goes idle (at most every 30 minutes), so the compiled code follows how you use the app.

Apps that ship no profile have to build one. Android empties it on every update, and the app builds a new one while you use it. Speed Compile waits for you to use the app for about a minute and tries again every hour. If the app still has no profile after 2 days, it compiles everything with `speed` (it keeps waiting while the TV has less than 1 GB of free storage). App detail has an Open button for that wait.

In Settings, under Advanced, you can switch "How to optimize" to Full compile, which uses `speed` for every app. Apps are then ready right after an update, but they take about twice the storage and start slightly slower. Android never compiles debug builds of apps ahead of time, so Speed Compile skips those and says so.

These numbers come from one TV. Other TVs and apps will differ.

## What it does

- Watches the apps you pick and queues a compile when one of them updates. In Apps you can pick several at once.
- Gets most apps ready right after an update by loading the usage profile they ship with, then refreshes the compile over the next week as you use them (see [Does it help?](#does-it-help) for apps that ship none).
- Runs jobs only when the TV is idle, when nothing is playing, or during hours you set, so it doesn't slow down what you're watching. When a watched app updates, it gets compiled within about a minute even while the TV is on, unless something is playing. It starts a waiting job as soon as the screen turns off or the screensaver starts.
- Measures how smoothly each app runs while you use it, from the first minute after it opens, and shows the result on App detail. If an app is still choppy, Smoother mode compiles it fully. Back to normal mode undoes that if it didn't help. If the stutter is in drawing the screen, App detail says compiling can't change it.
- If an optimized app still spends its first minute compiling code, and you use it for a couple of minutes, it asks the TV to compile what you used once you leave the app.
- Checks once a week, and right after a system update, that each watched app is still compiled, and compiles it again if not.
- Reset puts an app back the way the TV had it.
- Reconnects by itself after the TV restarts, when you open the app, or when a job loses its connection. It also turns Wireless debugging (or ADB debugging) back on at those moments. You can turn this off in Settings.
- Has an arcade with three games, Alien Run, Star Arrow and Cosmic Worm. It opens while a compile runs, and Home's Arcade button opens it at any time.
- Keeps a history of each job, with the reason when one fails, until you delete it. Apps you have uninstalled are marked, and you can clear their jobs in one go.
- Help lists the usual setup problems. Diagnostics sends a cleaned-up log file to your phone. If the TV forgets the app, Quick re-pair takes one scan.
- Comes in eight accent colours plus a custom one, in light or dark.
- Keeps a small helper running in the background, with a quiet "Watching for idle time" notification. It takes about 10 MB of memory on our test TV.

## Data safety

- No account, no ads, no analytics.
- The app connects only to the TV it runs on, and to your phone on the same network when you pair or download diagnostics. Nothing is sent anywhere else unless you share a diagnostics file yourself.
- Smoothness is measured on the TV from Android's own frame counters, only for watched apps while they are on screen, and the numbers stay on the TV.
- The debugging key is created on the TV and stays in the app's private storage.
- A diagnostics export holds settings, the queue, recent events and the package names of the apps involved. Addresses, codes, serial numbers and device names are removed before it is written.
- The phone pairing page uses plain HTTP on your local network, so someone on the same Wi-Fi could in theory read the 6-digit code while you type it. The code works only for a short time. Pair on a network you trust.

### Checking a download

Every release after v0.9.0-test1 has a `SHA256SUMS` file and a build provenance attestation from GitHub Actions. Its release notes list the SHA-256 fingerprint of the signing certificate.

```bash
sha256sum -c SHA256SUMS --ignore-missing
```

```bash
gh attestation verify speed-compile.apk --repo k45sle/android-tv-speed-compiler
```

To compare the signing certificate with the one in the release notes:

```bash
apksigner verify --print-certs speed-compile.apk
```

## Install

1. Get the APK onto the TV. Download it from the [Releases page](https://github.com/k45sle/android-tv-speed-compiler/releases). The stable link `https://github.com/k45sle/android-tv-speed-compiler/releases/latest/download/speed-compile.apk` always points to the newest APK. The quickest way on a TV is the Downloader app with code 6791955 (or the short link https://aftv.news/6791955). You can also send the file from your phone with Send Files to TV, or add the repo to [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/k45sle/android-tv-speed-compiler) for updates.
2. Open the APK on the TV and allow installs from that source if asked.
3. Open Speed Compile and follow the setup. It walks you through Developer options and Wireless debugging, then shows a QR code. Scan it with your phone and type the 6-digit pairing code from the TV. If your TV has no Wireless debugging, choose No Wireless debugging? and switch on ADB debugging instead. There is no pairing code, but the TV asks you to allow debugging.

<details>
<summary><b>Setup help</b></summary>

<br>

If setup gets stuck, these are the usual causes.

| What you see | What to do |
| --- | --- |
| No Developer options in Settings | Open Settings, then System, then About. Press OK on Build 7 times. |
| The pairing code didn't work | Codes expire after a short time. Open Pair device with pairing code again on the TV and type the new 6 digits. |
| The phone can't open the pairing page | Keep the phone on the same Wi-Fi as the TV. If the QR code won't scan, type the short address shown on the TV into the phone's browser. |
| The TV asks to allow debugging | Choose Always allow from this computer, then OK. If you turned off Keep this TV trusting the app in Settings, Android can ask again after a while. |
| Wireless debugging is off | It can switch off after a network change. With Keep Wireless debugging on (the default), the app turns it back on as soon as you open it, after the TV restarts, or when an optimization or weekly check loses its connection. If you turned that setting off, turn Wireless debugging on again in Developer options and the app reconnects by itself. |
| The TV forgot this app | Open the app and choose Fix connection. If this happened after every restart on Android 11 or 12, update the app. Up to 1.1.0 it made a new key each time it started. |
| The TV asks to allow debugging again after a restart (ADB debugging) | Update the app. Up to 1.1.0, on Android 11 and 12, the app made a new key each time it started, so after a full restart the TV saw a new device. After updating, allow it once more with Always allow ticked. If Home then shows a line about Always allow, How to fix next to it shows the steps. After a restart the app never brings up the TV's prompt by itself. If Home says Disconnected, press Fix connection. See [Why the TV asks again](#why-the-tv-asks-again-after-a-restart). |

Inside the app, Help lists the same fixes, and Settings > Export diagnostics makes a file you can attach to an issue.

</details>

## Compatibility

Speed Compile needs Android TV or Google TV 11 or later.

It connects through Wireless debugging in Developer options. Some TVs don't have it, such as a user's Sony Bravia KD-43X81J (Android 12), which only has ADB debugging. On those, setup offers ADB debugging instead. The app connects to it on the TV itself (the older network ADB port, 5555), with no pairing code. That works only if the TV's ADB debugging switch opens that port.

| Device | Android | Worked? |
| --- | --- | --- |
| Android TV emulator | 14 (API 34) | Yes |
| Box R 4K Plus (Amlogic S905X4) | 14 | Yes, see the [device matrix](docs/device-matrix.md) |
| Sony Bravia KD-43X81J | 12 | Yes, with ADB debugging. Up to 1.1.0 the TV asked to allow debugging again after every full restart. The likely cause is fixed in 1.1.1 (user report, see the [device matrix](docs/device-matrix.md) and [Why the TV asks again](#why-the-tv-asks-again-after-a-restart)) |
| Fire TV | Fire OS 8 | Untested |

If you try it on a real TV or streaming box, please fill in the [Device report form](https://github.com/k45sle/android-tv-speed-compiler/issues/new?template=device-report.yml), whether it worked or not.

<details>
<summary><b>FAQ</b></summary>

<br>

**Will it make my TV faster?**
It can make the apps you pick start faster or run more smoothly, but some apps show no difference. It doesn't touch system apps or the TV's software.

**What exactly does it change on the TV?**
For each app you pick, it asks the app to install the usage profile it ships with (a broadcast to the app's own profile installer, if it has one) and then runs `cmd package compile -m speed-profile -f` on that app. It uses `-m speed` instead when you choose Smoother mode or Full compile, or when the app still has no usage profile 2 days after an install or update. Reset runs `cmd package compile -r install -f`, which puts the app back on the TV's own compile choice.

Through the same connection it changes two settings so it keeps working on its own. It turns Wireless debugging (or ADB debugging) back on when it finds it off, and it stops Android from forgetting that you allowed debugging. To change those settings it grants itself Android's `WRITE_SECURE_SETTINGS` permission.

It also reads some state without changing it: whether the screen is on, what is playing, which app is in front, and that app's frame counters. In ADB debugging mode it checks whether the TV saved Always allow. To do that, it connects a second time without asking and reads `dumpsys adb`. It does nothing else on the TV.

**Why does it need Developer options?**
Only the debugging connection can ask Android to compile another app. Speed Compile connects to Wireless debugging, or ADB debugging, on the TV itself. The two settings above are on by default:

- Keep Wireless debugging on: each time the app reconnects (after a restart, when you open the app, or when an optimization or weekly check loses its connection), it turns Wireless debugging back on if it is off, even if you switched it off yourself. In ADB debugging mode the setting is called Keep ADB debugging on and does the same for ADB debugging.
- Keep this TV trusting the app: Android normally forgets that you allowed debugging after a while. This stops it from forgetting, so the TV doesn't ask again. In ADB debugging mode some TVs don't save Always allow at all. The app tells you when that happens (see Setup help).

You can turn either one off in the app's Settings, but then you have more to do yourself. If you turn off Keep Wireless debugging on, optimizing stops each time Wireless debugging goes off, until you turn it back on in Developer options. If you turn off Keep this TV trusting the app, the TV may ask you to allow debugging again, and nothing gets optimized until you do.

**Does a system update undo it?**
It can. A system update may throw away compiled code. When the TV starts up after an update, Speed Compile sees the new system version, checks every watched app right away and queues any that are no longer at `speed-profile` or `speed`. The weekly check catches anything that slips through. The system update case hasn't been checked on a real TV yet.

App updates work differently. Speed Compile hears about them within seconds and queues an updated app right away. It also checks every 30 minutes and after each restart, in case it missed one.

**Does it work on Ethernet?**
I don't know yet for Wireless debugging. It's built around Wi-Fi, so some TVs may not turn it on over Ethernet. If you try it on Ethernet, say so under What went wrong? in the Device report form.

**How is this different from running `pm compile` myself, or from other ADB tools?**
The compile is the same. Speed Compile runs on the TV, does it again after every update without a laptop, waits until nothing is playing, and reconnects after reboots.

**Is it safe?**
It runs Android's own compiler through the standard `cmd package compile` command, only for the apps you pick. You can stop it at any time by uninstalling the app, or by turning off Keep Wireless debugging on in Settings and then switching off Wireless debugging. Wireless debugging and the trust setting stay as they are after an uninstall. Switch them off in Developer options if you no longer want them.

**How do I undo it?**
Open the app in Apps and choose Reset. The app also stops being watched. Uninstalling Speed Compile doesn't undo it.

</details>

<details>
<summary><b>Build from source</b></summary>

<br>

```bash
./gradlew assembleDebug
```

The debug APK lands in `app/build/outputs/apk/debug/`. You need JDK 17, the Android SDK and network access on the first build, because one dependency (libadb-android) comes from JitPack.

To run the same checks as CI on every pull request (lint, the unit tests and the debug build):

```bash
./gradlew lint testDebugUnitTest assembleDebug
```

Release builds are signed only when `releaseStoreFile`, `releaseStorePassword` and `releaseKeyAlias` are set in `~/.gradle/gradle.properties`. Without them the release APK is unsigned.

The README screenshots and clips are Robolectric tests that run only with `-Pmedia`. To record the screenshots again:

```bash
README_SHOTS_DIR=$PWD/docs/media ./gradlew cleanTestDebugUnitTest testDebugUnitTest --tests '*ReadmeScreenshotsTest' -Pmedia -Proborazzi.record
```

`tools/demo.sh` records the README clips and writes their GIFs and posters into `docs/media`, and the MP4s outside the repo. See the script for how to attach the MP4s to a release.

</details>

### Why the TV asks again after a restart

Up to 1.1.0, on Android 11 and 12, Speed Compile made a new ADB key each time it started. It keeps its key in its own storage, but Android 11 and 12 hand the saved key back without some optional parts (the RSA CRT values, which signing doesn't need). The app took that as a broken key and made a new one. To the TV, a new key is a new device. So when the app started again after a full restart, the TV asked to allow debugging again, and with Wireless debugging the app had to be paired again. Standby keeps the app running, so it kept its key. The Android 11 and 12 emulators show this; Android 13 and 14 don't. Since 1.1.1 the app rebuilds the full key from the saved file, so the key stays the same. If the file can't be read at all, the app keeps it as adb.key.bad and logs that before it makes a new key.

The TV also has to save the key when you choose Always allow. Android 11 and 12 save it by adding a line to a file. If that write fails, they only note it in their log. On the Android 12 TV emulator that write failed until Revoke USB debugging authorizations made Android write a fresh file. So right after you allow the app, it checks whether the TV saved it, and Home tells you if it didn't.

A TV could also drop a saved key when it restarts. Then Home says the TV stopped accepting the app, and Fix connection lets you allow it again. If it drops the key again at the next restart, Home says this TV forgets the app at every full restart, so you know to choose Fix connection after each one. Allow again on the How to fix page asks the TV through a second connection, so it doesn't stop an optimization that is running.

## Planned

- More languages. The app is in English only for now.

What changed in each version is in the [changelog](CHANGELOG.md).

## Possible goals

These might come later, if enough people want them:

- Android 9 and 10. The ADB debugging mode would work there too, but the app needs Android 11 for now, and many of those TVs need a computer once to open the port. It also needs real TVs to test on. Open an issue if you want it.
- Fire TV support. The app is untested there. If you have a Fire TV and try it, please open an issue and say what happened.

## License

[MIT](LICENSE). The bundled Geist and VT323 fonts are under the SIL Open Font License ([Geist](third_party/GEIST-OFL.txt), [VT323](third_party/VT323-OFL.txt)). The Alien Run character, hearts and some game tiles are adapted from [Kenney's Pixel Platformer](third_party/KENNEY-CC0.txt) (CC0). The Nuvio art in the screenshots is Nuvio's own, under GPL-3.0 ([its notice](app/src/test/resources/nuvio/NOTICE)). Only the screenshot tests use it, and it is not part of the app.
