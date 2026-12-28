# Working without internet: what was chosen, and why

## Speech

Measured on 120 recordings of real people for each language (Google's FLEURS, development part, sentences without digits), one thread, sherpa-onnx, December 2026. The sentences are long and from Wikipedia. Short commands should be easier, but that is not measured.

| Model | Language | Wrong words | Size | Licence | Used |
|---|---|---|---|---|---|
| **ivrit.ai Zipformer2 66M, 4 bits** | Hebrew | 20.1% | 44 MB download, 48 MB on the phone | CC BY 4.0 | Yes |
| ivrit.ai Zipformer2 66M, 8 bits | Hebrew | 20.8% | 73 MB | CC BY 4.0 | Until 1.5.0 |
| **NVIDIA Conformer small** | English | 11.4% | 18 MB download, 46 MB on the phone | CC BY 4.0 | Yes |
| NVIDIA FastConformer 1040 ms | English | 9.9% | 137 MB | CC BY 4.0 | Optional, "more exactly" |
| NVIDIA FastConformer 1040 ms, 4 bits | English | 14.9% | 101 MB | CC BY 4.0 | No, less exact |
| Moonshine tiny | English | 11.3% | 44 MB | MIT | No, larger download and weaker on single words |
| NVIDIA FastConformer 80 ms | English | 11.3% | 137 MB | CC BY 4.0 | No, less exact |
| NVIDIA FastConformer 480 ms | English | 39.4% | 137 MB | CC BY 4.0 | No, fails on quiet sound |
| Kroko 2025-08 | English | 11.0% | 71 MB | Own licence with limits | No, because of the licence |
| LibriSpeech Zipformer, small and large | English | 71% | 44 and 71 MB | Apache 2.0 | No |

- Single words (320 recordings of "on", "stop", "yes" and so on): the large English file had 73% right, Conformer small 67%, Moonshine tiny 62%.
- No smaller Hebrew model was found. The others are Whisper large or several GB.
- The small files are made by `tools/hearing/build.py` and published by the workflow "Hearing files" in `ultron-releases` (prerelease `hearing`). The app accepts only the exact files that were measured.
- There is no good small model for Hebrew and English together. Ultron uses one language at a time: the chosen one, or the language of the app.
- `LocalSpeechRealTest` runs the app's own code with these models. See its comment for how to start it.
- The library is the build with its own ONNX runtime inside, so it does not clash with the wake word.

### What happens without internet

1. Ultron's own file is used when it was downloaded, also in "Automatic".
2. Otherwise Android is asked which languages its recognizer has on the phone (`checkRecognitionSupport`, since Android 13), and a language that is there is heard with `EXTRA_PREFER_OFFLINE`.
3. Otherwise nothing can hear that language. The chat and the wake window say so and offer only its file: Hebrew 44 MB, English 18 MB. A tap also works without internet, because the download waits for Wi-Fi.

`createOnDeviceSpeechRecognizer` is marked as deprecated in the documentation of the next Android. It is used only when Android says that the language is there and not in the usual recognizer.

Typed or heard, a sentence first meets the exact phrases. Only when nobody can be asked (no internet, no key, or Kids Mode), `CommandEngine.guess` also tries the loose wordings in `alone.txt` and corrects small typing mistakes, always with a question.

## Chat

- Runtime: Google's [LiteRT-LM](https://developer.android.com/agents/skills/device-ai/litert/litert-lm/skill). MediaPipe LLM Inference is only maintained.
- Gemma 4 E2B (2.5 GB) for phones with 8 GB of memory or more, and Qwen3 0.6B (0.6 GB) as the smaller choice. Both are Apache 2.0 and need no account.
- It gets no actions, never answers questions about live information (`LocalBrain.needsLiveInfo`), and leaves the memory after 90 seconds.
- Every download address, size and hash was checked against the real servers on 2026-12-22.

### What was measured

24 simple questions in English and 20 to 24 in Hebrew, with the real models and the same library on a computer, judged by reading the answers. This is a small test, not a benchmark, and the models answer differently each time.

| | English | Hebrew, written by the model itself |
|---|---|---|
| Gemma 4 E2B | One wrong answer (days in a leap year) | Not usable for facts: "the capital of France is Frankfurt", four legs for a spider |
| Qwen3 0.6B | About one wrong answer of three, and once it said that it would turn on the flashlight | Not real Hebrew |

- **So Hebrew goes through English:** ML Kit translates the question, the model answers in English, and ML Kit translates the answer. Everything stays on the phone. Without the translation files Ultron says so, and does not let the model invent an answer.
- **The translated Hebrew was not measured:** ML Kit runs only on Android.
- The first instructions told the models to say "I am not sure" when they are not sure. Both then refused even the capital of France. The instructions are now short.

## Encyclopedia on the phone

"What is gravity" and "מי היה בן גוריון" are answered without internet, and when Gemini's free limit is used up. The file holds the first sentences of the best known Wikipedia articles: 50,000 in Hebrew (4.6 MB) and 40,000 in simple English (2.9 MB). "Best known" means long articles that many other articles name.

- Source: Wikimedia's own copy of November 2023 on Hugging Face (`wikimedia/wikipedia`), CC BY-SA. The credit is in Settings > Offline, and every answer ends with "Wikipedia, 2023", because some facts change.
- Made with `tools/encyclopedia/make.py`. Lists, dates and adult topics are left out.
- A search reads the file from start to end: about 0.4 seconds on the build computer. Not measured on a phone.
- It answers "what" and "who", not "why" or "how". Kids Mode does not use it, because nobody checked 90,000 articles for children.
