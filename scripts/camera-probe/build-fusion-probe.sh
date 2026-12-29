#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
[[ -f /.dockerenv ]] || { echo 'Execute dentro do Docker.' >&2; exit 1; }
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK="${A12_WORK:-/work}"
TREE="${LINEAGE_TREE:-$WORK/lineage}"
OUT="$WORK/out/camera-fusion"
SDK="$TREE/prebuilts/sdk/35/public/android.jar"
mkdir -p "$OUT/classes" "$OUT/dex"
javac -source 8 -target 8 -cp "$SDK" -d "$OUT/classes" "$ROOT/scripts/camera-probe/CameraFusionProbe.java"
java -Xmx256m -cp "$TREE/prebuilts/r8/r8.jar" com.android.tools.r8.D8 --lib "$SDK" --min-api 30 --output "$OUT/dex" "$OUT"/classes/*.class
(cd "$OUT/dex" && zip -q ../camera-fusion-probe.jar classes.dex)
