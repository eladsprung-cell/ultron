"""Makes the small sound files that the app's WakeTest uses, with a voice that training never heard.

python samples.py <data folder> <folder for the files> <hey_ultron.onnx>
"""
import sys
import numpy as np, soundfile
import wakeword as w

root, out, model = sys.argv[1:4]
voice = next(iter(w.TEST_VOICES))


def save(name, text):
    rng = np.random.default_rng(5)
    clip = np.asarray(w.speak(root, voice, w.for_voice(voice, text), 3, rng), "f4")
    clip = clip / np.abs(clip).max() * 9000
    audio = np.concatenate([np.zeros(w.RATE * 5 // 2), clip, np.zeros(w.RATE)]) + rng.normal(0, 25, w.RATE * 7 // 2 + len(clip))
    audio = audio[: len(audio) // w.CHUNK * w.CHUNK].astype("i2")
    soundfile.write(f"{out}/{name}.wav", audio, w.RATE, subtype="PCM_16")
    return audio


heard = save("hey_ultron", w.PHRASES["hey_ultron"]["say"][0])
save("hey_ultron_he", w.PHRASES["hey_ultron_he"]["say"][0])
save("other", "Hey, all of them are on the table, and the ultrasound is tomorrow.")
session = w.session(model)
found = w.features(heard.astype("f4") / 32767, root)
line = [float(session.run(None, {"input": found[i - w.WINDOW + 1:i + 1][None].astype("f4")})[0][0, 0]) if i >= w.WINDOW - 1 else 0.0 for i in range(len(found))]
open(f"{out}/hey_ultron.txt", "w").write(" ".join(f"{s:.4f}" for s in line) + "\n")
print(max(line))
