# Handover

For an AI or a person who takes over. Written on 2026-12-29, at version 1.6.64. Rules and decisions are in `CLAUDE.md`, the user's requests in `USER_NOTES.md`, and the state of every feature in `PROGRESS.md`.

## Where things are

| Branch | What it has |
|---|---|
| `main` | Versions 1.x, up to the last published one. Every push with a new `appVersion` is tested and published |
| `claude/gracious-wozniak-88awhq` | "The work branch": everything in `main`, plus stages 21-37 and the watch app. All built and tested on a computer, not released |
| `claude/bug-round-1` | Already merged. Nothing new in it |

Published APKs are in the public repository `ultron-releases`. The signing key and the token exist only as GitHub secrets (`RELEASE_SETUP.md`).

`CLAUDE.md`, `PROGRESS.md` and some other documents are longer on the work branch, because they also describe stages 21-37.

## What comes next

On 2026-12-29 the user chose to test everything at once, and to get all fixes at once.

1. On 2026-12-30 the user got 2.17.1, the first build with the new application ID, then 2.17.2 with two fixes, and 2.17.3 with the first notes from the phone. 2.17.3 went to `main` for everybody on 2026-12-31, at the user's request and before the full report, which is still to come. Before that the user had a test build of 2.17.0 with everything (`main` and the friends stay on 1.6.x). It was made by the job `try_out` in `android.yml`: put "[test apk]" in a commit message on the work branch, and download the artifact.
2. The report comes from Settings > Phone test > Copy results. Fix everything on the work branch as 2.17.4. That number must be higher than 2.17.3, or it cannot be installed over the test build.
3. Add the user's hearing numbers to `ACCURACY.md`.
4. The application ID changes before 2.x goes to everybody. Follow the order in `DEVELOPER_VERIFICATION.md`.
5. **Ask the user before publishing any 2.x to everybody.** Then merge the work branch into `main`. The watch app is published with it.

Until then nothing of stages 21-37 may go to `main`. A phone with the test build cannot go back to 1.6.x without deleting the app and its data.

## Building and testing

- Java 21, Android SDK platform 37.2 and build tools 37, `ANDROID_HOME` set. The commands are in `CLAUDE.md` under BUILD. A full run takes 5 to 9 minutes. Two tests and the survey tool are always skipped.
- After a UI change, look at the pictures in `app/build/screens`.
- GitHub also runs commands and every screen in a real Android emulator (`.github/workflows/android.yml`). It checks there that Ultron hears without a notification, that a timer rings after a restart, and that an alarm covers the lock screen.
- A failed job with "429" or "Premature EOF" was only a download. Run the failed jobs again.
- `LockedTest` failed once in a while with `UncaughtExceptionsBeforeTest`. The cause is unknown.

## A round of improvements

1. Write 50 to 100 everyday sentences, and see how they are understood: `tools/sentences/survey.sh my.txt`.
2. First check on **both** branches, in all of `app/src/main/resources/commands/`, that the action does not exist already.
3. Fix or add. New wordings go in a phrase file, `Common.kt` (whole sentences rewritten to a usual one) or one of the small readers next to it.
4. `tools/sentences/survey.sh check` shows what changed in 23,800 known sentences. Each branch has its own saved meanings.
5. Add the sentences to `offline_sentences.txt`, run all tests and lint.
6. Release (below), then merge into the work branch and run its tests too.

## Releasing

Raise `appVersion`, write `release/notes/<version>.md` with the headings `## עברית` and `## English` (the app shows them in its update notification), add a row to `PROGRESS.md`, and push to `main`. GitHub tests, signs and publishes in about 20 minutes. Check the signature of the APK: the SHA-256 of the certificate begins with `bdade1e4`.

## Phrase files

- `[action_id]`, then `-> name=value` for fixed values, then lines with `en` or `he`. `(a|b)` is a choice and `[x]` optional.
- Slots: text, name, number, duration, when, time, days, span. There is no `date`.
- The first file wins a tie. `alone.txt` counts only when nobody can be asked.
- `PhraseTest` demands that every phrase reaches its own action.
- A new action that only knows something also goes in `ActionPicker.KNOWN_ANYWAY` and in `KID_CHOICES` or `KID_START` in `Profiles.kt`. On the work branch it needs a line in `examples.txt`.
- Hebrew: use `(?!\p{L})` and not `\b`, and remember final letters (`צריכה?` does not match `צריך`).

## Merging main into the work branch

- Keep both sides in text files and strings. In Kotlin keep the richer side of the work branch and add what is new.
- New on/off switches: on `main` a field of `UltronSettings`, on the work branch a field of `ExtraSwitches`.
- The work branch has better actions for some things. `phone_switch` replaces `open_connection` for Bluetooth and Wi-Fi, `note_add` takes notes, `chat_mute` takes "mute (chat)". Tests from `main` may need these names.
- Its activity is `UltronActivity`.

## Known gaps

Not understood yet, or not well:

- "will it rain this weekend" gives the whole week. "remind me again in ten minutes", "my phone is slow", "close all apps", "check if I have any messages".
- "תשים גלגלצ", "כמה זה כוס קמח בגרם", "כמה זמן מחיפה לתל אביב", "תרשום פגישה" without a time, "ירושלים של זהב" is split into a song and an artist.
- Without internet "I need help with math" adds to the shopping list. Recipes, synonyms and sports news need the internet.

Never tried on a real phone or with the real thing: most features of 1.6.x and all of stages 21-37 (see `PROGRESS.md`), a real TV, a real watch, calls in WhatsApp, and the battery in noise. `air_quality` was tested only with made-up answers.

Gemini: the free limits seen on 2026-12-28 were 20 questions a day for `gemini-3.8-flash`, and failed tries count too. Numbers are in `ACCURACY.md`.

## Lessons

- Desktop Java hides Android's differences, especially in `Regex`. That closed the app in 1.0.1.
- Gradle takes test results from its cache. A test that writes a file needs `--rerun`.
- Read Google's current documents before using an API or a model name. They changed several times during this project.
- A wake word must be trained with room sounds and music, not only with speech. The scripts are in `wakeword/`, the results in `WAKE_WORD.md`.
- Android's special permissions can go off by themselves. Do not let an alarm depend on one of them.
