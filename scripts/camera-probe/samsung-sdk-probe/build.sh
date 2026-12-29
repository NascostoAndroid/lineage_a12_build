#!/bin/bash
set -euo pipefail
# Execute inside the existing a12 build container.
probe_src=$(cd -- "$(dirname -- "$0")" && pwd)
probe_out=/work/out/camera-quality-audit/sdk
mkdir -p "$probe_out/classes" "$probe_out/dex"
find "$probe_out/classes" -type f -name '*.class' -delete
javac -source 8 -target 8 -classpath /work/lineage/prebuilts/sdk/current/public/android.jar -d "$probe_out/classes" "$probe_src"/*.java
mapfile -t probe_classes < <(find "$probe_out/classes" -type f -name '*.class')
java -Xmx256m -cp /work/lineage/prebuilts/r8/r8.jar com.android.tools.r8.D8 --lib /work/lineage/prebuilts/sdk/current/public/android.jar --min-api 28 --output "$probe_out/dex" "${probe_classes[@]}"
(cd "$probe_out/dex" && zip -q "$probe_out/sdk-probe.jar" classes.dex)
printf '%s\n' "$probe_out/sdk-probe.jar"
