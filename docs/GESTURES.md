# Shake and flip

Measured on 2026-12-23 with `tools/gestures/measure.py`. The same rule is in `core/gesture/ShakeRule.kt`.

Recordings: [WISDM 2011](https://huggingface.co/datasets/imics-lab-txst/wisdm-2011), 36 people with a phone in the front trouser pocket. No recordings of shakes were found, so the shakes are simulated: two there-and-backs in any direction, 300 of them.

| | False shakes |
|---|---|
| Walking, 6.0 hours | 0 |
| Stairs, 3.1 hours | 0 |
| Jogging, 4.8 hours | 18 |
| Sitting and standing, 1.5 hours | 0 |

Simulated shakes found: 100% at 50 readings a second, which is what the app asks for, and 90% at the 20 a second of the recordings.

What made the difference: the hand must be calm for half a second before the shake. Without that rule the same jogging gave 445 false shakes, about 92 an hour, instead of 18.

- The recordings stop at 2 g, so very hard steps look softer in them than they are. No real shake and no real phone was tried.
- On the phone a covered sensor above the screen (a pocket, a bag) and a dark screen also block it. That was not in the measurement.
- Android gives no sensor readings to an app in the background. It works while Ultron is on the screen, or while something keeps it running, such as the wake word.
- Flipping is only looked at while Ultron talks or an alarm rings. It was not measured.
