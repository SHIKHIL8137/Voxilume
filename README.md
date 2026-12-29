# Voxilume

An Android app that changes your voice live during calls in WhatsApp, Telegram, Instagram, Snapchat and other apps you choose. No second app, no server, no account, no ads.

The name joins *vox*, Latin for voice, and *lume*, light: the voice comes in plain and leaves in colour, as in the icon.

Needs Android 13 or newer (64-bit), and Wi-Fi for a few seconds after each restart of the phone. It does not need root or any helper app.

Version 1.4.1. **[Download the APK](https://github.com/SHIKHIL8137/Voxilume/releases/latest/download/Voxilume.apk)**, always the newest release.

- [What it does](#what-it-does)
- [Set up once](#set-up-once)
- [Use it](#use-it)
- [Limits](#limits)
- [Security and privacy](#security-and-privacy)
- [How it works](#how-it-works)
- [Technology](#technology)
- [Project layout](#project-layout)
- [Build and test](#build-and-test)
- [Why there is no iPhone version](#why-there-is-no-iphone-version)

## What it does

- **Human voices:** Younger, Woman, Man, Young woman, Young man, Child, Baby, Old woman, Older, Soft, Deep. All are made from your own voice, on the phone; no AI voice speaks for you. **Effects:** Robot, Radio.
- **Your own voices:** move the sliders and save the result under a name. Pitch, Tone and Volume are always shown; Brightness, Breath, Liveliness, Tremble and Robot are under "More sliders".
- **Hear it while you change it:** say one sentence. It repeats while you tap voices and move sliders, and you hear every change at once. Plain words at both ends of each slider say what it does.
- **A pop-up during calls:** a small round button at the edge of the screen. Tap it for the switch, the voices and the pitch; tap outside and it goes back to its place. Drag it where you like, or hide it for this call.
- **The same switch** in the notification and as a Quick Settings tile, which also work on the lock screen.
- **You choose the apps.** All others keep your real voice.
- Welcome screens, and a light and a dark look that follow the phone or your choice.

## Set up once

1. Open the [download link](https://github.com/SHIKHIL8137/Voxilume/releases/latest/download/Voxilume.apk) on the phone, then open the file. Android asks once whether your browser may install apps; allow it.
2. Open **Voxilume**, read the two welcome screens and tap **I agree**, then follow the steps it shows: allow notifications, turn on developer options, connect to Wi-Fi, pair once with a code, allow the pop-up, allow use in the background.
   If Android says "Restricted setting" at the pop-up: open the phone's settings for the app Voxilume, tap ⋮ at the top right, then **Allow restricted settings**, and try again. Android does this for apps that do not come from a store.
3. Some phones have their own battery settings on top: choose "No restrictions" there for Voxilume, and allow it to start by itself (autostart).
4. Tap the gear, then **Change my voice in**, and choose your apps.
5. Add the tile: pull down Quick Settings, tap edit, drag "Voxilume" up.

## Use it

- Find your voice first: tap **Speak for 5 seconds**, say a sentence, then tap voices and move sliders until you like what you hear. After a few quiet repeats it stops; the next change starts it again.
- Pick a voice, turn on **Change my voice**, and make a call. Or make the call first and use the pop-up.
- The pop-up button is filled with colour only while the changed voice is really going out. White or black means your real voice, red means your mic is muted.
- "Problem. Your mic is muted" means the voice changer stopped working and the other person hears nothing. Tap **Try again** or **Use my real voice**.
- Younger, Older and Soft stay close to your own voice. All other human voices learn your usual pitch in the first second of speech and adjust to it. If one sounds wrong, move Pitch first, then Tone, and save it.

**After the phone restarts, Voxilume starts its engine by itself as soon as there is Wi-Fi.** On a Wi-Fi that is new to it, Android asks you first; tick "Always allow on this network". On some Android versions you have to turn on Wireless debugging yourself. Until then your real voice is used, and the app says what it waits for.

Use it for fun and for your own privacy. Do not use it to deceive anybody or to pose as a real person; that can be a crime.

## Limits

- Normal SIM calls are not supported yet.
- The changed voice arrives about 0.14 seconds later than your real voice, on top of the call's own delay.
- At the start of a call your real voice can be heard for a moment, until the app has taken over: up to 0.3 seconds in tests. If the changed voice breaks in a call, the same can happen for up to about 2 seconds before the mic is muted.
- Voice messages keep your real voice: only calls are changed.
- When you tap Speaker in a call, there is about a second of silence.
- A second, cloned WhatsApp is not covered.
- Developer options have to stay on. When you turn them off, Android ends the voice engine, and your real voice is used.
- Some banking apps refuse to run while developer options are on. Turn those off for banking and on again afterwards; Voxilume then starts its engine again.
- The pop-up cannot be shown over the lock screen; Android does not allow that. Use the notification there.
- While the pop-up is allowed, a quiet notification stays, because Android closes apps that wait for a call without one.
- An update of Android or of a calling app can break it. The app is built to notice that and say so.

## Security and privacy

| What you get | How it is done | Where |
|---|---|---|
| Your voice goes only into your call | No server, account, ads, analytics or crash reports. The app has Android's internet permission, because Android asks for it for any connection, even inside the phone. The only connection in the code goes to 127.0.0.1, the phone itself. To find the right port, it asks for the name of the debugging service on the Wi-Fi. | `phone/Adb.kt`, `phone/Debugging.kt` |
| Nothing is saved | Calls are changed in memory in pieces of 10 ms. The 5-second test recording lives in memory and is gone when you leave the app, when a call starts, or when the app ends for any reason. | `engine/Pump.kt`, `engine/Preview.kt` |
| Muted if something breaks | If the calling app stops hearing the changed voice, a new route is started before the old one closes. If two tries fail, which takes about 2 seconds, the mic is muted; if the engine dies, it is muted at once. It stays muted until the changed voice is back, the call ends, or you ask for your real voice. | `engine/CallLogic.kt`, `control/MicGuard.kt` |
| It never claims more than it knows | "Changed voice" is shown only after checking in Android's own list of audio links that the calling app really hears our sound. | `engine/Links.kt` |
| Only the apps you choose | The route is made for the user ids of those apps, and exists only during a call with the switch on. At the start of any call the mic is opened until the engine sees which app is calling; for an app you did not choose it is closed again and the sound is thrown away. | `engine/Route.kt` |
| No other app can use the engine | It checks the caller of every request: only Voxilume may use it. The app in turn takes an engine only from the shell. | `engine/EngineService.kt`, `control/EngineDoor.kt` |
| You are asked first | The second welcome screen says what the mic is used for. Nothing starts before "I agree" and before you have typed the pairing code. | `ui/WelcomeScreen.kt`, `control/Setup.kt` |
| The key stays in the phone | The key for the pairing is made in Android's key store, and nobody can take it out. | `phone/Debugging.kt` |
| Wireless debugging is off again | It is on only for the seconds in which Voxilume needs it, unless you had it on yourself. USB debugging stays on, because Android would end the engine without it. A new computer still has to ask you before it can connect, but one you have allowed is no longer forgotten after 7 days. | `phone/Debugging.kt` |
| Few permissions | Notifications, foreground service, audio settings, vibration, showing the pop-up, start after boot, network (see above), and switching the debugging settings, which you give by pairing. The app itself does not ask for the mic; the engine uses it with the rights of the shell. | `AndroidManifest.xml` |
| Nothing stays behind | After an uninstall the engine notices within about a minute that its app is gone, and ends. | `engine/EngineProcess.kt` |
| No copy in a cloud backup | Android backup is off for this app. | `AndroidManifest.xml` |
| Real updates only | Every release is signed with one private key, kept outside the project. Android refuses an update signed by anyone else. | `app/build.gradle.kts` |

**What you should know about the extra rights.** Android lets no normal app change a call. By pairing, you give Voxilume the rights of a computer that is connected for USB debugging. That is more than a normal app has: it includes the mic, other apps' settings and the internet. What Voxilume does with it is in `app/src/main/java/app/voxilume/engine`, and there is no network code in there. Install Voxilume only from your own build or from Google Play. To take the rights back, uninstall Voxilume. USB debugging and "Disable adb authorization timeout" then stay as they are until you change them in the developer options.

**Never install a new version during a call.** All parts restart, and your real voice goes out for some seconds.

## How it works

```
         your mic
            |
+-----------v------------------------------------------+
|  Engine: own process with the rights of the shell    |
|                                                      |
|  Denoiser > Leveler > PitchShifter > Effects > Route |
|                                                  |   |
|  CallLogic decides: take, hand over, release, mute   |
+-----^--------------------------------------------|---+
      | settings in, state out (AIDL)              |
+-----v------------------------+       +-----------v----------+
|  App process                 |       |  WhatsApp, Telegram  |
|  Controller, MicGuard        |       |  hear the route in   |
|  pop-up, tile, screens       |       |  place of the mic    |
+------------------------------+       +----------------------+
```

**Two processes.** The app shows the screens and keeps the settings. The engine does the audio. If Android closes the app, the call goes on. If the engine dies, the app mutes the mic, and a new engine is there after about a second.

**The start.** Only the phone's debugging shell may do what the engine does. So Voxilume does what a computer does with `adb`, but from inside the phone:

1. You pair it once with the phone's Wireless debugging. The code proves both sides to each other (SPAKE2), and the phone stores Voxilume's public key.
2. To start the engine, Voxilume turns Wireless debugging on, connects to 127.0.0.1 with that key (TLS 1.3), runs one command and turns it off again. This takes a few seconds.
3. The engine hands its connection to the app. It finds the app again when that restarts, replaces itself after an update, and ends when the app is uninstalled.
4. The phone would forget the pairing after 7 days. So Voxilume turns on Android's own "Disable adb authorization timeout" when it is paired. This holds for every computer you have allowed, too.

**The route.** Android has an internal feature that feeds an app sound in place of its mic (`AudioPolicy` with an injected `AudioMix`). It is not open to normal apps, but the shell user may use it. The engine makes a route for the user ids of the chosen apps, at 16 kHz with a 40 ms buffer, and plays the changed voice into it.

**A call, step by step**

1. The phone enters call mode. If the switch is on, the engine takes the route and opens the mic.
2. Every 20 ms it checks which app records and whether that app hears our route. Only then does the screen say "Changed voice".
3. If the app hears anything else, a new route is started *before* the old one is closed (a handover). After two failed repairs the engine mutes the mic, and the app vibrates and asks you what to do.
4. When you switch off or the call ends, the route is released. The calling app has the real mic again, with no added delay.

**The voice chain** works on blocks of 10 ms and adds 25 ms of delay.

| Step | What it does |
|---|---|
| Rumble filter | Removes everything below 60 Hz |
| Denoiser | Learns the room noise in pauses and takes it away |
| Leveler | Brings quiet speech to a steady call volume, and leaves pauses quiet |
| PitchShifter | Cuts the voice at each beat of the vocal cords and lays the pieces down again (PSOLA). Closer together is higher; squeezed pieces sound like a smaller throat. Pitch and tone are separate, which keeps a voice human and not like a cartoon. Also does Liveliness (how much the pitch moves) and Tremble. |
| Effects | Clearer consonants, robot, brightness, breath, radio, volume, and a limiter that prevents clipping |

**Voices that fit everyone.** A fixed step makes a "Woman" out of one speaker and a cartoon out of the next. So a voice can have an *aim*, a natural pitch in Hz. The shifter follows the speaker's usual pitch and works out the step itself; the tone follows at 30 percent, which is about how throats differ between men and women. Tested with computer-made speakers: a man at 92 Hz and a woman at 182 Hz came out as "Man" at 110 and 111 Hz.

A voice is ten numbers (`voice/VoiceSettings.kt`). A new built-in voice is one line in `BUILT_IN`.

## Technology

| Part | Choice | Why |
|---|---|---|
| Language | Kotlin 2.5 | Android's main language. Fast enough for the audio too: 10 seconds of speech take 0.07 seconds on the PC |
| Screens | Jetpack Compose, Material 3 (BOM 2026.09), styled after shadcn/ui | Native, light and dark, screen reader support |
| Font | Geist, SIL Open Font License | Clean and small; licence shown in the app, from `assets/licences` |
| Extra rights | Android's own Wireless debugging; the `adb` protocol and SPAKE2 in about 300 lines of Kotlin | No root, no helper app. The usual library for it has a part under the LGPL |
| Between the processes | AIDL (Binder) | Android's own way; every request carries the caller's identity |
| Audio | `AudioRecord`, `AudioTrack`, `AudioPolicy` | No audio library, no C++ |
| Pop-up | An overlay window with the same Compose parts as the screens | One look, no second set of controls |
| Settings | `SharedPreferences` | One short text; a database would be too much |
| Build | Gradle 9.6, Android Gradle Plugin 9.4.1, compileSdk 37, targetSdk 36, minSdk 33 | |
| Tests | JUnit 4, on the PC | The voice, the call rules, muting and settings are plain Kotlin |

The release is not shrunk or obfuscated, because the engine is started by its class name from another process.

## Project layout

```
app/src/main/java/app/voxilume/
  voice/     the sound: settings, built-in voices, the chain. Plain Kotlin, no Android.
  engine/    runs in its own process with shell rights: start, call rules, route, mic, checks
  phone/     pairing and talking to the phone's own debugging service
  control/   the app side: settings, link to the engine, muting, notification, tile, setup steps
  ui/        screens (welcome, home, settings, apps, privacy, licences) and the pop-up
app/src/main/aidl/       the interface between the two processes
app/src/debug/           FakeCall, a pretend calling app for tests (never in the release)
app/src/test/            tests that run on the PC
docs/play/               privacy policy, store texts and pictures
AGENTS.md                rules for branches, commits and pull requests
```

## Build and test

Run from Git Bash. `build.sh` keeps tools and caches on drive D: and refuses to start when the PC is low on memory.

```
./build.sh :app:testDebugUnitTest :app:lintDebug     tests and checks
./build.sh :app:assembleRelease                      signed APK in app/build/outputs/apk/release
./build.sh :app:bundleRelease                        signed bundle for Google Play in app/build/outputs/bundle/release
```

To publish a version: merge `dev` into `main`, build the release from `main`, and attach the file to a GitHub release with the tag `v` + version. Name the file `Voxilume.apk`; the download links depend on that name.

The signing key is not part of the project (`app/build.gradle.kts` says where it is looked for). Without it, only test builds are possible.

Test on the phone without calling anyone (debug build only): choose "Voxilume" itself in the app list, then

```
adb shell pm grant app.voxilume android.permission.RECORD_AUDIO
adb shell am start -n app.voxilume/.FakeCall --ei seconds 30 --ei speaker 5
adb logcat -s FakeCall VoiceEngine Voice
```

`input=25` means the pretend call hears the changed voice, `input=15` means the real mic.

## Why there is no iPhone version

An iPhone does not allow it. Apple's own way to add sound to a call ([`MicrophoneInjectionMode`](https://developer.apple.com/documentation/avfaudio/avaudiosession/microphoneinjectionmode), iOS 18.2) plays speech *along with* the mic. The other person would still hear the real voice, and muting the mic mutes the added sound too. There is no counterpart to Android's debugging shell.

So the app is native Android and not built with a cross-platform tool: everything that matters here works only on Android. The `voice` package is plain Kotlin, so an iPhone app that changes *recordings* could reuse it through Kotlin Multiplatform. Building that needs a Mac and an Apple developer account.

## Contributing

Work happens on a branch made from `dev`, and comes back as a pull request to `dev`. The rules are in [AGENTS.md](AGENTS.md).
