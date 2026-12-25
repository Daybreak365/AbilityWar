"""Take the median within each fork, then the median across paired forks."""
import collections
import csv
import statistics
import sys

rows = collections.defaultdict(lambda: collections.defaultdict(lambda: collections.defaultdict(list)))
checks = collections.defaultdict(set)
with open(sys.argv[1] if len(sys.argv) > 1 else 'result.tsv', encoding='utf-8') as stream:
    clean = (line for line in stream if '][warning][perf,memops]' not in line)
    for version, fork, key, iteration, count, wall, cpu, allocation, check in csv.reader(clean, delimiter='\t'):
        rows[key][version][fork].append(tuple(map(float, (wall, cpu, allocation))))
        checks[key].add(check)

legacy = {'direct1', 'child1', 'direct30', 'child30', 'eyes15x30', 'ring101', 'ring101roof'}
expected = legacy | {'empty', 'unknown'}
if set(rows) not in (legacy, expected):
    raise ValueError('Expected all nine scenarios or a complete legacy run')
print('scenario\told_ns\tnew_ns\told_cpu_ns\tnew_cpu_ns\told_B\tnew_B\tns_gain_%\tcpu_gain_%\tforks')
for key, versions in rows.items():
    if len(checks[key]) != 1 or set(versions) != {'old', 'new'} or versions['old'].keys() != versions['new'].keys():
        raise ValueError(f'{key}: inconsistent output or missing pairs')
    values = []
    for metric in (0, 1, 2):
        for version in ('old', 'new'):
            forks = versions[version].values()
            if not all(len(samples) == 9 for samples in forks):
                raise ValueError(f'{key}: incomplete measurements')
            values.append(statistics.median(statistics.median(row[metric] for row in samples) for samples in forks))
    gains = [100 * (1 - values[i + 1] / values[i]) for i in (0, 2)]
    print(key, *[f'{value:.2f}' for value in values + gains], len(versions['old']), sep='\t')
