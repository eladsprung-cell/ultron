"""Makes Ultron's own short sounds. Every sound is computed here from sine waves, so nothing is copied from anywhere.

Run: python3 tools/sounds/make.py   (writes app/src/main/res/raw/sound_*.wav)
"""
import math, os, struct, wave

RATE = 22050
OUT = os.path.join(os.path.dirname(__file__), "../../app/src/main/res/raw")


def tone(length, pitch, rise=0.008, fall=5.0, parts=((1, 1.0), (2.01, 0.25), (3.02, 0.08))):
    """One metallic note. [pitch] goes from 0 to 1 over the note, so it can glide."""
    out, phase = [], 0.0
    for i in range(int(RATE * length)):
        t = i / RATE
        phase += 2 * math.pi * pitch(t / length) / RATE
        level = min(1, t / rise) * math.exp(-fall * t / length) * min(1, (length - t) / 0.01)
        out.append(level * sum(a * math.sin(phase * n) for n, a in parts))
    return out


def join(*notes):
    """Notes with their start in seconds."""
    out = [0.0] * max(int(at * RATE) + len(note) for at, note in notes)
    for at, note in notes:
        for i, value in enumerate(note):
            out[int(at * RATE) + i] += value
    return out


def save(name, sound, loud):
    top = max(abs(v) for v in sound)
    with wave.open(os.path.join(OUT, name), "wb") as f:
        f.setnchannels(1); f.setsampwidth(2); f.setframerate(RATE)
        f.writeframes(b"".join(struct.pack("<h", int(v / top * loud * 32767)) for v in sound))


# Low and rising: go ahead.
save("sound_listen.wav", tone(0.16, lambda x: 196 + 98 * x), 0.5)
# Two soft low knocks: working on it.
save("sound_think.wav", join((0, tone(0.12, lambda x: 147, fall=8)), (0.16, tone(0.14, lambda x: 131, fall=8))), 0.35)
# A fifth upwards: done.
save("sound_done.wav", join((0, tone(0.14, lambda x: 294)), (0.09, tone(0.26, lambda x: 440))), 0.45)
# Falling and rough: that did not work.
save("sound_error.wav", tone(0.32, lambda x: 196 - 70 * x, fall=3.5, parts=((1, 1.0), (1.06, 0.7), (2.1, 0.2))), 0.5)
# A small upward run, for a celebration.
save("sound_party.wav", join(*[(i * 0.08, tone(0.3, lambda x, p=p: p)) for i, p in enumerate((294, 370, 440, 587))]), 0.45)
