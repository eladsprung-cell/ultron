"""How often a walk is taken for a double shake, with the same rule as core/gesture/ShakeRule.kt.

    pip install numpy duckdb
    python measure.py --data <folder with the parquet files of huggingface.co/datasets/imics-lab-txst/wisdm-2011, "continuous">

The recordings are phones in a front trouser pocket at 20 Hz, and stop at 2 g for each axis.
The shakes are simulated, because no recordings of shakes were found.
"""
import argparse
import math
import multiprocessing
import random

import duckdb
import numpy


class Shake:
    """A swing is a strong push one way soon after a strong push the other way. A walk pushes mostly one way.

    The hand must also have been calm just before: running never is, and that is what tells them apart."""

    def __init__(self, force, swings, calm, turn=0.3, window=1.1, rest=2.0, still=0.5, longest=1.4):
        self.force, self.swings, self.turn, self.window, self.rest = force, swings, turn, window, rest
        self.calm, self.still, self.longest = calm, still, longest
        self.moved, self.began = -9.0, -9.0
        self.gravity = None
        self.time = 0.0
        self.push, self.pushed, self.times, self.quiet = None, -9.0, [], -9.0

    def add(self, now, x, y, z):
        new = numpy.array((x, y, z), dtype=float)
        if self.gravity is None or now - self.time > 1:
            self.gravity, self.push, self.times = new, None, []
            # Nothing is known about what came before.
            self.moved, self.began = now, now - self.longest
        step = max(0.0, min(now - self.time, 0.2))
        self.time = now
        self.gravity = self.gravity + (new - self.gravity) * (step / (0.5 + step))
        push = new - self.gravity
        size = math.sqrt(push @ push)
        if size > self.calm:
            if now - self.moved > self.still:
                self.began = now
            self.moved = now
        if size < self.force or now < self.quiet:
            return False
        if self.push is not None and now - self.pushed <= self.turn and push @ self.push < -0.6 * size * math.sqrt(self.push @ self.push):
            self.times = [t for t in self.times if now - t <= self.window] + [now]
        elif self.push is None or now - self.pushed > self.turn:
            self.times = []
        self.push, self.pushed = push, now
        if len(self.times) < self.swings:
            return False
        fits = now - self.began <= self.longest
        self.times, self.push = [], None
        if fits:
            self.quiet = now + self.rest
        return fits


def shake(rng, rate, clip):
    """Two there-and-backs of a hand, by about 6 to 14 cm, in any direction."""
    hertz, strength = rng.uniform(3, 5.5), rng.uniform(18, 38)
    way = numpy.array([rng.gauss(0, 1) for _ in range(3)]); way /= numpy.linalg.norm(way)
    down = numpy.array([rng.gauss(0, 1) for _ in range(3)]); down *= 9.81 / numpy.linalg.norm(down)
    length, phase = rng.choice((2, 2.5)) / hertz, rng.random() / rate
    for i in range(int(rate * (1.5 + length + 0.5))):
        now = i / rate + phase
        inside = now - 1.5
        push = strength * math.sin(2 * math.pi * hertz * inside) if 0 <= inside <= length else 0
        value = down + way * push + numpy.array([rng.gauss(0, 0.4) for _ in range(3)])
        yield (now, *(numpy.clip(value, -20, 20) if clip else value))


def measure(work):
    rule, rows = work
    wrong, test, before, hours = {}, None, None, {}
    for record, kind, now, x, y, z in rows:
        if before is None or record != before[0] or not 0 <= now - before[1] < 1:
            test = Shake(*rule)
        else:
            hours[kind] = hours.get(kind, 0) + (now - before[1]) / 3600
        before = (record, now)
        if test.add(now, x, y, z):
            wrong[kind] = wrong.get(kind, 0) + 1
    rng, seen = random.Random(1), []
    for rate, clip in ((50, False), (20, True)):
        seen.append(sum(any([test.add(*row) for row in shake(rng, rate, clip)]) for test in (Shake(*rule) for _ in range(300))) / 3)
    return rule, {k: f"{wrong.get(k, 0)} in {hours[k]:.1f} h" for k in hours}, "simulated shakes found: %.0f%% at 50 Hz, %.0f%% at 20 Hz" % tuple(seen)


if __name__ == "__main__":
    ask = argparse.ArgumentParser()
    ask.add_argument("--data", required=True)
    args = ask.parse_args()
    rows = duckdb.sql(f"""select filename || recording, coalesce(activity, 'other'), time_s, pocket_acc_x, pocket_acc_y, pocket_acc_z
        from read_parquet('{args.data}/*.parquet', filename=true) where pocket_acc_x is not null and pocket_acc_y is not null and pocket_acc_z is not null""").fetchall()
    rules = [(force, 3, calm) for force in (12, 14) for calm in (6, 9)]
    with multiprocessing.Pool(min(len(rules), multiprocessing.cpu_count())) as pool:
        for rule, wrong, seen in pool.imap(measure, ((rule, rows) for rule in rules)):
            print(rule, wrong, seen, flush=True)
