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
| Instant Hebrew / English switch, with RTL and LTR | working | On Android 13+ the system does the switch; needs a phone check |
| Empty central action registry with unit tests | working | |
| Permissions screen: explains each permission in both languages and shows if it is on | working | Permissions of later stages are listed but not requested yet |
| Install guide for friends (Auto Blocker, restricted settings, battery, Advanced Protection) | working | In the app and in release/INSTALL.md; exact Samsung menu names need a phone check |
| GitHub Actions: signed release APK with one permanent key | working | 0.1.0 was built and signed on 2026-12-22 |
| Signing key created and backed up (user step) | working | Public certificate SHA-256: bdade1e42a61addb76c6b672d86e296bec624dd12163e53de3abd2887cb6a746. Every release must show the same one |
| Public ultron-releases repo and limited access token (user step) | working | |
| Publishing APKs to ultron-releases | working | 0.1.0 published |
| In-app check for new versions and update button | working | Real update from 0.1.0 to 0.1.1 still needs a phone check |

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
| Flashlight | working | |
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
| Reminders | working | |
| Tasks, shopping list, custom lists | working | |
| Timers and alarms survive app close, screen off, battery saving and restart | working | Restart logic is tested with a fake clock. The real restart and battery saving need the phone check. |
| Exact alarm permission handling | working | |

## Stage 3 - Wake word and the glowing circle

| Feature | Status | Notes |
|---|---|---|
| Wake word engine comparison and choice | not started | |
| "Hey Ultron" / "היי אולטרון" detection, fully on the device | not started | |
| Free Colab training notebook with beginner instructions | not started | |
| Measured missed wakes and false wakes per hour | not started | |
| Installed phrases list and wake word model import | not started | |
| Free typed phrase (experimental, only if good enough) | not started | |
| Sensitivity slider and live test screen | not started | |
| Microphone foreground service with Pause / Stop notification | not started | |
| "Tap to wake Ultron" after a restart | not started | |
| Default assistant option (VoiceInteractionService) | not started | |
| Recovery from calls, other apps using the mic, Bluetooth, media, Samsung limits | not started | |
| Only while charging, quiet hours, battery limit | not started | |
| Tells the user if the system killed the service | not started | |
| Glowing core over any app, with optional beep and vibration | not started | |
| One-shot commands with an in-memory audio buffer | not started | |
| Full-screen activity when the screen is off or locked, safe commands only | not started | |

## Stage 4 - Dictation

| Feature | Status | Notes |
|---|---|---|
| Dictation into any text field, at the cursor | not started | |
| Start by voice, floating button or Quick Settings tile | not started | |
| Paste fallback that restores the clipboard | not started | |
| Refuses password fields and says why | not started | |
| Floating bar: mic, pause, undo, delete, send, done | not started | |
| Delete: tap = last word, long-press = only this session's text | not started | |
| Voice editing in Hebrew and English | not started | |
| Tells commands from normal text ("נקודה" cases), with tests | not started | |
| "Ultron send" / "אולטרון תשלח" | not started | |
| Real behaviour recorded for WhatsApp, Telegram, Samsung Messages, Chrome, Gmail, Instagram | not started | |

## Stage 5 - Notifications, messages and voice notes

| Feature | Status | Notes |
|---|---|---|
| Voice note test on the phone (built first) | not started | |
| "What did I miss?" / "מה פספסתי" | not started | |
| Notifications: read aloud, voice reply, dismiss, allowed apps | not started | |
| One-time codes and bank notifications hidden, never sent to the cloud | not started | |
| One-time permission before notification text goes to the cloud | not started | |
| Send in one sentence, with confirmation | not started | |
| SMS sending | not started | |
| WhatsApp sending: official link + Accessibility | not started | |
| Telegram sending (TDLib or Accessibility, user chooses) | not started | |
| Messages tab: contact picker, type or dictate, unread badges, voice replies | not started | |
| SMS history | not started | |
| WhatsApp history limited to notifications and sent messages, stated in the chat | not started | |
| Reply through the WhatsApp notification action | not started | |
| Real WhatsApp voice message with approve / again / cancel | not started | |
| Voice note "saying ..." in Ultron's voice, or the user's voice as fallback | not started | |
| Telegram voice message | not started | |
| Hold to record in the Messages tab | not started | |
| MMS audio check, or clear refusal | not started | |

## Stage 6 - Control inside any app

