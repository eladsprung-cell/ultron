# Progress

Every feature in the spec, grouped by the stage that builds it.

Statuses:
- **not started**
- **working**: built and passes its automated tests, not yet checked on a phone
- **limited**: works only partly; the Notes column says why
- **tested on phone**: checked by the user on a real phone

## Stage 0 - Project, rules and first APK

| Feature | Status | Notes |
|---|---|---|
| Project structure (Kotlin, Compose, MVVM, Hilt, Room) | working | Room is added in stage 1 with the first saved data; an empty database would do nothing |
| Dark red + silver theme | working | |
| Original glowing core symbol with idle / listening / thinking / speaking / error states | working | Preview in Settings |
| Bottom navigation: Chat, Messages, Smart Hub, Lists, Settings | working | |
| "Coming in stage X" text on tabs that are not built yet | working | |
| Instant Hebrew / English switch, with RTL and LTR | tested on phone | S22, Android 16, 1.0.2, 2026-12-22. On Android 13+ the system does the switch; needs a phone check |
| Empty central action registry with unit tests | working | |
| Permissions screen: explains each permission in both languages and shows if it is on | working | Permissions of later stages are listed but not requested yet |
| Install guide for friends (Auto Blocker, restricted settings, battery, Advanced Protection) | working | In the app and in release/INSTALL.md; exact Samsung menu names need a phone check |
| GitHub Actions: signed release APK with one permanent key | working | 0.1.0 was built and signed on 2026-12-22 |
| Signing key created and backed up (user step) | working | Public certificate SHA-256: bdade1e42a61addb76c6b672d86e296bec624dd12163e53de3abd2887cb6a746. Every release must show the same one |
| Public ultron-releases repo and limited access token (user step) | working | |
| Publishing APKs to ultron-releases | working | 0.1.0 published |
| In-app check for new versions and update button | tested on phone | S22, Android 16, 1.0.2, 2026-12-22 |

## Stage 1 - Chat, cloud brain and voice

| Feature | Status | Notes |
|---|---|---|
| Chat screen: word-by-word streaming, stop, copy, retry | working | |
| Saved chat history and history search | working | |
| Mic button with core animation | working | |
| API key: paste, test, delete, encrypted with Android Keystore | working | |
| Gemini provider behind a replaceable interface | working | Tested against a local copy of the API's replies. A real key was never used here |
| Model list loaded from the API, free Flash default, retired model handling | working | |
| Clear errors: no key, wrong key, free limit, no internet | working | |
| Privacy screen: exactly what is sent | working | |
| Function calling limited to the action registry, confirmations enforced in code | working | |
| Android speech recognition (Hebrew, English, Auto-detect) | working | Needs a phone check: the phone's own speech service does the work |
| Mixed Hebrew + English speech, with tested limits reported | limited | Depends on the phone's speech service, and automatic detection needs Android 14. English words may be written in Hebrew letters. Real limits still have to be tested on the S22 |
| Stop on silence (adjustable) or "Stop" / "עצור" | limited | A shorter time always works. The phone's speech service may stop earlier than a long one |
| Text to speech in the language spoken, mixed text split by voice | working | |
| Missing Hebrew voice guidance | working | Opens the voice download screen; needs a phone check |
| Voice speed, Male / Female (only if present), Robotic effect | limited | Android does not say which voices are male or female, so they are marked only when the engine's own name says so |
| Speaking starts at the first full sentence | working | |
| Echo handling and interrupting while it speaks | limited | The microphone is closed while Ultron speaks and a tap interrupts. Interrupting by talking is experimental and off by default |
| Memory by voice: remember, recall, forget | working | |
| Memory screen: view, edit, delete | working | |
| Masculine and feminine Hebrew accepted | working | |

## Stage 2 - Phone commands, timers and lists

| Feature | Status | Notes |
|---|---|---|
| Offline command engine, cloud only when not confident | working | |
| Hebrew / English / mixed parsing: gender, prefixes, numbers, times, dates | working | |
| Fuzzy app and contact matching between languages, asks when several match | working | |
| Two commands in one sentence | working | |
| Actions and phrasings in data files, real count in the test report | working | 84 actions with 551 written phrasings, which cover 26,235 different sentences. The report is app/build/phrases.txt. |
| Tests: every phrasing reaches its action, ordinary sentences trigger nothing | working | |
| Open any installed app and system settings pages | working | |
| Navigation: home, back, switch app, notifications, quick settings, scroll | working | Needs the accessibility service. Not tried on a phone yet. |
| Lock phone and screenshot | working | Needs the accessibility service. Not tried on a phone yet. |
| Flashlight | tested on phone | S22, Android 16, 1.0.2, 2026-12-22. |
| Volume and brightness in % | limited | Volume has only as many steps as the phone. Brightness may differ a little from Samsung's own slider. |
| Silent / vibrate / normal, Do Not Disturb | working | |
| Voice recording | working | Saved in the phone's Recordings folder. Not tried on a phone yet. |
| Wi-Fi, mobile data and airplane mode: opens the right panel | limited | Android does not let apps switch these, so Ultron opens the right place. |
| Clipboard: copy, paste, select all, read | limited | Android lets Ultron read the clipboard only while it is open on the screen. Codes and passwords are never read aloud. |
| Calls, after confirming the contact | working | Emergency numbers open in the dialer, because Android does not let apps call them. Not tried on a phone yet. |
| "Where is my phone" / "איפה הטלפון" | working | |
| "What can you do?" / "מה את יודעת לעשות" from the registry | working | |
| Several named timers | working | |
| Alarms with snooze | working | |
| Stopwatch | working | |
| Reminders | tested on phone | S22, Android 16, 1.0.2, 2026-12-22. |
| Tasks, shopping list, custom lists | working | |
| Timers and alarms survive app close, screen off, battery saving and restart | working | Restart logic is tested with a fake clock. The real restart and battery saving need the phone check. |
| Exact alarm permission handling | working | |

## Stage 3 - Wake word and the glowing circle

| Feature | Status | Notes |
|---|---|---|
| Wake word engine comparison and choice | working | docs/WAKE_WORD.md |
| "Hey Ultron" / "היי אולטרון" detection, fully on the device | limited | Missed 9-18% of computer voices and woke by mistake 0.5-0.9 times an hour of speech. Not tried with real people. See docs/WAKE_WORD.md |
| Free Colab training notebook with beginner instructions | working | |
| Measured missed wakes and false wakes per hour | limited | Measured with computer voices and recorded speech. Music, TV, battery and 24 hours not measured |
| Installed phrases list and wake word model import | working | |
| Free typed phrase (experimental, only if good enough) | limited | Not added. It missed 93-100% in noise |
| Sensitivity slider and live test screen | working | |
| Microphone foreground service with Pause / Stop notification | working | |
| "Tap to wake Ultron" after a restart | working | |
| Default assistant option (VoiceInteractionService) | working | Not tried on a phone |
| Recovery from calls, other apps using the mic, Bluetooth, media, Samsung limits | limited | Built, but calls, Bluetooth and Samsung limits need a real phone |
| Only while charging, quiet hours, battery limit | working | |
| Tells the user if the system killed the service | working | |
| Glowing core over any app, with optional beep and vibration | working | |
| One-shot commands with an in-memory audio buffer | working | |
| Full-screen activity when the screen is off or locked, safe commands only | working | |

## Stage 4 - Dictation

| Feature | Status | Notes |
|---|---|---|
| Dictation into any text field, at the cursor | working | Tested with pretend text fields. Real apps need the phone check. |
| Start by voice, floating button or Quick Settings tile | working | The voice start needs the wake word (stage 3). |
| Paste fallback that restores the clipboard | working | |
| Refuses password fields and says why | working | |
| Floating bar: mic, pause, undo, delete, send, done | working | |
| Delete: tap = last word, long-press = only this session's text | working | |
| Voice editing in Hebrew and English | working | |
| Tells commands from normal text ("נקודה" cases), with tests | working | |
| "Ultron send" / "אולטרון תשלח" | working | |
| Real behaviour recorded for WhatsApp, Telegram, Samsung Messages, Chrome, Gmail, Instagram | not started | Needs the phone: nothing was measured yet. |

## Stage 5 - Notifications, messages and voice notes

| Feature | Status | Notes |
|---|---|---|
| Voice note test on the phone (built first) | limited | Built and tested on a pretend WhatsApp. The real test needs the phone. |
| "What did I miss?" / "מה פספסתי" | working | |
| Notifications: read aloud, voice reply, dismiss, allowed apps | working | |
| One-time codes and bank notifications hidden, never sent to the cloud | working | |
| One-time permission before notification text goes to the cloud | working | |
| Send in one sentence, with confirmation | working | |
| SMS sending | working | |
| WhatsApp sending: official link + Accessibility | limited | Tested with pretend screens. WhatsApp can change its screen at any time. |
| Telegram sending (TDLib or Accessibility, user chooses) | limited | Uses the official link and Accessibility. TDLib was not used: it needs its own API ID, a second login with a code, and a large library. |
| Messages tab: contact picker, type or dictate, unread badges, voice replies | working | |
| SMS history | working | |
| WhatsApp history limited to notifications and sent messages, stated in the chat | limited | WhatsApp gives other apps no history. |
| Reply through the WhatsApp notification action | working | |
| Real WhatsApp voice message with approve / again / cancel | limited | Presses WhatsApp's own microphone button. Failed on the S22 in 1.0.3, changed in 1.1.1, not tried again. |
| Voice note "saying ..." in Ultron's voice, or the user's voice as fallback | limited | Plays through the loudspeaker into the microphone. Quality must be checked on the phone. |
| Telegram voice message | limited | Same method as WhatsApp. Not yet tried on a phone. |
| Hold to record in the Messages tab | working | |
| MMS audio check, or clear refusal | working | Not offered. Ultron says so and suggests WhatsApp or Telegram. |

## Stage 6 - Control inside any app

| Feature | Status | Notes |
|---|---|---|
| Read screen, one step, safety check, act, verify loop | working | |
| Official app links preferred over tapping | working | |
| Direct commands without the cloud: tap, scroll, type, back | working | |
| "Show numbers" labels | working | |
| Multi-step tasks with the cloud AI, screenshots only if allowed | working | Tested with a pretend AI and pretend screens. No real Gemini key was used. |
| Recipes: YouTube, Spotify, Waze, Google Maps, Instagram, WhatsApp | limited | Links follow the official docs, except YouTube and Spotify search, which are not documented. Button names inside apps are from memory and need the phone check. |
| STOP button, "Stop" / "עצור", pause on touch | working | |
| Step and time limits, stops when stuck | working | |
| Blocked screens: passwords, login, banking, permission dialogs, own settings | working | |
| Confirmation before sensitive actions | working | |
| Ignores instructions found on screen, with trick-screen tests | working | |
| Request counter and polite stop at the free limit | working | |
| Screen summary | working | |
| In-app test recorder: 20 tasks, 5 times each | working | Settings > Control inside apps. No results yet: the user has to run it. |

## Stage 7 - Live info, briefing and music

