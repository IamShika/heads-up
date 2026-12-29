# Heads Up

[![Download the latest version](https://img.shields.io/github/v/release/IamShika/heads-up?include_prereleases&label=LATEST&style=for-the-badge&color=FF9500&logo=android&logoColor=white)](https://github.com/IamShika/heads-up/releases)
[![Download the stable version](https://img.shields.io/github/v/release/IamShika/heads-up?label=STABLE&style=for-the-badge&color=34C759&logo=android&logoColor=white)](https://github.com/IamShika/heads-up/releases/latest/download/HeadsUp.apk)


**STABLE** downloads the app directly. **LATEST** opens the list of all versions, newest first, including test versions.

A free, offline voice assistant for Android 10 and newer. Say "heads up", wait for the orange dot and the beep (or a buzz when the phone is silent), then say a command.

| Say | Result |
|---|---|
| screenshot | Takes a screenshot |
| open [app name] | Opens the app, or shows the 3 closest names |
| pop [app name] | Opens the app in a floating window, on phones that have them |
| wifi, bluetooth, flash | Switches it. Add "on" or "off" to choose |
| mute, unmute | Silences ringing, notifications and media, and brings the old volumes back. Alarms still ring |
| timer stop | Silences a ringing timer. For a running one, opens the clock's timer page |
| lock | Locks the screen |
| cursor | Starts the head cursor |
| go back, go home | Same as the Back and Home buttons. "Back" and "home" alone work too |
| set timer for five minutes | Starts a timer in the phone's clock app, up to 24 hours |
| scroll down, scroll up | Swipes the screen and starts scroll mode |
| double tap | Taps the middle of the screen twice |
| wrong app | Shows the choices again after the wrong app opened |

Each choice shows its icon and package name. Say "one", "two", "three" or "none", or tap. The app remembers your pick.

In scroll mode you do not need "heads up". Keep saying "scroll down", "scroll up" or "double tap".
Say "stop" to end it, or "heads up" for another command. It also ends when the phone locks or another app needs the microphone.

## Your own commands

Press **Add or change commands** in the app.

- **Change a command:** give any built-in command another name and other words.
- **Add your own:** choose the words and one or more actions, which run one after another. Actions are for example: open an app,
  tap a place on the screen, play or pause, volume, brightness, Do Not Disturb, notifications, recent apps, or wait one second.
- **Say it:** speak the words, and the app writes down what it hears. This helps with names and accents.

The speech model knows about 150,000 English words. The app tells you if it cannot hear a word.
Some actions need one more permission. Android asks for it on its own page.
Answering and ending calls is not possible, because the app does not listen during calls.

**Wi-Fi and Bluetooth:** Android does not let apps switch these. Heads Up opens the settings page, presses the switch and goes back.
If it does not find the switch, the page stays open for you.

## Simple look

At the bottom of the first page, **Simple look** makes everything flat and still, to save battery.

## Head cursor

Allow the camera in the app once. Say "heads up", then "cursor". The first time, point your nose at each of the 5 dots.
A green ring fills while you hold still, and afterwards you can touch each dot to check. The cursor snaps to buttons and icons.
Move it with your head and say: click, double tap, up, down, slower, faster, go back, go home, reset, calibrate or exit.
The cursor moves like a mouse: slow head moves are for aiming, quick ones for travelling. "Reset" puts it in the middle.
"Click" hits the place where the cursor was just before you spoke.
The camera is on only while the cursor is on. No picture is saved. After 30 seconds without a face, the cursor turns off.

## Bank apps

Banks do not trust apps with Accessibility access. When a bank app opens, Heads Up gives that access back and is really off.
It knows banks by name; change the list under **Choose bank apps**.

To turn it on again, hold both volume keys for 3 seconds. Set this up once under Accessibility settings, Heads Up, shortcut.
Without the shortcut, tap the Heads Up notification. Android does not let an app turn itself on again.

## Install

1. On your phone, press **STABLE** above. Open the downloaded file and allow installing from that source.
2. Open Heads Up and press **Allow microphone and notifications**.
3. Press **Open Accessibility settings**, find Heads Up and turn it on.
   If the switch is grey, tap it once and close the message. Then open **App settings** in Heads Up, tap the three dots,
   and choose **Allow restricted settings**. Then come back and turn the switch on.
4. Go back to Heads Up and press **Start**.

After the phone restarts, open Heads Up and press Start again. Android does not let an app turn on the microphone by itself.

## Privacy

- The app has no internet permission, so it cannot send anything.
- Sound is never saved.
- Accessibility access is used to take screenshots, press Back and Home, swipe, tap, open apps and draw the choices. It sees which app is open, to turn itself off for bank apps.
- For "wifi" and "bluetooth", it looks for the switch on the settings page it has just opened, and presses it.
- While the head cursor is on, it looks for buttons on the screen so the cursor can snap to them. It uses only where they are, not what they say, and keeps nothing.

## Limits

- It rests while the phone is locked, during calls, and while another app uses the microphone.
- "Head up" in normal talk can wake it. Nothing happens without a command.
- App names not written in English letters need **Other app** once.


## Speech test results

Measured with 5 computer-made voices, not real people, on 2026-12-29:

- "Heads up": heard 5 of 5 times.
- Fixed commands: 34 of 35 times.
- 15 well-known app names: 74 of 75 times.
- Shopee, Lazada and Roblox: not known to the speech model, so they need a pick.
- Learned names said again at a different speed: 141 of 160 times.

## Build

Needs JDK 17 or newer, Gradle 8.13 or newer and the Android SDK.

    tools/get_model.sh
    gradle testDebugUnitTest assembleRelease

Speech recognition: [Vosk](https://alphacephei.com/vosk/), Apache 2.0. Face tracking: [MediaPipe](https://github.com/google-ai-edge/mediapipe), Apache 2.0, without its usage reporting. [JNA](https://github.com/java-native-access/jna), Apache 2.0 or LGPL 2.1.

## License

[MIT](LICENSE). The libraries and models listed above keep their own licenses.
