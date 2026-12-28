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

The user records a phrase six times. The phone tells it from other sounds in two ways, and adds the two scores because they make different mistakes:

- **A direction in the sound numbers**, computed on the phone from the recordings, 53 minutes of other speech and 27 minutes of room sounds (`own_words.bin`, 7.1 MB).
- **A small network** (`own_net.onnx`, 0.5 MB) that puts the same phrase by the same person close together. It was trained once on 18,427 made-up recordings by 433 voices. It counts twice.

Only the numbers are kept, and the recordings are deleted.

Measured on 2026-12-26 with `wakeword/own_words.py`: 88 phrases (56 English, 32 Hebrew) by 14 computer speakers that the network never heard. Six recordings to learn from, eight others to test. The sounds were not used for learning or for any choice between ways: 3.8 hours of speech (FLEURS) and 8.8 hours full of room sounds (the "eval" part of FSD50K), counted the way the phone counts.

| Sensitivity | Missed, normal | Missed, noisy or far | False wakes an hour of speech | of loud sounds | of quiet sounds |
|---|---|---|---|---|---|
| Highest | 1.0% | 0.9% | 0.09 | 0.07 | 0.04 |
| Middle (the default) | 1.8% | 3.1% | 0.02 | 0.01 | 0.01 |
| Lowest | 4.5% | 9.1% | 0.00 | 0.00 | 0.00 |

- **Three versions, the highest sensitivity, loud sounds:** 3.3 false wakes an hour when it learned only from speech, 0.43 with room sounds, 0.07 with the network. In speech the last step went from 0.72 to 0.09. The misses stayed the same. The worst phrase woke 21, 3.8 and 0.9 times an hour of loud sounds. None of the three was ever released.
- The worst phrase was missed in 12% of the tests at the highest sensitivity and 25% in the middle. Another phrase of the same speaker wakes it in 1.6% at the highest.
- Tried and dropped: more other sounds, more numbers, learning from the sounds that came nearest, a separate check for "is this speech at all" (it helped alone, but not next to the network), and longer training.
- **These numbers are too good for real life.** A computer voice says a phrase almost the same way every time. No real person was measured, so the feature is marked "limited".
- The app's own code gives the same numbers as the Python script for the same sound (`WakeTest`). Only the made-up echo and noise around a recording are not the same.

## Over music (1.6.18)

The user reported on 2026-12-27 that with music "Hey Ultron" worked 3 times of 5. No model had ever heard the phrase together with real songs.
A second, larger model for each phrase was trained with it (`wakeword/music.py`). It hears more, but songs wake it more often, so the app uses it
**only while the phone itself plays something**, next to the usual one (`ExtraEar.kt`). Music from another device does not turn it on.

About 200 test clips for each volume, with CC0 songs and mostly voices that training did not hear. The echo canceller of the phone is not a part of this.

| Highest sensitivity | Limit of the second model | Missed: voice 10 dB louder than the music | 5 dB louder | The same | 5 dB quieter | False wakes in an hour of songs |
|---|---|---|---|---|---|---|
| Hey Ultron, 1.6.17 | | 33.8% | 44.9% | 50.3% | 60.3% | 0.8 |
| Hey Ultron, 1.6.18 | 0.90 | 22.2% | 33.8% | 38.2% | 54.8% | 2.4 |
| היי אולטרון, 1.6.17 | | 34.0% | 45.2% | 56.3% | 67.5% | 0 |
| היי אולטרון, 1.6.18 | 0.95 | 17.5% | 32.2% | 41.2% | 51.0% | 1.6 |

- The false wakes come from 1.2 hours of songs, so they are 1 to 3 wakes and not an exact number. Similar phrases over music woke it in 11% of the clips (before: 7-8%).
- At the middle sensitivity the limit is 0.97, and the misses at 10 dB went from 35% to 30% (English) and from 39% to 22% (Hebrew).
- Loud music still hides the phrase about half of the time.

## In a shower and other steady noise (1.6.45)

The user asked on 2026-12-28 to be heard from the shower. A third model for each phrase was trained with water, rain, washing machines, vacuum cleaners
and engines (`wakeword/noise.py`). It is used **only while the room is steadily loud**: about 60 decibels or more for four seconds, without a quiet moment
(`SteadyNoise` in `ExtraEar.kt`), and not while the phone plays something. Its limit is high and the same for every sensitivity: 0.93 in English, 0.95 in Hebrew.

Missed calls, 480 for each phrase, with computer voices and noises that were not used in training (ESC-50 fold 5 and a running tap):

| Phrase, highest sensitivity | Voice 10 dB louder than the water | 5 dB louder | The same | 5 dB quieter |
|---|---|---|---|---|
| Hey Ultron, before | 36% | 43% | 48% | 74% |
| Hey Ultron, now | 27% | 35% | 39% | 58% |
| היי אולטרון, before | 34% | 44% | 54% | 75% |
| היי אולטרון, now | 21% | 34% | 38% | 62% |

- False wakes in 2 hours of noise, half of it with doors, dishes and dogs: none in English, one in Hebrew. Before: none.
- Music from a TV or a speaker is steady and loud too. In 1.2 hours of songs: 2 wakes in English (before: 1), 1 or none in Hebrew (before: none).
- Similar phrases in noise wake it in 10-14% of the clips (before: 7-10%).
- In steady noise the part that saves battery is off, because it takes a voice in water for silence. So noise costs more battery. How much was not measured.
- A first try heard more, but woke 2 to 7 times an hour in noise and up to 50 times with a lower limit. 15 hours of noise without the phrase fixed that.
- This is only about waking up. The command after it is heard by the phone's own speech recognition, which was not measured in water.
- ESC-50 allows only free use (CC BY-NC 3.0). The noises of Speech Commands are CC BY 4.0.

## Not measured

Real people, children, TV, music on the real phone, a real phone microphone, Bluetooth, battery use and 24 hours of listening.
Real recordings of the user would improve the model more than anything else.

## Credits

Google speech_embedding (Apache 2.0). Piper voices, used only for training. FLEURS and Speech Commands (CC BY 4.0). FSD50K, only the CC0 clips.
