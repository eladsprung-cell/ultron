# What Ultron needs from you

A running list. Finished items are removed.

## Decisions

- **GitHub builds are blocked** ("recent account payments have failed or your spending limit needs to be increased"). Versions 1.3.0 to 1.6.0 are written but cannot be published until this is solved. You agreed to make the `ultron` repository public, because builds of public repositories are free. Claude is not allowed to change that setting, so it is your click: GitHub > ultron > Settings > General > Danger Zone > Change visibility > Public. The history and the build logs were checked and have no keys or passwords. Do not add a card.

## To look up

- The Actions minutes, the storage and the reset date on https://github.com/settings/billing.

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
