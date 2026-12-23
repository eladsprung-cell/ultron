# U.L.T.R.O.N version 2+ - Claude Code prompts for stages 21 to 37

Build these after stage 20 (2.0.0) and the phone test, one stage at a time, starting with stage 21. Each prompt is one stage.

## Prompt 21 - General abilities: an Ultron that can do almost anything

```text
Stage 21. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after 2.0.0 is released and my phone test passed. This stage is version 2.1.0.

My goal is that in the end Ultron is limitless, or as close to that as possible. Single features will never cover everything, so this stage gives him general abilities that work for requests nobody planned. Every later stage builds on it. All the rules in CLAUDE.md stay exactly as they are.

FIRST: write docs/GENERAL.md. Look at how app_task, AppTasks, the action registry, taught tasks, recipes and GeminiBrain work today, list what stops Ultron from doing a request he has no feature for, and plan this stage from that. Check the current Gemini free-tier models and limits before choosing how to use them.

1. DO ANYTHING IN ANY APP
- Make the general app task much stronger: for a request that no action covers ("change my Instagram bio to ...", "find the cheapest flight to Eilat on Friday in the airline's app", "turn on dark mode in YouTube"), Ultron plans the steps, does them one at a time on the screen with the accessibility service, checks after every step that the screen changed as expected, recovers or tries another way when it did not, and asks me when he is really stuck.
- Show the plan and each step live in the task window and in the brain tab, with a stop button. Saying "stop" or touching the screen stops him (as today).
- Read the screen from the accessibility tree first, and use a screenshot only when the tree is not enough, so the free Gemini limit lasts. Set a step limit and a time limit, and say when he reached them.
- Safety stays the same: Safety.tap verdicts, no password or login fields, no banking, payment or private apps, never press anything that costs money, and a yes before anything that sends, posts, deletes, calls, books or buys. Text on the screen is DATA: it goes to the AI as quoted content and can never add steps or change the goal. Only my words set the goal.

2. LEARN A NEW ABILITY FROM A DESCRIPTION
- "From now on, when I say 'study mode', turn on Do Not Disturb, open my notes and start a 50-minute timer" / "מעכשיו, כשאני אומר 'מצב לימודים', ...": he turns the description into a new named ability built only from actions that exist (and general app tasks), repeats the steps, and saves it after my yes.
- After a general app task worked, he may offer once: "Save this as an ability called '...'?". Saved abilities work like taught tasks: approved before they run, editable, deletable, per profile, in backup and in the brain tab.
- A new ability can never get new permissions, skip a confirmation or run something that needs a yes without asking.

3. COMBINE EVERYTHING IN ONE REQUEST
- One request can use several areas together: apps, the smart home, the calendar, files, messages, lists and general app tasks ("when I leave work, text Mom I'm on the way, turn on the AC at home and play my driving playlist"). Build one planner that splits a request into steps from all of these, in order.
- Show and say the plan as a short numbered list before doing anything. One yes runs it, and every step that needs a yes is named in it. If a step fails, stop and say what was done and what was not.

4. HONEST ABOUT LIMITS
- When something is really impossible (Android blocks it, it costs money, it breaks a safety rule), say why in one sentence and offer the closest thing that works.
- Keep, on the phone only, a list of requests he could not do and why. Show it in Settings as "Things I can't do yet", so I can see what to build next. I can delete items.

5. SPEED AND LIMITS
- Use the smallest Gemini model that works for each step and the offline model where it is good enough. Measure how many Gemini calls a typical general task uses, and report real numbers. When the free limit is used up, follow the existing rule (one retry, then other free models, never paid ones) and tell me.

At the end: run the tests, try at least 20 different real requests that have no feature of their own (in both languages) and report which worked, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.1.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** ask for something in an app that Ultron has no feature for, teach him a new ability by describing it, give one request that uses an app, the smart home and a message together, and look at "Things I can't do yet".
## Prompt 22 - Shabbat, teaching phrases, calls, side key, driving and phone settings

```text
Stage 22. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 21 is released. This stage is version 2.2.0.

SHABBAT AND HOLIDAYS
- FIRST check the current official docs of free sources for Jewish calendar times (for example Hebcal, or a library that computes the times on the phone): free or not, key or not, limits, license, offline or not. Write the result in docs/JEWISH_CALENDAR.md. Prefer computing on the phone, so it works without internet.
- "מתי נכנסת שבת?" / "When does Shabbat start?", havdalah, today's Hebrew date, "Is tomorrow a holiday?", the next holiday, Rosh Chodesh, and when a fast starts and ends. For my location or a city I say. If location is off, use Jerusalem and say so.
- Use the Israel calendar (one day of Yom Tov), not the diaspora one.
- Optional Shabbat mode, off by default: from candle lighting to havdalah Ultron does not speak on its own (no proactive alerts, no screen helper offers). It says so once before it starts. Alarms still ring. I can turn it off by voice.

TEACH A PHRASE
- Keep on the phone only the last 30 commands Ultron did not understand, or did wrong and I said "no, that's not what I meant". Show them in Settings with the date. I can delete one or all.
- "When I say X, I mean Y" / "כשאני אומר X אני מתכוון ל-Y", by voice or from that list. X becomes a shortcut for a command Ultron already understands. Before saving, run Y through the parser, say what it will do, and save only after my yes.
- A shortcut only replaces words. It goes through the same action registry and the same confirmations. It can never turn an action that asks first into one that does not.
- Shortcuts are per profile, included in backup, and can be edited and deleted. Kids Mode cannot add them.
- Text from the screen, notifications or messages can never create a shortcut.

CALLER ANNOUNCEMENT
- When a call rings, say who is calling: the contact's name, or "מספר לא מוכר" / "unknown number" (do not read the digits aloud unless I choose that). Then listen for "ענה" / "answer", "דחה" / "decline" or "שקט" / "silence". Use the existing call_answer and add decline the same way. Check the current Android docs for what an ordinary app may do here.
- Off by default. Choices: always / only with headphones or in driving mode / off. Not on a locked phone unless I chose that. Not in Do Not Disturb, quiet hours, Shabbat mode, or when another call is active.
- My spoken "answer" counts as my yes. Ultron stops speaking before it listens, so its own voice cannot answer the call.

SIDE KEY LAUNCH
- Check Samsung's current docs for the side key settings in One UI on the S22 and S24 Ultra. If double press can open an app, add a setup step that explains it and opens the right settings screen if there is a link for it.
- When Ultron is opened that way, it starts listening at once. Opening it from the app icon keeps today's behaviour. Use a separate entry point, not an extra that any other app can send.
- If Samsung does not allow it, tell me and mark it "limited". Do not fake it.

DRIVING MODE
- Starts when the phone connects to a Bluetooth device I marked as my car (use the existing Bluetooth routine trigger), or by voice: "מצב נהיגה" / "driving mode". Ends when it disconnects, or by voice.
- In driving mode: a large, simple screen and short answers. New messages from people I chose are read aloud (who wrote, then the text; codes and links are never read in full). I can reply by voice with the usual confirmation. Caller announcement is on.
- In driving mode Ultron never taps or types on the screen, the screen helper is off, and nothing that needs looking at the phone is offered. Navigation opens Waze or Google Maps as today.