| Feature | Status | Notes |
|---|---|---|
| Weather | limited | Open-Meteo. The city search was checked with the real service. The forecast was not: the build machine had no requests left that day |
| News from chosen RSS feeds | working | ynet, Jerusalem Post, BBC and own feeds. Checked with the real feeds on 2026-12-22 |
| Sports scores | limited | Opens a search. No free official live score service was found |
| USD / EUR / ILS rates and conversion | working | Bank of Israel, then Frankfurter. Checked with the real services on 2026-12-22 |
| Google / YouTube / Maps search | working | |
| Navigation with Waze or Google Maps | working | |
| Travel time | limited | Opens the route in Waze or Google Maps, which shows the time. The official time services need a payment card |
| Calendar: read, add, change, delete | working | |
| Morning Briefing / תקציר בוקר | working | |
| Translation | working | |
| Live conversation translation | working | Two people take turns. Not tried on a phone |
| Music control and what's playing | working | |
| Play a playlist by name | limited | Depends on what the music app supports |
| Source, update time and last saved result shown | working | |

## Stage 8 - Lock screen and widgets

| Feature | Status | Notes |
|---|---|---|
| Lock level for every registry action | working | |
| Notification reading on the lock screen: off / names only / full | working | Only after unlocking by default. Chosen in Settings; the first-start question is part of stage 12 |
| Android unlock screen, then the same command continues | working | Tested with a fake lock. Android's real screen was not tried |
| Dictate while locked, unlock to send | working | |
| Home screen widgets: mic, quick actions, last answer, mini chat | working | |
| Lock screen widget | limited | Allowed for the lock screen, but the phone maker decides. Not checked on One UI |
| Lock screen notification with Mic, Flashlight and Timer | working | |
| Quick Settings tile | working | |
| No private text on the lock screen by default | working | |

## Stage 9 - Smart home

| Feature | Status | Notes |
|---|---|---|
| Research table of official access routes | working | `docs/SMART_HOME.md` |
| Common smart hub interface | working | |
| Home Assistant | working | Tested against a fake server only |
| Google Home | limited | Its free access needs a cloud project with every friend as a tester. Opens its app |
| SmartThings | limited | Personal tokens last 24 hours. Home Assistant, or opens its app |
| Tuya | limited | Trial with 10 devices. Home Assistant, or opens its app |
| Switcher | limited | Boilers, plugs and Runner blinds. Breeze and the newest models: status only. Not tested with a real device |
| Matter | limited | Through Home Assistant or Google Home |
| Alexa and other brands through their own app | limited | Opens the app, and stage 6 can tap in it |
| "Add device" screen with local network search | working | Finds Home Assistant, Shelly and WLED. Switcher is found when it is switched on |
| Unknown device types still shown | working | |
| Sensors, energy, doors, vacuums, blinds, appliances, cameras | working | |
| Official sign-in, encrypted tokens, disconnect | working | |
| Smart Hub screen: rooms, real status, favourites | working | |
| Voice control in both languages, Hebrew nicknames | working | |
| Scenes with exact failure reports | working | |
| Confirmation and unlocked phone for doors, gates and alarm systems | working | |
| Local Wi-Fi control | working | Home Assistant at home, Switcher, Shelly and WLED. Not tested with real devices |
| Labelled demo mode | working | |

## Stage 10 - Full offline mode

| Feature | Status | Notes |
|---|---|---|
| Offline speech recognition: Hebrew | limited | 20.8% wrong words on 120 recordings of long sentences by real people. English words inside Hebrew are written in Hebrew letters. Steps of 1.3 seconds. Not tested on a phone |
| Offline speech recognition: English | working | 9.9% wrong words on 120 recordings by real people. Not tested on a phone |
| Model licences and credits | working | Settings > Without internet. Numbers and choices: `docs/OFFLINE.md` |
| 40-sentence comparison test | working | 20 in each language. Needs Android 13 for the phone's recognizer. The user has to read them |
| On-device language model for simple chat | limited | Gemma 4 E2B or Qwen3 0.6B. Good in English with Gemma. Hebrew is translated on the phone both ways, and that was not measured. See docs/OFFLINE.md |
| Smaller model choice, loaded only when needed | working | |
| Model downloads: size, progress, resume, file check, delete | working | The real addresses, sizes and hashes were checked on 2026-12-22. Not tried on a phone |
| Automatic cloud / local switching, shows which brain answered | working | |
| All listed features work in airplane mode | working | None of them asks for internet in the code. Not tested on a phone |
| Immediate message when something needs internet | working | |

## Stage 11 - Routines, profiles and extras

| Feature | Status | Notes |
|---|---|---|
| Routines by voice and on screen | working | |
| Triggers: time, days, charging, battery, Bluetooth, place | limited | All are built and tested without a phone. Charging and battery routines need a small permanent notification, because Android sends these events only to a running app. Places can be some minutes late and need location "all the time". |
| Routine confirmation, test button, history, on / off | working | |
| Routines cannot send, delete, buy or unlock alone | working | |
| Proactive: meetings, low battery, flights | limited | Meetings are exact. The battery is checked about once an hour. A meeting added at the last moment can be missed. |
| Find earbuds | limited | Loud sound only while they are connected. Otherwise the last time and place that Ultron saw. It cannot find earbuds in their case. |
| Profiles for several people | working | |
| Optional on-device speaker recognition | limited | Works after the wake word only. Test numbers and why real life will be worse: docs/PROFILES.md. |
| Kids Mode | limited | Limits Ultron, not the rest of the phone. No Gemini, because of Google's age rule. |
| Encrypted backup and restore, merge or replace | working | Not inside: keys, smart home, voices, chats, timers. Alarms and reminders are inside since 2.17.1, and opening a backup only adds them. |
| Send Feedback diagnostics with preview | working | |

## Stage 12 - Final check and the APK for friends

| Feature | Status | Notes |
|---|---|---|
| Spec check, line by line | working | `docs/SPEC_CHECK.md` |
| 250+ actions and 1500+ phrasings, counted honestly | working | 272 actions, 1,521 written phrases, 45,925 different sentences. Counted by `PhraseTest` |
| Safety tests | working | Automated. Not tried on a phone |
| Reliability tests, including 24 hours of wake word | limited | No permissions, no internet, wrong key and restart are tested without a phone. Calls, Bluetooth, battery saver and 24 hours of wake word need the phone |
| Language check on every screen | working | Every screen in both languages, at normal and 160% text, searched for cut-off text |
| Speed and battery measured | limited | No numbers yet: they need the phone. The app measures them and shows them in Settings > Send feedback |
| First-start setup for friends | working | 14 short steps, each can be skipped. Also in Settings > First steps |
| Version 1.0.0 release and install guide | working | `release/INSTALL.md` |
| Android developer verification options explained | working | `docs/DEVELOPER_VERIFICATION.md` |

## Stage 13 - Phone test, and fixes to version 1

| Feature | Status | Notes |
|---|---|---|
| 1.0.2: Ultron closed after every command | tested on phone | S22, Android 16, 1.0.2, 2026-12-22. Three patterns were valid in desktop Java and not in Android, so no test saw it. The tests now also run inside Android (job `android`) |
| 1.0.2: "Always on" | tested on phone | S22, Android 16, 1.0.2, 2026-12-22. The user has to choose Ultron as the phone's assistant once. Android gives no other way to reopen the microphone from the background |
| 1.0.2: follow-up questions without the wake word | working | Off until turned on. Someone talking nearby may be heard as a question |
| 1.0.2: secrets are hidden before anything goes to Gemini | limited | Finds known patterns only |
| 1.0.2: "stop listening for 30 minutes" | working | |
| 1.0.2: retry when the speech service disconnects | working | Not tried with a real disconnection |
| Comparison with similar projects | working | `docs/SIMILAR_PROJECTS.md` |
| Settings > Phone test: 30 short tests and 4 long ones, with notes, and it goes on where it stopped | tested on phone | S22, Android 16, 1.0.2, 2026-12-22. `core/phonetest/`. Every sentence to say is checked against the commands |
| Phone test: what the app checks by itself | working | Commands, crashes, storage, updates, speech, voices, permissions, screen control, wake word, assistant, Gemini key |
| Phone test: "Copy results" | tested on phone | S22, Android 16, 1.0.2, 2026-12-22. Fixed facts and the user's own notes. Shown before copying |
| The user's report, 2026-12-22 (S22, Android 16, 1.0.2) | limited | 12 work, 1 failed, 21 of 34 not tested yet. Works: update, change language, permissions, speaking English, flashlight, "Hey Ultron" with the screen on, always on, timer on a locked phone, alarm after a restart, reminder, shopping list. "A question for Gemini" was marked as working, but the user then reported that every answer failed |
| 1.0.3: Hebrew with English screens was written as English words | working | Cause: "automatic" began with the screen's language, and the phone's speech service did not switch. Now the same sound is heard again in the other language (`BothLanguages.kt`). Needs a speech service that takes sound from apps; whether this phone's does is not known yet. Dictation cannot do this and only starts with the last language |
| 1.0.3: "Gemini has a problem right now" | working | Google was reached and answered with an error, but 1.0.2 did not keep which one, so the exact cause is not proven. Now: one retry, then up to two other free models, and the reason goes in the report without the key or the question. Not tried with a real key |
| 1.0.3: the Gemini self-check asks a real question | working | Before, it only listed the models, and said "fine" while every question failed |
| Checks inside real Android on GitHub (Android 14 emulator) | working | 2026-12-22: 536 command sentences answered, every screen opened in both languages, listening again by itself after being killed, and a timer that rang after a restart before the first unlock. An emulator is not a Samsung phone |

### Phone test of 1.0.3 (S22, Android 16, 2026-12-23)

Tests first done in 1.0.2 were not repeated. "Works" is what the user reported.

| Test | Result | What was done in 1.1.1 |
|---|---|---|
| Call with a question, wake word in WhatsApp, with the screen off and locked, dictation, "Ultron send", WhatsApp message, What did I miss, YouTube search, lock screen buttons, widget, airplane mode, weather | tested on phone | |
| Wake word with music | limited | 3 of 5, at the highest sensitivity. The phone's own music is now filtered with Android's echo canceller. Effect not measured |
| Speaking Hebrew ("masha") | not tested | Failed in 1.0.2, changed in 1.0.3, not tried again since |
| Real WhatsApp voice message | limited | Failed: a button was not recognized. The exact one is not known. More names are understood, and the report now lists the missing button |
| Free control of an app | working | Failed: a request such as "open the first video" went to the chat, which could not see the screen. Now it starts a task. Not tried again on the phone |
| Stop in the middle | working | Failed: the circle in the "Hey Ultron" window could not be tapped. Not tried again on the phone |
| Gemini's free limit | working | Reported in the errors: 18 refusals in 9 minutes. The used-up model was asked first every time. Now it rests until its limit renews |

Measured by the app: wake word to listening 109 ms, command 18 ms, first word from Gemini 2.9 s, start 2.6 s (middle values). Battery of the whole phone 91% to 75% in 1.1 hours, during active testing, so it says little about the wake word alone.

