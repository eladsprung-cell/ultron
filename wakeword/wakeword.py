"""Trains and measures a wake word model for Ultron. The Colab notebook runs this same file.

The model listens to openWakeWord-style features (Google's speech_embedding network, Apache 2.0), so
models trained with openWakeWord or livekit-wakeword fit the app as well.
Audio is cut into the same 80 ms pieces as on the phone, because the features depend on it.
"""
import glob, json, os, random, subprocess, sys, tarfile, time
from concurrent.futures import ThreadPoolExecutor
from multiprocessing import Pool

import numpy as np

RATE = 16_000
CHUNK = 1_280  # 80 ms, one new embedding each
WINDOW = 16  # embeddings the classifier sees, about 2 seconds

BASE = "https://github.com/dscripka/openWakeWord/releases/download/v0.5.1/"
VOICES = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-{}.tar.bz2"
FLEURS = "https://storage.googleapis.com/xtreme_translations/FLEURS102/{}.tar.gz"
ROOM = "https://huggingface.co/datasets/Atotti/fsd50k-cc0-Qwen3-Omni-captioned/resolve/main/data/train-0000{}-of-00003.parquet"
COMMANDS = "https://storage.googleapis.com/download.tensorflow.org/data/speech_commands_v0.02.tar.gz"

# Voices whose recordings may be used for a model that is passed on (public domain, CC0 or CC BY).
TRAIN_VOICES = {
    "en_US-libritts_r-medium": 12, "en_US-arctic-medium": 2, "de_DE-thorsten_emotional-medium": 1,
    "es_ES-sharvard-medium": 1, "pt_BR-faber-medium": 1, "ro_RO-mihai-medium": 1,
    "en_GB-vctk-medium": 5,
}
# Never used for training, so they show how the model does with people it has not heard.
TEST_VOICES = {
    "en_GB-vctk-medium": 4, "en_US-l2arctic-medium": 4, "fr_FR-upmc-medium": 1, "it_IT-paola-medium": 1, "ar_JO-kareem-medium": 1,
}

# This voice has 109 speakers: the even ones train and the odd ones test.
SHARED = {"en_GB-vctk-medium"}

# A voice makes noise instead of a sound that its own language does not have. These are the closest ones it has.
SOUNDS = {
    "en": {"ʁ": "ɹ", "ɾ": "ɹ", "r": "ɹ", "χ": "k", "aj": "aɪ", "ej": "eɪ", "ˈu": "ˈuː", "o": "oʊ", "a": "ɑː"},
    "fr": {"ɹ": "ʁ", "ɾ": "ʁ", "r": "ʁ", "χ": "ʁ", "h": "", "ʌ": "a", "ɑː": "a", "ə": "ø", "oʊ": "o", "aɪ": "aj", "eɪ": "ɛj", "ej": "ɛj", "ʊ": "u", "uː": "u"},
    "ar": {"ʁ": "r", "ɹ": "r", "ɾ": "r", "ʌ": "a", "ɑː": "a", "ə": "a", "oʊ": "uː", "ɔ": "uː", "o": "uː", "aɪ": "aj", "eɪ": "aj", "ej": "aj", "ʊ": "u", "g": "ɡ", "p": "b", "v": "f"},
    "de": {"ʁ": "ɾ", "ɹ": "ɾ", "r": "ɾ", "χ": "x", "ʌ": "a", "ɑː": "a", "oʊ": "oː", "aj": "aɪ", "ej": "eː", "eɪ": "eː"},
}
LATIN = {"ʁ": "r", "ɹ": "r", "ɾ": "r", "χ": "k", "h": "", "ʌ": "a", "ɑː": "a", "ə": "e", "oʊ": "o", "ɔ": "o", "aɪ": "aj", "eɪ": "ej", "ʊ": "u", "uː": "u"}


def for_voice(voice, text):
    """The phrase in sounds that this voice knows, or None when it can only be read by an English voice."""
    language = voice[:2]
    if not text.startswith("[["):
        return text if language == "en" else None
    change = SOUNDS.get(language, LATIN)
    if language == "en" and not any(c in text for c in "ʁɾrχ") and "aj" not in text:
        return text  # Already written for English.
    import re
    return re.sub("|".join(sorted(map(re.escape, change), key=len, reverse=True)), lambda m: change[m.group()], text)


