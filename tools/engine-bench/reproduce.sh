#!/bin/bash
set -euo pipefail
old="${1:?Path to baseline classes}"
new="${2:?Path to candidate classes}"
CP="${3:?Common classpath}"
src="${4:?Candidate EventManager.java}"
source_dir=$(cd -- "$(dirname -- "$0")" && pwd)
out=$(mktemp -d "$PWD/abilitywar-bench.XXXXXXXX")
echo "Output: $out"
old=$(realpath "$old")
new=$(realpath "$new")
src=$(realpath "$src")
CP=$(python3 -c 'import os, sys;print(os.pathsep.join(map(os.path.abspath, sys.argv[1].split(os.pathsep))))' "$CP")
cd "$out"
sha256sum "$src" > "$out/measured.sha256"
javac -proc:none --release 8 -encoding UTF-8 -cp "$new:$CP" -d "$out/overlay" "$src"
javac -proc:none -cp "$out/overlay:$new:$CP" -d "$out/classes" "$source_dir/Bench.java" "$source_dir/Terrain.java"
rounds=${5:-5}
:>"$out/result.tsv"
for ((i=1;i<=rounds;i++)); do
  if ((i % 2)); then variants="old new"; else variants="new old"; fi
  for variant in $variants; do
    echo "run $i $variant" >&2
    classpath="$old:$CP"
    if [[ "$variant" == new ]]; then classpath="$out/overlay:$new:$CP";fi
    for trial in Bench Terrain; do
      java -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -Xbatch -Xms384m -Xmx384m -cp "$out/classes:$classpath" daybreak.abilitywar.utils.base.minecraft.$trial "$variant" "$i" >>"$out/result.tsv"
    done
  done
done
sha256sum -c "$out/measured.sha256"
python3 "$source_dir/summarize.py" "$out/result.tsv" |tee "$out/summary.tsv"
