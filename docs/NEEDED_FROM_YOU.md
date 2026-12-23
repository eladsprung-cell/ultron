# What Ultron needs from you

A running list. Finished items are removed.

## Decisions

- Nothing right now. The `ultron` repository is public since 2026-12-23, so its builds are free.

## Tests on your phone

Version 1.2.0 (ready to install):

- Say "מה השעה" with the speech language on "Detect automatically".
- Say "open the first video".
- Tell Ultron to stop in the middle of an answer.
- Send a WhatsApp voice message. If it fails, copy the new error line from Settings > Phone test.
- Say "Hey Ultron" five times with music playing, and count how many worked.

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

## Work in your other repositories

- Paste the prompts from `docs/MY_APPS.md` into שירינוש, FreeMusicPlayer and the two runner games.

## Approvals

- Version 2.0.0 is not released before your phone test report.

## A choice for later: Wikipedia

When Gemini's free limit is used up, Ultron could answer "who was Newton" from Wikipedia, free and without a key. I did not build it, because its pages are blocked here and I must check its rules first. If you want it, allow these addresses in this environment: `www.mediawiki.org`, `foundation.wikimedia.org`, `he.wikipedia.org`, `en.wikipedia.org`.
