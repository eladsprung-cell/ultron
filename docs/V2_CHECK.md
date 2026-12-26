# Version 2 check, line by line

Checked on 2026-12-23 against `docs/PROMPTS_V2.md`. Code paths start at `app/src/main/java/app/ultron/assistant/`.

- **working**: built, and its automated tests pass. It does not mean "tested on phone".
- **limited**: works only partly, and the reason is given.
- **missing**: not in the app.

"Tested on phone" is written only where the user reported it. Nothing from stages 14 to 19 was reported yet.

## Stage 13: phone test

| Line | Status | Where, and why |
|---|---|---|
| Guided checklist, continues where it stopped | tested on phone | `core/phonetest/`, `ui/phonetest/` |
| The app checks what it can by itself | working | `PhoneTestBook.kt` |
| Long tests are separate | working | 24 hours of listening, everything together, calls, Bluetooth, battery saver |
| "Copy results" without private things | tested on phone | `core/backup/Diagnostics.kt`. Memory and Gemini requests were added in stage 20 |

## Stage 14: personality and conversation

| Line | Status | Where, and why |
|---|---|---|
| Three original personalities, in Settings and by voice | working | `core/persona/` |
| Own writing, voice, colours and animation | working | `ui/theme/Look.kt`. The voice is the phone's own, changed in speed and pitch |
| Everywhere, several versions, facts stay clear | working | The plain sentence stays inside the styled one |
| Drops the act when the user is in trouble | limited | Known phrases, and an instruction to the model |
| Slang, "תכף", curses inside commands | working | `core/command/` |
| Android's stars over curses | limited | The speech service may ignore the request |
| Strong language: off at first, never slurs, never for children, guests, the lock screen or other people | limited | In ready-made sentences it is certain. In Gemini's answers it is an instruction |
| Dictated curses stay as they were said | working | |
| Follow-up talk: off, 5, 8, 15 seconds | working | `core/chat/FollowUps.kt` |
| Does not react to a TV or to other people | limited | A real question from a TV can pass |
| The core follows voices | limited | Not every speech service reports loudness |
| The core follows music | limited | Play, pause and a new song. Android gives no beats |
| Still when hidden, or when animations are removed | working | `ui/core/CoreLife.kt` |
| Battery cost of the core | not tested | "Measure" in the core preview |

## Stage 15: remember this, groups, pictures

| Line | Status | Where, and why |
|---|---|---|
| "Remember this" on any screen | limited | `core/saved/`. Some apps show Android nothing. The title is a guess |
| Card with OK, edit, undo. Picture only on request | working | `ui/saved/` |
| Finding it in normal words, offline, between languages | working | `SavedSearch.kt` |
| Saved screen: search, filters, open, navigate, call, share, delete | working | `ui/saved/SavedScreen.kt` |
| Passwords, logins, banks and codes are refused | working | `core/control/Screen.kt`, `core/messages/MessageFilter.kt` |
| Group catch-up in the right order, with the number of messages and since when | limited | `core/messages/CatchUp.kt`. Only what arrived as notifications |
| Reminder, event, reply. Tapping shows the original messages | working | `ui/messages/CatchUpScreen.kt` |
| Never invents who said what | working | Every point must name real messages |
| Without permission for the cloud: the model on the phone, or a list | working | A list by rules. The small model invents facts, so it is not used here |
| Look at this: chat, voice, widget, follow-up questions | working | `core/look/` |
| Bills are calculated in code | working | `Bill.kt` |
| Reading text on the phone | limited | Latin letters only. Hebrew goes to Gemini |
| Not kept, no names from faces, warning for danger | working | The faces rule is an instruction to Gemini |

## Stage 16: screen helper

