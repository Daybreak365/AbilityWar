"""Compare unmodified, previous and frame-aware particle APIs in fresh JVMs."""
import argparse
import csv
import os
from pathlib import Path
from statistics import median
import subprocess
import tempfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('original', type=Path)
    parser.add_argument('previous', type=Path)
    parser.add_argument('candidate', type=Path)
    parser.add_argument('--api', required=True, help='Bukkit API and dependencies, without AbilityWar')
    parser.add_argument('--samples', type=Path, required=True)
    args = parser.parse_args()
    api = os.pathsep.join(str(Path(jar).resolve()) for jar in args.api.split(os.pathsep))
    jars = [jar.resolve() for jar in (args.original, args.previous, args.candidate)]
    names = ['original', 'previous', 'candidate']
    measurements = []
    checksums = {}
    with tempfile.TemporaryDirectory() as work:
        source = Path(__file__).resolve().with_name('ParticleFrameBench.java')
        subprocess.run(['javac', '-J-XX:-UsePerfData', '-proc:none', '-encoding', 'UTF-8', '--release', '8', '-cp',
                        os.pathsep.join([str(jars[2]), api]), '-d', work, str(source)], check=True)
        for run, test in enumerate([0, 1, 2, 2, 1, 0, 1, 0, 2], 1):
            path = Path(work) / str(run)
            path.mkdir()
            cp = os.pathsep.join([work, str(jars[test]), api])
            out = subprocess.check_output(['java', '-XX:-UsePerfData', '-XX:ActiveProcessorCount=1', '-Dfile.encoding=UTF-8', '-cp', cp,
                                           'org.bukkit.craftbukkit.v1_15_R1.ParticleFrameBench',
                                           'frame' if test == 2 else 'direct'], cwd=path, text=True)
            seen = set()
            for row in csv.reader(out.splitlines(), delimiter='\t'):
                size, step, checksum, sent, checks, cpu, allocated = row
                pair = int(size), int(step)
                if pair in seen or checksums.setdefault(pair, (checksum, sent)) != (checksum, sent):
                    raise SystemExit(f'unexpected sample or changed particles at {names[test]} {pair}')
                seen.add(pair)
                measurements.append([names[test], run, *row])
            if seen != {(size, step) for size in (60, 101, 560) for step in range(8)}:
                raise SystemExit(f'incomplete measurement at run {run}')
    with args.samples.open('x', newline='', encoding='utf-8') as output:
        writer = csv.writer(output, delimiter='\t', lineterminator='\n')
        writer.writerow('variant run points sample hash sends file_checks frame_cpu_ns frame_bytes'.split())
        writer.writerows(measurements)
    print('variant\tpoints\tframe_cpu_ns\tframe_bytes')
    for size in ('60', '101', '560'):
        for name in names:
            samples = [r for r in measurements if r[0] == name and r[2] == size]
            values = [median(median(float(r[k]) for r in samples if r[1] == run)
                             for run in sorted({r[1] for r in samples})) for k in (-2, -1)]
            print(f'{name}\t{size}\t{values[0]:.1f}\t{values[1]:.1f}')


if __name__ == '__main__':
    main()
