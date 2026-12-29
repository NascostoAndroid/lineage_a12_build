#!/usr/bin/env python3
"""Gera planos TSV a partir do inventario Camera2 do CameraProbe."""
import argparse
import re
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("inventory", type=Path)
parser.add_argument("output", type=Path)
parser.add_argument("--max-video-width", type=int, default=1920)
parser.add_argument("--max-video-height", type=int, default=1080)
args = parser.parse_args()
rows = []
for line in args.inventory.read_text().splitlines():
    match = re.match(r"^(JPEG|JPEG_HIGH_RES|VIDEO) (\d+) \[(.*)\]$", line)
    if not match:
        continue
    kind, camera, values = match.groups()
    mode = "video" if kind == "VIDEO" else "photo"
    for width, height in re.findall(r"(\d+)x(\d+)", values):
        width, height = int(width), int(height)
        if mode == "video" and (width > args.max_video_width or height > args.max_video_height):
            continue
        row = (mode, camera, width, height)
        if row not in rows:
            rows.append(row)
args.output.mkdir(parents=True, exist_ok=True)
for mode in ("photo", "video"):
    selected = [(camera, width, height) for kind, camera, width, height in rows if kind == mode]
    if not selected:
        raise SystemExit("Inventario sem tamanhos para " + mode)
    (args.output / ("all-resolutions-" + mode + ".tsv")).write_text(
        "".join(f"{camera}\t{width}\t{height}\n" for camera, width, height in selected)
    )
    print(mode, len(selected))
