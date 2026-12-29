# Voxilume

An Android app that changes your voice live during calls in WhatsApp, Telegram, Instagram, Snapchat and other apps you choose. No internet permission, no account, no ads.

The name joins *vox*, Latin for voice, and *lume*, light: the voice comes in plain and leaves in colour, as in the icon.

Needs Android 13 or newer (64-bit) and the free helper app [Shizuku](https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api). It does not need root.

Version 1.3.0. It installs from an APK file.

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

1. Install the app from a PC: `adb install app-release.apk`
2. Open **Voxilume**, read the two welcome screens and tap **I agree**, then follow the steps it shows: install Shizuku, start it, allow Voxilume in it, allow notifications, allow the pop-up, allow use in the background.
3. Some phones have their own battery settings on top: choose "No restrictions" there for Voxilume and Shizuku, and allow both to start by themselves (autostart).
4. Tap the gear, then **Change my voice in**, and choose your apps.
5. Add the tile: pull down Quick Settings, tap edit, drag "Voxilume" up.

## Use it

- Find your voice first: tap **Speak for 5 seconds**, say a sentence, then tap voices and move sliders until you like what you hear. After a few quiet repeats it stops; the next change starts it again.
- Pick a voice, turn on **Change my voice**, and make a call. Or make the call first and use the pop-up.
- The pop-up button is filled with colour only while the changed voice is really going out. White or black means your real voice, red means your mic is muted.
- "Problem. Your mic is muted" means the voice changer stopped working and the other person hears nothing. Tap **Try again** or **Use my real voice**.
- Younger, Older and Soft stay close to your own voice. All other human voices learn your usual pitch in the first second of speech and adjust to it. If one sounds wrong, move Pitch first, then Tone, and save it.

**After the phone restarts, start Shizuku again.** Until then your real voice is used, and the app says "Setup needed".

Use it for fun and for your own privacy. Do not use it to deceive anybody or to pose as a real person; that can be a crime.

## Limits

- Normal SIM calls are not supported yet.
- The changed voice arrives about 0.14 seconds later than your real voice, on top of the call's own delay.
- At the start of a call your real voice can be heard for a moment, until the app has taken over: up to 0.3 seconds in tests. If the changed voice breaks in a call, the same can happen for up to about 2 seconds before the mic is muted.
- Voice messages keep your real voice: only calls are changed.
- When you tap Speaker in a call, there is about a second of silence.
- A second, cloned WhatsApp is not covered.
- Some banking apps refuse to run while developer options are on. Turn those off for banking, then start Shizuku again.
- The pop-up cannot be shown over the lock screen; Android does not allow that. Use the notification there.
- While the pop-up is allowed, a quiet notification stays, because Android closes apps that wait for a call without one.
- An update of Android or of a calling app can break it. The app is built to notice that and say so.

## Security and privacy

| What you get | How it is done | Where |
|---|---|---|
| Your voice goes only into your call | The app has no internet permission, and there is no network code in any part of it. No account, ads, analytics or crash reports. | `AndroidManifest.xml` |
| Nothing is saved | Calls are changed in memory in pieces of 10 ms. The 5-second test recording lives in memory and is gone when you leave the app, when a call starts, or when the app ends for any reason. | `engine/Pump.kt`, `engine/Preview.kt` |
| Muted if something breaks | If the calling app stops hearing the changed voice, a new route is started before the old one closes. If two tries fail, which takes about 2 seconds, the mic is muted; if the engine dies, it is muted at once. It stays muted until the changed voice is back, the call ends, or you ask for your real voice. | `engine/CallLogic.kt`, `control/MicGuard.kt` |
| It never claims more than it knows | "Changed voice" is shown only after checking in Android's own list of audio links that the calling app really hears our sound. | `engine/Links.kt` |
| Only the apps you choose | The route is made for the user ids of those apps, and exists only during a call with the switch on. At the start of any call the mic is opened until the engine sees which app is calling; for an app you did not choose it is closed again and the sound is thrown away. | `engine/Route.kt` |
| No other app can use the engine | It checks the caller of every request: only Voxilume may use it, and only Shizuku may end it. | `engine/EngineService.kt` |
| You are asked first | The second welcome screen says what the mic is used for. Nothing starts before "I agree" and your OK in Shizuku. | `ui/WelcomeScreen.kt`, `control/Setup.kt` |
| Few permissions | Notifications, foreground service, audio settings, vibration, showing the pop-up, start after boot. The app itself does not ask for the mic; the engine uses it through Shizuku. | `AndroidManifest.xml` |
| Nothing stays behind | After an uninstall the engine notices within about a minute that its app is gone, and ends. | `engine/EngineService.kt` |
| No copy in a cloud backup | Android backup is off for this app. | `AndroidManifest.xml` |
| Real updates only | Every release is signed with one private key, kept outside the project. Android refuses an update signed by anyone else. | `app/build.gradle.kts` |

