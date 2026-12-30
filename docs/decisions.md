# Decisions made while building

- build ActionService with instance and perform in Task 4, fill in behaviour in Task 5 — Task 4 cannot compile otherwise — cost if wrong: none, same final code.
- review skill runs after each function — user asked for it — cost: more usage.
- plugin portal listed before Maven Central — Central rate-limits this shared address — cost if wrong: none, same artifacts
- AppEntry.packageName became AppEntry.component — two drawer icons can share a package — cost if wrong: a learned name is asked again if an app update renames its screen
- commands are heard with a word list of commands, app names and learned words; the full vocabulary is used only for the part after "open" when the name is unknown — full vocabulary alone misheard "go home", "wrong app" and "open" — cost if wrong: strange names need one more second
- no decoy phrases for "heads up" — a decoy missed the real phrase in 2 of 5 voices — cost if wrong: more accidental wakes, which do nothing without a command
- learned names go into the word list; measured 141 of 160 repeats found at changed speaking speeds, against 116 without — cost if wrong: the user picks again
- no rule for a known name at the end of mixed words — 7 more hits but 2 more wrong apps opened — cost if wrong: a few extra picks
- chooseApp shows the panel when learned words are also another app's real name — otherwise teaching "camera" for Canva hides Camera — cost if wrong: one extra pick each time
- test-only libraries vosk, jna, org.json — they run the real model in tests and are not in the APK — cost if wrong: none for users
- scroll always uses a swipe, never screen content — the app then does not need permission to read the screen at all — cost if wrong: a swipe can move a map or slider under the finger
- added ChoicePanel.kt and Phone.kt — keeps drawing and app lists out of ActionService — cost if wrong: none
- minor findings 5 to 9 were fixed too — a beginner would see "on" while the app cannot hear yet — cost if wrong: none
- A pick between two apps with the same name is final; it asks again only when the words are another app's real name and not the learned app's own.
- Scroll mode has no time limit, as the user asked. Only complete phrases count, so other talk does not scroll.
- Colors follow the wallpaper on Android 12 and newer, with a fixed blue set for older phones.
- No "Listening" bubble, because it blocked the view. A beep says "go ahead", or a buzz when the phone is silent.
- Robolectric was added for tests only. Version 0.3 passed width and height where Android expects window type and options, and nothing here checked the window itself.
- Timers run in the phone's clock app. A timer sentence with any unclear word is refused, never guessed.
- "Go back" needed very clear speech on a real phone, so "back" and "home" alone work too. "Last heard" on the main screen shows what went wrong.
- The head moves the cursor, not the eyes: steadier with a hand-held phone. The voice clicks.
- "Click" uses the place from 1.2 seconds ago. Marking the start of speech failed with background noise.
- Heads Up gives up its Accessibility access when a bank app opens, because pausing was not enough. It does not hide from banks.
- MediaPipe is used without Google's usage reporting. CCTDestination.kt is a stand-in that sends nothing.
- "Timer stop" cannot cancel a running timer directly, because Android offers no such request.
- The cursor snaps to buttons. That needs screen content access, which earlier versions did without. Only positions are used, only while the cursor is on.
- A real Android mouse needs a permission that only system apps get.
- Floating windows on OPPO, OnePlus and realme use window mode 100. Other phones get the standard mode 5.
- The cursor follows how the head moves, not where it points. Pointing directly was too fast and every sway moved it.
- 1.0-b is a space theme, as the user asked: always dark, with the planet and buttons in the wallpaper color. The light look is gone.
- The planet is drawn by a shader (res/raw/orb.agsl) on Android 13 and newer. Older phones, and phones that refuse the shader, get plain gradients.
- Space moves only while the app is open. Slow drifting draws 30 pictures a second, scrolling as many as the screen can. It gets one loudness number from the microphone, never the sound.
- The first setup can be skipped and shown again. It ends when "heads up" was really heard, because that proves everything works.
- Sections stand on dark glass, because words on a bright planet could not be read.
- The dot over other apps is a tiny sun of 40 dp. The bubble stays plain, because scroll mode can last long and an animation would cost battery all that time.
- The app picker opens with its own circle effect. Android's circular reveal stayed stuck on the long app list in a test.
- Wi-Fi and Bluetooth are switched on the phone's settings page, because Android ignores apps that try it directly. It presses only the first switch, only on a settings page, and only if it shows the state the phone has.
- "Mute" leaves alarms alone. Muting twice keeps the first volumes.
- "Wifi", "bluetooth" and "unmute" have stand-in spellings, because the speech model writes them differently. Measured with 24 computer voices each.
- Built-in commands keep their action. Only their name and words can change, so nothing can be broken for good.
- Own commands save short ids for actions, so new versions can still read them. Unknown ids are skipped.
- Left out: mute the microphone (the app could not hear "unmute"), answer and end calls (it does not listen during calls), and actions that need root.
- The word list is read from the speech model itself, so it always fits.
- 1.1.1: every "heads up" is checked a second time, with similar words to choose from. The first listener knows one phrase only, so it
  bent "what's", "os" and even "heads" into it. It is refused if a similar word is certain, or if nothing sounds like "heads" or "up".
  Measured on 343 false wakes: 84% fewer, and none left for what's, os, birds, house and words. Of 216 real ones, partly with
  heavy noise, 94% still work. A stricter rule removed a few more false wakes, but lost up to a third of the real ones in noise.
- 1.1.2: the check of 1.1.1 refused the user's own voice too often. Now the sound is brought to an even volume first, for waking and for
  commands, and "head up", "hats up", "has up", "that's up" and "as up" count too, because that is how the model writes some voices.
  Measured on 70 new voices and pronunciations, 1.1 / 1.1.1 / 1.1.2: normal 55 / 40 / 49, quiet 28 / 24 / 56, very quiet 21 / 18 / 56.
  False wakes on 240 similar words: 45 / 8 / 15.
- The noise filter lets quieter sound through and learns steady noise faster, so a fan still does not keep the speech model busy.
- 1.1.3: tuned with 17 real calls from the user, who spoke from 0.7 to 5 meters away. The model wrote 6 of them as "it's up" or "hits up", and the
  check refused those. Now they count, but only if nothing follows, because people say "it's up to you". Heard: 11 of 17 before, 17 of 17 now.
  Everyday sentences that wake it, of 520, many of them with "up": 81 in 1.1, 23 in 1.1.2, 32 now.
  A rule that allowed nothing at all around the phrase looked best, but heard only 1 of 17 calls right after other talk.
  The recordings are private and not in this project.
- 1.1.4: Thai words woke it. เห็ด and เผ็ด sound like "head", and the last part of โทรศัพท์, คำศัพท์ and ผ้าซับ sounds like "up". One unsure "head" alone no longer
  counts, only an unsure "up" does, and the check now also knows "comes", "pass", "toss" and "does". Measured on a recording of 66 Thai and English
  sounds in 7 conditions, false wakes went from 73 to 10 of 462, all 10 from the words that end like "sap". The 17 real calls still work, and noisy ones did not get worse.
  Everyday sentences that wake it, of 520: 27, was 32.