# [[...]] holds exact sounds (IPA). Hebrew is written that way because no free voice reads Hebrew letters.
PHRASES = {
    "hey_ultron": {
        "name": "Hey Ultron",
        "say": ["Hey Ultron", "Hey, Ultron!", "Hey Ultron?", "Hey Ultron.", "[[hˈeɪ ˈʌltɹɑːn]]", "[[hˈeɪ ˈʌltɹən]]", "[[hˈeɪ ˈʌltɹoʊn]]", "[[hˈeɪ ˈʌltɹɔn]]"],
        "not": ["Hey", "Ultron", "Hey Elton", "Hey Alton", "Hey Carlton", "Hey ultra", "Hey neutron", "Hey Walter", "Hey Aldrin",
                "ultra", "Voltron", "electron", "ultrasound", "ultimate", "Hey all, try on", "They'll run", "Hey outrun", "Hey patron",
                "Hey you", "Hey Alma", "They altered it", "Hey Al, turn on", "Hey Siri", "Hey Google", "Hey Claude", "Hey Tron",
                "all drawn", "Play Ultra", "a cauldron", "Hey children", "Hey Hilton", "Hey Alan", "The Ultron movie", "adult run"],
    },
    "hey_ultron_he": {
        "name": "היי אולטרון",
        "say": ["[[hˈaj ˈultʁon]]", "[[hˈaj ultʁˈon]]", "[[hˈaj ˈultron]]", "[[hˈaj ˈultɹɔn]]", "[[hˈaɪ ˈʊltʁɔn]]", "[[hˈaɪ ˈuːltɾon]]",
                "[[hˈaj, ˈultʁon!]]", "[[hˈej ˈultʁon]]", "[[ˈaj ˈultʁon]]"],
        "not": ["[[hˈaj]]", "[[ˈultʁon]]", "[[hˈaj ˈulaj]]", "[[hˈaj ˈulam]]", "[[hˈaj ʁˈon]]", "[[hˈaj alˈon]]", "[[hˈaj ˈitʁon]]",
                "[[hˈaj ˈultʁa]]", "[[hˈaj ulpˈan]]", "[[hˈaj ˈelton]]", "[[hˈaj, ma niʃmˈa]]", "[[haj olˈam]]", "[[hˈaj ʃaˈʁon]]",
                "[[jitʁˈon]]", "[[pitʁˈon]]", "[[elektʁˈon]]", "[[nejtʁˈon]]", "[[ˈultʁa saˈund]]", "[[hˈaj patʁˈon]]", "[[aχaʁˈon]]",
                "[[χajˈal ʁatsˈon]]", "[[hˈaj uʁˈi]]", "[[haj ulˈaj ʁˈon]]", "[[ulˈaj titʁˈom]]", "[[bˈaj ˈultʁon]]", "[[hatilˈon]]",
                "[[hˈaj ˈadon]]", "[[haχalˈon]]", "[[hˈaj gˈugel]]", "[[hˈaj klˈod]]", "[[hajitʁˈon ʃelˈo]]", "[[hˈaj dvoʁˈa]]"],
    },
}


# ---------------------------------------------------------------- downloads
def fetch(url, folder, name):
    done = os.path.join(folder, name)
    if os.path.exists(done):
        return
    os.makedirs(folder, exist_ok=True)
    print("downloading", name, flush=True)
    if name.endswith((".onnx", ".parquet")):
        subprocess.run(["curl", "-sSLf", "--retry", "3", "-o", done + ".part", url], check=True)
        os.rename(done + ".part", done)
    else:
        kind = "j" if url.endswith("bz2") else "z"
        os.makedirs(done + ".part", exist_ok=True)
        subprocess.run(f'curl -sSLf --retry 3 "{url}" | tar x{kind} --no-same-owner -C "{done}.part"', shell=True, check=True, executable="/bin/bash")
        os.rename(done + ".part", done)


def download(root):
    jobs = [(BASE + "melspectrogram.onnx", root, "mel.onnx"), (BASE + "embedding_model.onnx", root, "embedding.onnx"),
            (FLEURS.format("he_il"), root, "he"), (FLEURS.format("en_us"), root, "en"), (COMMANDS, root, "commands")]
    jobs += [(ROOM.format(i), root, f"room-{i}.parquet") for i in range(3)]
    jobs += [(VOICES.format(v), os.path.join(root, "voices"), v) for v in {**TRAIN_VOICES, **TEST_VOICES}]
    with ThreadPoolExecutor(6) as pool:
        list(pool.map(lambda job: fetch(*job), jobs))