| Feature | Status | Notes |
|---|---|---|
| Read screen, one step, safety check, act, verify loop | not started | |
| Official app links preferred over tapping | not started | |
| Direct commands without the cloud: tap, scroll, type, back | not started | |
| "Show numbers" labels | not started | |
| Multi-step tasks with the cloud AI, screenshots only if allowed | not started | |
| Recipes: YouTube, Spotify, Waze, Google Maps, Instagram, WhatsApp | not started | |
| STOP button, "Stop" / "עצור", pause on touch | not started | |
| Step and time limits, stops when stuck | not started | |
| Blocked screens: passwords, login, banking, permission dialogs, own settings | not started | |
| Confirmation before sensitive actions | not started | |
| Ignores instructions found on screen, with trick-screen tests | not started | |
| Request counter and polite stop at the free limit | not started | |
| Screen summary | not started | |
| In-app test recorder: 20 tasks, 5 times each | not started | |

## Stage 7 - Live info, briefing and music

| Feature | Status | Notes |
|---|---|---|
| Weather | not started | |
| News from chosen RSS feeds | not started | |
| Sports scores | not started | |
| USD / EUR / ILS rates and conversion | not started | |
| Google / YouTube / Maps search | not started | |
| Navigation with Waze or Google Maps | not started | |
| Travel time | not started | |
| Calendar: read, add, change, delete | not started | |
| Morning Briefing / תקציר בוקר | not started | |
| Translation | not started | |
| Live conversation translation | not started | |
| Music control and what's playing | not started | |
| Play a playlist by name | not started | |
| Source, update time and last saved result shown | not started | |

## Stage 8 - Lock screen and widgets

| Feature | Status | Notes |
|---|---|---|
| Lock level for every registry action | not started | |
| Notification reading on the lock screen: off / names only / full | not started | |
| Android unlock screen, then the same command continues | not started | |
| Dictate while locked, unlock to send | not started | |
| Home screen widgets: mic, quick actions, last answer, mini chat | not started | |
| Lock screen widget | not started | |
| Lock screen notification with Mic, Flashlight and Timer | not started | |
| Quick Settings tile | not started | |
| No private text on the lock screen by default | not started | |

## Stage 9 - Smart home

| Feature | Status | Notes |
|---|---|---|
| Research table of official access routes | not started | |
| Common smart hub interface | not started | |
| Home Assistant | not started | |
| Google Home | not started | |
| SmartThings | not started | |
| Tuya | not started | |
| Switcher | not started | |
| Matter | not started | |
| Alexa and other brands through their own app | not started | |
| "Add device" screen with local network search | not started | |
| Unknown device types still shown | not started | |
| Sensors, energy, doors, vacuums, blinds, appliances, cameras | not started | |
| Official sign-in, encrypted tokens, disconnect | not started | |
| Smart Hub screen: rooms, real status, favourites | not started | |
| Voice control in both languages, Hebrew nicknames | not started | |
| Scenes with exact failure reports | not started | |
| Confirmation and unlocked phone for doors, gates and alarm systems | not started | |
| Local Wi-Fi control | not started | |
| Labelled demo mode | not started | |

## Stage 10 - Full offline mode

| Feature | Status | Notes |
|---|---|---|
| Offline speech recognition: Hebrew | not started | |
| Offline speech recognition: English | not started | |
| Model licences and credits | not started | |
| 40-sentence comparison test | not started | |
| On-device language model for simple chat | not started | |
| Smaller model choice, loaded only when needed | not started | |
| Model downloads: size, progress, resume, file check, delete | not started | |
| Automatic cloud / local switching, shows which brain answered | not started | |
| All listed features work in airplane mode | not started | |
| Immediate message when something needs internet | not started | |

## Stage 11 - Routines, profiles and extras

| Feature | Status | Notes |
|---|---|---|
| Routines by voice and on screen | not started | |
| Triggers: time, days, charging, battery, Bluetooth, place | not started | |
| Routine confirmation, test button, history, on / off | not started | |
| Routines cannot send, delete, buy or unlock alone | not started | |
| Proactive: meetings, low battery, flights | not started | |
| Find earbuds | not started | |
| Profiles for several people | not started | |
| Optional on-device speaker recognition | not started | |
| Kids Mode | not started | |
| Encrypted backup and restore, merge or replace | not started | |
| Send Feedback diagnostics with preview | not started | |

## Stage 12 - Final check and the APK for friends

| Feature | Status | Notes |
|---|---|---|
| Spec check, line by line | not started | |
| 250+ actions and 1500+ phrasings, counted honestly | not started | |
| Safety tests | not started | |
| Reliability tests, including 24 hours of wake word | not started | |
| Language check on every screen | not started | |
| Speed and battery measured | not started | |
| First-start setup for friends | not started | |
| Version 1.0.0 release and install guide | not started | |
| Android developer verification options explained | not started | |
