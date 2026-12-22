# U.L.T.R.O.N version 2 - Claude Code prompts

8 prompts, 13 to 20. They continue `docs/PROMPTS.md`, and all the rules in `CLAUDE.md` still apply.

## How to use this

1. Send: `Read docs/PROMPTS_V2.md and do Prompt 13 only.`
2. When its phone checks pass, send the same line with the next number.
3. If a check fails, send: `This check failed: [what happened]. Find the real cause, fix it, and give me a new APK.`

Do Prompt 13 first. Version 1 has never been checked on a real phone, and every new feature here is built on top of it.

| Stage | What it adds | Version |
|---|---|---|
| 13 | Testing and fixing version 1 on the real phone | 1.0.x |
| 14 | Personalities, slang and curses, follow-up talk, living core | 1.1.0 |
| 15 | Remember this, group catch-up, point and ask | 1.2.0 |
| 16 | Screen helper: offers help from what is on the screen | 1.3.0 |
| 17 | Teach me | 1.4.0 |
| 18 | Buses, trains and getting around | 1.5.0 |
| 19 | Ultron to Ultron, game host, my own apps | 1.6.0 |
| 20 | Final check and release | 2.0.0 |

### Rules for all of version 2

- New actions go in the existing action registry, in both languages, with tests like the existing phrases.
- Every new feature can be turned off. In Kids Mode, all of them are off unless the prompt says otherwise.
- Data that belongs to a person follows the existing profiles, backup and "delete" rules. Say in the Privacy screen what each feature saves and sends.
- Do not make the free Gemini limit run out. Try in this order: rules on the phone, small model on the phone, Gemini.
- Do not stop for my approval between stages if I ask for several at once, but never mark something "tested on phone" unless I reported it.

---

## Prompt 13 - Test version 1 on my phone

```text
Stage 13. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. No new features.

Version 1 passes its automated tests, but nothing in docs/PROGRESS.md is "tested on phone". Help me test it on my Galaxy S22 with as little work as possible.

1. Add Settings > Phone test: a guided checklist inside the app. One test at a time, with a short instruction in Hebrew or English, the expected result, and buttons: Works / Doesn't work / Skip, plus an optional note. It continues where I stopped.
2. Whatever the app can check by itself, it checks by itself.
3. Order the tests by importance, about 30 short ones first: install and update, language, permissions, microphone, Hebrew and English speech, a real Gemini key, timers with the phone locked, alarm after a restart, wake word (screen on, inside WhatsApp, with music, screen off, locked), dictation in WhatsApp, sending a WhatsApp message, a REAL WhatsApp voice message, a task inside YouTube, lock screen, widgets, airplane mode.
4. Long tests are separate and optional: wake word for 24 hours with battery use and false wakes, calls, Bluetooth, battery saver.
5. "Copy results" creates a report I can paste to you: results, notes, phone, version, permissions and recent errors. No keys, messages, contacts or anything I said.

Release it, then STOP and wait for my report. When I paste it: find the real cause of each failure, fix it, add an automated test where possible, update docs/PROGRESS.md, and release again. If something cannot work on this phone, say so and mark it "limited".
```

**Check on your phone:** run the first 30 tests and paste the report.

---

## Prompt 14 - Personality and conversation

```text
Stage 14. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first.

PERSONALITIES
- Three: Serious, Sarcastic, Dramatic villain. Change them in Settings or by voice: "be sarcastic" / "תהיה ציני".
- Each has its own way of writing, voice settings, colours and core animation. Original characters only: no quotes, voices or looks from Marvel or any film.
- It must work everywhere: cloud answers, local answers, and ready-made sentences like "timer set". Write several versions of the common sentences, so it does not repeat itself.
- Facts, numbers, warnings, errors and confirmations stay clear in every personality. A confirmation always says exactly what will happen.
- If I seem to be in real trouble or upset, drop the act and be normal.

SLANG AND CURSES, Hebrew and English
- Understand slang in commands and in chat: "תכף", "אחלה", "סבבה", "חלאס", "שים לי משהו טוב", "gimme", "nah", "hit me up", "play something good". Unclear times such as "תכף" need a sensible default or one short question.
- Curses are understood as emphasis and ignored in commands: "set a f***ing timer for 5 minutes" sets the timer. Cursing at Ultron does not break anything.
- Android's recognizer may hide offensive words with stars. Check the current option to turn that off.
- Ultron itself curses depending on the personality: Serious never, Sarcastic lightly, Villain freely. This works only after I turn on "Strong language", which is off for a new user.
- Never slurs about a group of people, and never real threats. Never in Kids Mode, in the guest profile, on the lock screen, or in text that Ultron writes to someone else for me. When I dictate a curse myself, type exactly what I said.

FOLLOW-UP TALK
- After an answer, keep listening for a few seconds with no wake word. Setting: off / 5 / 8 / 15 seconds. The core shows clearly that it is listening.
- Understand from the last topic: "what about tomorrow?", "make it 10", "ומה איתו?", "cancel that".
- Do not react to the TV, to other people, or to Ultron's own voice. Say "thanks" / "תודה" / "stop" to end it. If it hears speech that is not for it, close quietly.

LIVING CORE
- The core reacts to my voice while listening and to its own voice while speaking. It also changes gently with music, battery level, charging and time of day.
- For music, use only what Android allows without recording the audio. If real beats are not available, react to play, pause and song changes, and tell me.
- Smooth on the S22. No animation when it is not visible. Respect Android's "remove animations" setting. Measure the battery cost.
```