# ---------------------------------------------------------------- features, exactly as on the phone
_sessions = {}


def session(path):
    if path not in _sessions:
        import onnxruntime as ort
        options = ort.SessionOptions()
        options.intra_op_num_threads = 1
        _sessions[path] = ort.InferenceSession(path, options, providers=["CPUExecutionProvider"])
    return _sessions[path]


def features(audio, root):
    """One embedding (96 numbers) for every 80 ms. audio: floats between -1 and 1."""
    x = np.concatenate([np.zeros(480, "f4"), audio.astype("f4") * 32767])
    mel, embed = session(root + "/mel.onnx"), session(root + "/embedding.onnx")
    lines = [mel.run(None, {"input": x[None, end - 1760:end]})[0].reshape(-1, 32) for end in range(1760, len(x) + 1, CHUNK)]
    lines = np.concatenate([np.ones((68, 32), "f4"), np.concatenate(lines) / 10 + 2])
    windows = np.stack([lines[i:i + 76] for i in range(0, len(lines) - 75, 8)])[..., None]
    out = [embed.run(None, {"input_1": windows[i:i + 64]})[0].reshape(-1, 96) for i in range(0, len(windows), 64)]
    return np.concatenate(out).astype("f2")


def read(path):
    import soundfile
    from scipy.signal import resample_poly
    audio, rate = soundfile.read(path, dtype="float32", always_2d=True)
    audio = audio.mean(1)
    return audio if rate == RATE else resample_poly(audio, RATE, rate).astype("f4")


# ---------------------------------------------------------------- generated voices
_voices = {}


def speak(root, voice, text, speaker, rng):
    from piper import PiperVoice, SynthesisConfig
    from scipy.signal import resample_poly
    if voice not in _voices:
        import onnxruntime as ort
        made = PiperVoice.load(glob.glob(f"{root}/voices/{voice}/**/*.onnx", recursive=True)[0])
        options = ort.SessionOptions()
        options.intra_op_num_threads = 1
        made.session = ort.InferenceSession(glob.glob(f"{root}/voices/{voice}/**/*.onnx", recursive=True)[0], options, providers=["CPUExecutionProvider"])
        _voices[voice] = made
    made = _voices[voice]
    many = made.config.num_speakers > 1
    config = SynthesisConfig(speaker_id=speaker % made.config.num_speakers if many else None, length_scale=float(rng.uniform(0.75, 1.35)),
                             noise_scale=float(rng.uniform(0.4, 0.9)), noise_w_scale=float(rng.uniform(0.5, 1.0)))
    parts = [chunk.audio_float_array for chunk in made.synthesize(text, config)]
    if not parts:
        return None
    rate = made.config.sample_rate
    # A small change of rate also changes the pitch, which adds children and deep voices.
    rate = int(rate * rng.choice([1, 1, rng.uniform(0.85, 1.2)]))
    audio = resample_poly(np.concatenate(parts), RATE, rate).astype("f4") if rate != RATE else np.concatenate(parts)
    loud = np.flatnonzero(np.abs(audio) > 0.02 * np.abs(audio).max())
    return audio[loud[0]:loud[-1] + 1] if len(loud) else None


# ---------------------------------------------------------------- rooms, distance and noise
def noise(length, rng, recorded):
    kind = rng.integers(0, 5)
    if kind < 2 and recorded:
        source = recorded[rng.integers(len(recorded))]
        if len(source) > length:
            start = rng.integers(0, len(source) - length)
            return source[start:start + length].copy()
    if kind == 2:  # Music-like: chords with a beat.
        t = np.arange(length) / RATE
        out = np.zeros(length, "f4")
        step = rng.uniform(0.2, 0.6)
        for i in range(int(length / RATE / step) + 1):
            root = 110 * 2 ** (rng.integers(0, 24) / 12)
            here = t - i * step
            shape = np.where(here > 0, np.exp(-np.clip(here, 0, None) * rng.uniform(2, 8)), 0)
            for ratio in (1, 1.26, 1.5, 2, 3):
                out += (shape * np.sin(2 * np.pi * root * ratio * t) / ratio).astype("f4")
        return out
    # Anything from a deep hum to a hiss.
    spectrum = np.fft.rfft(rng.normal(size=length))
    spectrum /= np.maximum(np.arange(len(spectrum)), 1) ** rng.uniform(0, 1.2)
    return np.fft.irfft(spectrum, length).astype("f4")


