# Working without internet: what was chosen, and why

## Speech

Measured on 120 recordings of real people for each language (Google's FLEURS, development part, sentences without digits), one thread, sherpa-onnx, December 2026. The sentences are long and from Wikipedia. Short commands should be easier, but that is not measured.

| Model | Language | Wrong words | Size | Licence | Used |
|---|---|---|---|---|---|
| ivrit.ai Zipformer2 66M | Hebrew | 20.8% | 73 MB | CC BY 4.0 | Yes |
| NVIDIA FastConformer 1040 ms | English | 9.9% | 137 MB | CC BY 4.0 | Yes |
| NVIDIA FastConformer 80 ms | English | 11.3% | 137 MB | CC BY 4.0 | No, less exact |
| NVIDIA FastConformer 480 ms | English | 39.4% | 137 MB | CC BY 4.0 | No, fails on quiet sound |
| Kroko 2025-08 | English | 11.0% | 71 MB | Own licence with limits | No, because of the licence |
| LibriSpeech Zipformer, small and large | English | 71% | 44 and 71 MB | Apache 2.0 | No |

- There is no good small model for Hebrew and English together. Ultron uses one language at a time: the chosen one, or the language of the app.
- `LocalSpeechRealTest` runs the app's own code with these models. See its comment for how to start it.
- The library is the build with its own ONNX runtime inside, so it does not clash with the wake word.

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