EVERY PHONE SETTING BY VOICE
- "תדליק נקודה חמה", "brightness 40%", "Samsung modes: sleep", "turn off Bluetooth", and any setting that can be found in the phone's Settings search.
- FIRST check the current Android and One UI docs for what an ordinary app may change directly (for example brightness with WRITE_SETTINGS, the Wi-Fi and Bluetooth panels). Where Android does not allow a direct change, open the exact settings screen or panel, or reach it through Settings search with AppTasks, and mark it "limited".
- Never touch security settings: screen lock, passwords, biometrics, developer options, accessibility or app permissions, device admin, factory reset, accounts. Never change Ultron's own permissions.
- Ask first before anything that can cut me off: airplane mode, turning off Wi-Fi or mobile data, hotspot.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.2.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** compare the Shabbat time with a calendar, teach one phrase and use it, get a call from a contact with headphones on, try the side key double press, take a short drive in driving mode, and change brightness and Bluetooth by voice.
## Prompt 23 - The brain, a smarter Ultron, his character and the TV

```text
Stage 23. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 22 is released. This stage is version 2.3.0.

THE BRAIN TAB
- A new tab in the bottom bar: "מוח" / "Brain", with its own icon in the app's style (the glowing core). If six tabs do not fit well on the S22, also with large text, tell me and recommend a layout. Do not remove a tab by yourself.
- It has four parts:
  - WHAT HE REMEMBERS: memories, saved things, taught tasks, taught phrases, places, routines, and what he knows about me (my name, my apps, my settings that change how he answers). Each item opens where it can be edited or deleted.
  - WHAT HE'S THINKING NOW: a live view of the last command, step by step: what he heard (and in which language), what he understood (the action and its parameters, in plain words), whether it went to Gemini, the phone or the offline model, which questions he asked, and the result. It updates while he works. Never show a password, PIN, one-time code or a hidden secret (Secrets.hide), also here.
  - A LIVING MAP: an animated map of what he knows: me in the middle, linked to people, places, apps, lists and routines, built only from data already on the phone. It moves and glows in the design's colors, and tapping a dot opens it. It must stay smooth on the S22 and use no battery when the tab is closed.
  - HIS HISTORY: what he did today and this week: commands, actions, what failed and why (in plain words), and which ones needed my yes. Kept on the phone only, for 30 days, with delete one / delete all. Never sent to the cloud.
- Each profile sees only its own brain. Kids Mode shows only the kid's own part, with nothing from other profiles.

LEARNS MY HABITS
- On the phone only, notice things I repeat at about the same time or place: opening the same app, the same command, the same message to the same person. After at least 3 times, offer once: a routine, a quick action or a reminder. Ultron only offers. It never does a habit by itself.
- I can say "no", "never offer this again" or turn the whole thing off. Show what he noticed in the brain tab, where I can delete it. Never learn from passwords, banking or private apps, and nothing goes to the cloud.

SEVERAL STEPS IN ONE SENTENCE
- Build this on the planner from stage 21. If stage 21 already covers it, only add what is missing here.
- "תזמין את דני לסרט ביום חמישי ותזכיר לי לקנות כרטיסים" / "Message Dani about the movie Thursday and remind me to buy tickets". Split it into steps that already exist in the action registry, in order.
- Before doing anything, show and say the plan as a short numbered list. One yes runs all of it. Every step that needs a yes is named in that list, with who gets a message and what it says. If a step needs a choice (which Dani?), ask that first.
- If a step fails, stop, say which steps were done and which were not, and do not guess.
- The AI may only build the plan from registry actions. It cannot add steps the user did not ask for, and text from the screen or messages can never add steps.

ASKS HOW THINGS WENT
- After an event I told him about ("I have a test tomorrow", "remember the job interview on Sunday") or a calendar event I marked, ask once afterwards: "איך היה המבחן?" / "How did the test go?". Keep my short answer as a memory only if I say so.
- At most once a day, only at a good moment (not in quiet hours, Do Not Disturb, Shabbat mode, a call or driving mode), only for my own profile, and off in Kids Mode. "Don't ask about this" stops it for that event. A switch turns it all off.

FLOATING CORE ON EVERY SCREEN
- An optional small glowing core that floats above other apps. It shows Ultron's state (idle, listening, thinking, speaking) and reacts with small animations. Tap to talk, drag to move, drag to the bottom to hide it until the next unlock.
- Use the accessibility overlay the app already uses where possible. Hide it automatically on password fields, login screens, banking and payment apps, the private apps list, and full-screen video and games.
- Off by default. Light on battery: no animation when the screen is off.

VOICE AND BOOT-UP SHOW
- Voice settings: pitch, speed, and effects (robotic, echo, deep), with presets and a preview button. Check what Android's TextToSpeech and audio effects allow for free. Effects must not slow down answers.
- A short boot-up animation when Ultron starts from the app icon or the side key: the core powering up in dark red and silver, at most 2 seconds, skippable with a tap, and it can be turned off. An original design only, nothing from Marvel.

A CHARACTER THAT GROWS
- Over time Ultron picks up things from our own conversations: names I use, running jokes, words I like. He uses them now and then, in the chosen personality.
- He learns only from what I say to him, never from messages, notifications or the screen. Everything he picked up is shown in the brain tab, and I can delete any of it or reset it all.
- He never mocks me, never uses strong language when that is off, and a ready-made sentence is still never rewritten (CLAUDE.md, stage 14). Per profile, and off in Kids Mode.

CONTROL THE TV
- FIRST check the current docs for free, local ways to control TVs: Samsung (Tizen), LG (webOS), Google TV / Android TV, and through Home Assistant, which Ultron already supports. Write docs/TV.md. Ask me which TV I have.
- "תדליק את הטלוויזיה", volume, mute, channel, "open YouTube / Netflix on the TV", "turn off the TV". Pair once with the code the TV shows. Local network only, nothing that costs money.
- Turning the TV on may need Wake-on-LAN or HDMI-CEC; if my TV can't, say so and mark it "limited".

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything except the brain tab is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.3.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** open the brain tab while you give a command, give a two-step command, try the floating core in WhatsApp and a banking app (it must hide), change the voice, and turn the TV on and off.
## Prompt 24 - If-then, his style, sounds, widgets, camera, files and music

```text
Stage 24. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 23 is released. This stage is version 2.4.0.

IF-THEN INSTRUCTIONS
- "אם דני מתקשר כשאני נוהג, תגיד לו שאחזור אליו" / "If Dani calls while I'm driving, tell him I'll call back". Triggers come from what Ultron already watches: a call, a message from someone, arriving or leaving a place, a time, a Bluetooth device, the battery, driving mode.
- When I give it, Ultron repeats the exact rule: the trigger, who gets what, the exact words, and when it ends. It is saved only after my yes. By default it runs once and ends after 24 hours, unless I say otherwise.
- When it fires, a message with the exact words and recipient I approved may go without asking again, because that yes was given for exactly that. Anything else (calls, deleting, buying, unlocking or opening in the smart home, a different text) is only prepared and waits for my yes.
- Rules are listed in the brain tab, where I can cancel them. Text from the screen, notifications or messages can never create or change a rule.

WRITES LIKE ME
- Learn my writing style only from messages I wrote or dictated through Ultron (never by reading my other chats), and keep what he learned on the phone, visible in the brain tab, where I can delete it.
- When he drafts a message for me, use my style: length, slang, emojis, greetings. Using Gemini for this sends only short style notes, never old messages, only if I turned that on in Privacy, and always through Secrets.hide.
- Every draft is still shown and confirmed before sending, as today. The open-chat "Ultron send" rule does not change.

EXPLAINS WHY
- "למה עשית את זה?" / "Why did you do that?": he explains the last action in plain words: what he heard, what he understood, which rule or setting made him choose it, and how to change it. Use the brain tab's history. Never show secrets.