def in_room(audio, rng):
    """An invented room: the direct sound, and then thousands of fading echoes."""
    from scipy.signal import fftconvolve
    fade = rng.uniform(0.1, 0.7)
    length = int(RATE * fade)
    room = rng.normal(size=length) * np.exp(-6.9 * np.arange(length) / length) * rng.uniform(0.05, 0.5)
    room[0] = 1
    return fftconvolve(audio, room)[:len(audio) + RATE // 5].astype("f4")


def scene(clip, rng, recorded, hard=False):
    """Puts a clip into a room with noise. Returns the audio and where the clip ends."""
    from scipy.signal import butter, sosfilt
    before, after = int(rng.uniform(1.6, 2.4) * RATE), int(0.7 * RATE)
    end = before + len(clip)
    audio = np.zeros(end + after, "f4")
    wet = in_room(clip, rng) if hard or rng.random() < 0.6 else clip
    part = wet[:len(audio) - before]
    audio[before:before + len(part)] = part
    if rng.random() < 0.4:
        audio = sosfilt(butter(2, [rng.uniform(60, 300), rng.uniform(3000, 7500)], "band", fs=RATE, output="sos"), audio).astype("f4")
    power = np.sqrt(np.mean(clip ** 2)) + 1e-6
    if hard or rng.random() < 0.8:
        other = noise(len(audio), rng, recorded)
        level = rng.uniform(3, 12) if hard else rng.uniform(3, 35)
        audio += other / (np.sqrt(np.mean(other ** 2)) + 1e-6) * power / 10 ** (level / 20)
    peak = np.abs(audio).max() + 1e-6
    return np.clip(audio / peak * 10 ** (rng.uniform(-32, -1) / 20), -1, 1), end


def _make(job):
    root, voice, speaker, text, seed, hard, positive = job
    rng = np.random.default_rng(seed)
    clip = read(text[5:]) if text.startswith("file:") else speak(root, voice, text, speaker, rng)
    if clip is None or len(clip) < RATE * 0.15 or len(clip) > RATE * 3:
        return None
    if positive and not RATE * 0.35 < len(clip) < RATE * 1.75:
        return None
    audio, end = scene(clip, rng, _recorded(root), hard)
    found = features(audio, root)
    if not positive:
        return found
    first = -(-end // CHUNK) - 1  # The first embedding that has heard the whole phrase.
    return np.stack([found[i - WINDOW + 1:i + 1] for i in range(first, min(first + 4, len(found))) if i >= WINDOW - 1]), found


_noises = None


def _recorded(root):
    global _noises
    if _noises is None:
        _noises = [read(p) for p in sorted(glob.glob(f"{root}/commands/**/_background_noise_/*.wav", recursive=True))]
    return _noises


def make(root, texts, voices, count, positive, seed, hard=False, workers=4):
    random.seed(seed)
    names, weights = zip(*voices.items())
    jobs = []
    while len(jobs) < count:
        voice, speaker = random.choices(names, weights)[0], random.randrange(50_000)
        if voice in SHARED:
            speaker = random.randrange(54) * 2 + (voices is TEST_VOICES)
        text = for_voice(voice, random.choice(texts))
        if text:
            jobs.append((root, voice, speaker, text, seed * 1_000_003 + len(jobs), hard, positive))
    with Pool(workers) as pool:
        return [r for r in pool.imap_unordered(_make, jobs, chunksize=16) if r is not None]


# ---------------------------------------------------------------- real speech without the phrase
def _file_features(job):
    path, root = job
    try:
        return features(read(path), root)
    except Exception as problem:  # A broken file in a big download is not a reason to stop.
        print("skipped", path, problem)
        return None


def real_speech(root, split, workers=4, limit=None):
    """Everyday sentences read by real people (FLEURS, CC BY 4.0), in Hebrew and English."""
    out = {}
    for language in ("he", "en"):
        cache = f"{root}/{language}-{split}.npy"
        if not os.path.exists(cache):
            files = sorted(glob.glob(f"{root}/{language}/**/audio/{split}/*.wav", recursive=True))[:limit]
            with Pool(workers) as pool:
                found = [f for f in pool.imap(_file_features, [(p, root) for p in files], chunksize=8) if f is not None]
            np.save(cache, np.concatenate(found))
        out[language] = np.load(cache)
    return out


def single_words(root, count=12_000, workers=4):
    """Real people saying single words (Speech Commands, CC BY 4.0)."""
    cache = f"{root}/words.npy"
    if not os.path.exists(cache):
        files = sorted(p for p in glob.glob(f"{root}/commands/**/*.wav", recursive=True) if "_background_" not in p)
        random.Random(1).shuffle(files)
        with Pool(workers) as pool:
            np.save(cache, np.concatenate([f for f in pool.imap(_file_features, [(p, root) for p in files[:count]], chunksize=32) if f is not None]))
    return np.load(cache)


def _room_features(job):
    """One sound twice after some quiet: at a normal loudness, and barely heard."""
    import io, soundfile
    from scipy.signal import resample_poly
    data, seed, root = job
    rng = np.random.default_rng(seed)
    try:
        audio, rate = soundfile.read(io.BytesIO(data), dtype="float32", always_2d=True)
    except Exception:
        return None
    audio = audio.mean(1) if rate == RATE else resample_poly(audio.mean(1), RATE, rate).astype("f4")
    audio = audio[:RATE * 8]
    power = np.sqrt((audio ** 2).mean()) if len(audio) else 0
    if power < 1e-5 or len(audio) < 800:
        return None
    out = []
    for low, high in ((400, 6000), (20, 400)):
        before = int(rng.uniform(0.5, 2.2) * RATE)
        sound = np.zeros(before + len(audio) + int(0.4 * RATE), "f4")
        sound[before:before + len(audio)] = audio / power * np.exp(rng.uniform(np.log(low), np.log(high)))
        spectrum = np.fft.rfft(rng.normal(size=len(sound)))
        spectrum /= np.maximum(np.arange(len(spectrum)), 1) ** rng.uniform(0, 1.1)
        hiss = np.fft.irfft(spectrum, len(sound))
        sound += (hiss / hiss.std()).astype("f4") * np.exp(rng.uniform(np.log(3), np.log(60)))
        out.append(features(np.round(np.clip(sound, -32767, 32767)) / 32767, root))
    return out


def room_sounds(root, workers=4):
    """Water, doors, animals, music and so on (the clips of FSD50K that are CC0). Without them a yawn or a tap can wake the phone.

    Clips of FSD50K's "eval" part are left out, so that they can be used for testing.
    """
    import pyarrow.parquet as parquet
    cache = [f"{root}/room-{kind}.npy" for kind in ("loud", "quiet")]
    if not all(map(os.path.exists, cache)):
        jobs = []
        for i in range(3):
            for row in parquet.read_table(f"{root}/room-{i}.parquet").to_pylist():
                if "eval" not in str(row["split"]):
                    jobs.append((row["audio"]["bytes"], len(jobs), root))
        with Pool(workers) as pool:
            found = [f for f in pool.imap(_room_features, jobs, chunksize=16) if f is not None]
        for i, name in enumerate(cache):
            np.save(name, np.concatenate([f[i] for f in found]))
    return [np.load(name) for name in cache]


# ---------------------------------------------------------------- the model
def network():
    import torch
    from torch import nn

    class WakeWord(nn.Module):
        def __init__(self, width=48):
            super().__init__()
            self.register_buffer("mean", torch.zeros(96))
            self.register_buffer("spread", torch.ones(96))
            self.body = nn.Sequential(
                nn.Conv1d(96, width, 1), nn.BatchNorm1d(width), nn.ReLU(), nn.Dropout(0.2),
                nn.Conv1d(width, width, 3, padding=1), nn.BatchNorm1d(width), nn.ReLU(), nn.Dropout(0.2),
                nn.Conv1d(width, width, 3, padding=2, dilation=2), nn.BatchNorm1d(width), nn.ReLU(), nn.Dropout(0.2),
            )
            self.end = nn.Sequential(nn.Linear(width * WINDOW, 32), nn.ReLU(), nn.Dropout(0.2), nn.Linear(32, 1))

        def forward(self, x):  # [batch, 16, 96] -> [batch, 1], before the sigmoid
            x = (x - self.mean) / self.spread
            return self.end(self.body(x.transpose(1, 2)).flatten(1))

    return WakeWord()


def windows_at(stream, positions):
    return stream[positions[:, None] + np.arange(-WINDOW + 1, 1)]


def scores(model, stream, batch=8192):
    """A score for every 80 ms of a long stream of embeddings."""
    import torch
    model.eval()
    out = np.zeros(len(stream), "f4")
    with torch.no_grad():
        for start in range(WINDOW - 1, len(stream), batch):
            at = np.arange(start, min(start + batch, len(stream)))
            out[at] = torch.sigmoid(model(torch.from_numpy(windows_at(stream, at).astype("f4")))).numpy()[:, 0]
    return out


def train(positives, negatives, steps=6_000, seed=0, log=print):
    """negatives: long streams of embeddings in which the phrase is never said."""
    import torch
    torch.manual_seed(seed)
    rng = np.random.default_rng(seed)
    model = network()
    sample = np.concatenate([s[rng.integers(0, len(s), 20_000)] for s in negatives]).astype("f4")
    model.mean.copy_(torch.from_numpy(sample.mean(0)))
    model.spread.copy_(torch.from_numpy(sample.std(0) + 1e-3))
    optimizer = torch.optim.AdamW(model.parameters(), 1e-3, weight_decay=1e-2)
    plan = torch.optim.lr_scheduler.OneCycleLR(optimizer, 3e-3, total_steps=steps)
    hard = [np.arange(WINDOW - 1, len(s)) for s in negatives]
    for step in range(steps):
        if step in (steps // 4, steps // 2, steps * 3 // 4):
            # Look for the moments that fool the model most, and practise on those.
            hard = []
            for s in negatives:
                found = scores(model, s)
                hard.append(np.argsort(found[WINDOW - 1:])[-max(400, len(s) // 100):] + WINDOW - 1)
            model.train()
        good = positives[rng.integers(0, len(positives), 256)]
        bad = []
        for s, difficult in zip(negatives, hard):
            bad.append(windows_at(s, rng.integers(WINDOW - 1, len(s), 192)))
            bad.append(windows_at(s, difficult[rng.integers(0, len(difficult), 96)]))
        bad = np.concatenate(bad)
        x = torch.from_numpy(np.concatenate([good, bad]).astype("f4"))
        x = x + torch.randn_like(x) * 0.3 * rng.random()
        y = torch.cat([torch.full((len(good), 1), 0.98), torch.zeros(len(bad), 1)])
        weight = torch.cat([torch.full((len(good), 1), 1.0), torch.full((len(bad), 1), 1.0 + 2.0 * step / steps)])
        loss = torch.nn.functional.binary_cross_entropy_with_logits(model(x), y, weight)
        optimizer.zero_grad(); loss.backward(); optimizer.step(); plan.step()
        if step % 1_000 == 0:
            log(f"  step {step}: {loss.item():.4f}")
    return model.eval()


# ---------------------------------------------------------------- results
def wakes(found, threshold, pause=25):
    """How often it would wake. After waking it is busy for 2 seconds."""
    count, last = 0, -pause
    for i in np.flatnonzero(found >= threshold):
        if i - last >= pause:
            count, last = count + 1, i
    return count


def twice(found):
    """The app wakes only after two high scores in a row, so results are counted the same way."""
    return np.minimum(found, np.concatenate([[0], found[:-1]]))


def measure(model, heard, silent, thresholds=(0.3, 0.5, 0.6, 0.7, 0.8, 0.9, 0.95)):
    """heard: groups of clips with the phrase. silent: streams without it."""
    peaks = {name: np.array([twice(scores(model, clip)).max() for clip in clips]) for name, clips in heard.items()}
    quiet = {name: (twice(scores(model, s)), len(s) * CHUNK / RATE / 3600) for name, s in silent.items()}
    return [{
        "threshold": t,
        "missed": {name: round(float((p < t).mean()), 4) for name, p in peaks.items()},
        "false_wakes": {name: wakes(s, t) for name, (s, _) in quiet.items()},
        "hours": {name: round(h, 2) for name, (_, h) in quiet.items()},
        "false_per_hour": round(sum(wakes(s, t) for s, _ in quiet.values()) / sum(h for _, h in quiet.values()), 3),
    } for t in thresholds]


def export(model, path, name):
    import torch, onnx
    from torch import nn
    whole = nn.Sequential(model, nn.Sigmoid()).eval()
    torch.onnx.export(whole, (torch.zeros(1, WINDOW, 96),), path, input_names=["input"], output_names=["score"], opset_version=17, dynamo=False)
    made = onnx.load(path)
    onnx.helper.set_model_props(made, {"name": name})  # The app shows this name.
    onnx.save(made, path)
