#!/usr/bin/env python3
"""Build against local 26.3 client files. Never package server or third-party files."""
import argparse
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent


def compile_sources(folder, destination, cp):
    sources = sorted(str(path) for path in (ROOT / folder).rglob('*.java'))
    subprocess.run(['javac', '--release', '25', '-encoding', 'UTF-8', '-proc:none',
                    '-cp', os.pathsep.join(map(str, cp)), '-d', str(destination), *sources], check=True)


def package(name, classes, metadata):
    subprocess.run(['jar', '--create', '--file', str(name),
                    '--date=2026-01-01T00:00:00Z', '-C', str(classes), '.',
                    '-C', str(ROOT / metadata), 'fabric.mod.json'], check=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--client', type=Path, required=True, help='Vanilla 26.3 client JAR')
    parser.add_argument('--loader', type=Path, required=True, help='Fabric Loader 0.20.1 JAR')
    parser.add_argument('--api', type=Path, required=True, help='Fabric API 0.170.0+26.3 JAR')
    parser.add_argument('--libraries', type=Path, required=True, help='26.3 client libraries directory')
    parser.add_argument('--sample', type=Path, help='Optional plugins/ring.bin produced by RingSmoke')
    parser.add_argument('--out', type=Path, default=ROOT / 'target')
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory() as directory:
        work = Path(directory)
        cp = [args.client, args.loader]
        with ZipFile(args.api) as api:
            for filename in sorted(api.namelist()):
                if filename.startswith('META-INF/jars/') and filename.endswith('.jar'):
                    jar = work / Path(filename).name
                    jar.write_bytes(api.read(filename))
                    cp.append(jar)
        cp += sorted(args.libraries.rglob('*.jar'))
        classes, tests = work / 'main', work / 'test'
        compile_sources('src/main/java', classes, cp)
        compile_sources('src/test/java', tests, [classes, *cp])
        for high in ('false', 'true'):
            subprocess.run(['java', '-Dabilitywar.highDetail=' + high,
                            '-cp', os.pathsep.join(map(str, [classes, tests, *cp])),
                            'daybreak.abilitywar.fx.RingFrameTest',
                            *([str(args.sample)] if args.sample else [])], check=True)
        output = args.out / 'AbilityWar-FX-0.1.0+26.3.jar'
        package(output, classes, 'src/main/resources')
        print(output)


if __name__ == '__main__':
    main()
