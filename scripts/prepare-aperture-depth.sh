#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# Run inside the project's Docker container. Pinned OpenCV Android AAR.
set -euo pipefail
[[ -f /.dockerenv ]] || { echo 'Execute dentro do container Docker.' >&2; exit 1; }
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK="${A12_WORK:-/work}"
TREE="${LINEAGE_TREE:-$WORK/lineage}"
CACHE="$WORK/dependencies/opencv/4.14.0"
mkdir -p "$CACHE"
AAR="$CACHE/opencv-4.14.0.aar"
if [[ ! -f "$AAR" ]]; then
  curl -fL --retry 3 https://repo.maven.apache.org/maven2/org/opencv/opencv/4.14.0/opencv-4.14.0.aar -o "$AAR.tmp"
  mv "$AAR.tmp" "$AAR"
fi
printf '%s  %s\n' 6d11b40f6a54113dafe8540b1237b637193cb21e83deb11bc53d6757d35d494d "$AAR" | sha256sum -c -
DEST="$TREE/external/aperture-depth"
mkdir -p "$DEST/prebuilt"
rsync -a --delete --exclude prebuilt --exclude '/assets/' "$ROOT/third_party/aperture-depth/" "$DEST/"
python3 - "$AAR" "$DEST/prebuilt" <<'PYZIP'
import sys, zipfile
from pathlib import Path
archive = zipfile.ZipFile(sys.argv[1])
root = Path(sys.argv[2])
items = {"classes.jar": "classes.jar", "AndroidManifest.xml": "AndroidManifest.xml"}
for name in archive.namelist():
    if name.startswith("res/") and not name.endswith("/"):
        items[name] = name
for name in ("libopencv_java4.so", "libc++_shared.so"):
    items["jni/arm64-v8a/" + name] = name
for source, target in items.items():
    file = root / target
    data = archive.read(source)
    if not file.exists() or file.read_bytes() != data:
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(data)
PYZIP
# Legal texts are assets so Android resource shrinking cannot discard them.
rm -f "$DEST/res/raw/depth_licenses.txt"
mkdir -p "$DEST/assets"
NOTICE_TMP=$(mktemp "$CACHE/notices.XXXXXX")
trap 'rm -f "$NOTICE_TMP"' EXIT
cat "$ROOT/third_party/aperture-depth/NOTICE" > "$NOTICE_TMP"
for notice in "$ROOT/third_party/aperture-depth/licenses/"*; do
  printf '\n\n===== %s =====\n' "$(basename "$notice")" >> "$NOTICE_TMP"
  cat "$notice" >> "$NOTICE_TMP"
done

if ! cmp -s "$NOTICE_TMP" "$DEST/assets/depth-licenses.txt"; then
  cp "$NOTICE_TMP" "$DEST/assets/depth-licenses.txt"
fi