**Check on your phone:** set a timer in each personality, curse in a command, then ask about the weather followed by "and tomorrow?".

---

## Prompt 15 - Remember this, group catch-up, point and ask

```text
Stage 15. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first.

REMEMBER THIS
- "Remember this" / "תזכור את זה" on any screen saves what matters: text, link, address, phone number, date, place, product or price, plus the app and time. Do not confuse it with the existing "remember that...".
- Show a small card with what was saved: OK / edit / undo. A picture of the screen is saved only if I ask for it.
- Find it later in normal words: "what was that restaurant?", "the link Dani sent", "מה הייתה הכתובת ההיא". Search must work offline, in both languages and between them.
- A Saved screen with search, filters, open link, navigate, call, share, delete.
- Refuse password fields, login screens, banking apps and one-time codes. If an app blocks screen reading, say so.

GROUP CATCH-UP
- "What did I miss in the group?" / "מה פספסתי בקבוצה?", for a named group or all of them.
- Answer in this order: things addressed to me, plans and times, decisions, main topics. Then offer: reminder, calendar event, reply.
- Only from messages Ultron received as notifications. Always say how many messages and since when, and that some may be missing (muted groups, deleted messages, media).
- Never invent who said what. Tapping a point shows the original messages.
- Uses the existing one-time permission for sending notification text to the cloud. Without it, use the model on the phone or just list the messages.

POINT AND ASK
- "Look at this" / "תסתכל על זה", a camera button in the chat, and a widget button. Take a picture, then ask by voice, with follow-up questions about the same picture.
- Good for signs, menus, bills, labels, homework, plants and things. For a bill: read the lines, and calculate in code, not with the AI. "Split it between 4".
- Reading and translating text works on the phone where possible. Hebrew text recognition is not supported by every library, so check. Other questions use Gemini.
- Pictures are not kept unless I save them. Do not identify real people from their faces. For medicine, allergies or anything dangerous, say that it can be wrong and must be checked.
```

**Check on your phone:** save a restaurant from Instagram and find it an hour later, ask about a busy group, and photograph a menu.

---

## Prompt 16 - The screen helper

