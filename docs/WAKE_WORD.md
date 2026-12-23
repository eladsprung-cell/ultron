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

| Model | Threshold (app default) | Missed, normal | Missed, noisy or far | False wakes in 5.67 hours of speech |
|---|---|---|---|---|
| Hey Ultron | 0.6 (app: 0.65) | 14.1% | 17.7% | 3 (0.5 an hour) |
| היי אולטרון | 0.9 (app: 0.9) | 9.0% | 14.1% | 5 (0.9 an hour) |

- Similar phrases, such as "Hey, all of them", woke it in 6-8% of the clips.
- French and Arabic computer voices are missed most in English (50% and 100%). English voices: 0-21%.
- Lower sensitivity gives fewer false wakes and more misses. It can be changed in Settings.

## A phrase of the user's own (stage 29)

The user records a phrase six times. The phone learns it from the same sound numbers as above: it looks for the direction that tells the phrase from 45 minutes of other speech (`own_words.bin`, 2.3 MB), and only that direction is kept. The recordings are deleted.

Measured on 2026-12-23 with `wakeword/own_words.py`: 88 phrases (56 English, 32 Hebrew) by 14 computer speakers. Six recordings to learn from, eight others to test, and 53 minutes of FLEURS that the learning never saw.

| Sensitivity | Missed, normal | Missed, noisy or far | False wakes an hour | Woke to another phrase of the same speaker |
|---|---|---|---|---|
| Middle (the default) | 2.0% | 2.4% | 0.06 | 4.7% |
| A little lower | 3.4% | 4.3% | 0 | 2.7% |

- The worst phrase was missed in 31% of the tests.
- Two other ways were measured and dropped. Comparing with the recordings one by one missed more in noise (3-6%) and woke by mistake 2.5 times an hour. Without a stricter limit, the way that is used woke 2.4 times an hour.
- **These numbers are too good for real life.** A computer voice says a phrase almost the same way every time. No real person was measured, so the feature is marked "limited".
- The numbers come from the Python script. The app's own code follows the same steps, but the two were not compared yet.
- 53 minutes of speech are few for such a rare event: one false wake more or less changes the number a lot.

## Not measured

Real people, children, music and TV, a real phone microphone, Bluetooth, battery use and 24 hours of listening.
Real recordings of the user would improve the model more than anything else.

## Credits

Google speech_embedding (Apache 2.0). Piper voices, used only for training. FLEURS (CC BY 4.0).
