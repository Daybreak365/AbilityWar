#!/usr/bin/env bash
set -euo pipefail
source_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
bukkit_jar="${1:?Usage: build.sh <Bukkit 1.15.2 API jar> <official AbilityWar 26.0.2 jar> [output directory]}"
plugin_jar="${2:?Pass the official 26.0.2 jar to keep the consumer binary identical}"
out="${3:-$source_dir/../../target/abilities-integration-test}"
java_bin="${JAVA_HOME:?Set JAVA_HOME to JDK 8 or newer}/bin"
mkdir -p "$out"
classes=$(mktemp -d "$out/classes.XXXXXXXX")
trap 'rm -rf -- "$classes"' EXIT
"$java_bin/javac" -source 8 -target 8 -encoding UTF-8 -cp "$plugin_jar:$bukkit_jar" -d "$classes" "$source_dir/AbilityLifecycleSmoke.java"
cp "$source_dir/plugin.yml" "$classes/"
"$java_bin/jar" cf "$out/AbilityLifecycleSmoke.jar" -C "$classes" .
printf '%s\n' "$out/AbilityLifecycleSmoke.jar"
