# Heads Up: design for version 1

Date: 2026-12-29
Status: waiting for approval

"Heads Up" is a working name, taken from the wake phrase.

## What it is and why

A free, hands-free voice assistant for Android. You say "heads up", then a command, and the phone does it straight away. It exists because Google Assistant can do some of this but not well enough, and because paid AI services cost too much.

## Goals

- Works without touching the phone.
- Costs nothing to run.
- Works offline.
- Uses as little battery as an ordinary app can.

## Not in version 1

- Online AI, or any understanding of free-form requests.
- Tapping buttons or typing inside other apps.
- Waking the phone while the screen is off or locked.
- Publishing on Google Play.

## What would make it a failure

- It costs money to use.
- It sends voice or screen content anywhere.
- It drains the battery so much that it gets turned off.

## How it behaves

1. Open the app once, allow the microphone, notifications and Accessibility access, then press Start.
2. A notification shows that it is listening. The notification has a Stop button.
3. Say "heads up". The phone plays a short sound.
4. Say a command within 5 seconds.
5. The phone does it, then waits for "heads up" again.

If the command is not recognised, the phone plays a different sound and does nothing.

## Commands

| Say | Result |
|---|---|
| screenshot | Takes a screenshot |
| open [app name] | Opens that app |
| wrong app | Shows the choices again after the wrong app opened |
| go back | Same as the Back button |
| go home | Same as the Home button |
| scroll down | Scrolls the screen down |
| scroll up | Scrolls the screen up |

## Finding the right app

1. Heads Up reads the list of every app that has an icon in the app drawer. This includes built-in apps people open, such as Camera, and leaves out hidden system parts. The list updates when an app is installed or removed.
2. After "open", it first checks the names it has already learned.
3. If there is no learned name, it compares the sound of the heard words with every app name. For example, "tick tock" sounds like TikTok.
4. One clear winner opens straight away.
5. If it is not sure, it shows the 3 closest apps:

       I heard: "cap cut"
       1. CapCut
       2. Capital
       3. Cup Cute
       Other...        None

6. Say "one", "two", "three" or "none", or tap. "Other" opens the full app list, by touch.
7. The pick is saved: the next time it hears those words, it opens that app straight away.

If the wrong app opens, say "heads up", then "wrong app". The 3 choices appear, and the new pick replaces the old one.

The app has a "Learned names" page where any entry can be deleted. Learned names stay on the phone.

Learning means remembering "these words open this app". It does not retrain the speech model.

## Saving battery

Google Assistant can use a special low-power listening system in the phone. Ordinary apps cannot rely on having access to it, so this app uses three savings instead:

1. **Screen off means microphone off.** The commands need an unlocked phone anyway.
2. **Silence is skipped.** A cheap loudness check runs first. Speech recognition runs only when there is sound.
3. **Small word list.** While waiting, it listens only for "heads up". The command list loads after that.

Battery use will be measured on a real phone before release.

## Sharing the microphone

Other apps always come first.

1. When another app starts recording, or a call starts, Heads Up stops listening and releases the microphone.
2. The notification changes to "Paused: another app is using the microphone".
3. When the other app finishes, Heads Up starts listening again by itself.

Voice commands do not work during calls, voice messages or video recording.

## Approaches considered

| Way | Trade-off | Decision |
|---|---|---|
| Fixed commands, offline | Fast, free, private. Understands only listed commands. | Picked |
| Small AI on the phone | Freer speech, but slow and heavy. | Not now |
| Online AI with a free tier | Smartest, but limits can change and screen text leaves the phone. | Not now |

## How it is made

- Language: Kotlin.
- Speech: Vosk with its small English model (about 40 MB), kept inside the app.
- Actions: Android Accessibility Service.
- Listening: a foreground service with a visible notification.
- Android version: 10 or newer. On Android 9, one listening app blocks the microphone for every other app.
- The app does not request the internet permission.
- Code, automatic APK builds and downloads: a public GitHub project.

## Known risks

- "Heads up" is an everyday phrase, so it may wake by accident. Nothing happens unless a listed command follows within 5 seconds.
- The speech model may hear a strange name differently each time. Each version may need its own pick.
- App names not written in English letters cannot be matched by sound. Use "Other" once to teach them.
- How sure it must be before opening an app without asking needs adjusting on a real phone.
- Loudness checking may miss a very quiet voice. The level needs adjusting on a real phone.
- Some phone brands stop background apps. The user may need to turn off battery restrictions for this app.
- Android may require an extra "allow restricted settings" step because the app is installed from outside Google Play.
- On Android 12 or newer, the green microphone dot stays visible while Heads Up is listening. Android controls this and the app cannot hide it.
- Some apps block screenshots. This app does not bypass that.

## Finished when

- Each command works 9 times out of 10 in a quiet room.
- One hour of normal talk nearby triggers no unwanted action.
- After a pick is saved, hearing the same words opens that app without asking.
- "Wrong app" fixes a bad match, and the fix is remembered.
- The microphone is off when the screen is off.
- A call, a voice message and a video recording all have normal sound while Heads Up is running, and listening resumes after each one.
- The APK installs from the GitHub Releases page.