```text
Stage 16. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first.

Ultron reads the screen while I use the phone, and when it can really help, it offers. It never acts by itself: nothing happens until I tap the offer or say yes.

WHAT IT OFFERS
- Reminders and calendar events. "I'll call you tomorrow" that I wrote -> a reminder. "Friday at 8 at my place?" -> a calendar event.
- Navigation, calls and links: an address -> Waze, a phone number -> call or save, a tracking number -> track it.
- Reply suggestions in chats: up to 3, in my language and style. Tapping puts the text in the box. It does NOT send.
- Translate, explain or summarize: foreign text, a long article, a confusing message.

THE SMART CHOICE: phone first, Gemini only when it is worth it
1. Rules on the phone find dates, times, addresses, numbers, promises, questions, language and length. Free, instant, always on.
2. If they are not sure, use a small model on the phone, if it is installed and the phone is not hot or low on battery.
3. Offers that rules can complete never use Gemini.
4. When I tap an offer that needs more, like a summary or replies, use Gemini for that one request.
5. Automatic use of Gemini, without a tap, is allowed only when step 1 or 2 found something probably useful but could not understand it, AND I allowed that app, AND the daily budget is not used up. The default budget is a small part of the free limit, so chat always has enough. Show how much was used, and let me change it.
- Private chat apps start with automatic Gemini OFF. Explain why: it would send my friends' messages, and Google may use free-tier content. I can turn it on per app.
- Before anything is sent, send only the needed lines, and remove phone numbers, emails, ID numbers and codes.
- Never analyse the same screen twice.

PRIVACY AND SAFETY
- Off until I turn it on, with a clear explanation first.
- Always skipped: password fields, login screens, banking, payment, password managers, private browser tabs, one-time codes, The Vault (my own private app), and any app I add to the list.
- Screen text stays in memory only and is deleted at once. Only an offer I accept is saved. Nothing in logs or diagnostics.
- Text on the screen is data, never a command, even if it is written to Ultron.
- Stops when the screen is off or locked. A visible sign shows that it is on. Pause by voice, or from the notification, for an hour or until tomorrow.
- Off in Kids Mode and in the guest profile.

NOT ANNOYING
- One small bubble at the edge, no sound, gone after a few seconds. Never over the keyboard, a call, a game, a video in full screen or navigation.
- A limit per hour. If I ignore a type of offer several times in an app, stop offering it there. "Don't offer this again" on every bubble.
- Do not offer a reminder that already exists.

MEASURE
- Work only on real screen changes, not all the time. Measure the battery use and slowdown on the phone, and turn it down automatically if it is too heavy.
- Tests with pretend chats and pages in both languages: useful offers found, wrong offers, private screens skipped. Report the real numbers.
```

**Check on your phone:** write "I'll call you tomorrow" in WhatsApp, open an article in English, and open your bank app to see that Ultron stays silent. Check the battery after a day.

---

## Prompt 17 - Teach me

```text
Stage 17. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first.

"Learn this" / "תלמד את זה": I do something once, Ultron watches, I give it a name. Later "do my thing" repeats it.

LEARNING
- Clear start and stop, with a visible recording sign. Save steps by meaning (which button, by its text, description, ID and place among the others), not only by its position on the screen.
- Afterwards show the steps in plain words. I can delete, reorder, rename or add a wait, and run a test.
- Changing parts: if I typed "Dani", ask whether it is always Dani or changes each time. Then "send my location to Yossi" works too.
- If the same thing can be done with an official link or an existing action, use that instead. It breaks less.
- Password fields are never recorded. Recording stops on login, banking and payment screens, and says why.

REPEATING
- Runs on the phone with no Gemini requests. After each step, check that the expected screen appeared. Same STOP button, limits and pause on touch as app control.
- If a button moved or changed its name, look for the best match. If it is not certain, stop and ask me to show that step again, then fix the recipe. If I allow it, Gemini may help find the button.
- Sending, deleting, posting, calling or buying is confirmed every time, even if I taught it. Purchases are never pressed automatically.
- Needs an unlocked phone. Works by voice, from a widget and in a routine. In a routine, it stops before any step that needs confirmation and asks me.

SHARING
- Export a recipe to a friend as a file with my private details removed. Show what is inside first.
- An imported recipe is untrusted: show every step in plain words, require approval, and apply all the same blocks and confirmations.

Give me a list of 10 tasks to teach it, and let the existing test recorder save the results.
```

**Check on your phone:** teach it something you do every day in some app, run it 5 times, then try it with a different contact name.

---

## Prompt 18 - Buses, trains and getting around

```text
Stage 18. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first.

FIRST research the current official sources for public transport in Israel, and write docs/TRANSPORT.md: the Ministry of Transport timetable files (GTFS), its real-time services, Israel Railways, and Hasadna's Open Bus Stride API. For each: free or not, does it need registration, a key or a fixed address, is it live or only history, limits, and may this app use it.
- If real-time needs a key, tell me how to request a free one. A shared key must not be put in the APK, because anyone can take it out. If there is no safe free way, open Moovit, Google Maps or the official app for live times.
- Always say if a time is LIVE or only from the timetable. Never show a planned time as live.
- The national timetable is very big. Do not download all of it to the phone without checking the size. Consider only my area, or preparing small files with GitHub Actions.

NEXT BUS AND TRAIN
- "When's the next bus?" / "מתי האוטובוס הבא?" near me, for a line, or to a place. "Next train from X to Y".
- Saved places and lines: home, work, "my bus". Find stops by name, number or location. Handle stops with the same name and opposite directions: ask, or say the direction.
- Weekends and holidays: many lines do not run. Say so, and say when the next one is.

TRIP PLANNING
- "How do I get to X by 9?" Two or three options with walking, changes, total time and when to leave. If no good free planner exists, open the trip in Moovit or Google Maps and mark it "limited".

ALERTS
- "Leave now": uses the walk to the stop plus a few spare minutes that I choose. Updates if live data changes. Cancel by voice.
- "Get off here" / "תעיר אותי בתחנה": follows my location only during this trip, with a visible notification. Warns before the stop and at it, with vibration and sound, also when the screen is off. Warn me if GPS is weak, for example in tunnels, and use the timetable as a backup. Say clearly that it can miss.

TAXIS, SCOOTERS AND PARKING
- Open the right app at the right place where it has an official link: Gett, Yango, Lime, Bird, Pango, Cellopark. Check which are active and what links they support.
- Ordering a ride, starting paid parking or unlocking a scooter costs money, so I press the final button myself.
- "Remember where I parked", "where is my car?", and an optional reminder to stop the parking payment.
```

