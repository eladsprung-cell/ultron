# Spec check, line by line

Checked on 2026-12-22 against `docs/SPEC.md` and `docs/PROMPTS.md`. Code paths start at `app/src/main/java/app/ultron/assistant/`.

- **working**: built, and its automated tests pass. **None of it has been checked on a real phone yet.**
- **limited**: works only partly, and the reason is given.
- **missing**: not in the app.

## 1. Wake word

| Spec line | Status | Where, and why |
|---|---|---|
| "Hey Ultron" / "היי אולטרון" on the phone, app closed, screen off | limited | `core/wake/`. Missed 9 to 18% of computer voices. Not tried with real people. Android lets it start again by itself only when Ultron is chosen as the phone's assistant (Settings > Wake word > Always on) |
| Glowing circle, beep and vibration | working | `ui/wake/` |
| One-shot commands | working | `core/wake/WakeListener.kt`, `core/chat/ChatEngine.kt` |
| Change the wake phrase, such as "Hey Claude" | limited | Choosing Hebrew, English or both, and adding a model file. A typed phrase missed 93 to 100% in noise, so it was left out. `docs/WAKE_WORD.md` |
| Stops after silence or "Stop" / "עצור" | limited | `core/speech/SpeechToText.kt`. The phone's own speech service may stop earlier |
| Does not hear itself | working | The microphone is closed while he speaks |
| Hebrew and English in one sentence | limited | Depends on the phone's speech service. English words may arrive in Hebrew letters |
| Speaks the language the user spoke | working | `core/speech/Speaker.kt`, `core/speech/Language.kt` |

## 2. Brain and chat

| Spec line | Status | Where, and why |
|---|---|---|
| Chat with word-by-word answers, both voices | working | `ui/chat/`, `core/chat/ChatEngine.kt` |
| Own API key pasted in the app, and commands without a key | working | `core/brain/GeminiBrain.kt`, `core/security/ApiKeyStore.kt`. Not tried with a real key |
| Small model on the phone | limited | `core/offline/LocalBrain.kt`. Chat only, no actions. Good in English. Hebrew is translated both ways, and that was not measured. `docs/OFFLINE.md` |
| Remembers facts, "What do you remember?" | working | `core/memory/` |
| "What can you do?" reads the full list | working | Opens the list of all actions with a search, and says a summary. Reading 272 aloud would take many minutes |

## 3. Dictation, voice notes, messages

| Spec line | Status | Where, and why |
|---|---|---|
| Dictation in any app | working | `core/dictation/`. Real apps were not tried |
| "Ultron send" | working | `core/dictation/Sender.kt` |
| Delete button: a word, or all | working | `ui/dictation/DictationBar.kt` |
| Voice editing | working | `core/dictation/DictationParser.kt` |
| Voice note to WhatsApp or Telegram, heard before it is sent | limited | `core/messages/VoiceNote.kt`. Presses the other app's own buttons, which may change |
| Voice note by SMS | missing | SMS carries no recordings. MMS has no reliable public way. Ultron says so and suggests WhatsApp or Telegram |
| Hold to record inside Ultron | working | Messages tab |
| Messages tab, unread badges, voice reply | working | `ui/messages/` |
| Chat history | limited | SMS: full. WhatsApp and Telegram: only what arrived as a notification or was sent from Ultron. They give other apps no history |

## 4. Phone commands

| Spec line | Status | Where, and why |
|---|---|---|
| 250+ actions, 1,500+ phrasings | working | **272 actions. 1,521 written phrases, which cover 45,925 different sentences.** Counted by `PhraseTest` |
| Home, back, switch app, notifications, scroll, lock | working | `actions/PhoneActions.kt`. Needs Accessibility |
| Opening apps | working | `core/phone/AppFinder.kt` |
| Calls, WhatsApp and SMS in one sentence | working | `actions/PhoneActions.kt`, `actions/MessageActions.kt`. Always asks first |
| Flashlight, volume, brightness, silent, screenshot, recording | working | `actions/DeviceActions.kt`. Volume has only the steps the phone has |
| Wi-Fi, mobile data, airplane mode | limited | Opens the right panel. Android does not let apps switch these |
| "Where is my phone" | working | `core/schedule/RingService.kt` |
| Clipboard | limited | Android lets Ultron read it only while Ultron is on the screen |

## 5. Time and lists

| Spec line | Status | Where, and why |
|---|---|---|
| Timer, alarm with snooze, stopwatch, reminders | working | `core/schedule/`. Uses exact alarms |
| Tasks, shopping and own lists | working | `core/lists/` |
| Calendar | working | `core/calendar/` |
| Morning briefing | working | `core/info/Briefing.kt` |

## 6. Live information

| Spec line | Status | Where, and why |
|---|---|---|
| News, exchange rates | working | `core/info/`. The app's code read the real answers of all of them on 2026-12-22 |
| Weather | limited | `core/info/Weather.kt`. The real city search was checked, the real forecast was not |
| Sports, travel time | limited | Opens a search or the route. No free official service was found |
| Translation | working | `core/translate/`, on the phone |
| Google, YouTube and Maps search, navigation | working | `actions/InfoActions.kt`, `actions/ControlActions.kt` |

