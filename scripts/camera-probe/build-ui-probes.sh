#!/bin/bash
set -euo pipefail
probe_src=$(cd -- "$(dirname -- "$0")" && pwd)
probe_out=/work/out/camera-probe/ui-probes
probe_sdk=/work/lineage/prebuilts/sdk/current/public/android.jar
mkdir -p "$probe_out/classes" "$probe_out/dex"
find "$probe_out/classes" -name '*.class' -type f -delete
javac -source 8 -target 8 -cp "$probe_sdk" -d "$probe_out/classes" \
  "$probe_src/CameraPinchProbe.java" "$probe_src/CameraMediaCheck.java"
mapfile -t probe_classes < <(find "$probe_out/classes" -name '*.class' -type f)
java -Xmx256m -cp /work/lineage/prebuilts/r8/r8.jar com.android.tools.r8.D8 \
  --lib "$probe_sdk" --min-api 28 --output "$probe_out/dex" "${probe_classes[@]}"
(cd "$probe_out/dex" && zip -q "$probe_out/ui-probes.jar" classes.dex)
printf '%s\n' "$probe_out/ui-probes.jar"
