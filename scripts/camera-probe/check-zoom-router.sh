#!/bin/bash
set -euo pipefail
# Run inside a12-camera-dev; tests the pure routing policy used by the APK.
probe_root=$(cd -- "$(dirname -- "$0")" && pwd)
probe_out=/work/out/camera-probe/zoom-router
mkdir -p "$probe_out"
/work/lineage/external/kotlinc/bin/kotlinc \
  /work/lineage/packages/apps/Aperture/app/src/main/java/org/lineageos/aperture/models/CameraZoomGroup.kt \
  "$probe_root/ZoomLensRouterCheck.kt" -include-runtime -d "$probe_out/check.jar"
java -jar "$probe_out/check.jar"
