"""Recompile the Java plugin for isolated A/B tests against the 26.0.2 distribution.

This is deliberately not a release build. Keep the official Common, Patch,
Compatibility, server adapters, libraries and resources. Remove *all* original
Plugin implementation classes from both javac's class path and the output.
"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parents[1]
BASE = 'a18d2c94640374b83f4705f9da25175ad4b216e4'
SHA256 = 'e5a350d3a71b6c0445dc89588a1ebab8bbf54d17bd5430fb51774bb25f4d684c'
SRC = 'modules/Plugin/src/'


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT, text=True).splitlines()


def is_plugin(entry, names):
    return entry.endswith('.class') and entry[:-6].split('$', 1)[0] in names


def build(args, tmp):
    if hashlib.sha256(args.release.read_bytes()).hexdigest() != SHA256:
        raise SystemExit('Expected the unmodified official AbilityWar-26.0.2.jar')
    if args.release.resolve() == args.output.resolve():
        raise SystemExit('Choose a different output path')
    for path in git('diff', '--name-only', BASE, '--', 'modules', 'pom.xml'):
        if not path.startswith((SRC, 'modules/Plugin/test/', 'modules/Jar/integration-test/')):
            raise SystemExit('Use the full Maven build for changes to ' + path)
    names = {name[len(SRC):-5] for name in git('ls-tree', '-r', '--name-only', BASE, SRC)
             if name.endswith('.java')}
    if not names:
        raise SystemExit('Missing baseline sources')
    deps = tmp / 'dependencies.jar'
    with ZipFile(args.release) as release, ZipFile(deps, 'w') as libraries:
        for entry in release.infolist():
            if not is_plugin(entry.filename, names):
                libraries.writestr(entry, release.read(entry))
    # Use the same namespaces as the shaded dependencies in the distribution.
    sources = []
    for path in sorted((ROOT / SRC).rglob('*.java')):
        dest = tmp / 'src' / path.relative_to(ROOT / SRC)
        dest.parent.mkdir(parents=True, exist_ok=True)
        code = re.sub(r'(?m)^(import (?:static )?)(?:com\.(google)|org\.(bstats))\.',
                      lambda m: m[1] + 'daybreak.' + (m[2] or m[3]) + '.', path.read_text(encoding='utf-8'))
        dest.write_text(code, encoding='utf-8')
        sources.append(str(dest))
    classes = tmp / 'classes'
    classes.mkdir()
    subprocess.run(['javac', '-proc:none', '--release', '8', '-encoding', 'UTF-8',
                    '-cp', str(deps) + os.pathsep + args.classpath,
                    '-d', str(classes), *sources], check=True)
    with ZipFile(deps) as libraries, ZipFile(args.output, 'w', compression=ZIP_DEFLATED) as jar:
        for entry in libraries.infolist():
            jar.writestr(entry, libraries.read(entry))
        library_names = set(libraries.namelist())
        compiled = sorted(classes.rglob('*.class'))
        for path in compiled:
            name = path.relative_to(classes).as_posix()
            if name in library_names:
                raise SystemExit('Unexpected duplicate ' + name)
            jar.writestr(name, path.read_bytes())
    print('Plugin: %d Java sources, %d classes' % (len(sources), len(compiled)))
    print(hashlib.sha256(args.output.read_bytes()).hexdigest(), args.output)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('release', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--classpath', required=True, help='Bukkit with dependencies, Authlib and annotations (no plugin JARs)')
    with tempfile.TemporaryDirectory() as directory:
        build(parser.parse_args(), Path(directory))
