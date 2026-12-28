# What Ultron needs from you

A running list. Finished items are removed.

## Decisions

- Nothing blocks the work. For later stages: the brand and model of your TV (stage 23 is built for Samsung, LG and Google TV, and the model tells me what will be limited), and recordings of your voice, if you want Ultron to speak with it (stage 31. You will get a text to read).
- The report from Settings > phone test on 1.6.2. Without it 2.0.0 is not released.
- The `ultron` repository is public since 2026-12-23, so its builds are free.

## Tests on your phone

All of these are in version 1.6.2. First, what did not work before:

- Say "מה השעה" with the speech language on "Detect automatically".
- Say "open the first video".
- Tell Ultron to stop in the middle of an answer.
- Send a WhatsApp voice message. If it fails, copy the new error line from Settings > Phone test.
- Version 1.6.2: use it normally, and say if Ultron still wakes when nobody said his name. No counting (the user finds a long test too much).
- Say "Hey Ultron" five times with music playing, and count how many worked.

Version 1.3.0:

- Write "I'll call you tomorrow" in WhatsApp, open an article in English, and open the bank app (Ultron must stay silent).
- The battery after a full day.

Version 1.4.0:

- Teach something you do every day, run it 5 times, then run it with another contact name.

Version 1.5.0:

- Compare the next bus with the sign at the stop.
- Try "get off here" on a ride you know. Do not rely on it the first time.

Version 1.6.0, alone:

- Settings > Wake word > The permanent notification: hide it, lock the phone, and check that "Hey Ultron" still works.
- In airplane mode, type and say everyday commands. If one does not work, write down the exact words.

Version 1.6.0, together with one friend who installs it too:

- Connect in Settings > Friends, and compare the number on both phones.
- Send a message each way, also after the screen was off for 10 minutes.
- Play trivia with two people.
- Update שירינוש with its prompt from `docs/MY_APPS.md`, and say "play (a song) in שירינוש".

Before version 2.0.0:

- Settings > Phone test > "Everything together": one full day with everything on, then copy the report. It has the battery, memory, speed and Gemini use.

Version 2.5.0, when it is published, on the watch:

- Install the watch app with a computer (`release/WATCH.md`), and turn on Settings > Smart extras > Ultron on the watch.
- Tap the core and say "flashlight on", once in Hebrew and once in English.
- Say "call" and a name. Say yes on the watch. Then try it with the watch off your wrist: the question must be only on the phone.
- Add the tile and the complication.

Version 2.2.0, when it is published:

- Compare the Shabbat time with a calendar.
- Teach one phrase and use it.
- Get a call from a contact with headphones on.
- Try the double press of the side key.
- Take a short drive in driving mode.
- Change brightness and Bluetooth by voice.

Version 2.3.0, when it is published:

- Open the Brain tab while you give a command, and give a command with two steps.
- Try the floating core in WhatsApp and in a banking app. In the bank it must hide.
- Change the voice.
- Connect the TV, and turn it on and off.

Version 2.4.0, when it is published:

- Set one if-then rule and trigger it.
- Ask "why did you do that?" after a command.
- Add the widget "Ultron: the core", also on the lock screen if your phone allows it.
- Take a selfie by voice. If nothing is pressed, tell me which camera app and language.
- Send the last photo to yourself.
- Skip a song in Spotify, and like one.

Version 2.5.0, when it is published:

- Turn on smart quiet for an hour, use a reply idea, and continue a talk from yesterday.
- Choose Ultron as the screen saver, and charge the phone on its side.
- Design a look and share it with yourself.
- Clear the Instagram notifications by voice.

Version 2.6.0, when it is published:

- Plan tomorrow by voice, ask who called today, and teach him one name.
- Make your own personality, and watch the subtitles in Hebrew and in English.
- During a call, turn on the speaker by voice. If nothing happens, send me a picture of the call screen without the name and number.
- Search YouTube by voice.

Version 2.7.0, when it is published:

- Note two ideas and ask for them back. Leave a reminder unanswered.
- Say who your brother is, and call him.
- Play with the core, and play a song and watch it.
- Read the diary the next day.
- Take a screenshot, record the screen for ten seconds, and close all apps by voice.

Version 2.8.0, when it is published:

- Wait for tomorrow's tip, add a countdown, and check your level.
- Look at Ultron at night, and plug in the charger.
- Scan a QR code, and save a number by voice.
- Ask "where did you get that?" after an answer.

