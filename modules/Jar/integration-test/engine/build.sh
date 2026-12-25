#!/usr/bin/env bash
set -euo pipefail
source_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
bukkit="${1:?Usage: build.sh <Bukkit 1.15.2 API jar> <official AbilityWar-26.0.2.jar> [output]}"
release="${2:?Pass the unmodified official release, compile only once}"
output="${3:-$source_dir/../../target/engine-integration-test}"
bin="${JAVA_HOME:?Set JAVA_HOME to JDK 21}/bin"
mkdir -p "$output/addons"
classes=$(mktemp -d)
trap 'rm -rf -- "$classes"' EXIT
"$bin/javac" --release 8 -proc:none -encoding UTF-8 -cp "$release:$bukkit" -d "$classes" \
    "$source_dir"/{driver,hooks,checks}/*.java
# Neither add-on bundles the other. They must find each other's types through AbilityWar.
"$bin/jar" cf "$output/EngineSmoke.jar" -C "$classes" fixture/driver -C "$source_dir/driver" plugin.yml
"$bin/jar" cf "$output/addons/EngineHooks.jar" -C "$classes" fixture/hooks -C "$source_dir/hooks" addon.yml
"$bin/jar" cf "$output/addons/EngineChecks.jar" -C "$classes" fixture/checks -C "$source_dir/checks" addon.yml
