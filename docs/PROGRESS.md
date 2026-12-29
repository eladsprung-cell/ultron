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
| Encrypted backup and restore, merge or replace | working | Not inside: keys, smart home, voices, chats, alarms, reminders. |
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
| Hearing without internet | limited | Needs the phone's own language pack or Ultron's small file. The exact file is offered, and it waits for Wi-Fi by itself. Hebrew is 44 MB (was 72) and English 18 MB (was 136), measured in `docs/OFFLINE.md`. The files must first be published by the workflow "Hearing files" |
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
