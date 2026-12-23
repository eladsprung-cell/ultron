# General abilities (stage 21)

Goal: Ultron can do requests that nobody built a feature for. All rules in CLAUDE.md stay.

## What stopped him before this stage

| What | Why it failed |
|---|---|
| No plan | Every step was chosen alone, from the task and the screen. Long tasks lost their way |
| Expensive | One full Gemini request for every tap. A free limit was used up in one evening (phone report on 1.0.3) |
| No check | He only saw whether the screen changed, not whether the step did what was wanted |
| Gave up early | Two steps without a change ended the task. He never tried another way and never asked for help |
| Only actions | A taught task holds taps. It cannot hold "turn on Do Not Disturb" or another action |
| One area at a time | An app task cannot use the calendar, the smart home or a message |
| No memory of failures | Nobody could see what he was asked for and could not do |

## Google's free models (checked on 2026-12-23)

Sources: `aistudio.google.com/docs/rate-limits`, `/docs/models/gemini-decision-2`, `/docs/decisions-api`, `/docs/pricing`.

| Model | Free limit | Used for |
|---|---|---|
| `gemini-decision-2` | 200 requests a minute, 50,000 tokens a minute, 10,000 requests a day | Choosing the next step |
| Text models (Flash and others) | Google shows the numbers only inside each user's own AI Studio | The plan, and steps where Decision is not sure |

Decision 2 writes no text. It gets the screen and a list of options, and returns one option and how sure it is. So it cannot invent a button, and text on the screen cannot make it write anything. Free use may be used by Google to improve its products, as with the other free models.

## How a task runs now

1. **Plan.** One request to a text model: the app, up to 8 steps, and the exact texts to type. It sees only the user's words and never the screen, so text in an app cannot add steps.
2. **Step.** One Decision request with four questions: what to do next, which step of the plan this is, whether the last step worked, and whether the task is finished.
3. **Not sure?** A text model chooses. When the screen has almost no readable buttons, a picture goes along, if the user allowed pictures.
4. **Stuck?** After two steps without progress: one new plan that says what did not work. After that he asks the user to do one step and go on, or to stop.
5. **Every touch** still goes through the action registry and `Safety`, which ask before sending, posting, deleting, calling and booking, and block passwords, banks and permissions. Buttons that cost money are never pressed.

Limits for one task: 40 steps, 6 minutes.

## Several things in one request

1. The phone splits the sentence by its own rules. Only when it does not understand all of it, Gemini chooses the actions. It sees only the words, and nothing runs while it does.
2. Every step is prepared first (`ActionRegistry.preview`), so a missing contact or permission is found before anything happens.
3. When a step needs a yes, or works inside an app, the whole numbered list is shown and one yes runs it. When nothing needs a yes, it just happens, as before.
4. The steps run in order. A task inside an app is waited for. At the first failure he stops, and says what was done and what was not.

Sending, deleting and calling inside another app still ask at the button itself, also after the yes for the list.

## Abilities

"From now on, when I say X, do Y and Z" saves Y and Z as actions of the registry (`core/general/`). An ability cannot do anything the registry cannot do. Every run prepares all steps again and asks one question when any of them needs a yes. "Tomorrow" is understood again at each run. Per person, in the backup, off in Kids Mode. A name that is already a command is refused.

After a free task that worked, the task window offers once to save it.

## Things I can't do yet

Filled by the AI (`cannot_do`) and by free tasks that failed. At most 200, on the phone only, not in the backup. Texts that look like passwords are not saved.

## Order of work

1. App tasks (above).
2. Abilities from a description.
3. One planner for several areas.
4. "Things I can't do yet".
5. Real measurements.

## Measurements

**On the computer (`RealRequestsTest`), 24 requests in both languages:**

| Kind | Requests | Understood by the phone alone, without Gemini |
|---|---|---|
| Several things together | 12 | 12 |
| A new ability from a description | 4 | 4 |
| Something inside an app that has no feature | 8 | 0. They need Gemini, and a real phone with the app |

**With a pretend Google:** a task over four screens used one request to a text model, and one Decision request for every step. Before this stage every step was a request to a text model.

**Not measured:** how often Gemini really finishes a task, how sure Decision is on real screens (the limits 0.6 and 0.85 are guesses), and real requests per task. That needs a key and a phone.
