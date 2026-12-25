"""Read isolated Paper logs in A B C C B A argument order. Also supports reanalysis of the exported TSV."""
import argparse
import csv
import hashlib
import json
import math
from pathlib import Path
import re
from statistics import mean, median

ORDER = ("original", "previous", "candidate", "candidate", "previous", "original")
FIELDS = ("tickNs", "cpuNs", "bytes", "eventNs", "eventBytes")
EXPECTED = "casts=16 hash=-1732187544670354432 moves=3600 hits=150 checksum=4380143011554342493 timers=18"
N = 1300


def check(value, message):
    if not value:
        raise ValueError(message)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def read_run(folder):
    log = (folder / "server.log").read_text(encoding="utf8")
    check("Paper 26.3-278-ver" in log and "Awaiting termination of I/O pool" in log,
          f"{folder}: wrong server or incomplete shutdown")
    check(not re.search(r"Could not pass event|Task #\d+ for|AssertionError|Error occurred while|Could not load", log),
          f"{folder}: server test error")
    check(re.findall(r"MATCH RESULT ok (.*)", log) == [EXPECTED], f"{folder}: match trace differs")
    vectors = {k: [] for k in FIELDS}
    for key, offset, data in re.findall(r"\[MatchLoad\] SAMPLES (\w+) (\d+) (\[.*?\])", log):
        chunk = json.loads(data)
        check(len(chunk) == 100 and len(vectors[key]) == int(offset), f"{folder}: bad sample offset")
        vectors[key].extend(chunk)
    check(all(len(v) == N for v in vectors.values()), f"{folder}: incomplete data")
    return list(zip(*vectors.values()))


def write(path, header, rows):
    with path.open("w", encoding="utf8", newline="") as output:
        w = csv.writer(output, delimiter="\t", lineterminator="\n")
        w.writerow(header)
        w.writerows(rows)


def extract(folders, out):
    hashes, records, runs = {}, [], []
    for i, (tag, folder) in enumerate(zip(ORDER, folders), 1):
        data = read_run(folder)
        for relative, key in (("AbilityWar.jar", tag), ("MatchLoad.jar", "fixture"),
                              ("AbilityWar/Config.yml", "config"), ("AbilityWar/abilitysettings.yml", "abilities")):
            sha = digest(folder / "plugins" / relative)
            check(hashes.setdefault(key, sha) == sha, f"{folder}: changed {key}")
        runs.append((i, tag, hashes[tag], hashes["fixture"], hashes["config"], hashes["abilities"], EXPECTED))
        records.extend((i, tag, t, *values) for t, values in enumerate(data))
    check(hashes["original"] == "e5a350d3a71b6c0445dc89588a1ebab8bbf54d17bd5430fb51774bb25f4d684c",
          "Unrecognized release")
    check(len({hashes[tag] for tag in set(ORDER)}) == 3, "Expected three different plugin binaries")
    write(out / "checks.tsv", ["run", "variant", "plugin_sha256", "fixture_sha256",
                               "config_sha256", "abilities_sha256", "trace"], runs)
    write(out / "ticks.tsv", ["run", "variant", "tick", *FIELDS], records)


def q(values, p):
    return sorted(values)[math.ceil(len(values) * p) - 1]


def ms(ns):
    return round(ns / 1e6, 6)


def analyze(path, out):
    runs = [[] for _ in ORDER]
    with path.open(encoding="utf8") as stream:
        for row in csv.DictReader(stream, delimiter="\t"):
            i = int(row["run"]) - 1
            t = int(row["tick"])
            check(0 <= i < len(ORDER) and ORDER[i] == row["variant"] and len(runs[i]) == t, "Bad sample order")
            values = tuple(int(row[key]) for key in FIELDS)
            moving = t in range(100, 200) or t in range(300, 400) or t in range(960, 1060)
            check(min(values[:3]) > 0 and (values[3] > 0) == moving, f"Bad sample at {t}")
            runs[i].append(values)
    check(all(len(run) == N for run in runs), "Missing samples")
    summary, casts, groups = [], [], []
    for i, data in enumerate(runs):
        groups.append((i + 1, ORDER[i], [data]))
    for name in dict.fromkeys(ORDER):
        groups.append(("combined", name, [r for tag, r in zip(ORDER, runs) if tag == name]))
    for index, name, batch in groups:
        for phase, indices in (("idle", list(range(100)) + list(range(200, 300))),
                               ("move_hit", list(range(100, 200)) + list(range(300, 400))),
                               ("ordinary", range(400)), ("loaded_idle", range(860, 960)),
                               ("loaded_move_hit", range(960, 1060)), ("loaded", range(860, 1060)),
                               ("verify_restore", range(420, 800, 40)),
                               ("loaded_verify_restore", range(1080, 1300, 40)),
                               ("settling", range(800, 860)), ("all", range(N))):
            tick, cpu, mem, events, allocations = zip(*(data[t] for data in batch for t in indices))
            summary.append([index, name, phase, len(tick), ms(median(tick)), ms(mean(tick)),
                            ms(q(tick, .95)), ms(q(tick, .99)), ms(max(tick)), sum(t > 50e6 for t in tick),
                            ms(median(cpu)), round(mean(mem), 1),
                            ms(median(events)) if min(events) else "", median(allocations) if min(events) else ""])
        for phase, starts in (("first", [400]), ("repeat", range(440, 800, 40)),
                              ("loaded_repeat", range(1060, 1300, 40))):
            samples = [list(zip(*data[t:t+15])) for data in batch for t in starts]
            data_rows = [(a[0], sum(a), max(a), sum(b), sum(c), sum(t > 50e6 for t in a))
                         for a, b, c, _, _ in samples]
            first, total, longest, cpu, mem, spikes = zip(*data_rows)
            casts.append([index, name, phase, len(samples), ms(median(first)), ms(median(total)), ms(median(longest)),
                          ms(median(cpu)), median(mem), sum(spikes), ms(max(longest))])
    write(out / "steady.tsv", "run variant phase ticks p50_ms mean_ms p95_ms p99_ms max_ms over50 cpu_p50_ms mean_B events_p50_ms event_p50_B".split(), summary)
    write(out / "casts.tsv", "run variant phase casts first_tick_p50_ms sum15_p50_ms peak_p50_ms cpu15_p50_ms bytes15_p50 over50 max_ms".split(), casts)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folders", nargs="*", type=Path, help="Six fresh server directories in A B C C B A order")
    parser.add_argument("--ticks", type=Path, help="Recompute from an existing ticks.tsv instead")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    if args.ticks:
        check(not args.folders, "Choose one input mode")
    else:
        check(len(args.folders) == 6 and len({p.resolve() for p in args.folders}) == 6, "Expected six distinct directories")
        extract(args.folders, args.out)
    analyze(args.ticks or args.out / "ticks.tsv", args.out)