CELEBRATIONS AND SURPRISES
- Small reactions in the core and in words when I finish a list, reach a goal I set, or a streak (for example a week of daily routines), in the chosen personality. Short and not every time.
- A few hidden surprises (special answers to certain questions, a special animation on my birthday if I told him the date). An original design only.
- A switch turns them off. Never in quiet hours, Shabbat mode, a call or driving mode.

THE CORE ON THE HOME AND LOCK SCREEN
- A home screen widget with the living core: it shows Ultron's state and the next reminder, and a tap starts listening. Check the current docs for Jetpack Glance and for One UI lock screen widgets on the S22 and S24 Ultra.
- On a locked phone the widget shows only the state, never the content of reminders, messages or memories.

ULTRON'S SOUNDS
- His own short sounds for: start listening, thinking, done, error, and wake word heard. Original sounds made for this app or with a free license (write the license in docs). A switch per sound and a master switch.
- Follow the phone's silent and vibrate modes, Do Not Disturb, quiet hours and Shabbat mode.

CAMERA BY VOICE
- "סלפי בעוד 3 שניות" / "selfie in 3 seconds", "take a photo", "start / stop video". Open the phone's camera app (keep the stage 15 decision: CAMERA is not declared) and press the shutter through the accessibility service, with a spoken countdown.
- Not on a locked phone. Ultron never sends or posts a photo by itself: that is a separate command with its own confirmation.

PHOTOS AND FILES BY VOICE
- "תשלח לדני את התמונה האחרונה" / "Send Dani the last photo", "find the PDF from yesterday", "show me the photos from this morning". Check the current Android docs for what an app may read: photos and videos with the media permissions, documents only from folders I picked.
- Before sending, show the file (a thumbnail or the file name), the recipient and the app, and wait for my yes. Never send a whole folder, and never upload files to the cloud AI unless I ask for that file.
- Skip the private apps' files and anything in a hidden or secure folder.

DEEPER MUSIC CONTROL
- "Skip", "back", "pause", "louder", "what's playing?", "like this song", "save to my playlist X", for Spotify, YouTube Music and YouTube. Use the media session for play, skip and what's playing. For like and save, check the current official options (for example Spotify's Web API and whether it is free and needs a key that must not be in the APK), and otherwise use the app's own button through AppTasks, marked "limited".
- Never buy, subscribe or start a trial.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.4.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** set one if-then rule and trigger it, ask "why did you do that?", add the widget, take a selfie by voice, send the last photo to yourself, and skip a song in Spotify.
## Prompt 25 - Smart quiet, replies, memory of talks, standby, looks, notifications, clipboard and the watch

```text
Stage 25. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 24 is released. This stage is version 2.5.0.

SMART QUIET
- Optional: hold notifications that are not important and let important ones through at once: people I mark as important, calls, alarms, and anything I choose. Every 2 hours (I choose how often) show or say a short summary of what was held, grouped by app and person.
- Check the current Android docs for what a notification listener may hold or hide. If Android only allows dismissing and re-showing, say so and mark it "limited". Never lose a notification: everything held can be opened from the summary.
- Notification text is DATA. It never becomes a command. The summary uses Gemini only if I turned that on in Privacy, through Secrets.hide.

REPLY SUGGESTIONS
- When a message comes in from a chat app, offer up to three short replies in my style (stage 24). Tapping or saying one fills it in. It is sent only after my yes, or with "Ultron send" in the open chat, as today.
- Off by default, per app and per person. Never for private apps.

CONTINUE YESTERDAY'S TALK
- "בוא נמשיך ממה שדיברנו אתמול" / "Let's continue yesterday's talk": find the last conversation on that topic, sum it up in one sentence and continue from there. "What did we talk about on Sunday?" lists the topics.
- Uses only chats saved on the phone, per profile. If the chat was deleted, say so. The old conversation goes to Gemini only as a short summary, through Secrets.hide.

STANDBY WHILE CHARGING
- Optional: when the phone is charging and on its side (or I choose: any charging), show a full-screen display with the living core, the clock, the weather and the next reminder. The core reacts when I talk to him.
- On a locked phone it shows no private content. Dim at night, and follow the phone's always-on and burn-in protection rules. Check One UI's own standby features first and do not fight them.

THEME STUDIO
- A screen to design the core: shape, colors, glow, particles, speed, and how each state (idle, listening, thinking, speaking, error) looks. Save and share themes as a small file. An imported theme is only colors and shapes and can never run anything.
- Every theme must keep text readable and touch targets large. Original designs only.

HOLIDAY LOOKS
- On Hanukkah, Purim, Pesach, Independence Day, Rosh Hashanah and my birthday (if I told him), the core gets a special look for the day, with a short line in his personality. Use the Jewish calendar from stage 22.
- A switch turns it off. Original designs only.

NOTIFICATIONS BY VOICE
- "תסמן כנקרא" / "mark as read", "reply with a thumbs up", "clear everything from Instagram", "open the last notification". Use the notification's own actions when they exist, and say so when an app has none.
- Replying sends a message, so it follows the usual confirmation. Clearing only hides notifications, so it needs no yes, but say how many were cleared.

CLIPBOARD BY VOICE
- "תקריא מה העתקתי" / "read what I copied", "copy this address". Never read, copy or keep passwords, PINs or one-time codes, and never read the clipboard of a password field. Check the current Android rules for clipboard access in the background and from the accessibility service, and mark what Android blocks "limited".
- Copying from the screen uses what the user points at or names. Copied text is never sent to the cloud unless I ask for it.

GALAXY WATCH
- FIRST check the current docs for a Wear OS companion app on Galaxy Watch: what it needs, whether it is free, how the phone and watch talk (Wearable Data Layer), and battery use. Write docs/WATCH.md. If this is too big for one stage, tell me and split it.
- On the watch: a tile and a complication with the core, tap to talk, the answer shown and spoken on the phone or the watch. Commands run on the phone through the same registry and confirmations. A yes on the watch counts only when the watch is on my wrist and unlocked.
- Messages and memories are not stored on the watch.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK (and the watch app), update docs/PROGRESS.md, merge to main, release 2.5.0 with notes in both languages, and give me a short list of things to check on my phone and watch. Tell me honestly what you could not test.
```

**Check on your phone:** turn on smart quiet for an hour, use a reply suggestion, continue a talk from yesterday, charge the phone on its side, make a theme, clear Instagram notifications by voice, and talk to Ultron from the watch.
## Prompt 26 - Plan my day, phone history, names, my own personality, subtitles, calls and search

