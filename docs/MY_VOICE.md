# A voice from your own recording

Checked on 2026-12-23. **Limited: English only.** Nobody has trained a voice with these steps for Ultron yet. What was tested on the computer: a finished Piper voice was packed with `tools/voice/pack.py`, and it spoke with sherpa-onnx 1.13.8, the same version that is in the app. The training itself needs a graphics card and your recordings, so it could not be tried.

## What was compared

| | License | Verdict |
|---|---|---|
| **Piper** ([piper1-gpl](https://github.com/OHF-Voice/piper1-gpl)), "medium" quality | GPL-3 for the training program. The finished voice is yours, but it starts from a ready voice, whose own license also counts | **Used.** Runs on the phone, about 60 MB, no internet |
| Hebrew with Piper and [Phonikud](https://github.com/thewh1teagle/phonikud) | The ready Hebrew voices are for non-commercial use only | **Not used.** Hebrew is written without vowels, so another model must first guess them. It is 308 MB, and would have to run before every sentence. sherpa-onnx does not include it |
| Voice cloning from a few seconds | Differs | **Not used.** A copy from a few seconds makes misuse too easy, and nothing good was found for Hebrew that runs on the phone |

So Hebrew keeps the phone's voice. Recording the Hebrew sentences now gives nothing yet. They are here for the day when a small, free Hebrew solution exists.

## Rules

- Record only yourself, or a person who agrees and knows what it is for.
- Never an actor, a celebrity, or sound from films, shows or the internet.
- The recordings and the voice stay with you. Do not put them in the `ultron` repository: it is public.

## A shorter way, tried on 2026-12-29

[PocketTTS](https://huggingface.co/kyutai/pocket-tts) by Kyutai (CC BY 4.0) copies a voice from 20 to 30 seconds, without training. sherpa-onnx 1.13.8, which is in the app, can run it. English, not Hebrew.

- Files: 198 MB ([int8](https://huggingface.co/csukuangfj2/sherpa-onnx-pocket-tts-int8-2026-01-26)).
- Speed on the computer with 2 threads: about 0.7 seconds of work for each second of speech, and 1 to 2 seconds until the first sound. **Not measured on a phone**, where it will be slower.
- The words came out clear in a check with the app's own English hearing model.
- How close it gets, measured with a speaker model (1 is the same, about 0 is another person): 0.62 to 0.73 with an ordinary recording. A recording that was acted, with whispers and shouts, gave only 0.2 to 0.4, and some words were wrong. So the recording must be ordinary, even talking.

- The recording decides almost everything. Nine sentences with the same settings (seed 4, temperature 0.7, which the app uses): an ordinary recording gave 5 wrong words of 75 and no broken sentence, the acted one gave 14 and one broken sentence. With seed 2 and temperature 0.4 it was 7 against 34, with 4 broken sentences.
- **On the phone (2.17.2, S22) every own voice closed the whole app.** sherpa-onnx looks for a method `invoke(float[])` on what takes the sound, and a lambda of today's Kotlin has none. Since 2.17.3 it is a class with a name (`OwnVoice.Pieces`). Checked with the real files through the app's own code on a computer, where it was slower than it speaks. The speed on a phone is still unknown. The usual tests check only that method and the opening of the file.
- It sounds a little different from one sentence to the next (0.4 to 0.5 likeness between its own sentences).

To make such a voice, download the files of the model into a folder and run this in `tools/voice`:

```bash
python copy_voice.py --model pocket --recording me.wav --name "My voice" --out my_voice.zip
```

Then open `my_voice.zip` in **Settings > Smart extras > My own voice** (from 2.11.0). Ultron measures the speed when it opens, and says so if the phone is too slow. **Never put this file or the recording on GitHub: the recording is inside.** The rules above count here too: the user's own voice or a person who agreed, never an actor or sound from a film.

## 1. Record (about two hours of work for 50 minutes of voice)

1. A quiet room with soft things in it, no fan, phone on silent. Always the same microphone, the same distance (a hand and a half) and the same mood.
2. In a recorder such as [Audacity](https://www.audacityteam.org), choose mono, 44100 Hz, WAV 16 bit.
3. Read each line of [`english.csv`](my_voice/english.csv). The part before `|` is the file name, such as `en001.wav`. Leave half a second of silence before and after.
4. Read as you want Ultron to sound. Calm and even works best. If you make a mistake, record that sentence again.

There are 480 sentences, about 51 minutes. Piper's guide says that good voices were made from 0.9 to 4 hours. You can also start with fewer, but it may sound rough.

## 2. Check

On the computer, in the folder `tools/voice`:

```bash
pip install numpy soundfile
```

```bash
python check.py --sentences ../../docs/my_voice/english.csv --audio recordings --out metadata.csv
```

It names every recording that is too loud, too quiet, noisy or the wrong length.

## 3. Train, for free

It needs an NVIDIA graphics card. Without one, a free notebook at [Kaggle](https://www.kaggle.com) or [Google Colab](https://colab.research.google.com) lends one. Kaggle gave about 30 hours a week when this was written, up to 12 hours at a time according to other sites. Look at the number that your account shows. Never add a payment card.

Upload `recordings` and `metadata.csv` as a **private** dataset. Then, in the notebook:

```bash
apt-get install -y build-essential cmake ninja-build && git clone https://github.com/OHF-voice/piper1-gpl.git && cd piper1-gpl && pip install -e '.[train]' && ./build_monotonic_align.sh && python setup.py build_ext --inplace
```

Download a ready voice to start from: a `.ckpt` file of `en_US/lessac/medium` in [piper-checkpoints](https://huggingface.co/datasets/rhasspy/piper-checkpoints/tree/main/en/en_US/lessac/medium). Read its license in the same folder. Then:

```bash
python -m piper_tts.train fit --data.voice_name my_voice --data.csv_path metadata.csv --data.audio_dir recordings --model.sample_rate 22050 --data.espeak_voice en-us --data.cache_dir cache --data.config_path config.json --data.batch_size 24 --model.warmstart_ckpt lessac.ckpt --trainer.max_epochs 2000
```

Piper's guide gives 25 seconds for each hour of voice and each round on a strong card (RTX 3090). For 51 minutes and 2000 rounds that is about 12 hours, and a free card is slower. So it takes several sessions. Save the last `.ckpt` file at the end of each one, and go on with `--ckpt_path last.ckpt` in place of `--model.warmstart_ckpt lessac.ckpt`.

When it is done:

```bash
python -m piper_tts.train.export_onnx --checkpoint last.ckpt --output-file my_voice.onnx
```

If a command changed since then, Piper's own [training guide](https://github.com/OHF-Voice/piper1-gpl/blob/main/docs/TRAINING.md) is right and this page is not.

## 4. Pack and open

```bash
pip install piper-tts onnx numpy soundfile sherpa-onnx==1.13.8
```

```bash
python pack.py --model my_voice.onnx --config config.json --name "My voice" --out my_voice.zip
```

It also writes `my_voice.sample.wav`. Listen to it first. Then send `my_voice.zip` to the phone, and open it in **Settings > Smart extras > My own voice**.

## What Ultron does with it

- The voice is a file on the phone. It is not in the backup, and it never leaves the phone.
- It is one more English voice in the voice settings, and works with deep, metallic and echo, and as the voice of a personality.
- The version of sherpa-onnx in the app must stay below 2.0 for this. From 2.0 on it cannot read English letters by itself.

The sentences are from [FLEURS](https://huggingface.co/datasets/google/fleurs) by Google, under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). A selection was made.
