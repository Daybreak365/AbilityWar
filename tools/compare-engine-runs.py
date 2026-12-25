#!/usr/bin/env python3
"""Compare disposable Paper runs. Usage: compare-engine-runs.py KIND ORIGINAL_DIR TEST_DIR."""
import argparse
from pathlib import Path
import re
from difflib import unified_diff
from hashlib import sha256

# Each scenario requires a terminal record. A missing marker is not a pass.
KINDS = {
    'gameplay': ('GameplaySmoke', ('SMOKE RESULT',)),
    'legacy': ('LegacySmoke', ('LEGACY SMOKE RESULT',)),
    'matrix': ('MatrixSmoke', ('MATRIX SMOKE RESULT', 'MATRIX ROBUSTNESS RESULT')),
    'abilities': ('AbilityLifecycleSmoke', ('ABILITY LIFECYCLE RESULT',)),
    'input': ('InputSmoke', ('INPUT RESULT',)),
    'cokes': ('EngineSmoke', ('ENGINE RESULT',)),
    'skript': ('ExtProbe', ('EXT RESULT',)),
    'engine': ('EngineSmoke', ('ENGINE RESULT',)),
}


def records(directory, kind):
    plugin, markers = KINDS[kind]
    lines = (directory / 'server.log').read_text(encoding='utf-8', errors='replace').splitlines()
    # Keep tick numbers, order, counts and the complete text after each marker.
    result = []
    for line in lines:
        line = re.sub(r'^\[[^\]]+\]:?\s*(?:\[[^\]]+\]\s*)?', '', line)
        if line.startswith('FAIL '):
            raise ValueError(f'{directory}: {line}')
        if line.startswith(('PASS ', 'ENGINE TRACE ', 'COKES TRACE ', 'EXT TRACE ', 'SKRIPT TRACE ', 'MATRIX SERVER ', *markers)):
            result.append(line + '\n')
    for marker in markers:
        matches = [line for line in result if line.startswith(marker)]
        if len(matches) != 1 or not re.search(r'\bfailed=0\b', matches[0]) or 'passed=0 ' in matches[0]:
            raise ValueError(f'{directory}: expected one successful {marker}, got {matches}')
    if kind == 'engine' and sum(line.startswith('ENGINE TRACE ') for line in result) != 6:
        raise ValueError(f'{directory}: missing engine callback traces')
    if kind == 'cokes' and sum(line.startswith('COKES TRACE ') for line in result) != 3:
        raise ValueError(f'{directory}: missing CokesAddon traces')
    if kind == 'skript' and (not any(line.startswith('SKRIPT TRACE running=true participants=2') for line in result)
                             or not any('assignmentErrors=0 ' in line for line in result)):
        raise ValueError(f'{directory}: missing Skript trace or failed BkueAddon grant')
    if kind == 'abilities':
        for name in ('registry.tsv', 'lifecycle.tsv'):
            values = (directory / 'plugins' / plugin / name).read_text(encoding='utf-8')
            if not values or '\tFAIL' in values:
                raise ValueError(f'{directory}: empty or failed {name}')
            result.extend(values.splitlines(keepends=True))
    return result


def fixtures(directory):
    plugins = directory / 'plugins'
    jars = [*plugins.glob('*.jar'), *(plugins / 'AbilityWar/Addon').glob('*.jar')]
    return {jar.relative_to(plugins): sha256(jar.read_bytes()).hexdigest()
            for jar in jars if jar.name != 'AbilityWar.jar'}


def compare(kind, left, right):
    baseline = fixtures(left)
    if not baseline or baseline != fixtures(right):
        raise ValueError('Test plugin or addon JARs do not match')
    before = records(left, kind)
    after = records(right, kind)
    if before != after:
        raise ValueError(''.join(unified_diff(before, after, str(left), str(right))))
    return len(before)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('kind', choices=KINDS)
    parser.add_argument('original', type=Path)
    parser.add_argument('candidate', type=Path)
    args = parser.parse_args()
    try:
        count = compare(args.kind, args.original, args.candidate)
    except (ValueError, OSError) as exc:
        parser.error(str(exc))
    print(f'{args.kind}: {count} matching records, same test JARs')
