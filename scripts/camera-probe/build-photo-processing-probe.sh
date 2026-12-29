#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Builds the own CLI processors from the same canonical source as Aperture.
set -euo pipefail
[[ -f /.dockerenv ]] || { echo 'Execute dentro do container Docker.' >&2; exit 1; }
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK="${A12_WORK:-/work}"
TREE="${LINEAGE_TREE:-$WORK/lineage}"
SDK="$TREE/prebuilts/sdk/35/public/android.jar"
CV="$WORK/dependencies/opencv/4.14.0/classes.jar"
OUT="$WORK/out/depth-prototype/probe-build"
mkdir -p "$OUT/classes" "$OUT/dex"
# The AAR cache is populated by prepare-aperture-depth.sh.
if [[ ! -f "$CV" ]]; then
  unzip -p "$WORK/dependencies/opencv/4.14.0/opencv-4.14.0.aar" classes.jar > "$CV"
fi
javac -source 8 -target 8 -cp "$SDK:$CV" -d "$OUT/classes" \
  "$ROOT"/third_party/aperture-depth/java/org/lineageos/aperture/processing/*.java \
  "$ROOT"/scripts/camera-probe/depth/{DepthProcessProbe,PhotoProcessingProbe}.java
mapfile -d '' classes < <(find "$OUT/classes" -name '*.class' -print0)
java -Xmx512m -cp "$TREE/prebuilts/r8/r8.jar" com.android.tools.r8.D8 \
  --lib "$SDK" --min-api 28 --output "$OUT/dex" "$CV" "${classes[@]}"
(cd "$OUT/dex" && zip -q "$OUT/photo-processing-probe.jar" ./*.dex)
printf 'Built %s\n' "$OUT/photo-processing-probe.jar"