## 7. Control inside apps

| Spec line | Status | Where, and why |
|---|---|---|
| Opens any app and acts inside it | limited | `core/control/`. Free-form tasks need a Gemini key. Games and apps without readable buttons do not work |
| Buttons by name, scroll, search, type | working | `actions/ControlActions.kt` |
| Instagram, YouTube, Waze and Spotify examples | limited | `core/control/Recipes.kt`. Button names were not checked in the real apps |
| "What did I miss?" | working | `actions/MessageActions.kt` |
| Confirms, never types passwords, stops at login screens | working | `Safety` in `core/control/Screen.kt` |

## 8. Smart home

| Spec line | Status | Where, and why |
|---|---|---|
| Lights, TV, AC, plugs, locks, cameras | limited | `core/hub/`. Through Home Assistant. Nothing was tried with a real device |
| Switcher | limited | Boilers, plugs and Runner blinds. Other models: status only |
| Google Home, SmartThings, Alexa, Tuya directly | missing | No free access that fits an app for friends. They work through Home Assistant, or Ultron opens their app. `docs/SMART_HOME.md` |
| Movie mode, good night | working | Scenes. Doors are never locked or opened without a yes |
| Connecting an account in the app | working | Home Assistant |

## 9. Lock screen

| Spec line | Status | Where, and why |
|---|---|---|
| Works on a locked phone without going around security | working | `core/permission/Unlocker.kt` and the lock level of every action |
| Android's own unlock screen before sensitive actions | working | Not tried on a real lock screen |
| Lock screen widget | limited | The phone maker decides whether it is allowed. The notification buttons are the replacement |
| Home screen widgets with mic, actions, mini chat | working | `ui/quick/QuickSurfaces.kt` |

## 10. Offline

| Spec line | Status | Where, and why |
|---|---|---|
| Wake word, timers, lists, flashlight, apps | working | None of them asks for internet |
| Speech recognition without internet | limited | Hebrew: 20.8% wrong words. English: 9.9%. Needs a download. `docs/OFFLINE.md` |
| Local model | limited | See section 2 |
| Smart home on local Wi-Fi | working | Home Assistant, Switcher, Shelly, WLED |

## 11. Privacy

| Spec line | Status | Where, and why |
|---|---|---|
| All permissions optional and explained | working | `core/permission/`, `ui/setup/`. A test runs every command with nothing allowed |
| Wake word only on the phone, nothing kept | working | `core/wake/WakeListener.kt` |
| Only chat text goes to the chosen cloud model | working | Screen text and notifications go only after a separate yes. Private results never go |
| Send Feedback without the key | working | `core/backup/Diagnostics.kt` |
| No passwords stored or typed | working | `Safety`, `MessageFilter`, `looksSecret` |

## 12. Extras

| Spec line | Status | Where, and why |
|---|---|---|
| Routines | working | `core/routine/`. A routine never sends, deletes or unlocks by itself |
| Music by voice | working | `core/music/Players.kt`. Depends on what the player allows |
| Meetings, low battery, flights | limited | `core/routine/Proactive.kt`. The battery is checked about once an hour. Flights only from the calendar |
| Find my phone | working | |
| Find my earbuds | limited | Only while connected. Otherwise the last known place |
| Live conversation translation | working | One person speaks at a time |
| Screen summary | working | Needs a Gemini key |
| Male, female or robotic voice, speed | limited | Android does not say which voice is male or female |
| Voice profiles, Kids Mode | limited | `docs/PROFILES.md`. Kids Mode limits Ultron, not the phone |
| Chat history and search | working | `ui/chat/HistoryScreen.kt` |
| Backup to Google Drive | working | An encrypted file, saved in Android's own window. By hand, not automatic |

## How it is built

WorkManager is used only for work that can wait, and AlarmManager for exact times. MediaProjection is not used, because Accessibility takes the picture. Both follow `docs/PROMPTS.md`.

## Prompt 12, items 3 to 6

| Check | What was really tested | What was not |
|---|---|---|
| Passwords, lock, confirmations, tricky text, key, Kids Mode | Automated tests for each | A real phone |
| No permissions, no internet | One sentence for every command except "turn on Kids Mode" is run with nothing allowed. All answer and none breaks | A real phone |
| Restart, app closed | Timers, alarms and reminders come back after a pretend restart | A real restart |
| Wrong key, free limit, retired model | Tested with a pretend Gemini server | A real key |
| Incoming call, Bluetooth, battery saver, 24 hours of wake word | The rules in the code only | All of it needs the phone |
| Every screen, both languages, normal and 160% text | Rendered and searched for cut-off text, and a sample was looked at | Samsung's own fonts |
| App start, wake to listening, first answer, battery | **No numbers yet.** The app now measures them itself: Settings > Send feedback | Everything. No numbers were invented |
