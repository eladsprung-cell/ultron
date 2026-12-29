# What Ultron needs from you

Updated on 2026-12-29, at version 1.6.64. Finished items are removed.

## Now (before 2.0.0)

1. Install 1.6.64. Later versions then announce themselves with a notification.
2. Set a timer for one minute, lock the phone, and see that it fills the screen.
3. Look at the reminders and alarms that were set before 1.6.62, and correct wrong times.
4. Settings > Phone test > "Measure how well I hear you": ten sentences in Hebrew with internet. English if you like.
5. In the same page, test again what failed: speaking Hebrew, free control of an app, "stop" in the middle of an answer, the living core, a voice note. Then the tests that are still open, as many as you want.
6. "Copy results", and send them in the chat.
7. Say yes or no to releasing 2.0.0, after the fixes from the report.

No counting and no tests of an hour. Just use Ultron, and tell what goes wrong, with the exact words you said.

## Once, when there is time

- A second copy of the signing key outside GitHub (`RELEASE_SETUP.md`, part 2). If the key is lost, nobody can update Ultron any more.
- A reminder for the day the token `ultron-releases publisher` expires (`RELEASE_SETUP.md`, part 4). After that day nothing is published until it is renewed.
- Android developer verification, before Google's step in 2027: `DEVELOPER_VERIFICATION.md`. Free, no ID with "limited distribution".

## Only if you want it

- Your own voice for Ultron: `MY_VOICE.md` on the work branch. English only. About two hours of recording 480 sentences, then training on a free graphics card. It can be used from version 2.11.0.
- Ultron and your own apps: paste the prompts from `MY_APPS.md` into each app's repository.
- Connecting a friend, in Settings > Friends. Needs a second phone with Ultron.
- Remove the Gemini key from the network secrets of the cloud environment, when nobody measures Gemini any more. The key in the app stays.

## Tests on your phone

Version 1.2.0 (ready to install):

- Say "מה השעה" with the speech language on "Detect automatically".
- Say "open the first video".
- Tell Ultron to stop in the middle of an answer.
- Send a WhatsApp voice message. If it fails, copy the new error line from Settings > Phone test.
- Say "Hey Ultron" five times with music playing.

Version 1.3.0 (not published yet):

- Write "I'll call you tomorrow" in WhatsApp, open an article in English, and open the bank app (Ultron must stay silent).
- The battery after a full day.

Version 1.4.0 (not published yet):

- Teach something you do every day, run it 5 times, then run it with another contact name.

Version 1.5.0 (not published yet):

- Compare the next bus with the sign at the stop.
- Try "get off here" on a ride you know. Do not rely on it the first time.

Version 1.6.0 (not published yet), alone:

- Settings > Wake word > The permanent notification: hide it, lock the phone, and check that "Hey Ultron" still works.
- In airplane mode, type and say everyday commands. If one does not work, write down the exact words.

Version 1.6.0, together with one friend who installs it too:

- Connect in Settings > Friends, and compare the number on both phones.
- Send a message each way, also after the screen was off for 10 minutes.
- Play trivia with two people.
- Update שירינוש with its prompt from `docs/MY_APPS.md`, and say "play (a song) in שירינוש".

Before version 2.0.0:

- Settings > Phone test > "Everything together": one full day with everything on, then copy the report. It has the battery, memory, speed and Gemini use.

## Approvals

- Version 2.0.0 is not released before your phone test report.
