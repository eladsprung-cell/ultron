# How accurate Ultron is

Measured numbers only. "Not measured" means just that. Newest first; old numbers stay, so that a change can be seen.
Computer voices and sentences written by the developer are kinder than real life, so a phone will probably do worse.

## Summary (2026-12-29, version 1.6.63)

| What | Result | How it was measured |
|---|---|---|
| Understanding plain commands, words already right, no AI | 67 of 70 (96%): Hebrew 35 of 35, English 32 of 35 | 1.6.62, 70 everyday sentences written for the check. The three misses are fixed in 1.6.63 |
| Understanding indirect requests ("this screen is burning my eyes"), phone and Gemini together | 32 of 36 (89%) | 1.6.62, first set. 8 were done by the phone, 24 of the other 28 by Gemini |
| The same, second set, old against new | 16 of 20 before, 20 of 20 after | The fixes were made after looking at this set, so 20 of 20 is too kind |
| Gemini's answers to questions with one right answer | 36 of 36, Hebrew 18 of 18 | Light model, simple general knowledge and sums. Three were answered by correctly calling one of the phone's own functions |
| Inventing live news, prices or scores | 0 of 4 | It said that it cannot check, or opened the travel time |
| The user's phone test | 38 of 48 (79%) | Version 1.6.10, reported by the user. Several failures were fixed later and wait for a new report |
| Hearing with internet | **Not measured yet** | Needs the phone: Settings > Phone test > "Measure how well I hear you" |
| A whole spoken command, from the voice to the action | **Not measured yet** | The same page. Everyday use is counted from 1.6.63 on |

## Hearing the wake word

From `WAKE_WORD.md`, with computer voices the models never heard, at the highest sensitivity.

| | Hey Ultron | היי אולטרון |
|---|---|---|
| Heard, normal | 87.8% | 93.5% |
| Heard, noisy or far | 82.3% | 91.3% |
| Heard over music, voice 10 dB louder | 77.8% | 82.5% |
| Heard over music, equally loud | 61.8% | 58.8% |
| Heard in a shower or steady noise, from the quietest noise to the loudest | 73% to 42% | 79% to 38% |
| Woken by mistake in an hour of room sounds | 0 to 0.5 | 0.4 to 0.7 |
| Woken by mistake in an hour of speech | 1.2 | 0.7 |
| Woken by mistake in an hour of songs | 2.4 | 1.6 |

## Hearing words without internet

From `OFFLINE.md`: 79.9% of the words right in Hebrew, 88.6% in English, on recorded speech.

## Gemini

Measured on 2026-12-29 (UTC evening of 2026-12-28) with the exact instructions and functions that the app sends, captured from the app. One try for each question. The questions are in `tools/accuracy`.

| Model | Commands it had to choose (first set) | Facts | Middle time of a full answer |
|---|---|---|---|
| gemini-3.5-flash-lite | 24 of 28 | 36 of 36 | 0.8 seconds |
| gemini-helium | 22 of 24 | 5 of 5 | 22.6 seconds, with retries left out |
| gemini-3.8-flash, the app's normal choice | 1 of 1 | - | Not measured: it was overloaded, and its 20 free questions of the day ran out |

- **The app's normal model is not measured.** The light one answered instead, which is also what the app falls back to.
- Overloaded answers ("503") came from all three models that evening.
- A right choice also counts when it does the same thing in another way, such as `parking_note` for "I left the car on the third floor". The list in the files was written first and was too narrow; these were added by reading the answers.
- What it got wrong: "I can't hear anything from the phone" got advice and no action, "this screen is burning my eyes" (Hebrew) and "I'm in the mood for some Queen" because the app had not offered the right function, and "my best friend is Yoav" got "I noted it" without saving anything.
- **Fixed in 1.6.63:** the functions for music, volume, brightness, quiet and messages are always offered, and the instructions say that a need is a request and that nothing is noted without saving it.
- `gemini-helium` is newer and has a free tier. It is not used: it was far slower that evening. Worth measuring again.

### Doing it again

`tools/accuracy/run.py` asks the questions. It needs a file with the app's requests (`bodies.jsonl`) and a Gemini key that the network adds. Never write a key in the repository. The free limits were 20 questions a day and 5 a minute for `gemini-3.8-flash`, and failed tries count too.

## On the phone, from 1.6.63

- **Reading test (about 2 minutes):** the user reads sentences aloud. It gives the percent of right words and how many commands would have been done exactly right, for the phone's recognizer and for Ultron's own.
- **Everyday use:** counts how spoken commands end. The same thing said again within half a minute counts as a miss. Only counts are kept, never words. It is an estimate, because nobody checks whether an answer was true.
- Both are in the phone test report.