Version 2.9.0, when it is published:

- Flip a coin. Add a habit, and mark it.
- Record your own wake word and use it for a day. Count how often it is missed and how often it wakes by mistake.
- Pick another form, and watch the edges glow.
- Connect your earbuds by voice, scroll a recipe slowly, and ask where a setting is.

Version 2.10.0, when it is published:

- Interrupt him during an answer, with headphones and then on the loudspeaker. Count how often he stops by himself.
- Add a ticket to the calendar from a picture, and check the date.
- Whisper a question. Then ask one in a normal voice.
- Set a sleep timer of one minute on music. Send your location to someone close.
- Open two apps side by side, swap them, and close it. Tilt the phone and watch the core.

Version 2.11.0, when it is published:

- After the update, check that the icon is still on the home screen and opens Ultron.
- Ask "what did you say?" and "say it slower". Fix a message before sending. Go back to an earlier topic.
- Watch the core when a command works and when one fails. Switch personality and hear the voice change.
- Decline a call with a message. Silence the phone until a meeting ends. Keep the screen on while reading.
- Look at the icon on the next holiday.
- If you want your own voice: follow `docs/MY_VOICE.md`. English only, about two hours of recording.

Version 2.12.0, when it is published:

- Type something unclear without internet and pick one of the two meanings.
- Ask "how do I connect the TV?". Tell him a date, also a Hebrew one.
- Feel the four vibrations in Smart extras. Run two timers and touch a ring.
- Say "call me boss". Shake the phone twice, then walk with it. Flip it while he talks, and while an alarm rings.

Version 2.13.0, when it is published:

- Say "I'm bored" and pick the second idea. Ask for a gift idea for someone he knows something about.
- Turn on the dashboard and open a new chat. Touch every tile.
- Say "in 2 minutes turn off the lights" and lock the phone.
- Set a ringtone for a contact. Say "previous app" and "next app".

Version 2.14.0, when it is published:

- Send two Telegram messages to a friend through Ultron, then message that friend without naming an app.
- Say "I'll call Mom later".
- Draw the stickers and add both packs to WhatsApp. Say if you like how they look.
- Listen to a question and an answer, and move the robot slider. Say which amount you like.
- Save a snippet and insert it. Find a word on a web page and say "next". Show the screen on the TV.

Version 2.15.0, when it is published:

- Give the "usage access" permission, for data usage and sleep times.
- Say "add to my notes: buy milk". Skip and speed up a podcast, and say in which app. Say "what's this song?" and hum.
- Look at the new titles and touch the screen. Ask how much data you used. Get a message in another language.
- After a week, answer the question about your sleep.

Version 2.16.0, when it is published:

- Look at a reminder's notification, also on a locked phone.
- Open a web page with a phone number and say "call this number".
- Mute a group for 5 minutes. Say whether a short sound was heard.
- Set an alarm before tomorrow's first meeting.

Version 2.17.0, when it is published:

- Ask the same question twice, for example "what is photosynthesis".
- Enter Kids Mode and ask for a story about a dragon. Say how the Hebrew sounds and how long it took.
- Add an event at a time that is taken. Ask about the weather and look at the card.
- Schedule a message to yourself in 2 minutes, once with the phone open and once locked.
- Open your last download, once a picture and once a PDF. Ask whose number called you.
- Turn on big text mode and go over the screens.

## Work in your other repositories

- Paste the prompts from `docs/MY_APPS.md` into שירינוש, FreeMusicPlayer and the two runner games.

## Approvals

- Version 2.0.0 is not released before your phone test report.

## A choice for later: Wikipedia

When Gemini's free limit is used up, Ultron could answer "who was Newton" from Wikipedia, free and without a key. I did not build it, because its pages are blocked here and I must check its rules first. If you want it, allow these addresses in this environment: `www.mediawiki.org`, `foundation.wikimedia.org`, `he.wikipedia.org`, `en.wikipedia.org`.

## Asked for on 2026-12-28, worked on in the rounds
1. A more interesting core. 2 and 8. Quicker answers (0.1 seconds instead of 2). 3. Really strong language. 4. More modes that switch by themselves. 5. More things done and learned automatically. 6. More without internet. 7 and 9. Better quality and understanding. 10. Hearing through background noise, such as a shower. 11. More on a locked phone.
