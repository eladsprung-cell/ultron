"""Makes the file that Ultron opens in Settings > My own voice from a short recording, without training. English only.

    pip install numpy scipy soundfile sherpa-onnx==1.13.8
    python copy_voice.py --model pocket --recording me.wav --name "My voice" --out my_voice.zip

--model is a folder with the files of https://huggingface.co/csukuangfj2/sherpa-onnx-pocket-tts-int8-2026-01-26 (CC BY 4.0, by Kyutai).
Use only your own voice, or the voice of a person who agreed. The recording goes into the file, so do not publish it.
It should be ordinary, even talking. The last 15 seconds are used: docs/MY_VOICE.md has the measurements.
"""
import argparse, io, json, math, pathlib, sys, zipfile

import numpy as np
import soundfile
from scipy.signal import resample_poly

RATE = 24_000
MODEL = ("lm_flow.int8.onnx", "lm_main.int8.onnx", "encoder.onnx", "decoder.int8.onnx", "text_conditioner.onnx", "vocab.json", "token_scores.json")


def reference(path, seconds):
    sound, rate = soundfile.read(path)
    if sound.ndim > 1:
        sound = sound.mean(1)
    shared = math.gcd(rate, RATE)
    sound = resample_poly(sound, RATE // shared, rate // shared)
    part = RATE // 50
    kept, quiet = [], 0
    for at in range(0, len(sound) - part, part):
        piece = sound[at:at + part]
        quiet = quiet + 1 if np.sqrt((piece ** 2).mean()) < 0.0025 else 0
        if quiet <= 15:  # Long silences are shortened to 0.3 seconds.
            kept.append(piece)
    if len(kept) < 50 * 8:
        sys.exit("There are less than 8 seconds of talking in the recording.")
    sound = np.concatenate(kept)
    sound = np.tanh(sound * 0.1 / np.sqrt((sound[np.abs(sound) > 0.01] ** 2).mean()))
    # The silence at the end keeps the first word of an answer whole.
    return np.concatenate([sound[-seconds * RATE:], np.zeros(int(0.4 * RATE))])


def main():
    ask = argparse.ArgumentParser()
    for name in ("model", "recording", "name", "out"):
        ask.add_argument("--" + name, required=True)
    ask.add_argument("--seconds", type=int, default=15)
    args = ask.parse_args()
    model = pathlib.Path(args.model)
    sound = reference(args.recording, args.seconds)
    test(model, sound, pathlib.Path(args.out).with_suffix(".sample.wav"))
    wav = io.BytesIO()
    soundfile.write(wav, sound, RATE, format="WAV", subtype="PCM_16")
    about = {"ultron_voice": 1, "kind": "copied", "name": args.name.strip()[:30], "language": "en"}
    with zipfile.ZipFile(args.out, "w", zipfile.ZIP_DEFLATED) as out:
        out.writestr("voice.json", json.dumps(about, ensure_ascii=False))
        out.writestr("reference.wav", wav.getvalue())
        for name in (*MODEL, "LICENSE"):
            out.write(model / name, name)
    print(f"Ready: {args.out}, {pathlib.Path(args.out).stat().st_size / 1e6:.0f} MB")


def test(model, sound, sample):
    """Speaks with the same engine and the same settings that the phone uses (OwnVoice.kt)."""
    import sherpa_onnx
    files = {name.split(".")[0]: str(model / name) for name in MODEL}
    voice = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(pocket=sherpa_onnx.OfflineTtsPocketModelConfig(
        files["lm_flow"], files["lm_main"], files["encoder"], files["decoder"], files["text_conditioner"], files["vocab"], files["token_scores"]), num_threads=4)))
    how = sherpa_onnx.GenerationConfig()
    how.reference_audio, how.reference_sample_rate, how.num_steps = sound.astype("float32").tolist(), RATE, 5
    how.extra = {"max_reference_audio_len": "30", "seed": "4", "temperature": "0.7"}
    said = voice.generate("Hello, I am Ultron. All systems are ready, and this is how I sound now.", how)
    if len(said.samples) < said.sample_rate:
        sys.exit("The voice made no sound.")
    soundfile.write(str(sample), said.samples, said.sample_rate)
    print(f"Listen to {sample}")


main()
