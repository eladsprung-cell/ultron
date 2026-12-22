# Profiles, voices and Kids Mode

## Who shares what

| Each person has their own | Shared by everyone |
|---|---|
| Memories, chats, language, voice and speech settings | Lists, routines, places, alarms, reminders, smart home, Gemini key |

What is said in the guest profile is deleted when leaving it. Profiles are for convenience. They are not a lock.

## Who is speaking (optional, on the phone)

- Model: ERES2Net base 200k from 3D-Speaker (Apache 2.0), 40 MB, run with sherpa-onnx.
- Each person agrees first, then reads 5 sentences. Only numbers that describe the voice are kept, encrypted. The recordings are never written to the disk.
- It is checked only after the wake word. Opening the app always uses the profile that was chosen by hand.
- Under 0.63 similarity, or when two people are almost equal, Ultron uses the guest profile.

Measured on 120 real people from Google Speech Commands: 24 words to learn a voice, 3 words to recognize it.

| Model | Equal error rate |
|---|---|
| **ERES2Net base 200k (chosen)** | 0.0% |
| CAM++ English | 0.5% |
| TitaNet small | 0.5% |
| WeSpeaker CAM++ | 0.7% |
| WeSpeaker ResNet34 | 0.7% |

With the limit 0.63 the chosen model accepted a wrong person in 0.1% of the tries and rejected nobody.

**These numbers are too good for real life.** Each person used one microphone for everything, and the words are English. There was no Hebrew, no family with similar voices, no children, no illness and no far-away phone. It has not been tested on a phone.

## Kids Mode

- Only the actions and apps that the parent marked. Everything else is blocked in the action registry, so voice, typing, widgets and the AI are all covered.
- Messages, calls, purchases, locks, screen control, web, routines, backup and memories cannot be allowed at all.
- Gemini is never used: Google's [terms](https://ai.google.dev/gemini-api/terms) do not allow it in apps for people under 18. Free chat is off. A parent can allow it with the model on the phone, which is small and can fail.
- Leaving needs the fingerprint or PIN of the phone. Without a screen lock Kids Mode does not start.
- It limits Ultron, not the phone. For the other apps there is Samsung Kids or app pinning.
- Routines that a grown-up made keep running.
