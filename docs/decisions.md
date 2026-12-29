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
