"""Trains the third model of a phrase, which hears it in a shower and other steady noise. The app uses it only while such noise goes on (ExtraEar.kt).

    python noise.py <folder> <phrase> <ESC-50 folder> <noises folder> [clips] [minutes] [steps]

The folder is the one of music.py. ESC-50 is github.com/karolpiczak/ESC-50 (CC BY-NC 3.0, so the models are for free use only).
The noises folder is _background_noise_ of Google's Speech Commands (CC BY 4.0). ESC-50's fold 5 and the running tap stay for testing.
"""
import csv, glob, inspect, os, pickle, sys
from multiprocessing import Pool
import numpy as np
import music as m, wakeword as w

KINDS = {'pouring_water', 'rain', 'washing_machine', 'vacuum_cleaner', 'water_drops', 'sea_waves', 'engine'}
OTHER = []


def load(path):
    import soundfile
    from scipy.signal import resample_poly
    a, rate = soundfile.read(path, dtype='float32', always_2d=True); a = a.mean(1)
    a = a if rate == w.RATE else resample_poly(a, w.RATE, rate).astype('f4')
    return (a / np.abs(a).max() * 30000).astype('i2') if np.sqrt((a ** 2).mean()) > 1e-4 else None


def sounds(esc, noises):
    rows = [r for r in csv.DictReader(open(f'{esc}/meta/esc50.csv')) if r['fold'] != '5']
    all_ = [(r['category'], load(f"{esc}/audio/{r['filename']}")) for r in rows]
    steady = [a for k, a in all_ if k in KINDS and a is not None and np.mean(np.abs(a) < 1) < .2]
    for name in ('doing_the_dishes', 'white_noise', 'pink_noise'):
        a = load(f'{noises}/{name}.wav'); steady += [a[i:i + w.RATE * 10] for i in range(0, len(a) - w.RATE * 10, w.RATE * 10)]
    return steady, [a for _, a in all_ if a is not None]


def only_noise(seed):
    """A minute without the phrase. In every second one, doors, dishes and dogs are heard over the noise. Without these it wakes far too often."""
    r = np.random.default_rng(1_000_000 + seed); n = w.RATE * 60; a = m.music(n, r)
    if seed % 2:
        for _ in range(r.integers(4, 14)):
            c = OTHER[r.integers(len(OTHER))].astype('f4'); c = c / (np.sqrt((c ** 2).mean()) + 1e-3) * r.uniform(.3, 3); i = r.integers(0, n - len(c)); a[i:i + len(c)] += c
    if r.random() < .6: a = w.in_room(a, r)[:n]
    a = np.round(np.clip(a / np.abs(a).max() * 10 ** (r.uniform(-24, -1) / 20), -1, 1) * 32767) / 32767
    return w.features(a, m.R)


if __name__ == '__main__':
    name, esc, noises = sys.argv[2:5]; count, minutes, steps = (int(b or c) for b, c in zip((sys.argv[5:] + [0] * 3)[:3], (9000, 900, 8000)))
    m.M, OTHER = sounds(esc, noises); print(len(m.M), 'noises', flush=True)
    kept = lambda n: pickle.load(open(f'{m.R}/{n}.pkl', 'rb'))
    over = np.concatenate([g[2] for g in m.clips(name, count, 31, True) if len(g[2]) == 4 and g[0] >= -4])
    near = np.concatenate([g[1] for g in m.clips(name, count // 2, 32, False)])
    with Pool(4) as p: alone = p.map(only_noise, range(minutes), chunksize=4)
    plain = np.concatenate([g[0] for g in kept(f'{name}-train')]); plain = plain[np.random.default_rng(1).permutation(len(plain))[:len(over) * 6 // 5]]
    exec(inspect.getsource(w.network).replace('width=48', 'width=96'), w.__dict__)
    exec(inspect.getsource(w.train).replace('len(positives), 256)', 'len(positives), 768)').replace('1.0 + 2.0 * step / steps', '1.0 + 9.0 * step / steps').replace('len(s) // 100', 'len(s) // 60'), w.__dict__)
    model = w.train(np.concatenate([plain, over]), [*[np.load(f'{m.R}/{k}-train.npy') for k in ('he', 'en')], np.concatenate(kept(f'{name}-not-train')), np.load(f'{m.R}/words.npy'), *w.room_sounds(m.R), near, np.concatenate(alone[::2]), np.concatenate(alone[1::2])], steps, 2)
    w.export(model, f'{m.R}/{name}_noise.onnx', w.PHRASES[name]['name']); print('saved', f'{name}_noise.onnx')