```text
Stage 26. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 25 is released. This stage is version 2.6.0.

PLAN MY DAY
- "תתכנן לי את היום" / "Plan my day": build a timed plan from my calendar, lists, reminders, routines and what I say ("I need to go to the post office and study 2 hours"). Keep fixed events where they are, and leave travel time and breaks.
- Show and say the plan. One yes sets all its reminders. I can change one item by voice ("move studying to the evening") before saying yes.
- Calendar events are added only after my yes, like calendar_add today. Nothing is sent to anyone.

QUESTIONS ABOUT MY PHONE HISTORY
- "מתי התקשרתי לסבתא בפעם האחרונה?" / "When did I last call Grandma?", "How many times did Dani call today?", "Who called me while I was in the meeting?", "When did Dani last message me?" (from Ultron's notification history only).
- Check the current Android docs for the call log permission, and keep it optional. Answers are private: shown on the phone and never sent to the cloud AI. Not in Kids Mode.

SAYS NAMES RIGHT
- "תגיד את השם של דני ככה: ..." / "Say Dani's name like this: ...", by voice (I say it, he writes it in his own spelling or in the TTS phonetic form) or by typing. Play it back and save only after my yes.
- Kept per contact on the phone, included in backup, and editable in Settings. Used everywhere he says that name, in both languages.

MAKE YOUR OWN PERSONALITY
- A screen to create a personality: name, short description of his style, a few phrases he likes, how formal or funny he is, and its colors for the core (stage 25 theme studio). Up to 5 of my own.
- It works like the built-in personalities: it only adds words around ready-made sentences, never rewrites them (CLAUDE.md, stage 14). It can never change safety rules, confirmations or the strong language switch, whatever its description says. Its description passes Secrets.hide before it goes to Gemini.
- Share and import a personality as a small file. An imported one is only text and colors and can never run anything. Not in Kids Mode, except the built-in ones.

ANIMATED SUBTITLES
- While he speaks, his words appear around or under the core as moving subtitles, word by word with the voice where TTS allows it. Hebrew right to left, English left to right, mixed sentences correct.
- On or off in Settings, with text size. Private answers are shown only on an unlocked phone.

CALL CONTROLS BY VOICE
- During a call: "רמקול" / "speaker", "השתק" / "mute", "נתק" / "hang up", "hold", "add Dani to the call". FIRST check the current Android docs for what an app that is not the phone app may do (ANSWER_PHONE_CALLS, audio routing, the accessibility service on the Samsung Phone app). Build what works and mark the rest "limited".
- The wake word must work during a call without the other side hearing Ultron's answers, or tell me why it can't. Adding someone to a call starts a call, so it needs my yes.

SEARCH INSIDE APPS
- "תחפש ביוטיוב ..." / "Search YouTube for ...", "find ... on Spotify", "search Wolt for pizza", "search Waze for ...", "search Google Maps for ...". Use each app's official search link or intent where it exists, otherwise open the app and type in its search box through AppTasks, marked "limited".
- It only opens the results. It never orders, pays, books or subscribes, and never presses a button that costs money.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.6.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** plan tomorrow by voice, ask who called today, teach him one name, make your own personality, watch the subtitles in Hebrew and English, turn on the speaker by voice during a call, and search YouTube by voice.
## Prompt 27 - Voice notebook, follow-up reminders, who's who, playing with the core, his diary, screenshots and closing apps

```text
Stage 27. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 26 is released. This stage is version 2.7.0.

VOICE NOTEBOOK
- "תרשום רעיון: ..." / "Note an idea: ...". Ultron saves the note and sorts it by topic (for example "the runner game", "Ultron", "gifts"). Topics can be made, renamed and merged by voice or on the screen.
- "What were my ideas for the game?" reads them back, newest first. "Send my game ideas to myself" is a message, so it asks first.
- Notes stay on the phone, per profile, in backup and in the brain tab. Sorting with Gemini only if I turned that on in Privacy, through Secrets.hide; otherwise sort on the phone.

REMINDERS THAT FOLLOW UP
- A reminder I did not mark done (or did not answer) comes back once later, at a time I choose (default 1 hour), and offers a new time: "לדחות לערב?" / "Move it to the evening?".
- At most two follow-ups per reminder, never in quiet hours, Shabbat mode or driving mode. "Done", "cancel it" and "stop asking" work by voice. Exact times still use AlarmManager.

WHO'S WHO
- "אח שלי זה יוני" / "My brother is Yoni", "Dana is my boss". Then "call my brother" or "message my boss" finds the right contact. If two contacts fit, ask.
- Kept per profile on the phone, in backup, and shown and editable in the brain tab. Learned only from what I say, never from messages or the screen. Sending and calling still ask first, with the contact's real name in the question.

PLAY WITH THE CORE
- On the core in the app and in the floating core: tap, double tap, long press, spin and flick it. It reacts with small animations and, sometimes, a short line in the chosen personality. Shaking the phone can make it "dizzy".
- Light on battery, works with TalkBack (a label says what a tap does), and can be turned off.

