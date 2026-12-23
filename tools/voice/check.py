"""Checks the recordings before the long training, and writes the list that Piper reads.

    pip install numpy soundfile
    python check.py --sentences ../../docs/my_voice/english.csv --audio recordings --out metadata.csv

Sentences that were not recorded are left out. Only good recordings go into the list.
"""
import argparse, pathlib, sys

import numpy
import soundfile


def problem(file, text):
    sound, rate = soundfile.read(file, dtype="float32", always_2d=True)
    sound = sound.mean(axis=1)
    seconds = len(sound) / rate
    words = len(text.split())
    if rate < 22050:
        return seconds, f"recorded at {rate} Hz. Set the recorder to 44100 or 48000"
    if seconds < words * 0.2 or seconds > words * 1.2 + 3:
        return seconds, f"{seconds:.1f} seconds for {words} words. Is it the right sentence?"
    if (numpy.abs(sound) > 0.99).mean() > 0.0005:
        return seconds, "too loud, the sound is cut. Move back from the microphone"
    frames = sound[: len(sound) // 1024 * 1024].reshape(-1, 1024)
    loud = numpy.sqrt((frames ** 2).mean(axis=1)) + 1e-7
    voice, room = numpy.percentile(loud, 90), numpy.percentile(loud, 5)
    if voice < 0.01:
        return seconds, "too quiet"
    if 20 * numpy.log10(voice / room) < 25:
        return seconds, "too much noise in the room, or no pause at the beginning and the end"
    return seconds, None


def main():
    ask = argparse.ArgumentParser()
    for name in ("sentences", "audio", "out"):
        ask.add_argument("--" + name, required=True)
    args = ask.parse_args()
    good, missing, bad, total = [], 0, 0, 0.0
    for line in open(args.sentences, encoding="utf-8"):
        name, text = line.rstrip("\n").split("|", 1)
        file = pathlib.Path(args.audio) / name
        if not file.exists():
            missing += 1
            continue
        seconds, wrong = problem(file, text)
        if wrong:
            bad += 1
            print(f"{name}: {wrong}")
        else:
            total += seconds
            good.append(f"{name}|{text}\n")
    open(args.out, "w", encoding="utf-8").writelines(good)
    print(f"{len(good)} good ({total / 60:.0f} minutes), {bad} to record again, {missing} not recorded")
    if total < 45 * 60:
        print("Piper's own guide has good results from about 54 minutes. With less, the voice may sound rough.")
    sys.exit(1 if not good else 0)


main()