## Stage 14 - Personality and conversation (1.1.0)

| Feature | Status | Notes |
|---|---|---|
| Three original personalities: serious, sarcastic, dramatic villain | working | Settings > Personality, or "be sarcastic" / "תהיה ציני". Per person. Needs a phone check |
| Own writing, voice speed and pitch, colours and core movement | working | The voice is the phone's own, only faster, slower, higher or lower |
| Works in cloud answers, phone answers and ready-made sentences | working | `core/persona/`. The plain sentence stays word for word inside the styled one. Never the same line twice in a row |
| Errors, warnings, private results, long results and confirmations stay plain | working | Tested |
| Drops the act when the user seems upset or in danger | limited | Known phrases on the phone, plus an instruction to the model. It cannot notice everything. Lasts 15 minutes |
| Slang in commands and chat | working | Fills gaps only: a sentence that is already understood is not changed |
| "Soon", "תכף", "later" in reminders | working | 5 or 10 minutes, or 2 hours. The answer always says the time |
| Curses in commands are ignored, insults get a local answer | working | Also with stars. Messages, dictation and translation keep the user's exact words |
| Android's stars over curses are turned off | limited | `EXTRA_MASK_OFFENSIVE_WORDS`, Android 13 and newer. A speech service may ignore it |
| Strong language | working | Off for a new user. Never when serious, for children, guests, on the lock screen, or in text written for someone else. The model is told never to use slurs or real threats |
| Follow-up talk: off, 5, 8 or 15 seconds | limited | 8 is the default. Now also after commands, but not after calls, music or opening an app. What does not look like a request closes it quietly, but a question from a TV can still pass |
| "And tomorrow?", "make it 10", "ומה איתו?", "cancel that" | working | Weather, calendar, timer, alarm, volume and brightness on the phone. Other topics go to Gemini with the chat so far. Deleting still asks |
| Core follows the user's voice and Ultron's voice | limited | Android does not promise loudness reports from every speech service or voice |
| Core changes with battery, charging, night and music | limited | Music: play, pause and a new song only. Android gives no beats without the microphone permission and recording the output |
| No animation when hidden or when animations are removed | working | |
| Battery cost of the core | not tested | "Measure" in the core preview compares a still and a moving core on the phone, and puts the result in the report |

## Stage 15 - Remember this, groups and pictures (1.2.0)

Nothing here was checked on a phone yet. Settings > Smart extras has a switch for each part. All of it is off in Kids Mode.

| Feature | Status | Notes |
|---|---|---|
| "Remember this" / "תזכור את זה" on any screen | limited | `core/saved/`. Rules on the phone pick the title, link, address, phone, date and price. The title is a guess: the first real text on the screen. Edit fixes it. Some apps show nothing to Android, and then Ultron says so |
| Card with OK, edit and undo | working | Above the app, for 20 seconds. Also "undo" / "תבטל את זה" |
| A picture of the screen only when asked | working | "Remember this with a picture". Deleted together with the item. Pictures are not in the backup |
| Finding it in normal words, offline, in and between both languages | working | Names by sound, common words by a small list, and a translation that is made once while there is internet |
| Saved screen: search, filters, open, navigate, call, share, edit, delete | working | Call opens the dialler with the number |
| Logins, password fields, banks and one-time codes are refused | working | The same rules as for controlling apps, plus codes in the text |
| "What did I miss in the group?" | limited | `core/messages/CatchUp.kt`. Only messages that arrived as notifications, from the last 24 hours or since the last time it was asked. Says so every time |
| Order: to me, plans, decisions, topics | working | Without permission for the cloud: by words and times, or the newest messages. Main topics need Gemini. The small model on the phone is not used, because it invents facts |
| Nothing invented about who said what | working | Each point must name real message numbers, and code adds the writers. Other lines are dropped |
| Reminder, calendar event and reply from a point | working | A reply always asks first |
| Camera button in the chat, "look at this", and in the buttons widget | working | Uses the phone's camera app, so Ultron needs no camera permission. In the widget, choose "Questions about a picture" |
| Follow-up questions about the same picture | working | By voice or typing. Needs a Gemini key and internet |
| Reading text without internet | limited | ML Kit reads Latin letters only. It has no Hebrew, so Hebrew goes to Gemini. Translating on the phone: English to Hebrew |
| Bills: lines, tip and split | working | All sums are made in code (`Bill.kt`). Warns when the lines do not add up to the printed total |
| No names from faces, and a warning for medicine, allergies and danger | working | The first is an instruction to Gemini. The second is added by code, by known words, so it can miss some |
| Saved things in profiles, backup and delete | working | Tested |

## Stage 16 - The screen helper (1.3.0)

Nothing here was checked on a phone yet. Settings > Screen helper. Off until the user turns it on. Off for guests and in Kids Mode.

Measured with 40 pretend chats and pages in Hebrew and English (`OfferRulesTest`): 23 of 23 useful offers found, 0 wrong offers in 17 ordinary screens, 16 of 16 private screens skipped. The examples were written together with the rules, so real screens will give lower numbers.

| Feature | Status | Notes |
|---|---|---|
| Reminders from "I'll call you tomorrow", events from "Friday at 8 at my place?" | limited | `core/helper/OfferRules.kt`. Rules on the phone. Who wrote a message is known only from its side of the screen or its "read" mark, and some apps show neither |
| Navigation, calling or saving a number, tracking a parcel | working | The dialler opens with the number. Parcels: UPS and international postal numbers, with a Google search |
| Up to 3 suggested replies | working | Gemini, only after a tap. The text goes into the box and is never sent |
| Translate, summarize, explain | working | Translation is on the phone. The other two use Gemini after a tap |
| Small model on the phone for unclear plans | limited | Only when it is installed, and not when the battery is low or the phone is hot. Its answer counts only as a full date and time. Not measured on a phone |
| Automatic Gemini | working | Off for every chat app until the user allows it, 10 a day at first, with a counter. Phone numbers, emails, ID numbers and codes are removed |
| Never the same screen twice | working | Remembers only a number made from the text, in memory |
| Skips passwords, logins, codes, banks, payments, password managers, The Vault and chosen apps | working | Tested |
| Skips private browser tabs | limited | Only when the screen itself says so. Android does not tell other apps |
| Visible notification with pause for an hour or until tomorrow, also by voice | working | Needs the notification permission |
| Not annoying: 6 an hour, stops after 4 ignored offers in an app, "don't offer this here again" | working | Tested |
| No bubble in calls, games, navigation and full-screen video | limited | Video: while sound plays and the phone is sideways, or in a video app. Games: only those that say they are games |
| Slows down by itself | working | Reads at most every 1.5 seconds, every 4 to 5 when screens are heavy or the battery is low, and stops when the phone is hot |
| Battery use | not tested | The settings and the report show screens read and milliseconds for each. The effect on the battery needs a day on the phone |

## Stage 17 - Learning tasks from you (1.4.0)

Nothing here was checked on a phone yet. Settings > Taught tasks. Switch: Settings > Smart extras. Tested with a pretend phone (`TeachTest`), not with real apps.

| Feature | Status | Notes |
|---|---|---|
| "Learn this": watch once, save steps by text, description, ID and place | limited | `core/teach/`. Apps that do not report touches to Android leave steps out. The list of steps shows it |
| Visible recording sign with Done and Cancel | working | |
| Steps in plain words: delete, reorder, rename, wait, test run | working | A test run is the Run button |
| Parts that change ("send my location to Yossi") | working | One part by voice. With several parts, the task starts from its screen |
| Suggests an existing command instead | limited | Opening an app, WhatsApp messages, YouTube and navigation. Only a suggestion, the user decides |
| Never records passwords, stops on login, bank and payment screens | working | Tested |
| Repeats with no Gemini, and checks every step | working | The app that should be in front is checked, and the next button has to be there |
| Renamed or moved button | working | Asks before touching something similar. Otherwise stops, and "Show again" replaces only that step. Gemini helps only if it was allowed to see screens |
| Sending, deleting and calling are asked every time, buying is never pressed | limited | By the words on the button and its ID. A button with neither, such as a bare picture, cannot be recognized |
| Voice, widget and routines | working | A routine waits with the question. A locked phone gets a notification instead |
| Share as a file, and open one from a friend | working | Typed text and rows of lists are removed, and everything is shown first. A foreign task needs approval of its steps |
| 10 tasks to try | working | Results are saved by the recorder of app control |

## Stage 18 - Public transport (1.5.0)

Nothing here was checked on a phone or a real ride yet. Sources, measurements and limits: `docs/TRANSPORT.md`. Switch: Settings > Smart extras. The planner was tried on the computer with the real national timetable, and the alerts with pretend locations (`TransitTest`, `TransitDeskTest`).

| Feature | Status | Notes |
|---|---|---|
| Next bus near me, for a line, at a stop, to a place | working | `core/transit/`. A small file of the national timetable, made every night by GitHub |
| Next train between two stations | working | A city with several stations counts as all of them |
| Live times | limited | Our estimate from Open Bus positions. Always marked, with its age. Not every bus is seen |
| Weekends and holidays | working | Says that nothing runs, and when the next one is. Holidays only as far as the ministry's file knows them |
| My bus | working | One line at one stop. In the settings and the backup |
| Trips, also "by 9" | limited | Two or three options, planned times, walks in a straight line. Google Maps with one button |
| "Tell me when to leave" | working | Exact alarms, updated by live times, cancelled by voice. Not tried on a sleeping phone |
| "Wake me at the stop" | limited | Follows the location with a notification. Warns when GPS is weak and uses the timetable if the ride is known. It can miss |
| Taxis | limited | Gett with the destination, Yango only opened. The user orders |
| Scooters and parking payment | limited | Only opens Lime, Bird, Pango or Cello if installed |
| Where I parked, and a reminder to stop paying | working | Existing actions. The reminder is a normal reminder |

## Stage 19 - Friends, games and my apps (1.6.0)

Nothing here was checked on a phone yet. Tested with two pretend phones (`FriendLinkTest`), a pretend server (`NtfyNetTest`), pretend apps (`OwnAppsTest`) and written games (`GameHostTest`). Comparison, encryption and limits: `docs/FRIENDS.md`.

| Feature | Status | Notes |
|---|---|---|
| "Tell Dani's Ultron I'm outside", with a question first | working | `core/friends/`, through ntfy.sh. Not tried on the real server |
| Connect with a QR code or 12 letters, both agree, same number on both phones | working | Google's scanner reads the QR code, so Ultron needs no camera permission |
| End-to-end encryption | working | Google Tink. The server gets only locked bytes |
| Read aloud / only show / off, and when to be silent | working | All cases tested |
| Reaching a sleeping phone | limited | With a small permanent notification. Without it, about every 15 minutes or later |
| Sent / arrived / read aloud | working | "Read aloud" means that the voice finished, not that a person listened |
| Disconnect, block, limits, no repeats | working | |
| Trivia, Truth or Dare, 20 Questions, by voice | working | `core/game/`. Without internet. New trivia questions from Gemini are optional |
| Links to my own apps | limited | Works after each app was updated with its prompt in `docs/MY_APPS.md`. The Vault is only opened |