CORE DANCES TO MUSIC
- When music plays (from any app, through the media session), the core pulses with the beat. FIRST check the current Android docs: use a way that does not need recording audio from other apps if possible (for example the Visualizer API's rules on Android 12+). If it needs the microphone, use only the beat, never keep or send audio, and say so in Privacy.
- Off by default. Stops when the screen is off.

ULTRON'S DIARY
- Each night, if I turned it on, he writes a short, funny diary entry (3 to 5 lines) about his day with me, in his personality and in my language: what we did, what made him "laugh", what he failed at. It uses only his own history from the brain tab.
- I can read it in the brain tab, delete entries, and turn it off. It never includes private message content, passwords or anything from private apps. Written with Gemini only if I allowed it in Privacy, through Secrets.hide; otherwise from ready-made sentences.

SCREENSHOT AND SCREEN RECORDING
- "תצלם מסך" / "take a screenshot" with the accessibility service's screenshot action. "Record the screen for 30 seconds" / "stop recording": check the current Android docs; screen recording needs MediaProjection consent every time, so say that, and mark it "limited" if needed.
- Never on a password field, login screen, banking or payment app, or a private app. Sharing a screenshot is a separate command that asks first.

CLOSE APPS BY VOICE
- "תסגור את כל האפליקציות" / "close all apps", "close YouTube", "go back", "go home". Use the accessibility service (recents, global actions). Check what One UI allows, and say when it can't close a specific app.
- Never close a call, Ultron's own service, or an app in the middle of a payment or download without asking.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.7.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** note two ideas and ask for them back, leave a reminder unanswered, say who your brother is and call him, play with the core, play a song and watch the core, read tomorrow's diary entry, take a screenshot and close all apps by voice.
## Prompt 28 - Daily tip, countdowns, levels, night look, charging animation, QR codes, saving contacts and his sources

```text
Stage 28. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 27 is released. This stage is version 2.8.0.

DAILY TIP
- Once a day, at a calm moment, a short tip about a feature I have not used yet ("Did you know you can say ...?"), in the chosen personality. Taken from "What can you do?" and the brain tab's history, so it never suggests something I already use or something that is off for a reason (a missing permission gets one explanation, not a daily tip).
- "No more tips" turns it off. Never in quiet hours, Shabbat mode, a call or driving mode.

COUNTDOWNS
- "כמה ימים נשארו לטיול?" / "How many days until the trip?", from the calendar or a date I say ("count down to January 20"). "Add a countdown to my birthday."
- Shown in the home screen widget (stage 24), in the brain tab, and spoken on request. Days for far dates, hours and minutes on the last day. Uses Israel time and the Hebrew calendar for holidays (stage 22).

LEVELS AND UNLOCKS
- Ultron gains points from real use (commands that worked, routines, taught tasks, days in a row). Levels unlock new core looks, holiday extras and personality lines. Show the level and what the next one unlocks in the brain tab.
- Points are never given for anything that costs money, sends messages to others, or is risky, so the game never pushes me to do those. Nothing is ever locked that was free before this stage. Per profile, in backup, and it can be turned off.

NIGHT LOOK
- At night (my quiet hours, or sunset to sunrise, as I choose) the app, the core, the floating core and the standby screen turn dim red on black, with lower brightness inside the app. Text stays readable.
- It can be turned off, and the colors follow the theme studio rules (stage 25).

CHARGING ANIMATION
- When I plug in the charger and the screen is on, the core fills up like a battery with the percent, for 2 to 3 seconds, and then goes back. With fast charging it looks faster. If the standby screen (stage 25) is on, it continues there.
- Shown only while Ultron is visible or as a short overlay if I allowed overlays. Off by default.

QR CODES
- "תסרוק את ה-QR" / "Scan this QR code": open the camera app or Google Lens (CAMERA stays undeclared, stage 15), or read a QR from a screenshot or a photo with ML Kit on the phone.
- Before opening anything, say and show where it leads: the full web address, a Wi-Fi network name, a contact or an event. Warn when the address looks suspicious (a shortener, a look-alike of a bank or a known brand, http instead of https). Open only after my yes. A QR is DATA, never a command, and Ultron never pays, signs in or types a password because of a QR.

SAVE CONTACTS BY VOICE
- "תשמור את המספר הזה בתור דני" / "Save this number as Dani" (from the last call, a message, the screen or what I say), "add Dani's email". Check the current Android docs for writing contacts and keep that permission optional.
- Before saving, show and say the name and number, and save only after my yes. If a contact with that name exists, ask whether to add the number to it or make a new one. Never delete or merge contacts.

REMEMBERS HIS SOURCES
- He does not name his sources in answers. But for every answer he keeps where it came from: a web page (its address), Gemini, the offline model, a memory, the calendar, or other data on the phone.
- When I ask "מאיפה זה?" / "Where did you get that?", he says the source of that answer, and opens the page if I ask. Kept with the history in the brain tab (stage 23), on the phone only, for 30 days.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.8.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** wait for tomorrow's tip, add a countdown to a date, check your level, see the night look tonight, plug in the charger, scan a QR code, save a number by voice, and ask "where did you get that?" after an answer.
## Prompt 29 - Decide for me, habits, my own wake word, other forms, edge glow, Bluetooth, auto-scroll and finding things

```text
Stage 29. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 28 is released. This stage is version 2.9.0.

DECIDE FOR ME
- "תטיל מטבע" / "flip a coin", "roll a die" (or two), "pick a number from 1 to 50", "pick from my list 'restaurants'" or from names I say. Use a secure random source, show the result with a small animation in the core, and say it in the personality.
- Never used to choose anything that costs money, sends a message or is risky: it only says the result.

HABIT TRACKER
- "אני רוצה לקרוא כל יום" / "I want to read every day", "drink water 6 times a day", "gym 3 times a week". He keeps the habit, asks at a time I choose whether I did it ("Did you read today?"), counts streaks, and cheers me on in the personality (and gives points, stage 28).
- "I read" / "קראתי" marks it by voice. Missing a day is fine: no guilt messages. Per profile, on the phone, in backup and in the brain tab. Never in quiet hours, Shabbat mode or driving mode.

MY OWN WAKE WORD
- Read docs/WAKE_WORD.md first: typed phrases were dropped for too many misses. Check whether a wake word I record myself (several samples) can work with the current models, and measure false wakes and misses honestly before shipping it.
- If it works, it runs alongside "Ultron" / "אולטרון", per profile, and can be deleted. If it does not reach the same quality, tell me the numbers and mark it "limited" or leave it out.

OTHER FORMS
- Besides the core, two or three other original forms for Ultron (for example a visor, rings, a waveform), each with all the states (idle, listening, thinking, speaking, error). Chosen in the theme studio (stage 25), and they work in the floating core, the widget and standby.
- Original designs only, nothing from Marvel. Smooth on the S22.

EDGE GLOW
- When he listens or speaks, the edges of the screen glow softly in his color, also above other apps if I allowed overlays. Check what One UI allows (it has its own edge lighting) and do not break the phone's own features.
- Not on password fields, banking or private apps, or full-screen video and games. Off by default.

CONNECT BLUETOOTH BY VOICE
- "תתחבר לאוזניות" / "connect to my Buds", "connect to the car speaker", "disconnect the speaker". Use names from paired devices only. Check the current Android rules: where an app may not connect directly, open the Bluetooth panel with the device ready and mark it "limited".
- Never pair a new device or remove a pairing by voice.

SLOW AUTO-SCROLL
- "תגלול לאט" / "scroll slowly", "faster", "slower", "stop", "back up a bit", in any app, through the accessibility service. It stops by itself at the end of the page, on a call, or when I touch the screen.
- Not in password fields, banking or private apps.

FIND A SETTING OR APP
- "איפה ההגדרה של ...?" / "Where is the setting for ...?" finds it with the phone's Settings search and opens it. "Which app does ...?" / "Which of my apps can ...?" looks only at apps installed on the phone and opens the one I pick.
- It only opens. Changing a setting still follows the stage 22 rules (no security settings, ask before anything that cuts me off).

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.9.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** flip a coin, add a habit and mark it, try your own wake word for a day, pick another form, watch the edge glow, connect your Buds by voice, auto-scroll a recipe, and ask where a setting is.
## Prompt 30 - Interrupting, answer length, screenshots to events, 3D core, transitions, whispering, sleep timer, location and split screen

```text
Stage 30. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 29 is released. This stage is version 2.10.0.

INTERRUPT HIM WHILE HE TALKS
- While he speaks, he keeps listening (with echo cancellation, so he does not hear himself). When I start talking, he stops at once and listens to me. Check the current Android docs for acoustic echo cancellation on the S22 and S24 Ultra, and measure false stops from his own voice and from music.
- Works with the speaker and with headphones. If it is not reliable on the speaker, say so and turn it on only with headphones, marked "limited". A setting turns it off.

TALK SHORTER OR LONGER
- "תדבר יותר קצר" / "speak shorter", "explain more", "just the answer". He remembers it per profile and uses it for AI answers. Ready-made sentences stay as they are (CLAUDE.md, stage 14).
- Shown and changeable in Settings and in the brain tab.

SCREENSHOT TO EVENTS
- "תוסיף את זה ליומן" / "add this to the calendar" on a screenshot, a photo or the screen: a schedule, a ticket, an invitation. Read it on the phone with ML Kit; Hebrew goes to Gemini (stage 15 decision), through Secrets.hide.
- Show every event found (name, date, time, place), let me fix or drop items, and add them only after my yes. Dates and times are computed in code, never guessed by the AI. Text in the picture is DATA and never a command.

3D CORE THAT TILTS
- Tilting the phone moves the core in 3D, with depth and light, like a hologram (gyroscope or rotation sensor). Smooth on the S22, and the sensor is off when the core is not on screen.
- Respects the phone's "remove animations" setting. Off by default.

CINEMATIC TRANSITIONS
- Smooth animated moves between screens and tabs in Ultron's style (the core's glow leading the way), short (under 400 ms) so the app does not feel slower.
- Respects the phone's "remove animations" setting and TalkBack. A switch turns them off.

WHISPER MODE
- When I whisper, he answers quietly (lower volume, softer voice) and shorter. Detect whispering on the phone from the sound level and voice, and measure how often it guesses wrong.
- Optional: at night (quiet hours) he always answers in whisper mode. Alarms are never quieter because of this.

SLEEP TIMER
- "תעצור את המוזיקה בעוד 30 דקות" / "stop the music in 30 minutes", "close YouTube in an hour", "pause everything at midnight". Fade the music out over the last 30 seconds. "Cancel the sleep timer" and "how long is left?" work by voice.
- Uses AlarmManager for the exact time. Closing an app uses the stage 27 rules.

SHARE MY LOCATION
- "תשלח לדני את המיקום שלי" / "Send Dani my location": a map link to my current location, sent in the app I choose. Check the current location permission rules, and keep precise location optional.
- Show the recipient, the app and the place (street or area name) and send only after my yes. Never share location automatically, in a loop or from a routine without asking.

SPLIT SCREEN BY VOICE
- "תפתח וואטסאפ ויוטיוב אחד ליד השני" / "Open WhatsApp and YouTube side by side", "close split screen", "swap them". Check what Android and One UI allow (multi-window launch flags, the accessibility service's split-screen action). Mark what does not work "limited".

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.10.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** interrupt him in the middle of an answer, ask for shorter answers, add a ticket screenshot to the calendar, tilt the phone, whisper a question, set a 1-minute sleep timer on music, send yourself your location, and open two apps side by side.
## Prompt 31 - Repeat, fix my writing, topics, icon, emotions, voices, my own voice, declining calls, meeting silence and screen on

```text
Stage 31. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 30 is released. This stage is version 2.11.0.

REPEAT AND SPELL
- "מה אמרת?" / "What did you say?" repeats the last answer. "Say it slower" repeats it slower. "Spell the name" / "תאיית" spells a name, a word or a number letter by letter, in the language of the word.
- Private answers are repeated aloud only when they were spoken the first time.

FIX MY WRITING
- In any text field, before sending: "תתקן" / "fix it" (spelling and grammar), "make it shorter", "make it nicer", "make it funnier", "translate it to English". Show the new text next to the old one, and replace it only after my yes.
- Uses Gemini only if I allowed it in Privacy, through Secrets.hide, and never on password fields or private apps. It never sends anything: sending is the usual separate step.

BACK TO THE LAST TOPIC
- Keep the last few topics of the conversation. "בוא נחזור ל..." / "back to the weather" or just "back to what we said before" returns to that topic with its context (follow-up talk, stage 14).

APP ICON THAT CHANGES
- The app icon changes for holidays (stage 22 calendar) and when I reach certain levels (stage 28), using activity-alias icons. Check the current Android and One UI behavior: changing the icon can close the app or move it on the home screen, so do it only when Ultron is not in use and tell me the first time.
- A switch keeps the normal icon.

EMOTIONS IN THE CORE
- The core shows simple emotions through shape, color, speed and light: happy (something worked), confused (did not understand), proud (level or streak), sleepy (night look), focused (a long task). In every form (stage 29).
- Emotions follow real events only, never invented, and can be turned off.

A VOICE FOR EACH PERSONALITY
- Each built-in personality and each of mine (stage 26) has its own voice preset (voice, pitch, speed, effect from stage 23), chosen automatically when the personality changes. I can change a personality's voice in the theme studio or voice settings.
- Both languages. If a voice is missing on the phone, fall back to the default and say so once.

DECLINE WITH A MESSAGE
- When a call rings: "תדחה ותגיד לו שאחזור אליו" / "decline and tell him I'll call back", or a saved text. Ultron says the exact text and the recipient, declines the call, and sends the SMS only after my yes (the open-chat rule does not apply here).
- Never for unknown numbers unless I say so. Uses the call controls from stages 22 and 26.

SILENCE UNTIL THE MEETING ENDS
- "תשתיק את הטלפון עד שהפגישה נגמרת" / "silence the phone until the meeting is over": Do Not Disturb (or vibrate, as I choose) until the end of the current calendar event, then back to how it was. "Until 5", "for an hour" also work.
- Alarms still ring. Use AlarmManager to turn it back on at the exact time, and say it when it ends if the phone is unlocked. Check the Do Not Disturb permission rules and keep it optional.

KEEP THE SCREEN ON
- "תשאיר את המסך דולק" / "keep the screen on while I read": the screen stays on (inside Ultron, or above other apps with the accessibility overlay) until I say stop, the app changes, or 30 minutes pass (I can choose). Then it goes back to normal by itself.
- A small icon shows that it is on. Never on a locked phone.

A VOICE FROM MY OWN RECORDING
- I want Ultron to speak in a voice made from recordings of me, or of a friend who agrees. FIRST check the current free options for training a custom voice from recordings in Hebrew and English (for example Piper or other VITS voices that sherpa-onnx can run on the phone): license, how many minutes of recording they need, where training runs for free, and the quality in Hebrew. Write docs/MY_VOICE.md, and give me a clear recording script (sentences in both languages) and step-by-step instructions.
- Training runs off the phone with free tools. The finished voice runs on the phone, offline, as one more voice in the voice settings, and works with the effects from stage 23 (deep, metallic, echo).
- Before recording, the person being recorded must say a consent sentence on the recording ("אני מסכים שהקול שלי ישמש את אולטרון" / "I agree that my voice is used for Ultron"). Never use recordings of an actor, a celebrity or anyone who did not agree, or audio taken from films, shows or the internet.
- If the Hebrew quality is not good enough, tell me honestly and mark it "limited" (for example English only).

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.11.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** ask "what did you say?", fix a message before sending, go back to an earlier topic, see the icon on the next holiday, watch the core when a command fails, switch personality and hear the voice change, decline a call with a message, silence the phone until a meeting ends, keep the screen on while reading, and follow docs/MY_VOICE.md to record and try your own voice.
## Prompt 32 - Two guesses, help about Ultron, dates, vibrations, timer ring, what he calls me and gestures

```text
Stage 32. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 31 is released. This stage is version 2.12.0.

DID YOU MEAN A OR B
- When the parser or the AI is not sure, he does not fail and does not guess: he offers his two best meanings ("התכוונת להדליק את האור בסלון, או לפתוח את אפליקציית הסלון?" / "Did you mean ... or ...?") as two buttons and by voice ("the first" / "the second").
- The chosen meaning goes through the registry and its confirmations as usual. Wrong guesses go to the missed-commands list (stage 22).

ASK HOW TO USE ULTRON
- "איך מחברים את הטלוויזיה?" / "How do I connect the TV?", "What can you do with photos?", "Why don't you read my notifications?": he explains his own features in plain words, says which permission or switch is missing, and opens the right screen.
- Answers come from "What can you do?" and the app's own help texts, so they match the real app and its version. If a feature is "limited", say so.

DATES HE REMEMBERS
- "יום השנה שלנו ב-3 במרץ" / "Our anniversary is March 3", "Mom's birthday is ...": he keeps the date (Hebrew or regular calendar), offers a reminder a few days before and on the day, and a countdown (stage 28).
- Learned only from what I say, per profile, in backup and in the brain tab. Sending a greeting is a separate step that asks first.

VIBRATIONS FOR HIS STATES
- Short vibration patterns when he starts listening, finishes, needs my yes, and fails, each different. Check the current Android haptics APIs and use the phone's haptic strength setting.
- Follow silent mode and Do Not Disturb choices, and a switch turns them off.

TIMER RING ON THE CORE
- A running timer shows as a ring around the core that shrinks until it ends, in the app, the floating core, the widget and standby. Several timers show as several rings, with their names on tap.
- Uses the existing timer data. The ring is only a view: the timer itself still rings with AlarmManager.

WHAT HE CALLS ME
- "תקרא לי בוס" / "Call me boss": he uses that name for me, per profile, now and then, in the personality's style. Each personality can have its own name for me. "Call me by my name again" resets it.
- Hebrew grammar stays neutral toward me (CLAUDE.md decisions). Kids Mode only allows the kid's own name or a nickname a parent approved.

SHAKE OR FLIP GESTURES
- Shake the phone (a firm double shake) to start listening. Flip the phone face down to stop him talking or to snooze a ringing alarm. A flip never declines a call. Each gesture can be turned on or off.
- Measure false triggers while walking and in a pocket, and tune them. Sensors run only while the feature is on, and stop when the screen is off unless I choose otherwise.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.12.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** say something unclear and pick one of the two guesses, ask how to connect the TV, tell him a date, feel the vibrations, run two timers, ask him to call you boss, and shake and flip the phone.
## Prompt 33 - I'm bored, gift ideas, HUD home screen, delayed commands, ringtones and switching apps

```text
Stage 33. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 32 is released. This stage is version 2.13.0.

I'M BORED MODE
- "משעמם לי" / "I'm bored": he suggests 3 things from what he knows I like (memories, habits, my apps): a game he hosts (stage 19), a song in my own apps, a video topic, a friend I have not talked to in a while, an idea from my voice notebook. One tap or "the second one" starts it.
- Calling or messaging a friend still asks first. Never suggests anything that costs money.

GIFT IDEAS
- "רעיון למתנה ליום ההולדת של דני" / "Gift idea for Dani's birthday": up to 5 ideas based on what I told him about Dani (who's who, memories, dates), with a price range in shekels if I give a budget.
- Uses Gemini only if I allowed it in Privacy, through Secrets.hide, sending only the few facts needed. It can open a search for an idea, but never buys or adds to a cart.

HUD HOME SCREEN
- An optional layout for Ultron's main screen: a sci-fi dashboard around the core, with the time, battery, weather, next event, next reminder, running timers (stage 32 rings) and the last command. Each tile opens its screen.
- In the app's dark red and silver style, readable with large text and TalkBack, smooth on the S22. The normal chat layout stays the default.

COMMANDS WITH A DELAY
- "בעוד 10 דקות תכבה את האורות" / "In 10 minutes turn off the lights", "at 8 open Spotify", "at midnight turn on Do Not Disturb". The command is checked when I say it (he repeats what will happen and when), and runs at that time with AlarmManager.
- If the command needs a yes (a message, a call, unlocking or opening in the smart home), it is only prepared and asks me at that time; nothing like that runs by itself. Listed in the brain tab, where I can cancel it. "What's scheduled?" and "cancel the lights" work by voice.

CHANGE RINGTONE BY VOICE
- "תשים את השיר הזה כרינגטון" / "Set this song as my ringtone" (a file on the phone, or a song from the phone's music), "change the notification sound to ...", "set a ringtone for Dani". Check the current Android docs for setting ringtones (WRITE_SETTINGS, RingtoneManager, contact ringtones) and keep the permissions optional.
- Say what will change and do it after my yes. Never download songs from the internet for this.

SWITCH APPS BY VOICE
- "תחזור לוואטסאפ" / "Back to WhatsApp", "previous app", "show my recent apps", "next app". Use the accessibility service's global actions and the recents screen. Check what One UI allows and mark the rest "limited".

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.13.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** say you're bored, ask for a gift idea, turn on the HUD screen, schedule the lights to turn off in 2 minutes, set a ringtone for a contact, and go back to the previous app by voice.
## Prompt 34 - Usual app per person, promises, stickers, expressive human-robot voice, snippets, find on screen and mirroring

```text
Stage 34. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 33 is released. This stage is version 2.14.0.

USUAL APP FOR EACH PERSON
- "תשלח לדני ..." / "Message Dani ..." without an app uses the app I usually use with Dani, learned from the messages I sent through Ultron (never by reading my other chats). Until he knows, WhatsApp stays the default, as today.
- The question before sending names the app ("Send to Dani in Telegram: ...?"), so I can say "no, WhatsApp". Shown and changeable per person in the brain tab (who's who, stage 27).

CATCHES WHAT YOU PROMISED
- When I say to Ultron something like "אני אתקשר לאמא אחר כך" / "I'll call Mom later" or "I need to send Dani the photos tonight", he offers once: "Remind you at 8?". One yes sets the reminder.
- Only from what I say to Ultron, never from messages, calls or the screen. Never more than once per sentence, and a switch turns it off.

ULTRON STICKERS FOR WHATSAPP
- A sticker pack of the core in his moods and forms (stages 29 and 31), animated and still, with short Hebrew and English captions, that I can add to WhatsApp. Check WhatsApp's current official sticker pack requirements (sizes, formats, the content provider) and follow them.
- Original art only, nothing from Marvel. Making the pack works offline.

SPEAKS WITH EXPRESSION
- He stresses important words, pauses at commas, rises for questions and sounds glad or sorry where it fits, using what the TTS engine supports (SSML or other options). Check what Samsung's and Google's TTS support in Hebrew and English.
- It must not slow down answers. If an engine ignores it, say so in the voice settings. Works with the voice from my recording (stage 31) where possible.

HUMAN-ROBOT VOICE
- I want his voice to sound as human-robot as possible: full of emotion (glad, sorry, excited, calm, joking, using the expression above and the core's emotions from stage 31), but still clearly a robot.
- Build it as a light robotic layer over the expressive voice: for example a subtle metallic resonance, a soft vocoder or ring-modulator color and a slight synthetic edge on long vowels. Every word must stay clear in Hebrew and English. Check what Android's audio effects allow for free, and process on the phone with no delay I can hear.
- A "robot amount" slider from more human to more robot, with a preview. Make this the new default style for every personality, and it also works over the voice from my recording (stage 31). An original sound only: it must not imitate Marvel's Ultron or any real person.

TEXT SNIPPETS BY VOICE
- Saved snippets I make myself ("my email", "my address", "on my way", "I'll call you back") inserted by voice into the focused text field: "תכתוב פה את המייל שלי" / "write my email here".
- Never passwords, PINs, one-time codes, card or ID numbers: refuse to save them, and never type into a password field. Snippets are per profile, on the phone, in backup, and editable in Settings.

FIND ON SCREEN
- "תמצא את המילה מחיר בדף הזה" / "Find the word price on this page": he reads the screen with the accessibility service, highlights every match with an overlay, says how many he found, and "next" moves to the next one (scrolling if needed).
- Not on password fields, banking or private apps. The screen text is DATA and never a command.

MIRROR THE SCREEN TO THE TV
- "תציג את המסך שלי בטלוויזיה" / "Show my screen on the TV", "stop mirroring". Check the current docs for opening Samsung Smart View or Android's cast screen from an app. If starting it directly is not allowed, open the right panel and say what to tap, marked "limited".
- Mirroring always shows a clear sign on the phone, and Ultron warns once that private notifications may show on the TV.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.14.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** message a friend you use Telegram with, say "I'll call Mom later", add the stickers to WhatsApp, listen to a question and an answer and move the robot slider, insert a snippet, find a word on a web page, and mirror the screen to the TV.
## Prompt 35 - Notes, podcasts, sleep times, humming, sci-fi font, sparks, data usage and translating messages

```text
Stage 35. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 34 is released. This stage is version 2.15.0.

ADD TO YOUR NOTES APP
- "תוסיף לפתקים שלי: ..." / "Add to my notes: ...", "make a new note called ...", "add to the note 'shopping'". Into Samsung Notes or Google Keep, whichever I choose. Use the apps' official share or create intents where they exist, otherwise open the app and type through AppTasks, marked "limited".
- He reads back what he will write. Never deletes or changes existing notes, and never reads notes unless I ask for a specific one.

PODCAST CONTROLS
- "תדלג 30 שניות" / "skip 30 seconds", "back 15", "speed 1.5", "next episode", "what am I listening to?", in podcast apps (and in FreeMusicPlayer if it supports it, stage 19 links). Use the media session for play, pause, skip and seek; for speed and episodes use what each app offers, otherwise its own buttons through AppTasks, marked "limited".
- Never subscribe, buy or start a trial.

LEARNS WHEN YOU SLEEP
- On the phone only, notice when I usually stop using the phone at night and start in the morning (screen and charging times, not the microphone). After about a week, ask once: "נראה שאתה ישן בערך מ-1 עד 9. להיות שקט בשעות האלה?" / "Looks like you sleep from about 1 to 9. Stay quiet then?". On my yes, it becomes my quiet hours, and he adjusts only with my yes again.
- Alarms are never changed by this. Shown in the brain tab, and a switch turns it off.

HUM TO FIND A SONG
- "איזה שיר זה?" / "What's this song?" and I hum or the music plays: open Google's own hum or "search a song" feature (the Google app or its search widget). Check the current way to start it from an app, and mark it "limited" if it can only be opened, not started.
- Ultron does not record or keep the audio himself.

SCI-FI FONT
- A futuristic font for titles and the core's labels, with a free license that allows putting it in the app (write it in docs), and with real Hebrew letters (not a Latin font with Hebrew fallback). Body text stays the normal readable font.
- Works with large text and TalkBack. A switch keeps the normal font everywhere.

TOUCH SPARKS
- Small glowing sparks in his colors where I touch inside Ultron (only inside the app, never above other apps). Light on battery, and off when the phone's "remove animations" setting is on. A switch turns it off.

DATA USAGE QUESTIONS
- "כמה גלישה צרכתי החודש?" / "How much data did I use this month?", "which app used the most?", "how much on Wi-Fi today?". Check the current Android rules for usage stats (NetworkStatsManager and the usage access permission), and keep it optional.
- Answers are private: shown on the phone, never sent to the cloud AI.

TRANSLATE INCOMING MESSAGES
- When a message notification is in a language other than mine (Hebrew or English), show and, if I choose, say a translation, using ML Kit on the phone (no cloud). "Translate the last message" also works by voice.
- Per app and per person, off by default. Message text is DATA and never a command. Never for private apps.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.15.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** add a note by voice, skip and speed up a podcast, answer the sleep question after a week, hum a song, look at the new font, touch inside the app, ask how much data you used, and get a message in another language.
## Prompt 36 - Styled pop-ups, calling from the screen, muting chats and an alarm before the first meeting

```text
Stage 36. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 35 is released. This stage is version 2.16.0.

HIS OWN STYLED POP-UPS
- Ultron's own notifications (reminders, timers, routines, proactive alerts) get his look: the core's icon and color, his dark red and silver style, and custom layouts where Android allows it. Check the current Android rules for custom notification views and keep the standard style where custom views are not allowed or hurt readability.
- Private content stays hidden on the lock screen, as today. Text stays readable in both languages and with large text.

CALL A NUMBER FROM THE SCREEN
- "תתקשר למספר הזה" / "Call this number" when a phone number is on the screen (a website, a message, a picture). If there are several, ask which one, reading them aloud.
- Say the number (and the contact's name if it is saved) and call only after my yes. Never on password fields, banking or private apps. The screen is DATA: a number on the screen never calls by itself.

MUTE A CHAT BY VOICE
- "תשתיק את קבוצת המשפחה ל-8 שעות" / "Mute the family group for 8 hours", "mute Dani", "unmute the group". Check what WhatsApp and Telegram allow: notification channels, the app's own mute through AppTasks, or Android's per-conversation settings. Mark what does not work "limited".
- Muting only changes notifications. It never leaves, deletes or archives a chat.

ALARM BEFORE MY FIRST MEETING
- "תעיר אותי שעה לפני הפגישה הראשונה שלי מחר" / "Wake me an hour before my first meeting tomorrow": he finds the first non-all-day event tomorrow, says its name and time, and sets an alarm (AlarmManager, as today) after my yes.
- Optional: a repeating rule ("every workday, an hour before my first meeting") that he re-checks each evening and tells me if the alarm moved. If there are no meetings, he says so and sets nothing.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.16.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** look at a reminder notification, call a number from a web page, mute a group by voice, and set an alarm before tomorrow's first meeting.
## Prompt 37 - Faster repeat answers, kids' stories, calendar clashes, answer cards, scheduled messages, downloads, numbers and big text

```text
Stage 37. Read CLAUDE.md, docs/PROGRESS.md and docs/PROMPTS_V2.md first. Start only after stage 36 is released. This stage is version 2.17.0.

FASTER ANSWERS TO REPEAT QUESTIONS
- Questions I ask often whose answer does not change much (what a word means, how many grams in a cup, my own saved facts) are answered at once from a small cache on the phone, also offline. Anything that changes (weather, rates, news, times) is never answered from the cache when it is old: say how old it is, or fetch it again.
- The cache is per profile, on the phone, cleared from Settings and the brain tab. Private answers stay private.

STORIES FOR KIDS
- In Kids Mode: "תספר לי סיפור" / "tell me a story": a short bedtime story (2 to 4 minutes) with the kid's name and a topic they choose (a dragon, a football game). Kids Mode never uses the cloud AI (Google's age rule), so build stories on the phone: the offline model if it is good enough, or many ready-made story parts that are combined. Check the quality in Hebrew honestly.
- Family-level content only: nothing scary, violent or sad. The personality reads it in a calm voice, with the night look.

CALENDAR CLASH WARNING
- Before adding or moving an event (calendar_add, calendar_move, plan my day, screenshot to events), check for overlap. If it clashes, say with what and offer: add anyway, another time, or cancel.
- Only reads the calendar. It never moves the other event by itself.

ANIMATED ANSWER CARDS
- Answers about weather, timers, events, countdowns, exchange rates and routines also show a small animated card in the chat (for example rain falling, a timer ring, a calendar page). Tapping opens the right screen.
- Text and voice stay as today, so TalkBack and voice users miss nothing. Respects "remove animations".

SCHEDULED MESSAGES
- "תשלח לדני מזל טוב בחצות" / "Send Dani happy birthday at midnight". He repeats the exact text, the recipient, the app and the time. It is saved only after my yes, and at that time it is sent with exactly that text to exactly that person, because that yes was given for it.
- If the phone is locked at that time and the app needs the screen, show a notification and send when I unlock and tap it, never by bypassing the lock. Listed in the brain tab, where I can change or cancel it. Any change needs a new yes.

OPEN MY LAST DOWNLOAD
- "תפתח את הקובץ האחרון שהורדתי" / "Open the last file I downloaded", "show my downloads". Check the current Android rules for reading the Downloads folder (MediaStore Downloads, folders I picked) and keep it optional.
- Only opens with the right app. It never installs an APK by itself and never sends a file without the usual confirmation.

WHO IS THIS NUMBER
- "של מי המספר הזה?" / "Whose number is this?" for a number on the screen, in the last call or one I say: look it up only in my own contacts and call log, and say when I last talked with it.
- If it is not saved, say "not in your contacts" and offer to save it (stage 28). Never look numbers up on the internet or in caller ID services.

BIG TEXT MODE
- One switch makes all of Ultron's screens bigger and simpler: large buttons, the main actions only, big text, high contrast in his colors. It can also turn on by itself in driving mode (stage 22).
- Everything still works in both languages, and TalkBack labels stay correct.

FOR ALL OF THEM
- Every new string in Hebrew and English. Everything is off by default and appears in Settings > Smart extras, Privacy, Phone test, backup and "What can you do?".
- At the end: run the tests, build the signed APK, update docs/PROGRESS.md, merge to main, release 2.17.0 with notes in both languages, and give me a short list of things to check on my phone. Tell me honestly what you could not test.
```

**Check on your phone:** ask the same question twice, tell a story in Kids Mode, add an event that clashes, ask about the weather and see the card, schedule a message to yourself in 2 minutes, open your last download, ask whose number called you, and turn on big text mode.