**What you should know about Shizuku.** Android lets no normal app change a call. Shizuku starts a small part of Voxilume with the rights of a USB debugging connection. That part can do more than a normal app, including using the mic and the internet, so the app's missing internet permission does not bind it. It contains no network code, and you can check that in `app/src/main/java/app/voxilume/engine`. Allow only apps you trust in Shizuku, and install Voxilume only from your own build or from Google Play.

**Never install a new version during a call.** All parts restart, and your real voice goes out for some seconds.

## How it works

```
         your mic
            |
+-----------v------------------------------------------+
|  Engine: own process with shell rights (Shizuku)     |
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

**Two processes.** The app shows the screens and keeps the settings. The engine does the audio. If Android closes the app, the call goes on. If the engine dies, the app mutes the mic and starts a new one.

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
| Effects | Robot, brightness, breath, radio, volume, and a limiter that prevents clipping |

**Voices that fit everyone.** A fixed step makes a "Woman" out of one speaker and a cartoon out of the next. So a voice can have an *aim*, a natural pitch in Hz. The shifter follows the speaker's usual pitch and works out the step itself; the tone follows at 30 percent, which is about how throats differ between men and women. Tested with computer-made speakers: a man at 92 Hz and a woman at 182 Hz came out as "Man" at 110 and 111 Hz.

A voice is ten numbers (`voice/VoiceSettings.kt`). A new built-in voice is one line in `BUILT_IN`.

## Technology

| Part | Choice | Why |
|---|---|---|
| Language | Kotlin 2.5 | Android's main language. Fast enough for the audio too: 10 seconds of speech take 0.07 seconds on the PC |
| Screens | Jetpack Compose, Material 3 (BOM 2026.09), styled after shadcn/ui | Native, light and dark, screen reader support |
| Font | Geist, SIL Open Font License | Clean and small; licence shown in the app, from `assets/licences` |
| Extra rights | Shizuku API 13.1.5 | No root needed |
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
  engine/    runs in the Shizuku process: call rules, route, mic, checks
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

The signing key is not part of the project (`app/build.gradle.kts` says where it is looked for). Without it, only test builds are possible.

Test on the phone without calling anyone (debug build only): choose "Voxilume" itself in the app list, then

```
adb shell pm grant app.voxilume android.permission.RECORD_AUDIO
adb shell am start -n app.voxilume/.FakeCall --ei seconds 30 --ei speaker 5
adb logcat -s FakeCall VoiceEngine Voice
```

`input=25` means the pretend call hears the changed voice, `input=15` means the real mic.

## Why there is no iPhone version

An iPhone does not allow it. Apple's own way to add sound to a call ([`MicrophoneInjectionMode`](https://developer.apple.com/documentation/avfaudio/avaudiosession/microphoneinjectionmode), iOS 18.2) plays speech *along with* the mic. The other person would still hear the real voice, and muting the mic mutes the added sound too. There is no counterpart to Shizuku.

So the app is native Android and not built with a cross-platform tool: everything that matters here works only on Android. The `voice` package is plain Kotlin, so an iPhone app that changes *recordings* could reuse it through Kotlin Multiplatform. Building that needs a Mac and an Apple developer account.

## Contributing

Work happens on a branch made from `dev`, and comes back as a pull request to `dev`. The rules are in [AGENTS.md](AGENTS.md).
