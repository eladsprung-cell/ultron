# Wake word

Phrases: "Hey Ultron" and "היי אולטרון". Everything runs on the phone. Sound is not saved or sent.

## Engines compared

| Engine | Free | Hebrew phrase | Decision |
|---|---|---|---|
| Google speech_embedding features + our own small classifier (the openWakeWord format) | Yes, Apache 2.0 | Yes, trained by us | **Used** |
| openWakeWord's ready models | Non-commercial licence (CC BY-NC-SA) | No "Ultron" model | Not used |
| microWakeWord | Yes | Needs training | Made for small chips; no advantage on a phone |
| livekit-wakeword | Yes | Needs training | Same idea as the one used |
| Porcupine | Needs an account and has limits | Paid plans for more | Breaks the "everything is free" rule |
| sherpa-onnx keyword spotting (typed phrases) | Yes | English letters only | Missed 93-100% in noise in our check, so typed phrases were not added |

Another phrase can be made with the notebook `wakeword/train_wake_word.ipynb` and added in Settings.

## Measured results

About 600 test clips for each number, from **computer voices** (mostly voices or speakers that training did not hear),
and 5.7 hours of real recorded speech in Hebrew and English (FLEURS) without the phrase.

**Models of 1.6.2, trained on 2026-12-26.** Counted the way the app does it: two high scores in a row, and nothing while it is quiet.

| Model and sensitivity | Limit | Missed, normal | Missed, noisy or far | False wakes an hour: quiet room sounds | Loud room sounds | Household sounds (ESC-50) | Speech |
|---|---|---|---|---|---|---|---|
| Hey Ultron, middle | 0.50 | 13.9% | 19.8% | 0 | 0 | 0 | 1.1 |
| Hey Ultron, highest | 0.20 | 12.2% | 17.7% | 0.5 | 0.2 | 0 | 1.2 |
| היי אולטרון, middle | 0.65 | 8.0% | 10.9% | 0.7 | 0.5 | 0 | 0.2 |
| היי אולטרון, highest | 0.35 | 6.5% | 8.7% | 0.7 | 0.5 | 0.4 | 0.7 |

**The models before that (0.9.0 to 1.6.1), measured the same way:**

| Model and sensitivity | Limit | Missed, normal | Missed, noisy or far | Quiet room sounds | Loud room sounds | Household sounds | Speech |
|---|---|---|---|---|---|---|---|
| Hey Ultron, middle | 0.65 | 14.4% | 17.9% | 2.7 | 5.9 | 2.9 | 0.5 |
| Hey Ultron, highest | 0.35 | 13.1% | 16.2% | 7.0 | 8.6 | 5.1 | 1.2 |
| היי אולטרון, middle | 0.90 | 9.0% | 14.0% | 3.2 | 8.4 | 2.5 | 0.9 |
| היי אולטרון, highest | 0.60 | 6.4% | 10.0% | 8.1 | 13.3 | 5.4 | 1.6 |

- **Why it woke when nobody spoke:** the first models were trained only against speech, and the false wakes were measured only on speech. A yawn, a creaking door, water or paper was something they had never heard. The user reported it on 2026-12-26, with the sensitivity at the highest.
- Now 26 hours of room sounds, each one loud and barely heard, are a part of the training (`room_sounds` in `wakeword/wakeword.py`). They are the CC0 clips of FSD50K.
- The room sounds for the test are 2,200 other clips (FSD50K's "eval" part, 4.4 hours) and ESC-50 (2.8 hours, used only for testing because of its licence). An hour here is an hour full of sounds, which is much more than an hour in a real quiet room.
- Steady hiss, hum and a silent microphone never woke any of the models (2.5 hours).
- Two English models were trained, and the one that missed less was taken by these same tests.
- Similar phrases, such as "Hey, all of them", woke it in 7-10% of the clips.
- The first models missed French and Arabic computer voices most in English (50% and 100%), and English voices in 0-21%. This was not measured again.
- Lower sensitivity gives fewer false wakes and more misses. It can be changed in Settings.

## A phrase of the user's own (stage 29)

The user records a phrase six times. The phone learns it from the same sound numbers as above: it looks for the direction that tells the phrase from 45 minutes of other speech and 27 minutes of room sounds (`own_words.bin`, 3.3 MB), and only that direction is kept. The recordings are deleted.

Measured on 2026-12-26 with `wakeword/own_words.py`: 88 phrases (56 English, 32 Hebrew) by 14 computer speakers. Six recordings to learn from, eight others to test. The sounds were never seen by the learning: 53 minutes of FLEURS, and 11.6 hours full of room sounds (the "eval" part of FSD50K and ESC-50), counted the way the phone counts.

| Sensitivity | Missed, normal | Missed, noisy or far | False wakes an hour of speech | of loud sounds | of quiet sounds |
|---|---|---|---|---|---|
| Highest | 0.7% | 1.3% | 0.41 | 0.36 | 0.22 |
| Middle (the default) | 2.6% | 3.4% | 0.09 | 0.06 | 0.02 |

- **Until this day it learned only from speech**, and a door or music woke it at the highest sensitivity 3.3 times an hour of loud sounds, and 21 times for the worst phrase. Now that is 0.4, and 2.5 for the worst phrase. It was never released like that.
- The worst phrase was missed in 19% of the tests in the middle. Another phrase of the same speaker wakes it in 1.9%.
- Two other ways were measured before and dropped. Comparing with the recordings one by one missed more in noise (3-6%) and woke by mistake 2.5 times an hour. Without a stricter limit, the way that is used woke 2.4 times an hour.
- **These numbers are too good for real life.** A computer voice says a phrase almost the same way every time. No real person was measured, so the feature is marked "limited".
- The app's own code gives the same numbers as the Python script for the same sound (`WakeTest`). Only the made-up echo and noise around a recording are not the same.
- 53 minutes of speech are few for such a rare event: one false wake more or less changes the number a lot.

## Not measured

Real people, children, music and TV, a real phone microphone, Bluetooth, battery use and 24 hours of listening.
Real recordings of the user would improve the model more than anything else.

## Credits

Google speech_embedding (Apache 2.0). Piper voices, used only for training. FLEURS and Speech Commands (CC BY 4.0). FSD50K, only the CC0 clips.
