"""python3 summarize.py ORIGINAL_1 TEST_1 TEST_2 ORIGINAL_2 ORIGINAL_3 TEST_3"""
import csv
import json
import math
import re
import statistics
import sys
from hashlib import sha256
from pathlib import Path

order = ('original', 'test', 'test', 'original', 'original', 'test')
if len(sys.argv) == 3:
    order = ('original', 'test')
elif len(sys.argv) != 7:
    raise SystemExit(__doc__)

hashes, fixtures = set(), set()
jars = {'original': set(), 'test': set()}
samples = []
sample_size = None
for i, (group, path) in enumerate(zip(order, map(Path, sys.argv[1:])), 1):
    jars[group].add(sha256((path / 'plugins/AbilityWar.jar').read_bytes()).hexdigest())
    fixtures.add(sha256((path / 'plugins/TerrainLoad.jar').read_bytes()).hexdigest())
    text = (path / 'server.log').read_text(encoding='utf-8')
    found = re.findall(r'TERRAIN RESULT hash=(-?\d+)', text)
    if len(found) != 1:
        raise ValueError(f'{path}: missing or repeated result')
    hashes.add(found[0])
    row = [group, i, found[0]]
    for name in ('msptNs', 'workNs', 'cpuNs', 'allocated'):
        hits = re.findall(name + r'=(\[[\d, ]+\])', text)
        if len(hits) != 1:
            raise ValueError(f'{path}: missing or repeated {name}')
        series = sorted(json.loads(hits[0]))
        if sample_size is None:
            sample_size = len(series)
        if len(series) != sample_size or not series or sample_size % 100 != 0 or series[0] <= 0:
            raise ValueError(f'{path}: invalid {name} series')
        if name == 'msptNs':
            row.extend([statistics.median(series), series[math.ceil(sample_size * .95) - 1],
                        series[math.ceil(sample_size * .99) - 1], sum(x > 50000000 for x in series)])
        else:
            row.append(statistics.median(series))
    samples.append(row)

if len(hashes) != 1 or len(fixtures) != 1 or any(len(item) != 1 for item in jars.values()):
    raise ValueError('Output hash mismatch or inconsistent JARs')
if jars['original'] == jars['test']:
    raise ValueError('Identical plugin JARs')

writer = csv.writer(sys.stdout, delimiter='\t', lineterminator='\n')
writer.writerow(['version', 'run', 'checksum', 'median_tick_ns', 'p95_tick_ns', 'p99_tick_ns',
                 'ticks_over_50ms', 'median_work_ns', 'median_thread_cpu_ns', 'median_bytes'])
writer.writerows(samples)
