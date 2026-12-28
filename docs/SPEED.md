# How fast Ultron answers

**The cause of the wait, found on 2026-12-28:** after the last word he always waited for 3 seconds of silence, also after "turn on the flashlight".
Understanding a command takes about 0.5 ms on the build computer. A phone is slower, but this was never the wait.

Since 1.6.42 he understands while the user is still speaking (`SentenceEnd.kt`):

| What was heard | Wait after the last word |
|---|---|
| A complete command: flashlight, next song, the time, battery, volume | 0.6 seconds |
| A command that may go on: "turn on the light" (in the kitchen), an alarm, a call, an app | 1.3 seconds |
| Yes or no to his question | 0.5 seconds |
| Anything else: messages, reminders, notes, questions | The silence in Settings > Voice, now 2 seconds instead of 3 |

**Why not 0.1 seconds:** people pause 0.2 to 0.5 seconds inside a sentence. At 0.1 he would act on "stop" before "the alarm for 7" was said.
Android's recognizer also sends each word a little late.

**How the numbers were chosen:** 9,000 known sentences were cut after every word (38,564 cuts). In 166 cuts (0.4%) the fast group would have done something else, and only if the user pauses there for 0.6 seconds. "Stop", "cancel" and other single words had many wrong cuts, so they are not in the fast group.

**Real phone:** not measured yet. Send Feedback shows "Last word to action" from this version on.

Without internet, Ultron's own recognizer hears in steps of about 1.3 seconds, so 1.5 seconds is the least there.
Questions to Gemini also take the time of Google's server.
