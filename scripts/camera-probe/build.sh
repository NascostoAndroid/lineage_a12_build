#!/usr/bin/env bash
# Execute via scripts/in-container.sh scripts/camera-probe/build.sh.
# APK de diagnostico; sem acesso a rede. Saida em /work/out/camera-probe.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
WORK="${A12_WORK:-/work}"
SDK="$WORK/lineage/prebuilts/sdk"
OUT="$WORK/out/camera-probe"
mkdir -p "$OUT/classes" "$OUT/dex"
"$SDK/tools/linux/bin/aapt2" link -I "$SDK/current/public/android.jar" \
  --manifest "$ROOT/AndroidManifest.xml" -o "$OUT/unsigned.apk"
javac -source 8 -target 8 -classpath "$SDK/current/public/android.jar" \
  -d "$OUT/classes" "$ROOT/CameraProbe.java"
java -Xmx256m -cp "$WORK/lineage/prebuilts/r8/r8.jar" com.android.tools.r8.D8 --lib "$SDK/current/public/android.jar" \
  --min-api 28 --output "$OUT/dex" "$OUT"/classes/org/lineageos/a12/cameraprobe/*.class
(cd "$OUT/dex" && zip -q "$OUT/unsigned.apk" classes.dex)
if [[ ! -f "$OUT/debug.keystore" ]]; then
  keytool -genkeypair -keystore "$OUT/debug.keystore" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 3650 -dname 'CN=A12 Camera Probe'
fi
java -Xmx128m -jar "$SDK/tools/linux/lib/apksigner.jar" sign --ks "$OUT/debug.keystore" --ks-pass pass:android \
  --out "$OUT/camera-probe.apk" "$OUT/unsigned.apk"
echo "$OUT/camera-probe.apk"
