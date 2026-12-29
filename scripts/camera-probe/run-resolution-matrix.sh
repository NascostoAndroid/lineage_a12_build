#!/bin/bash
set -euo pipefail
mode=${1:?photo or video}
[[ $mode == photo || $mode == video ]] || { echo "Use photo ou video" >&2; exit 2; }
plan=${2:-/work/out/camera-probe/all-resolutions-$mode.tsv}
out=${3:-/work/logs/device/camera-codex/matrix-$mode}
mkdir -p "$out"
while IFS=$'\t' read -r id width height; do
    [[ -f /work/out/camera-probe/stop-resolution-matrix ]] && exit 0
    stem=$out/$id-${width}x$height
    if [[ -f $stem.txt ]] && grep -q '^RESULT PASS' "$stem.txt"; then continue; fi
    adb shell -n am force-stop org.lineageos.a12.cameraprobe >/dev/null
    report=camera-$id
    args=(--es camera "$id" --ez requireRequestedSize true --ei frameTarget 35)
    if [[ $mode == video ]]; then
        report=video-$id
        args+=(--ez video true --ei videoWidth "$width" --ei videoHeight "$height")
    else
        args+=(--ei jpegWidth "$width" --ei jpegHeight "$height")
    fi
    adb shell -n run-as org.lineageos.a12.cameraprobe rm -f files/$report.txt files/$report.jpg files/$report.mp4 >/dev/null
    adb shell -n am start -n org.lineageos.a12.cameraprobe/.CameraProbe "${args[@]}" >/dev/null
    for ((poll=0;poll<50;poll++)); do
        adb exec-out run-as org.lineageos.a12.cameraprobe cat files/$report.txt > "$stem.tmp" 2>/dev/null || true
        if grep -q '^RESULT ' "$stem.tmp"; then break; fi
        sleep 0.5
    done
    mv "$stem.tmp" "$stem.txt"
    if ! grep -q '^RESULT ' "$stem.txt"; then echo 'RESULT HOST_TIMEOUT' >> "$stem.txt"; fi
    result=$(grep '^RESULT ' "$stem.txt" | tail -1)
    echo "$mode $id ${width}x$height $result"
    if [[ $mode == photo ]]; then
        adb exec-out run-as org.lineageos.a12.cameraprobe cat files/camera-$id.jpg > "$stem.jpg" 2>/dev/null || true
    else
        adb exec-out run-as org.lineageos.a12.cameraprobe cat files/video-$id.mp4 > "$stem.mp4" 2>/dev/null || true
    fi
    adb logcat -d -t 2500 > "$stem.logcat.txt"
done < "$plan"
adb shell -n am force-stop org.lineageos.a12.cameraprobe >/dev/null
