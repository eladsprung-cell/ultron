"""Makes one small file for the phone from the national timetable of the Ministry of Transport.

    pip install duckdb
    python build.py israel-public-transportation.zip timetable.bin

Trips that stop at the same places after the same minutes are saved once, with their start times.
The format is read by core/transit/Timetable.kt. Raise VERSION in both when it changes.
"""
import datetime
import gzip
import re
import sys
import tempfile
import zipfile

import duckdb

VERSION = 1
MOST_DAYS = 24


def varint(out, n):
    assert n >= 0, n
    while n > 127:
        out.append(n & 127 | 128)
        n >>= 7
    out.append(n)


def signed(out, n):
    varint(out, n * 2 if n >= 0 else -n * 2 - 1)


def text(out, s):
    b = re.sub(r"\s+", " ", (s or "").replace("''", '"').strip()).encode()
    varint(out, len(b))
    out += b


def main(source, target):
    folder = tempfile.mkdtemp()
    names = ["agency", "calendar", "routes", "stops", "stop_times", "translations", "trips"]
    with zipfile.ZipFile(source) as z:
        for n in names:
            z.extract(n + ".txt", folder)
    db = duckdb.connect()
    db.execute("SET threads=2; SET memory_limit='3GB'")
    for n in names:
        db.execute(f"create view {n} as select * from read_csv('{folder}/{n}.txt', header=true, all_varchar=true, quote='')")

    first = datetime.datetime.strptime(db.sql("select min(start_date) from calendar").fetchall()[0][0], "%Y%m%d").date()
    masks = {}
    week = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]
    for row in db.sql(f"select service_id, start_date, end_date, {', '.join(week)} from calendar").fetchall():
        start, end = (datetime.datetime.strptime(d, "%Y%m%d").date() for d in row[1:3])
        mask = 0
        for i in range(MOST_DAYS):
            day = first + datetime.timedelta(i)
            if start <= day <= end and row[3 + day.weekday()] == "1":
                mask |= 1 << i
        masks[row[0]] = mask
    days = max((m.bit_length() for m in masks.values()), default=0)

    english = {k.replace("''", '"'): v for k, v in db.sql("select trans_id, translation from translations where lang = 'EN'").fetchall()}
    stops = {}
    stop_bytes = bytearray()
    used = "select distinct stop_id from stop_times"
    rows = db.sql(f"select stop_id, stop_code, stop_name, stop_desc, stop_lat::double, stop_lon::double from stops where stop_id in ({used}) order by round(stop_lat::double, 2), stop_lon::double").fetchall()
    lat = lon = 0
    for i, (key, code, name, where, y, x) in enumerate(rows):
        stops[int(key)] = i
        city = re.search(r"עיר:\s*(.*?)\s*(?:רציף:|$)", where or "")
        varint(stop_bytes, int(code or 0))
        text(stop_bytes, name)
        text(stop_bytes, english.get((name or "").replace("''", '"'), ""))
        text(stop_bytes, city.group(1) if city else "")
        y, x = round(y * 1e5), round(x * 1e5)
        signed(stop_bytes, y - lat)
        signed(stop_bytes, x - lon)
        lat, lon = y, x

    db.execute("""create table visits as select trip_id t, stop_id::int s, stop_sequence::int q,
        split_part(arrival_time, ':', 1)::int * 3600 + split_part(arrival_time, ':', 2)::int * 60 + split_part(arrival_time, ':', 3)::int sec,
        (case when pickup_type = '1' then 1 else 0 end) + (case when drop_off_type = '1' then 2 else 0 end) f from stop_times""")
    db.execute("create table rides as select t, min(sec) s0, list(s order by q) stops, list(sec order by q) secs, list(f order by q) flags from visits group by t")
    patterns = {}
    for r, head, service, s0, ids, secs, flags in db.sql("select route_id::int, trip_headsign, service_id, s0, stops, secs, flags from rides join trips on trip_id = t").fetchall():
        minutes = tuple((s - s0 + 30) // 60 for s in secs)
        starts = patterns.setdefault((r, tuple(ids), minutes, tuple(flags)), [head, {}])[1]
        starts[s0 // 60] = starts.get(s0 // 60, 0) | masks.get(service, 0)

    routes = {int(r[0]): r[1:] for r in db.sql("select route_id, agency_id, route_short_name, route_type from routes").fetchall()}
    agencies = [(int(a), n) for a, n in db.sql("select agency_id, agency_name from agency").fetchall()]
    all_masks = sorted({m for _, starts in patterns.values() for m in starts.values() if m})
    place = {m: i for i, m in enumerate(all_masks)}

    out = bytearray(b"UTT")
    varint(out, VERSION)
    varint(out, (first - datetime.date(1970, 1, 1)).days)
    varint(out, days)
    varint(out, len(agencies))
    for a, n in agencies:
        varint(out, a)
        text(out, n)
    varint(out, len(stops))
    out += stop_bytes
    varint(out, len(all_masks))
    for m in all_masks:
        varint(out, m)
    varint(out, len(patterns))
    for (r, ids, minutes, flags), (head, starts) in sorted(patterns.items(), key=lambda p: p[0][:2]):
        agency, short, kind = routes[r]
        varint(out, r)
        varint(out, int(agency))
        varint(out, int(kind))
        text(out, short)
        text(out, head)
        varint(out, len(ids))
        last = before = 0
        for s, m, f in zip(ids, minutes, flags):
            signed(out, stops[s] - last)
            varint(out, max(0, m - before) * 4 + f)
            last, before = stops[s], max(m, before)
        kept = sorted((m, place[k]) for m, k in starts.items() if k)
        varint(out, len(kept))
        before = 0
        for m, k in kept:
            varint(out, m - before)
            varint(out, k)
            before = m
    # A broken download must never replace a good file.
    trips = sum(len(starts) for _, starts in patterns.values())
    if len(stops) < 20_000 or len(patterns) < 5_000 or trips < 80_000 or days < 5:
        sys.exit(f"This does not look like the whole timetable: {len(stops)} stops, {len(patterns)} patterns, {trips} trips, {days} days")
    packed = gzip.compress(bytes(out), 9, mtime=0)
    with open(target, "wb") as f:
        f.write(packed)
    print(f"from {first}, {days} days, {len(stops)} stops, {len(patterns)} patterns, {trips} trips, {len(out)} bytes, {len(packed)} packed")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