| Line | Status | Where, and why |
|---|---|---|
| Reminders, events, navigation, calls, tracking | working | `core/helper/OfferRules.kt`. Tracking: UPS and international post |
| Replies, translation, explanation, summary | working | Only after a tap. Replies go in the box and are not sent |
| Phone first, then the small model, then Gemini | working | `ScreenHelper.kt` |
| Automatic Gemini: off for chats, a daily budget, a counter | working | Settings > Screen helper |
| Phone numbers, emails, ID numbers and codes are removed first | working | `OfferRules.forCloud` |
| Never the same screen twice | working | |
| Private screens are skipped | working | 16 of 16 in the tests |
| Private browser tabs are skipped | limited | Only when the screen says so |
| Text is never a command | working | `ScreenHelperTest`, `WallsTest` |
| Visible sign, pause for an hour or until tomorrow | working | |
| Small bubble, limits, "don't offer this again" | working | |
| Not over calls, games, videos or navigation | limited | Android does not always tell |
| Battery and slowdown on the phone | not tested | Test "Everything together" |

## Stage 17: teach me

| Line | Status | Where, and why |
|---|---|---|
| Start, stop, visible sign, steps by meaning | limited | `core/teach/`. Some apps do not report touches |
| Plain words: delete, reorder, rename, wait, test | working | `ui/teach/TaughtScreen.kt` |
| Changing parts | working | One part by voice |
| Suggests an existing action instead | limited | Opening an app, WhatsApp, YouTube and navigation |
| Never passwords. Stops on login and bank screens | working | |
| Repeats without Gemini, checks each step, repairs one step | working | `core/control/AppTasks.kt` |
| Asks before sending, deleting, posting, calling. Never buys | limited | Recognized by words and IDs. A bare picture has neither |
| Voice, widget, routine | working | |
| Export without private details, import needs approval | working | Stage 20: invisible letters are removed from a foreign file |
| 10 tasks to teach | working | In the app, with the recorder |

## Stage 18: getting around

| Line | Status | Where, and why |
|---|---|---|
| Research | working | `docs/TRANSPORT.md` |
| Next bus and train | working | `core/transit/`. Needs the file that GitHub makes. Its runs since 2026-12-25 that were looked at all succeeded |
| Live or planned is always said | working | Stage 20: a late bus that is still on its way is now found by its live position |
| Weekends and holidays | working | Stage 20: names the holiday |
| Saved places and "my bus" | working | |
| Trips by a time | limited | Planned times and straight walks. Google Maps with one button |
| "Leave now" | working | `LeaveAlerts.kt` |
| "Get off here" | limited | `RideAlarm.kt`. It can miss. Stage 20: stops using the location three minutes after the stop |
| Taxis, scooters, parking payment | limited | Only Gett has a link with a destination. The user presses the last button |
| Where I parked, and a reminder | working | |

## Stage 19: friends, games, own apps

| Line | Status | Where, and why |
|---|---|---|
| Connect with a QR or a code, both agree, block, disconnect | working | `core/friends/`, `docs/FRIENDS.md` |
| End-to-end encryption with a known library | working | Google Tink |
| Free, no card, no secret in the app | working | ntfy.sh. The real server was not reached from the tests |
| Wakes a sleeping phone | limited | With the small permanent notification. Otherwise about every 15 minutes or later |
| Aloud, show only, off, and when to be silent | working | |
| A message can never make an action happen | working | `WallsTest`: this code has no link to commands, chat or AI |
| Asks before sending. Sent, arrived, heard | working | |
| Trivia, Truth or Dare, 20 Questions | working | `core/game/` |
| Own apps | limited | After each app was updated with `docs/MY_APPS.md` |
| The Vault is only opened | working | |

## Stage 20

| Line | Status | Where, and why |
|---|---|---|
| Everything in Phone test, setup, "What can you do?", Privacy and backup | working | "What can you do?" is made from the action list, so nothing can be left out. Friends' keys and messages, and pictures, are not in the backup on purpose |
| Tricks with hidden instructions | working | Screen helper, taught tasks, friends' messages and pictures. `ScreenHelperTest`, `TeachTest`, `LookTest`, `FriendLinkTest`, `WallsTest` |
| A full day with everything on | not tested | Needs the phone: Phone test > "Everything together" |
| Updating from 1.x keeps all data | working | `UpgradeTest`: every table of every older version. Settings names compared with 1.0.3 |
| Both languages and large text | working | `AppScreensTest` makes a picture of every screen |
| Release 2.0.0 | not done | Waits for the user's phone report |