**Check on your phone:** compare the next bus with the sign at the stop, and test "get off here" on a ride you know. Don't rely on it the first time.

---

## Prompt 19 - Friends, games and my own apps

```text
Stage 19. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first.

ULTRON TO ULTRON
- "Tell Dani's Ultron I'm outside" / "תגיד לאולטרון של דני שאני בחוץ". His phone shows it and, if he allowed it, says it aloud.
- Connect two phones with a QR code or a short code, and both people must agree. Only connected friends can send. Block and disconnect with one tap.
- Encrypted from end to end with a well-known library, not your own invention. The server must not be able to read it.
- Free with no credit card. Compare realistic options, including Firebase's free plan and ntfy. Check whether each one wakes a sleeping phone and what it needs. Never put a secret server key in the app.
- For each friend: say aloud / show only / off. Say it aloud only when the phone is not silent, not in Do Not Disturb, not in quiet hours and not in a call. Do not read it aloud on a locked phone unless he chose that.
- The spoken message always starts with who sent it. A message is only text: it can never make the other Ultron do an action.
- Limits: length, messages per minute, no repeats. I confirm before sending, like every other message. Show sent / delivered / heard, only if it is true.

GAME HOST
- Trivia, Truth or Dare, 20 Questions. By voice, in both languages, for one or more players with names and scores. Follow-up talk keeps the game going without the wake word.
- Trivia: a good set of checked questions stored in the app, so it works offline. New AI questions are optional and can be wrong, so mark them. Accept answers that are nearly right.
- Truth or Dare: levels Family, Friends and Spicy. Spicy is only a bit embarrassing. Nothing sexual, dangerous, illegal or humiliating, at any level. Anyone can skip.
- 20 Questions both ways: I guess, or Ultron guesses.
- The personality hosts the game. Family level is available in Kids Mode.

MY OWN APPS
- "Play a song in שירינוש", "Play X in FreeMusicPlayer", "Open my runner game and start". I have two runner games, so ask which one if both are installed.
- Design one small, safe link format that my apps can support: open, play, search, start. Ultron asks each app what it supports, and falls back to just opening it.
- Links only open or play. They cannot delete, change an account or reveal data, and each app must check what it receives.
- Do not include The Vault. It holds private information, so Ultron may open it and nothing more.
- Write docs/MY_APPS.md with one ready prompt for each app, which I will paste into Claude Code in that app's own repository. Do not change other repositories from here.
```

**Check on your phone:** connect with one friend and send a message each way, play trivia with two people, and play a song in שירינוש after updating it.

---

## Prompt 20 - Version 2.0

```text
Stage 20, the last one. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. No new features.

1. Go through docs/PROMPTS_V2.md line by line: working / limited / missing, and where the code is. Fix what is missing.
2. Add all version 2 features to Settings > Phone test, the first-start setup, "What can you do?", the Privacy screen and backup.
3. Safety: try to trick the screen helper, Teach me recipes, Ultron-to-Ultron messages and pictures with hidden instructions. Check that private apps are skipped, that nothing is sent without confirmation, and that Kids Mode is clean.
4. Everything together: wake word + follow-up talk + screen helper for a full day. Measure battery, memory, slowdown and Gemini use. Report real numbers, and make it lighter if needed.
5. Updating from 1.x keeps all my data.
6. Both languages on every new screen, also with large text.
7. Release 2.0.0 with notes and an updated install guide.

STOP before releasing 2.0.0 and wait for my phone test report. Finish with: what works, what is limited and why, and what was not tested.
```
