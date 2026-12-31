# What the user asked for

The user's own requests and feedback, in the order they came, without private details. The full instructions are in `SPEC.md`, `PROMPTS.md`, `PROMPTS_V2.md` and `PROMPTS_V3.md`. The rules are in `CLAUDE.md`.
Quotes are the user's words. "Done" means built and tested on a computer. Only the phone report can say more.

## How the user wants to work

- "Finish all the prompts. Don't wait for my approval between prompts." Choose the recommended option, write it down, and go on.
- Before 2.0.0: stop, and wait for the phone test report.
- Send each published APK with its direct link.
- "From now on, whenever we publish a update - always send a notifacation to the user with it." Done in 1.6.64: Ultron itself tells about each new version (`UpdateNews`).
- No long tests or counting: "I don't want to do that. That's long.."
- Do not ask about the TV model again: "If I have a problem I'll tell you."
- Answer in the language of the last message, short and in plain words.
- Never add a permanent notification without a real need. This was asked for many times.
- Everything free. Nothing that needs a credit card.
- All numbers, notes and instructions belong in GitHub, because other AIs will work on this project too.

## Requests and bugs

| Asked | State |
|---|---|
| Speak about himself as male, and understand when spoken to as male or female | Done |
| Closed after a command was heard (1.0.1) | Fixed in 1.0.2. Android's regex differs from desktop Java |
| "I want Ultron to always be activitated!" and no "Listening" notification | Done in steps, last in 1.6.48: being the phone's assistant or having the accessibility service on is enough. Not confirmed on the phone |
| Look at similar projects on GitHub and take good ideas | `SIMILAR_PROJECTS.md` |
| Hebrew was heard as English ("masha") | Fixed several times, last in 1.6.15. Needs the user's new test |
| "Gemini has a problem right now" while online | Retry and other free models. The free limits remain |
| Without internet nothing worked. No 2 GB download | Fixed in 1.6.0, with tests that run offline |
| The repository is public, for free builds | Decided on 2026-12-23 |
| Wakes when nobody said his name, in quiet and loud rooms | 1.6.2 and 1.6.45, measured in `WAKE_WORD.md` |
| Make the TV work for all TVs | Stage 23, `TV.md` |
| Galaxy Watch 7 app | Built, module `wear` on the work branch. Published with 2.5.0 |
| WhatsApp calls, email by voice, translate the page, answer language | On the work branch |
| Hebrew alarms and other Hebrew commands did not work for a friend | Fixed in 1.6.3 and in the sentence rounds after it |
| More without internet and without Gemini, better precision, more abilities, "until I tell you to stop" | Rounds 1.6.4 to 1.6.63. On 2026-12-28: "Finish the round than stop." So no new rounds until asked |
| The screen helper's card did not show what it offers | Fixed in 1.6.15 |
| "What are the success rates? And the accuracy?" and measure what is not measured | `ACCURACY.md`, and a reading test in Settings > Phone test (1.6.63) |
| "Full screen when locked" turns itself off | 1.6.64: no longer needed when "Show over other apps" is on |
| A switch for each kind of offer of the screen helper | 1.6.64 |

## The eleven wishes of 2026-12-28

1. A more interesting core: 1.6.44.
2. Quicker answers, and 8. "0.1s instead of 2s": 1.6.42 and 1.6.46. Phone commands are quick. Answers from Gemini depend on Google.
3. "Allow it to actually curse me": 1.6.42. Off by default. Never for children, guests, on a locked phone or in messages to others, and never about body, health, family, religion or origin.
4. More modes that switch by themselves: 1.6.44 and 1.6.55 (`Situations`).
5. A smart AI that does more by itself and learns: 1.6.44, 1.6.50, 1.6.55 (`Learned`).
6. More without internet: 1.6.49 (encyclopedia), and most rounds.
7. Better quality, and 9. understands more accurately: most rounds.
10. Ignore background noise, "while being in the shower": the wake word in 1.6.45. How well the command after it is heard was not measured.
11. More while the phone is locked: 1.6.42 and 1.6.48.

## The last phone report (on 1.6.10)

38 work, 10 do not, 5 skipped, 5 not tested. What could be fixed was fixed in 1.6.15. The user should test these again: speaking Hebrew, free control of an app, stopping in the middle of an answer, the living core, voice notes.

## The voice (2026-12-29)

- The user wants Ultron to speak with a voice made from one short recording, not from 480 sentences. The spoken agreement sentence was removed at the user's request. The voice must still be the user's own or of a person who agreed.
- The user sent a recording of themselves saying film lines, and chose to use the samples made from it. It can be opened from 2.11.0 with `tools/voice/copy_voice.py`, but some sentences break, because the recording is acted. The user was told this and chose to keep the voice. Do not ask for another recording. The recording and the voice file are private and are not in this repository.

## One report for everything (2026-12-29)

- "Continue for now to everything after 2.0.0 like the watch, voice, etc. I'll send you the report for everything". So the user got a build with everything, for themselves only. Friends get nothing from it until the user says yes.

## 2026-12-30, before the phone test of 2.17.x

- Asking for a song on Spotify only opened the search. 2.17.2 checks that something plays, and otherwise presses the fitting result (`SongStarter`). Not tried with the real Spotify: phone test `play_song`.
- "Tell Matan on WhatsApp that he is ..." was sent as "he is ...". The user: "it's not understanding context". 2.17.2 writes it to the receiver (`Asking.told`), and Gemini is told to do the same. Unclear cases stay as they were said.
- The user wants an INSTALL file for Windows that puts the newest Ultron on the phone over USB, like the one for the watch.

## 2026-12-31, first notes on 2.17.2 (Galaxy S22). The full phone test report is still to come

- It crashed a few times: the "Permissions" button in "Who is calling" opened a page that does not exist. Fixed in 2.17.3, with a guard in `UltronRoot` and a test for every button.
- The touch sparks got stuck on the screen. Fixed.
- A curse came after "how are you", where it made no sense. Curses now depend on what was done (`Personality.kt`).
- Wishes, built in 2.17.3: a button that learns the contacts (`KnownPeople`), and a search in the settings (`SettingsSearch`).
- Found in the troubleshooting text, not mentioned by the user: the own voice closed the app (fixed), and the listening notification was back although Ultron is the assistant. Probably Android stopped both of Ultron's services after two crashes within a minute. Not proven. The report now says whether they are connected and why Android closed the app.
- The user also put 2.17.2 on a Xiaomi. Nothing was reported from it yet.
- 2026-12-31: "Publish 2.17.3 now please". The user said that everybody with the app already has 2.17.2, so the update installs in place. Whoever still has 1.6.x (the old application ID) is offered it too, and gets a second, empty app: the steps for moving are in `docs/DEVELOPER_VERIFICATION.md`.
