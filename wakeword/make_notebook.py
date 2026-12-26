"""Builds train_wake_word.ipynb from wakeword.py, so that the notebook always holds the same code."""
import json, pathlib

here = pathlib.Path(__file__).parent
code = (here / "wakeword.py").read_text()


def text(value): return {"cell_type": "markdown", "metadata": {}, "source": value.strip().splitlines(True)}
def run(value): return {"cell_type": "code", "metadata": {}, "execution_count": None, "outputs": [], "source": value.strip().splitlines(True)}


cells = [
    text("""
# Train a wake word for Ultron

This page makes a small file that teaches Ultron a new phrase, such as "Hey Claude" / "היי קלוד". It is free and needs only a Google account.

**How to use it:** press the round ▶ button on the left of each gray box, from top to bottom. Wait for a green check mark before the next one. The whole thing takes about two hours, and most of that is waiting.

You do not need to understand the code. Only step 2 asks you to change something.

**What happens:** free computer voices say the phrase thousands of times, in different voices, rooms and noise. The model also hears many hours of real Hebrew and English speech without the phrase, and sounds such as water, doors and music, so it learns when to stay quiet. At the end it is tested with voices it never heard.
"""),
    text("## 1. Prepare\nInstalls the tools and saves the training code. If Google says the session must restart, agree and run this box again."),
    run("%pip install -q piper-tts onnx onnxruntime soundfile scipy pyarrow"),
    run("%%writefile wakeword.py\n" + code),
    text("""
## 2. Choose your phrase
Change the words between the quotation marks.

- **SAY:** ways to write the phrase, the way it **sounds in English letters**. The voices cannot read Hebrew letters, so write "היי קלוד" as `hi klod`. Add two or three spellings that sound right.
- **NOT:** things that sound similar and must **not** wake Ultron. Five to twenty are enough. Parts of the phrase alone are added for you.

A good phrase has at least three syllables and is not something people say all day.
"""),
    run('''
FILE = "hey_claude"            # English letters and _ only
NAME = "Hey Claude"            # What the app shows. Hebrew is fine here
SAY = ["Hey Claude", "Hey, Claude!", "hi klod", "hey klohd"]
NOT = ["Hey cloud", "Hey Clyde", "Hey Chloe", "Hey loud", "a cloud", "play Claude", "Hey clown", "Hey Siri", "Hey Google"]
'''),
    text("""
## 3. Your own recordings (optional, but it helps a lot)
Record yourself and friends saying the phrase, one time per file, as WAV files of 1 to 2 seconds. Open the folder icon on the left, make a folder named `recordings`, and drop the files in. 20 to 50 recordings from several people are plenty.

Skip this if you have none. The recordings stay in this Colab session and are deleted with it.
"""),
    run('''
import glob, random
mine = sorted(glob.glob("recordings/*.wav"))
random.Random(0).shuffle(mine)
mine_test, mine_train = mine[: len(mine) // 4], mine[len(mine) // 4 :]
print(len(mine), "recordings found")
'''),
    text("## 4. Download the voices and the real speech\nAbout 8 GB, 10 to 20 minutes. Red text here is a problem; anything else is fine."),
    run('import wakeword as w\nROOT = "data"\nw.download(ROOT)\nprint("ready")'),
    text("## 5. Make the practice material\nAbout an hour. The computer is saying your phrase thousands of times, and listens to thousands of room sounds."),
    run('''
import os, numpy as np
workers = os.cpu_count()
parts = [p for s in SAY for p in s.replace(",", "").replace("!", "").split()]
others = NOT + parts + [f"{parts[0]} {word}" for word in ("you", "there", "mom", "Danny", "Maya", "now", "what")]

def own(files, times, seed, hard=False):
    from multiprocessing import Pool
    jobs = [(ROOT, "", 0, "file:" + f, seed + i * 1000 + n, hard, True) for i, f in enumerate(files) for n in range(times)]
    with Pool(workers) as pool:
        return [r for r in pool.map(w._make, jobs) if r is not None]

good = w.make(ROOT, SAY, w.TRAIN_VOICES, 6000, True, 1, workers=workers) + own(mine_train, 40, 7)
similar = np.concatenate(w.make(ROOT, others, w.TRAIN_VOICES, 5000, False, 3, workers=workers))
test = {"normal": w.make(ROOT, SAY, w.TEST_VOICES, 600, True, 11, workers=workers),
        "noisy or far": w.make(ROOT, SAY, w.TEST_VOICES, 600, True, 12, hard=True, workers=workers)}
if mine_test: test["your own voice"] = own(mine_test, 10, 99)
speech = w.real_speech(ROOT, "train", workers)
print(len(good), "times the phrase,", round(sum(map(len, speech.values())) * 0.08 / 3600, 1), "hours of real speech")
'''),
    text("## 6. Train\n15 to 30 minutes. The number should become small."),
    run('''
positives = np.concatenate([p[0] for p in good])
model = w.train(positives, [speech["he"], speech["en"], similar, w.single_words(ROOT, workers=workers), *w.room_sounds(ROOT, workers)], steps=9000)
'''),
    text("""
## 7. The honest result
The model is now tested with voices and speech it never heard.

- **missed:** how often it did not wake up although the phrase was said. 0.05 means 5 of 100.
- **per hour:** how often real speech without the phrase woke it.

Look at the row with threshold 0.65, which is what the middle of the sensitivity slider uses. A good model misses less than 0.10 and wakes by mistake less than 0.5 times an hour **of constant talking**. If yours is worse, add recordings (step 3), add similar phrases to NOT, or choose a longer phrase, and run from step 5 again.

Computer voices are easier than real people, so expect a real phone to be somewhat worse. The live test in the app shows the truth.
"""),
    run('''
silent = {k: np.concatenate([w.real_speech(ROOT, "test", workers)[k], w.real_speech(ROOT, "dev", workers)[k]]) for k in ("he", "en")}
for row in w.measure(model, {k: [p[1] for p in v] for k, v in test.items()}, silent, (0.35, 0.5, 0.65, 0.8, 0.95)):
    print(f"threshold {row['threshold']}: missed {row['missed']}, by mistake {row['false_per_hour']} per hour")
'''),
    text("## 8. Save the file\nYour browser downloads it. Send it to your phone, then in Ultron open **Settings > Wake word > Add a wake word model** and pick it."),
    run('w.export(model, FILE + ".onnx", NAME)\nfrom google.colab import files\nfiles.download(FILE + ".onnx")'),
]
book = {"cells": cells, "metadata": {"colab": {"provenance": []}, "kernelspec": {"name": "python3", "display_name": "Python 3"}}, "nbformat": 4, "nbformat_minor": 0}
(here / "train_wake_word.ipynb").write_text(json.dumps(book, ensure_ascii=False, indent=1) + "\n")