## Stage 20 - Version 2.0 (not released)

Line by line: `docs/V2_CHECK.md`. Version 2.0.0 waits for the user's phone report.

| Feature | Status | Notes |
|---|---|---|
| Setup shows the personalities, the new features and the screen helper | working | Two new steps, both can be skipped |
| Updating from every older version keeps all rows | working | `UpgradeTest` |
| Tricks with hidden instructions fail | working | Screen helper, taught tasks, friends, pictures |
| Report has memory and Gemini requests | working | |
| Long test "Everything together" | not tested | Needs a full day on the phone |
| Bugs fixed in the full check | working | Very long or strange texts could freeze a rule for minutes. Texts on the screen were cut at 160 letters for the helper and "remember this", so long articles were never summarized. "Wake me at the stop" kept the GPS on for hours. A late bus was skipped. Friends' keys were opened on the main thread |
| Faster start of the commands | working | 53,000 sentences are no longer written out at every start. On the computer: about 6 times faster and 1.7 MB of memory instead of 11.4. `GrammarTest` proves that every sentence is understood as before |
| "Search it" and "try again" after Gemini could not answer | working | By voice or with a button. Not for children. Opens Google in the browser |
| Commands without internet, typed and spoken | working | The user reported that nothing worked. 79 of 396 everyday sentences were understood only by Gemini, and Android's hearing needs its servers. Now all the sentences in `offline_sentences.txt` are understood on the phone, and `OfflineCommandsTest` runs flashlight, timers, alarms, volume, apps and lists in the whole app with no internet, in both languages. Not tried on the phone yet |
| Hearing without internet | limited | Needs the phone's own language pack or Ultron's small file. The exact file is offered, and it waits for Wi-Fi by itself. Hebrew is 44 MB (was 72) and English 18 MB (was 136), measured in `docs/OFFLINE.md`. The workflow "Hearing files" ran successfully on 2026-12-23 |
| Phone commands when Gemini's free limit is used up | working | "Add milk" is done by the phone when Gemini refuses. A question still gets the explanation |
| A second bug check, by reading all the code | working | Another app can no longer make Ultron suggest a command, a pick from a list repeats every safety check, a backup is checked before anything is deleted, alarms ring also without the exact alarm permission, and "Hey Ultron" survives a microphone error. Not tried on the phone yet |
| The permanent "Listening" notification | working | Since 1.6.3 there is none while Ultron is the phone's assistant: Android's own assistant service listens (`WakeLoop`). A phone that gives it only silence falls back to the notification. Not the assistant: Android demands it. Checked in Android by GitHub, not tried on the phone yet |
| Hebrew after a friend's report (1.6.3) | working | One failed answer of the speech service no longer switches the second language off. Alarms never go to the smart home, a missing time is asked for, more spoken forms (`Plainer`). Not tried on a phone yet |
| More answers without Gemini and offline (1.6.4) | working | Countries, short facts, dates, numbers, jokes, riddles and small talk are answered from the phone (`core/know`, `KnowActions`). The AI is not told about them (`ActionPicker`), because it knows them itself. The country table was compared with a public list. Not tried on a phone yet |
| Times, numbers, words, luck and three quiz games offline (1.6.5) | working | `WonderActions`, `WordPlay`, `words.txt`, and the games Math, Capitals and Guess the number in `GameHost`. VAT is fixed at 18 percent in `WonderActions.VAT`, and every answer says so. "Call ... on speaker" only calls: the speaker comes with stage 26. Not tried on a phone yet |
| Second round of offline answers (1.6.6) | working | English and opposites quizzes, two alarms in one sentence (`twoAlarms`), next week and the day of the month in reminders, free hours of a day, cooking timers with fixed usual times, the volume of one kind of sound, and `number_compare`. Not tried on a phone yet |
| Third round of offline answers (1.6.7) | working | Several days in one alarm or reminder (`parseDays`), months ahead, the weekend, `days_since`, dates in the past, the hidden word game (`GameKind.WORD`), `flashlight_signal`, `number_work`, the marked words of a message (`QUOTED`), and "every Sunday" in Hebrew, which was set for every day. The blinking flashlight was not tried on a phone |
| Fourth round (1.6.8) | working | Reminders for a place that happen once (`RoutineParser.reminder`, `Trigger.once`), series and continents quizzes, Morse code with the flashlight, `battery_time_left` (Android's own estimate), "write down that..." as a memory, and an empty form for a new contact. Not tried on a phone: arriving at a place, the flashlight, the battery estimate |
| Fifth round (1.6.9) | working | `reminder_every` (a reminder every 10 minutes to 12 hours, quiet from 22:00 to 8:00, the interval is kept in `Scheduled.seconds`), the slot type `span`, weather and calendar of the week, "another one" (`FollowUps`), `stop_now`, and `DayActions` (sleep, pace, distance, cooking, percent, work days). Fixed: "every day at eight" in Hebrew came once, moving an alarm to an hour that had passed failed, and "כל יום שני" could be read as every day at two. `reminder_change` also works without a name, and `Times.MONTH_EDGES` knows the end of the month. Not tried on a phone: the hourly reminder during a real day, `stop_now` with a music app, the water heater |
| Sixth round (1.6.10) | working | `WhoWords` (where a name ends and the message begins, and the app after a name), sounds of thinking in `Slang`, `city_distance` (`Cities`, a straight line), national days of Israel in `Dates.national`, meetings named by their hour, `recording_play`. Checked against the real dates of 2023 to 2025. Not tried on a phone: playing the recording, moving a real meeting |
| Seventh round (1.6.11) | working | `HandbookActions` and `Handbook`: `season_left`, `shape_area`, `food_calories` (`foods.txt`: 50 foods, USDA SR Legacy, exact names only), `card_pick`, population in `country_fact` (`people.txt`: World Bank 2024, 191 countries). Workouts, friendly teasing and random words in `fun.txt`. Not tried on a phone |
| Eighth round (1.6.12) | working | `EventWords` (the day of a meeting stays with its time), `another` and `musicAnd` in `CommandEngine`, several devices in one order (`SmartHub.find`: every part must be found), `timer_change`, the weekend in `calendar_read`. Tested with simulated devices and calendars. Not tried on a phone or in a real smart home |
| Ninth round (1.6.13) | working | Half as 50 percent for brightness and volume, `reminder_days`, `reminder_months` (`Scheduled.seconds` below 0 counts months), `timesADay`, `alarm_left`, `country_compare` and `areas.txt` (GeoNames). Tested with a simulated clock, also over a change of the clocks. Not tried on a phone |
| Tenth round (1.6.14) | working | A moved alarm keeps its day and half of the day (`WakeHours.alarm`, "~08:00" means the half was not said), `forMe` ("תוריד לי את"), games `MY_NUMBER`, `CODE` and `PEOPLE`. Not tried on a phone |
| The user's report, 2026-12-27 (S22, 1.6.10) | limited | 38 work, 10 failed, 5 skipped, 5 not tested. Newly reported as working: teaching a task, next bus, trip plan, silent in a bank, trivia questions. Failed in 1.6.10: a photo question, the screen helper (slow in chats, summary failed), 20 Questions, a song in Shirinush. The other failures were noted in older versions (speak_he 1.0.2, task and stop 1.0.3, core 1.2.0, save_find 1.6.0) and not repeated |
| Fixes from that report (1.6.15) | working | Another Gemini model is asked at once when one is overloaded (`busy`), silence of 20 seconds counts as overloaded, `quick` summaries use Flash-Lite, `KeySentences` picks sentences on the phone. Games listen again up to 6 times. "Remember this website" went to the memories. `saved_go`. Transit names always in Hebrew. The cause of the photo failure is not proven: the send key and a slow model are both fixed. Not tried on a phone |
| A song in the user's own app | limited | When no sound starts, `own_app_play` taps the item with the name of the song. Needs accessibility, and an app that shows names |
| Twelfth round (1.6.16) | working | `event_alert` (a reminder or alarm counted from the calendar; it does not follow a meeting that moves), `screen_summary` without Gemini, `parking_note`. Not tried on a phone |
| Thirteenth round (1.6.17) | working | `torah_portion` (`Portions.kt`, compared with the Hebcal library for all 1,148 weeks of 2024 to 2045), "the list" is the shopping list. Not tried on a phone |
| Fourteenth round (1.6.18) | limited | A second wake word model for music (`MusicEar.kt`, `docs/WAKE_WORD.md`), used only while the phone plays something. `time_shift` moves an alarm or a reminder. Measured with computer voices and CC0 songs, not on a phone |
| Fifteenth round (1.6.19) | working | `price_compare`, `price_total`, `change_due`, `savings_plan` (without interest), `fuel_need` and `time_sum`, all without internet. Factors, remainders and perfect squares. "שים לי תזכורת" searched for music and now asks what and when. Not tried on a phone |
| Sixteenth round (1.6.20) | working | Two commands in one sentence, where the second leaves words out (`Pairs.kt`). "What's on my list" is the shopping list. More everyday English. Not tried on a phone |
| Seventeenth round (1.6.21) | working | Eleven and twelve o'clock in Hebrew words (they were never understood). Meetings with an end ("from 10 to 11", `TimeRange.kt`), next week in the calendar, "ביום חמישי הבא", one message to two people with a question for each, a question passed on ("ask mom when is dinner"), "answer her that…". Not tried on a phone |
| Eighteenth round (1.6.22) | working | "Wake me in 7 hours" in the daytime (it moved to the morning), one reminder at two hours, more ways to say an hour in Hebrew, the end of Shabbat (Saturday at 21:00), the middle and the beginning of the month, brightness to a level. Not tried on a phone |
| Nineteenth round (1.6.23) | working | About 120 ways to ask for alarms, timers and reminders in Hebrew were tried, and the gaps are fixed ("עשר דקות לפני שבע", "בשבע פחות רבע", "ראשון עד חמישי", "תשים מצב שקט"). "I bought everything", more list wordings, music for a mood, the weather of a city on a day or the weekend, "louder/quieter" in Hebrew, "get me up at 7" is the morning. Sending a list opens Android's share window (limited: the person is chosen there). Not tried on a phone |
| Twentieth round (1.6.24) | working | Tic-tac-toe by voice or on a board (`GameHost`, 300 played games in the tests), what time it is here when it is a given time elsewhere, the day of the year, perimeters, doubling, and degrees that were taken for money. |
| Twenty-first round (1.6.25) | working | `Spoken.kt`: a corrected hour, number or name replaces the first one, stutters and "um" are dropped, and more misheard forms of the name and of "שעון מעורר" are understood. The words of messages are never touched (tested). Written sentences only, no real voices. |
| Twenty-second round (1.6.26) | working, not tested on a phone | Compass, spirit level, light and air pressure from the phone's sensors (`PhoneSenses`, `SenseActions`). The math is tested with known values, a real sensor was never read. No permission is needed, each sensor is on for about a second. |
| Twenty-third round (1.6.27) | working, not tested on a phone | Sentences that lean on the one before, all on the phone (`GoesOn`): "turn it off", "a bit more", "times 2", "and in London?", "and eggs". What is looked up has to be known, so another question is not taken for it. The screen test of tic-tac-toe waits for the opening sentence (it failed once on a busy computer). |
| Twenty-fourth round (1.6.28) | counters and letters working, metronome limited, not tested on a phone | Counters by voice (`Counters`, kept on the phone only and not in the backup), a metronome for up to 5 minutes (`Metronome`; Android may silence it when Ultron is not on the screen), and the letter after or before another. |
| Twenty-fifth round (1.6.29) | working, not tested on a phone | Several timers in one sentence, one timer by its name ("how long left on the pasta"), alarms moved by an amount in more wordings, and more wordings for volume, ringer, headphones and messages. |
| Twenty-sixth round (1.6.30) | working, not tested on a phone | "Don't call Mom" is answered and does nothing. Questions about what is set (alarms, reminders, lists, the ringer), parts of a number, dates in weeks and months, and typed sums with brackets. |
| Twenty-seventh round (1.6.31) | working, not tested on a phone | Greetings and polite openings before a command ("good night, wake me at 7", "go ahead and call Mom", "בוקר טוב מה השעה"), and two questions in one sentence. |
| Twenty-eighth round (1.6.32) | working, not tested on a phone or with real devices | Two rooms in one sentence, blinds and lights halfway, the AC by a number of degrees without "ב", and a day said after the city in weather questions. |
| Twenty-ninth round (1.6.33) | working, not tested on a phone | Hebrew and English mixed in one command (`Mixed.kt`), "we ran out of milk", free space, settings of one app. |
| Thirtieth round (1.6.34) | working, not tested on a phone | "Five more minutes" snoozed for ten and is now five. WhatsApp after the name, "אל תפריע" alone, "did Mom answer me". |
| Thirty-first round (1.6.35) | limited, not tested on a phone | A training timer (`Intervals`): beeps for work and rest, ticks before each change, tabata. It is one long sound, so it keeps the time. Limited: Android may silence it when Ultron is not on the screen. |
| Thirty-second round (1.6.36) | working, not tested on a phone | "Another one" after a joke, a riddle, a fact or a coin. More small talk without internet: luck, cold, hot, a chat, what needs internet. |
| Thirty-third round (1.6.37) | working, not tested on a phone | Every usual verb and noun for alarms, timers and reminders, also for cancelling an alarm (`Plainer.clock`). Measured on 14,062 made-up combinations of ordinary words: 50% of the Hebrew and 78% of the English alarm sentences were not understood before, and now all are. `ClockWordingTest` keeps a table of about 1,100 of them. |
| Thirty-fourth round (1.6.38) | working, not tested on a phone | Flashlight, calls, messages, lists, volume and opening apps with every everyday verb (`Common.kt`), and names without "now" or "for me" (`Tidy.kt`). Measured on 3,109 made-up combinations: 1,111 were not understood before, and 26 now. `CommonWordingTest` keeps a table. |
| Thirty-fifth round (1.6.39) | working, not tested on a phone | Lights, blinds, air conditioner, brightness, music, weather and calendar with every everyday verb. Measured on 1,566 made-up combinations: 547 were not understood before, and 8 now. Fixed: "book an appointment tomorrow at 10" was written for today at 22:00 with the name "tomorrow", and the temperature of a room was looked up as a city (now it asks a sensor at home). `DailyWordingTest` keeps a table. |
| Thirty-sixth round (1.6.40) | working, not tested on a phone | Repairs a mistake of 1.6.39: "תשים את האור בסלון על 50 אחוז" only switched the light on. A name of a device now ends where a level, a color, a mode or a time begins. New: levels without "percent", colors ("שים את האור בסלון בכחול"), blinds and the air conditioner of a room. Fixed an old mistake: "תצבע את האור בסלון בכחול" looked for the color "סלון בכחול". |
| Thirty-seventh round (1.6.41) | working, not tested on a phone | Navigation, Wi-Fi, Bluetooth, silent mode, battery, time, date, notes, messages and searches in many more wordings. Measured on 895 made-up sentences: 224 were not understood before. `PhoneWordingTest` keeps a table. From now on every round also compares about 23,000 known sentences with the version before, so that a new wording cannot break an old one. |
| Thirty-eighth round (1.6.42) | working, not tested on a phone | The user's 11 wishes of 2026-12-28, the first part. Complete commands act 0.6 seconds after the last word instead of 3 (`docs/SPEED.md`). Strong language is aimed at the user too, with every personality, because the user asked for it. Brightness, Do Not Disturb and silent mode on a locked phone, and lists, reminders and the calendar with their own switch (off). About 60 more wordings for lists, timers, alarms and reminders. |
| Notification fix (1.6.43) | working, not tested on a phone | The user reported the permanent notification again. Their report of 1.6.10 says "default assistant: false", while 1.0.2 and 1.0.3 said true. Why the phone dropped Ultron is not known: Android's source shows that neither an update nor a forced stop does it. The way to the setting is now on the notification and in the chat, and a swiped notification no longer returns at every pause. |
| Thirty-ninth round (1.6.44) | working, not tested on a phone | A 3D core (`MindSphere.kt`), and modes that Ultron chooses by himself for each answer: meeting, noise and night (`Situations.kt`). Two corrections turn a mode off. The limit of noise (about 66 decibels) comes from Android's rule for microphones and was not measured on a real phone. |
| Shower and noise (1.6.45) | limited, not tested on a phone | A third wake word model for steady noise. It misses about a quarter fewer calls, but in loud water it still misses more than half. Numbers: `docs/WAKE_WORD.md` |
| Fortieth round (1.6.46) | working, not measured on a phone | Gemini thinks less in everyday talk, its connection opens early, the robotic voice starts after one sentence, and about 40 new wordings ("skip a song" was not understood at all). `docs/SPEED.md` |
| Forty-first round (1.6.47) | working, not tested on a phone | Calls to contacts from a locked phone (own switch, off by default, always asks, never for guests, kids, unknown or emergency numbers; Android's `TelecomManager.placeCall`, nothing is unlocked). With "My lists, reminders and calendar" on: moving reminders, routines, when-to-leave alerts and pausing the wake word. Smart lights brighter and dimmer. Fixed: "remind me in ten" meant ten o'clock, "timer 10" was not understood, "every day except Saturday" |
| Forty-second round (1.6.48) | checked in the emulator (Android 14), not tested on a phone | The wake word listens without the notification also when Ultron is NOT the phone's assistant: the accessibility service is enough. Android passes its microphone right on to that service (`AccessibilityServiceConnection`, `BIND_INCLUDE_CAPABILITIES`). If a phone gives only silence, the notification comes back and Diagnostics says so. `android.yml` measures it with the screen on, off, and after Ultron was killed |
| Forty-third round (1.6.49) | working, not tested on a phone | A small encyclopedia on the phone (90,000 Wikipedia openings of 2023) answers "what is" and "who was" without internet and when the free limit is used up. About 25 new wordings. A long text with many "and" is understood faster (GitHub's stress test had once taken too long). `docs/OFFLINE.md` |
| Forty-fourth round (1.6.50) | working, not tested on a phone or with the real Gemini | Ultron learns wordings: a sentence that Gemini turned into the same small command twice is done by the phone from then on (`Learned.kt`, switch and list in Smart extras). About 40 new wordings, taking time off a timer, and units without saying the other unit |
| Forty-fifth round (1.6.51) | working, not tested on a phone | About 50 more wordings without Gemini, found by a survey of 250 everyday sentences. Skipping several songs, how strong the wind is (it was downloaded and never said), ticking a finished task. "Ring volume to 80" no longer asks to call somebody |
| Forty-sixth round (1.6.52) | working, not tested on a phone or with real voices | Misheard words: 90 sentences the way speech recognition gets them wrong are understood on the phone (`Misheard.kt`, `misheard.txt`). A correction never changes a name, a message or an item. In a message the name ends where the words begin |
| Forty-seventh round (1.6.53) | working, not tested on a phone | Correcting the last command in a few words: "no, 7 minutes", "actually mom", "a little less", "only on weekdays" (`Corrections.kt`). A test checks that a clear command is never taken for a correction. GitHub tries a broken download three times |
| Forty-eighth round (1.6.54) | working, not tested on a phone or in a real smart home | "Turn off the boiler in half an hour" is no longer carried out at once: it says that later orders for the home are not possible yet. "אין חלב" goes on the list and "אין אינטרנט" does not (`Groceries.kt`). Several alarms in one sentence. About 40 more wordings |
| Forty-ninth round (1.6.55) | working, not tested on a phone | Two more automatic modes: music (songs and volume change without a spoken answer) and hurry (two answers cut off within five minutes make the next ten minutes brief). `mode_set`: the user can name a mode, for an hour. "תענה בקצרה" was taken for a reply to a message |
| Fiftieth round (1.6.56) | working, not tested on a phone | `Repeats.kt`: every day except some days, the same day of every month, and "a week before Passover" or "two days before May 14". The time in a city at another hour, months until a date, translation of "מה זה אומר ..." |
| Fifty-first round (in 1.6.58) | working, not tested on a phone or in the real WhatsApp | `list_send`: sends a list itself to a person, after a yes to the exact words ("תשלח לאמא את רשימת הקניות" used to send those words). `Asking.kt`: "ask Dani if he is coming" is a message "are you coming?". Only what can be turned around with certainty, the rest goes to Gemini |
| Fifty-second round (1.6.58) | working, not tested on a phone | Two reminders with two times in one sentence, alarms for weekdays and for the weekend together, another timer, events of several days (only the last day was saved before), `sun_alarm` (sunrise and sunset, computed on the phone, needs the location) |
| Fifty-third round (1.6.59) | limited: each music app decides which buttons it shows. Not tested with a real player | `music_button`: shuffle, repeat and like, through the player's own buttons (`PlaybackState.customActions`). Ultron says that he pressed it, never that it is on or off. Emergencies: "grandpa fainted", "there is a fire" and "someone broke in" put 101, 102 or 100 on the dialer, also in Kids Mode. The user presses call |
| Fifty-fourth round (1.6.60) | working, not tested on a phone | A day in the middle of a reminder (`DayInside`) was ignored, so it rang tonight. "Weekdays" in English follow the time zone: Sunday to Thursday in Israel. "I have a flight on Sunday at six, wake me at three". More sentences that go on from the last command, natural beginnings of sentences, days without a verb, two timers with one each |
| Fifty-fifth round (1.6.61) | working, not tested on a phone. `air_quality` was built from Open-Meteo's docs and tested with made-up answers: the address is not reachable from the build machine | `air_quality`: air, dust and UV now. An appointment that is only mentioned (`Stated`) is offered for the calendar, always with a question. What was forgotten at home, tips, the dollar today, places that are open |
| Fifty-sixth round (1.6.62) | working, not tested on a phone. The timed flashlight ends early when Android closes Ultron | An hour after the words of a reminder belongs to the day before them (it rang at nine). Two reminders with "and to". Minutes before an hour, a month, the beginning of the week. `flashlight_on` with `seconds` |
| Fifty-seventh round (1.6.63) | working, not tested on a phone | Accuracy: `docs/ACCURACY.md` has every measured number. Settings > Phone test has a 2 minute reading test, and `Accuracy` counts how spoken commands end (counts only). Gemini measured with the app's own requests, and it is always offered music, volume, brightness, quiet and messages |
| Fifty-eighth round (1.6.64) | working, not tested on a phone | Android's full screen switch went off by itself on the user's phone. Alarms, timers and "find my phone" now open their own screen over the lock with "Show over other apps" (`openOverLock`), so the switch is not needed. Checked in the emulator with the switch off. The screen helper has a switch for each kind of offer (`helperOff`). `UpdateNews` looks for a new version every two hours and shows one notification with what is new |
| Alerts notice a meeting that was just added | working | Before, up to an hour late. With all alerts off the phone is no longer woken for them |

## Stage 21 - General abilities (2.1.0, not released)

Built while the phone test of 1.6.0 is open. Nothing here was tried on a phone, and no answer of the real Gemini was seen. How it works and what was measured: `docs/GENERAL.md`. Switch: Settings > Smart extras.

| Feature | Status | Notes |
|---|---|---|
| Free tasks in any app, with a plan that is shown and checked step by step | limited | Needs Gemini and the permission to see screens. Tested only with pretend apps (`AppTasksTest`). Never presses anything that costs money |
| Another way when stuck, then a request for help | working | One new plan, then the user does the step or stops |
| Fewer requests to Gemini's text models | working | One for the plan. The steps use Gemini Decision 2, free up to 10,000 a day by Google's page |
| Abilities from a description, in both languages | working | Whole app tested in `GeneralTest`. Rename, reorder and delete steps in Settings > Abilities. New steps: describe it again |
| "Save this as an ability?" after a task that worked | working | Offered once per task |
| Several things in one request, one list, one yes | working | When nothing in it needs a yes, there is no question, as before |
| Stops at a failure and says what was done and what was not | working | |
| Says why something is impossible, with the closest thing | limited | Gemini writes the reason, so it can be wrong |
| Settings > Things I can't do yet | working | On the phone only |
| Codes on the screen are hidden before Gemini | working | "Your code is 482913" was not hidden before |

## Stage 22 - Everyday help (2.2.0, not released)

Built while the phone test of 1.6.0 is open. Nothing here was tried on a phone. Everything that acts by itself is off by default: Settings > Smart extras.

| Feature | Status | Notes |
|---|---|---|
| Shabbat, holidays, fasts and Rosh Chodesh, computed on the phone | working | Compared with another library for every day of 40 years, and 280 times in four cities. Rules and customs: `docs/JEWISH_CALENDAR.md` |
| Shabbat mode | working | One notice 20 minutes before, then no alerts, offers or talking by itself. Routines still run, silently. Alarms ring |
| Own words for commands, and the last 30 that were not understood | working | Whole app tested in both languages. A command that asks still asks. The AI is never offered this action |
| Who is calling, then "answer", "decline" or "silence" | limited | Reads the call notification. Nobody promises that every phone gives the microphone to an app while it rings. `endCall` is deprecated, but Android has no newer way for an app that is not the dialer |
| Side key | limited | A second icon that listens at once, off until turned on. Samsung has no link to its page, so the steps are written. The steps come from Samsung's support pages, and none of them is about the S22 or S24 Ultra exactly |
| Driving mode | working | Starts by voice or with the car's Bluetooth. Reads messages of chosen people without codes and links. Nothing that taps or types runs. WhatsApp messages can be answered, new ones cannot be sent, because that needs the screen |
| Phone settings by voice | limited | Brightness, rotation, screen time, sound and Do Not Disturb change directly. For nine other switches Ultron presses the switch on the settings page, and says "done" only when it moved. Tested with a pretend settings app: Samsung's real names may differ |
| Security settings are never touched | working | In code, by the name of the row and of the page |

## Stage 23 - Brain and personality (2.3.0, not released)

Nothing here was tried on a phone, and no real TV was used.

| Feature | Status | Notes |
|---|---|---|
| Brain tab: now, knows, map and history | working | A sixth tab. The user chose the shorter name "Home" / "בית" for Smart Hub on 2026-12-26 |
| Notices habits and offers once to make a routine or a reminder | limited | At a place only by the last location that the phone already knows. It does not add quick buttons |
| Asks how things went | working | At most once a day, and never in quiet hours, Shabbat mode, a call or driving |
| Floating core | working | Hidden on login, banking, private and full screen apps. Needs accessibility |
| Voice: pitch, robotic, echo, deep, presets | working | The effect takes about 25 ms for 10 seconds of speech on a computer. The phone's speed is not measured |
| Boot-up show | working | 1.7 seconds, a tap skips it |
| Samsung TV | limited | Tested with a pretend TV. The TV does not tell its volume. Turning on needs Wake-on-LAN. See `docs/TV.md` |
| LG TV | limited | Tested with a pretend TV. Old models may refuse some orders. Turning on needs Wake-on-LAN |
| Google TV and Android TV | limited | Tested with a pretend TV and against bytes of an open library. Turning on works only from light sleep |
| Other TVs through Home Assistant | working | Volume steps, mute, channel and apps were added |
| A character that grows | working | Names, people, liked words and jokes, only from what the user says to Ultron. Goes to Gemini only when memories may |
| Several steps in one sentence | working | Built on stage 21. New: who gets which message is in the list also when two people fit, a missing reminder time is asked first, and invitations work without the AI |

## Stage 24 - If-then, his style, sounds, widgets, camera, files and music (2.4.0, not released)

Nothing here was tried on a phone. Everything is off by default: Settings > Smart extras. The widget is there for whoever adds it.

| Feature | Status | Notes |
|---|---|---|
| If-then rules | working | "If Dana calls, tell her I'll call back". Only the exact words and person that were approved go out by themselves, once in 10 minutes at most. By SMS unless another app is named, because that also works on a locked phone. Whole app tested |
| Writes like me | working | Counters only (length, emojis, endings), only from messages sent through Ultron. Needs 5 messages. Gemini gets short notes only when that is turned on in Privacy |
| "Why did you do that?" | working | Also shown in the history. Tells what was heard, what was understood and how to change it |
| Celebrations, birthday and hidden answers | working | Never in quiet hours, Shabbat mode, Do Not Disturb, a call or driving |
| The core on the home screen | working | The launcher turns the ring, so it is simpler than the core in the app. The next reminder is hidden while the phone is locked |
| The core on the lock screen | limited | Only where the phone allows widgets of other apps on its lock screen. Not known for One UI |
| Ultron's own sounds | working | Made by `tools/sounds/make.py`, see `docs/SOUNDS.md`. They follow silent, vibrate, Do Not Disturb, quiet hours, Shabbat mode and calls |
| Selfie, photo and video by voice | limited | Opens the phone's camera app and presses its button by name. When no clear button is found, nothing is pressed. The names in Samsung's camera are not checked. Android has no official way to ask for the front camera |
| Photos and files by voice | limited | Photos, videos and screenshots by date. Documents only in folders the user picked, because Android does not allow all of them. Search is by name and date, not by what is in the picture |
| Sending a photo or file | limited | WhatsApp: the chat is asked for in a way that WhatsApp does not document. Send is pressed only when the page shows the right name, and otherwise the user presses it. SMS and Telegram: the user presses Send |
| Like a song | limited | With the player's own button for Android when it has one, otherwise inside the app with Gemini |
| Save to a playlist | limited | Only inside the app, with Gemini and the accessibility service |

A bug from before was fixed: a "?" or an emoji at the end of a typed message was cut off.

## Stage 25 - Quiet, talks, standby and looks (2.5.0, not released)

Nothing here was tried on a phone. Everything is off by default: Settings > Smart extras.

Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file.

| Feature | Status | Notes |
|---|---|---|
| Smart quiet | limited | Android's own snooze holds unimportant notifications, so none is lost. The first sound of one cannot be stopped |
| Reply ideas | working | By rules on the phone. Gemini only when asked, and when messages may go to the cloud. Never sent without a yes |
| Continue yesterday's talk | working | Only chats saved on the phone, per person. Gemini gets one short summary |
| Notifications by voice | working | Read, open, answer, clear |
| Clipboard by voice | limited | Android lets Ultron read it only while it is open on the screen |
| Display while charging | limited | Android's screen saver: the user chooses Ultron in the phone's settings, and it starts when the screen times out. It is not known how One UI treats it. Lying flat has no "side", so then the way the screen is turned decides |
| Core designer | working | Shape, colors, glow, particles, speed and every state. Files have only names, colors and numbers. Not in Kids Mode |
| Holiday looks | working | Six looks and one short line a day. The holiday wins over the user's own look for that day. Not in Kids Mode |
| Galaxy Watch | limited | Built on 2026-12-26 (`wear`, `docs/WATCH.md`): tap to talk, tile, complication, answers and questions. A yes counts only on the wrist, unlocked and with a screen lock. Never tried on a real watch. Hearing Hebrew depends on the watch's own speech screen, the watch may have no Hebrew voice, and installing needs a computer |

## Stage 26 - Day plans, calls, names, own personalities, subtitles (2.6.0, not released)

Nothing here was tried on a phone. Everything is off by default: Settings > Smart extras. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file.

| Feature | Status | Notes |
|---|---|---|
| Plan my day | working | Rules on the phone. Events stay in place. One yes sets the reminders, and the calendar needs its own yes |
| Questions about calls and messages | working | Needs the permission for the list of calls. Answers are private and never go to the AI. Messages are only those that came as notifications. Not in Kids Mode |
| Names said right | working | Per person in Ultron, in backup. Nothing is saved before a yes |
| Own personalities | working | Up to five. They only add words around a sentence. Files have only text and a color. Not in Kids Mode |
| Subtitles | limited | When the voice does not tell which word it says, and always with a changed voice, the time is estimated. Private answers are not shown on a locked phone |
| Call buttons by voice | limited | Android lets only the phone app switch the speaker, mute and hold, so Ultron presses that app's own buttons. The names of the buttons on a Samsung were not checked. "Off" is pressed only when it is certainly on |
| Adding someone to a call | limited | Asks first. Joining the two calls is pressed by the user |
| Wake word in a call | limited | Android gives the microphone during a call only to an app with an accessibility service. It needs Ultron's own hearing file, and Ultron answers only on the screen, so that the other side does not hear him |
| Search inside apps | limited | A link where the app has an official one. In other apps the words are typed with Gemini. It only opens the results |

## Stage 27 - Notebook, reminders that come back, who's who, playing, diary, screen (2.7.0, not released)

Nothing here was tried on a phone. Everything is off by default: Settings > Smart extras. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file.

| Feature | Status | Notes |
|---|---|---|
| Voice notebook | working | Per person, in backup and in the brain tab. Topics by rules on the phone. Gemini only after a switch in Privacy |
| Reminders that come back | working | At most twice, by AlarmManager. Never in quiet hours, Shabbat mode, a call or driving. Before the first unlock after a restart a reminder comes only once |
| Who's who | working | 23 relations, for one contact each. Works in calls and messages. Needs the contacts permission |
| Playing with the core | working | On the floating core only tapping twice and pressing long, because a drag moves it |
| The core dances | limited | Android's Visualizer gives how loud the sound is, without recording. It is not known whether One UI allows it for other apps |
| Ultron's diary | working | Only kinds of actions and numbers. The page is written after nine, when Ultron looks around, which can be up to an hour later |
| Screenshot | working | Existed. Now it refuses a screen with a password, a login or a payment |
| Screen recording | limited | Android asks every time. No sound. Stops at a password, a login or a payment, and after ten minutes |
| Closing apps | limited | Through the list of recent apps. Whether One UI lets one app be closed this way is not known, and Ultron says so when it fails |

## Stage 28 - Daily tip, countdowns, levels, night look, charging, QR codes, contacts, sources (2.8.0, not released)

Nothing here was tried on a phone. Everything is off by default: Settings > Smart extras. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file.

| Feature | Status | Notes |
|---|---|---|
| Daily tip | working | One quiet notification between 10 and 21, from a fixed list of features that need nothing from Smart extras. Not on a locked phone |
| Countdowns | working | From a date, a holiday, the user's birthday or the calendar. Also on the core widget, but never while the phone is locked |
| Levels | working | Ten levels, at most 30 points a day. Nothing that sends, calls, costs, deletes or needs a yes gives points |
| Night look | working | By the quiet hours, or from sunset to sunrise in the user's city, or Jerusalem when no known city is set |
| Charging animation | limited | Android tells only running apps that a charger was connected. "Fast" is a guess from the measured current |
| QR codes | working | ML Kit on the phone. The picture is taken by the phone's camera app. A warning can miss a bad address |
| Saving contacts | limited | Saves by itself from Android 16, where Android tells which account is used. On older phones, or without the permission, the phone's form opens filled in |
| Sources | limited | Gemini gives no page, so only the weather, exchange rates and public transport have one. The answer itself is not kept in the history |

## Stage 29 - Decide for me, habits, own wake word, other forms, edge glow, Bluetooth, slow scrolling, finding apps (2.9.0, not released)

Nothing here was tried on a phone. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file.

| Feature | Status | Notes |
|---|---|---|
| Decide for me | working | Coin, dice, number, names and "pick from my list". A secure random source. It only says the result. Always on, like before |
| Habit tracker | working | Asks once a day, not at a bad moment, and never scolds. In the backup and per person |
| Own wake word | limited | Measured only with computer voices: 2.0% missed, 2.4% in noise, 0.06 false wakes an hour (`docs/WAKE_WORD.md`). One phrase for each person |
| Other forms | working | Visor, orbits and sound waves, in the look designer. In the widget each state is one still picture, because Android does not let a widget draw |
| Edge glow | working | Above other apps through the accessibility service, only with the overlay permission |
| Bluetooth by voice | limited | Android lets only the system connect a device, or from Android 17 an app that is tied to it. Ultron opens the Bluetooth page and taps the name. To disconnect, the user taps |
| Slow scrolling | working | A slow finger movement. It stops at the end, on a call, on a touch and in another app |
| Finding a setting | working | New wordings for the search from stage 22 |
| Finding an app | limited | Knows about 17 kinds, such as PDF, email and games, by what Android says of each app |

## Stage 30 - Interrupting, answer length, picture to calendar, 3D core, transitions, whispering, sleep timer, location, side by side (2.10.0, not released)

Nothing here was tried on a phone. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file. Two quick checks ran on the computer: all 2,728 phrases of all command files load, and the event reader gave the right day and hour for 12 sample texts.

| Feature | Status | Notes |
|---|---|---|
| Interrupting by talking | limited | In headphones it needs no echo cancellation. On the loudspeaker it is a separate switch, off, because false stops can only be measured on the phone. A loud sound without a pitch, such as a door, no longer stops him |
| Shorter or longer answers | working | Per person, in the voice settings and the brain tab. Only for answers of the AI |
| Picture to calendar | working | From the screen, a picture or the last screenshot. Latin letters are read on the phone. Hebrew in a picture goes to Gemini, which only copies: every date is worked out in code |
| 3D core | working | How smooth it is on the S22 is not measured |
| Cinematic transitions | working | At most 360 ms. Off with TalkBack or without animations |
| Whisper mode | limited | Measured with `tools/whisper/measure.py`: 0 of 240 normal recordings were called a whisper, and 2 to 3 of 172 whispers made by a computer were missed. No real whisper was measured. It cannot work when the phone's own recognizer opens the microphone itself (one fixed language, without the wake word) |
| Sleep timer | working | On a locked phone an app is silenced and not closed. An app in the middle of a download is left open |
| Send my location | working | Approximate, unless the precise location was allowed for places. Not possible in a routine |
| Side by side | limited | Android and the apps decide. The result is checked on the screen before Ultron says that it worked |

## Stage 31 - Repeat, fix my writing, topics, icon, feelings, voices, declining with a message, silence, screen on, own voice (2.11.0, not released)

Nothing here was tried on a phone. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file. Quick checks on the computer: all 2,797 phrases load and 37 new sentences reach the right command, and a packed voice speaks with the version of sherpa-onnx that is in the app.

| Feature | Status | Notes |
|---|---|---|
| Repeat, slower, spell | working | Always on. A private answer that was only shown is not said aloud |
| Fix my writing | working | Needs its own yes for Gemini. Translating works on the phone. Up to 1,500 letters. A text that looks like a password is never sent |
| Back to an earlier topic | working | Works with the words of the topic. Private answers stay on the phone |
| App icon that changes | limited | Android may move the icon on the home screen. It changes only while Ultron is closed, and up to an hour late |
| Feelings in the core | working | In every form, only after real events |
| A voice for each personality | working | The user keeps the voice settings of now for a personality |
| Decline with a message | limited | SMS only, and the phone must let Ultron decline. On a locked phone the call is declined, and the message waits for an unlocked phone |
| Silence until the meeting ends | working | Alarms ring. An exact alarm brings the old state back, also after a restart |
| Keep the screen on | working | Without the accessibility service it does not notice another app, and only the time ends it |
| A voice from my own recording | limited | English only, and why: `docs/MY_VOICE.md`. The training was not tried, because it needs recordings and a graphics card |

## Stage 32 - Two meanings, help about Ultron, dates, vibrations, timer rings, what he calls me, gestures (2.12.0, not released)

Nothing here was tried on a phone. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file. Quick checks on the computer: all 2,845 phrases load, 44 new sentences reach the right command, the Hebrew dates of 5787-5790 match the calendar, and the shake was measured (`docs/GESTURES.md`).

| Feature | Status | Notes |
|---|---|---|
| Did you mean A or B | working | Without the AI: only meanings that can really be done on this phone. With Gemini: it may offer two commands instead of guessing |
| Ask how to use Ultron | working | 46 topics from the app's own help texts |
| Dates he remembers | working | Hebrew or regular calendar, a reminder 3 days before and on the day at 9:00, a countdown |
| Vibrations for his states | working | The strength is the one of the phone |
| Timer rings | limited | Up to three. In the widget the ring moves in small steps, because Android gives a widget only still pictures. The time below it runs by itself |
| What he calls me | working | For each personality. In Kids Mode only a name a parent typed |
| Shake to talk | limited | Android gives no sensor in the background unless something keeps Ultron running. Jogging with the screen on may start it |
| Flip to quiet | working | It never touches a call |

## Stage 33 - Ideas, gifts, a dashboard, delayed commands, ringtones, switching apps (2.13.0, not released)

Nothing here was tried on a phone. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file. Quick checks on the computer: the new sentences reach the right command, and the everyday offline sentences did not change.

| Feature | Status | Notes |
|---|---|---|
| I'm bored | working | Three ideas from memories, notes, habits, the list of calls and Ultron's games. A call still asks |
| Gift ideas | working | A small list on the phone, or Gemini when that is allowed in Privacy. Prices are estimates of the AI, and nobody looks in a shop |
| Dashboard main screen | working | Shown in a new chat. How smooth it is was not measured |
| Commands with a delay | working | Up to 30 days ahead and 20 at a time. After a restart a command that is up to 15 minutes late is still done, and for a later one the user is told |
| Ringtones by voice | limited | Only sounds and songs that are files on the phone. A song in Spotify or YouTube is not a file. A Galaxy with two SIM cards may keep a separate ringtone for the second one |
| Back to an app, previous app | working | |
| Next app | limited | Android has no such button, so Ultron remembers the last ten apps while the switch is on |

## Stage 34 - Usual app, promises, stickers, expression, human-robot voice, snippets, find on screen, screen on the TV (2.14.0, not released)

Nothing here was tried on a phone. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file. Quick checks on the computer: 30 new sentences reach the right command, the moving stickers' file format opens in another program, and the robot layer was measured (below).

| Feature | Status | Notes |
|---|---|---|
| Usual app for each person | working | Known after two messages with the same app, or chosen by the user. "No, WhatsApp" asks again with the other app |
| Catches what you promised | working | Only sentences with a time word such as "later" or "tonight". In Hebrew it knows about 30 verbs, and "I need to" with any verb |
| Stickers for WhatsApp | working | Two packs of 24, because WhatsApp keeps still and moving ones apart. The files meet the size rules of WhatsApp (512 x 512, at most 33 KB still and 457 KB moving), and the drawings were looked at. WhatsApp itself was not tried. Rules and sources: `docs/STICKERS.md` |
| Speaks with expression | limited | Android's documentation promises no speech marks (SSML), so each part of a sentence gets its own speed, pitch and pause. A single word inside a part cannot be stressed. In the own voice only speed, loudness and pauses change |
| Human-robot voice | working | On for everyone, as the prompt asks, with a slider |
| Snippets by voice | working | Passwords, codes, cards and identity numbers are refused by patterns, which cannot find every secret |
| Find on screen | limited | He counts the part of the page that is visible, because an app does not tell what is further down. "Next" scrolls. Some apps do not tell where a letter stands, and then the whole text is marked |
| Screen on the TV | limited | Android lets only the phone's own page start or stop it. The big sign needs the accessibility service |

The robot layer, 60 Hebrew and 60 English recordings of real people, words that a speech recognizer got wrong: Hebrew 16.9% without it, 16.5% at 40% (the default) and 16.5% at 100%. English 10.7%, 10.2% and 10.7%. So it hides no words. It takes 0.8 ms for each second of sound on this computer. This says nothing about how nice it sounds, and it was not tried with the phone's own voices.

## Stage 35 - Notes app, podcasts, sleep times, humming, futuristic titles, sparks, data usage, translated messages (2.15.0, not released)

Nothing here was tried on a phone. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file. Quick checks on the computer: 45 sentences reach the right command, the new font has all 27 Hebrew letters, and the sleep times come out right from made-up nights.

| Feature | Status | Notes |
|---|---|---|
| New note in Samsung Notes or Keep | limited | Goes in with Android's official "share". Whether the app keeps it at once or asks is up to the app, and Ultron presses only a button called "save" or "done" |
| Add to a note that exists, read one note | limited | No official way exists, so it is opened through the accessibility service. With two notes of one name, or when the end of the note is not reached, nothing is written |
| Podcast controls | limited | Jumping works when the player allows it. Speed and episodes go through the player's own list or its buttons |
| Learns when I sleep | working | From Android's list of unlocks, after 6 nights. Charging times are not used, because they added nothing the unlocks do not show |
| Hum to find a song | limited | Google documents no way to start it. Ultron tries a name that may work, and otherwise opens the Google app and says what to touch |
| Futuristic titles | working | Handjet, `docs/FONT.md` |
| Touch sparks | working | Nothing runs while no spark is on the screen |
| Data usage | working | From the 1st of the month. A mobile company may count from another day |
| Translate incoming messages | working | ML Kit on the phone. Nothing is translated on a locked phone |

## Stage 36 - Styled notifications, calling a number on the screen, muting a chat, alarm before the first meeting (2.16.0, not released)

Nothing here was tried on a phone. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file. Quick check on the computer: 40 sentences were read, and the new commands do not take over "mute the phone" or "call Dani".

| Feature | Status | Notes |
|---|---|---|
| Notifications in Ultron's style | limited | Since Android 12 every custom layout sits inside Android's own frame. Reminders, routines and alerts get the layout. Timers and ringing alarms get only the core and color, because the running clock and the big Stop button belong to the standard one. With text above 130% the standard layout stays |
| Call a number on the screen | working | The text of the screen first, then digits in a picture (ML Kit). Not on private, banking or password screens |
| Mute a chat | limited | Android lets an ordinary app change no other app's channels. So notifications of the chat are snoozed until the end. A short sound may be heard, and what already waits cannot be brought back early. Only chats that sent a message are known. SMS chats are not muted |
| Alarm before my first meeting | working | The repeating rule is checked every evening at 20:00 and after that when Ultron looks again. A meeting added at night, after the last look, may be missed |

## Stage 37 - Saved answers, kids' stories, calendar clashes, answer cards, scheduled messages, downloads, whose number, big text (2.17.0, not released)

Nothing here was tried on a phone. Tested on the computer on 2026-12-23: see "Tests of stages 25-37" at the end of this file. Quick check on the computer: 35 command sentences, 20 sentences about scheduled messages and 26 questions for saved answers were read, and the mistakes found were fixed. The same check found an older bug, also fixed: a phone number that was said lost its first zero in "save the number ... as Dani" and "add contact ...".

| Feature | Status | Notes |
|---|---|---|
| Saved answers | working | Only answers of the cloud AI to general questions that stand alone, up to 200 for each person and 90 days. Anything with today, prices, news, records, presidents and the like is never saved. The age is shown and said. "Try again" asks anew |
| Stories for kids | limited | 8 heroes and ready-made parts, about 220-260 Hebrew or 300-370 English words, which should be 2-4 minutes. The length was not measured with a voice. The Hebrew was written for this app and nobody heard it yet. Other topics get another story, and he says so. The offline model is not used, because its Hebrew invents things |
| Clash warning | working | For adding, moving, the day plan and events from pictures. Whole-day events do not count |
| Answer cards | limited | Weather, timers, events, countdowns, rates and routines. They last until the app is closed, and the text stays |
| Scheduled messages | limited | The exact words, person, app and time are approved. WhatsApp and Telegram need the screen: when the phone is locked or in driving mode, a notification comes, and a tap after unlocking sends it. When the time stands at the end of the sentence it may belong to the message, so he shows both |
| Last download | limited | Android shows other apps' files only when they are media, in a picked folder, or still have a notification. Otherwise the phone's downloads page opens. App files are never opened |
| Whose number | working | Contacts and calls of the last year only |
| Big text mode | working | Every newer screen was looked at or checked for cut text in it, in both languages. The home screen gets large buttons, and four tabs stay |

## Tests of stages 25-37

On 2026-12-26, on the computer: 547 tests, 0 failed and 2 were skipped (they need real recordings and a real timetable). Lint and the debug APK build passed.

- Tested one by one (`EverydayRulesTest`): nights and quiet hours, the alarm before the first meeting, yearly and Hebrew dates, countdowns, habits, "quiet until", the sleep timer, expression, snippets, names, own personalities, downloads and declining with a message.
- Tested in the whole app (`GeneralTest`): muted chats, translated messages, stories in Kids Mode, calendar clashes, scheduled messages and saved answers.
- Found and fixed: the styled notifications were refused by Android and would not have been shown, the sleep timer did not stop the music when Android woke it more than a minute late, "quiet until" made a silent phone vibrate, "I drank coffee" counted as "drink water", a card number with one wrong digit could be saved as a snippet, and the currency card was unreadable.
- Looked at in both languages: 25 newer screens empty, ten of them full of long data, the answer cards, the display while charging and the styled notifications.
- Every other command of these stages ran in both languages with everything turned on. That shows that it does not break, not that every answer is right.
- Not tried at all: a phone, a TV, a camera, WhatsApp, Spotify and a real Gemini key.

## Tests of the watch app

On 2026-12-26, on the computer: the 561 tests of the phone app (2 skipped) and the tests of the watch app passed, with lint, and both apps were built.

- `WatchLinkTest`: 13 whole conversations with the real engine and registry and a pretend watch, among them every case in which a yes must not count.
- `SessionTest`, `WatchPicturesTest`, `TileTest`: the watch's own rules, 14 screens and the tile on the smallest round watch, in both languages. The tile was drawn with Android's own library.
- Not tried at all: a watch, the connection through Google Play services, the speech screen, the voice, the wrist sensor, the tile and the complication on a real watch face, installing, and the battery.

## Third round of tests, while the phone test is open

On 2026-12-26, on the computer: 593 tests, 0 failed, 2 skipped, and lint passed. Nothing here was tried on a phone.

- **A recorded wake word** was woken by doors and music, as the built-in one was before 1.6.2. It now also learns from 27 minutes of room sounds: about nine times fewer false wakes. Later that day a small network was added: again five times fewer from loud sounds and eight times fewer from speech, with the same misses (`docs/WAKE_WORD.md`). The app's code gives the same numbers as the script that measured it.
- **Plan my day:** an hour before 8:00 or an end after 22:00 was not respected. "Run at 7" became 8:00.
- **A birthday on February 29** was never celebrated in other years. It is now on the 28th.
- **The diary** wrote "I did 0 things" on a day with only questions. Now it writes nothing.
- **Hebrew messages that begin with ש** lost that letter: "תגיד לדני שלום" became "לום" (the question before sending showed it). Fixed in `That.kt` with a list of usual words, so a rare word can still lose it. **1.6.2 has this bug too:** take the fix to `main` with the fixes from the phone report.
- **"What can you do?" and the daily tip** showed unnatural examples for 97 commands, such as "How many days until date". They now have written sentences (`examples.txt`), and a test checks that Ultron understands every example that is shown.
- **Ordinary sentences** that were not understood: "What will the weather be tomorrow", "תכבה את המסך אחרי 5 דקות", "תריץ קדימה 30 שניות" and others.
- **"Remind me to call mom when I get home"** did not work, and in the other order Ultron only asked "when should I remind you?" at the door. Now the reminder comes there, once, and is then removed ("every time I get home" keeps it). Works for places, charging and Bluetooth, and needs the location "all the time" for places.
- **A survey of 220 ordinary sentences** found words that were taken into a name: "weather in Tel Aviv tomorrow" looked for the city "Tel Aviv tomorrow", "call mom on speaker" for a person "mom on speaker" (now it calls on the loudspeaker), and "cancel tomorrow's alarm" found nothing. An alarm that repeats is not ended by "tomorrow's alarm" without a question.
- **Calls on WhatsApp** (asked for on 2026-12-27), voice and video: "call Dani on WhatsApp", "video call Dani". **Not tested with WhatsApp itself.** It uses the call entry that WhatsApp writes in the phone's contacts, which WhatsApp does not document, so an update of WhatsApp can break it. Only people with such an entry can be called, no groups. Always asks first, on an unlocked phone.
- **Skipping one day of an alarm** ("skip tomorrow's alarm", "don't wake me up tomorrow"). The other days stay. The list of alarms shows it, and switching the alarm off and on brings the day back. **Limited:** only the next time that the alarm rings can be skipped, not a day further away.
- **"Call back" and "redial"** use the phone's own call list, only with phone history on. They ask first, and the name never goes to the AI. **"Open the WhatsApp chat with Dani"** only opens it. Neither was tested on a phone.
- **Three commands that the user asked for on 2026-12-27.** None was tested on a phone.
  - "Send an email to Dana saying hi" opens the email app with the address from the contacts. The user presses send. **Limited:** only people with an email address in the contacts. Without one, the email opens without an address and Ultron says so.
  - "Translate this page" translates the text on the screen, on the phone, without codes. Never on password, banking or private pages. **Limited:** to Hebrew or English, only what is visible now, and the language files are downloaded once.
  - "Speak Hebrew" / "תדבר באנגלית" sets the language of the answers, also in Settings > Voice. "Speak in my language" goes back. The screens stay as they are.
- **A third survey, of about 280 sentences:** weather for the weekend, rain, umbrella and outside temperature in Hebrew, lights by colour and percent, "set the AC to 22", timers by name, nearest places, "don't disturb me for an hour", bigger text, "download WhatsApp". "Wake me up at 6:30", said in the morning, now means the next morning and not 18:30.
- **A second survey, of 160 other sentences**, found more wrong meanings, now fixed: "call back mom" looked for a person "back mom", "change your voice" and "turn the volume down to 20" went to the smart lights, "add 3 tomatoes to the list" to a list called "the", and "turn on the boiler for half an hour" in Hebrew to a device with the time in its name. Also new: reminders of one day, "is there milk on my list", "how far is Haifa", "note to self", "how many cups in a liter".
- **Help:** topics of two words, such as "free time", were never found.
- New tests: `PlansAndFilesTest`, `FixWritingTest`, and events from a screenshot in `GeneralTest`, with an order hidden in the picture.
- Drafts for 2.0.0: `release/notes/2.0.0.md` and two privacy lines in `release/INSTALL.md`.
- 2.17.2: a song that only opens the search is pressed (`SongStarter`), and "tell Dani that he is late" is sent as "you are late" (`Asking.told`). Tested with a pretend music app only. How Spotify names its rows for accessibility is from memory.
- 2.17.3: first fixes from the phone (see `docs/USER_NOTES.md`), learning the contacts and searching the settings. **Not tested on a phone:** whether the phone's speech service really uses the names (Android calls it optional), the speed of the own voice, and whether the listening notification stays away.
