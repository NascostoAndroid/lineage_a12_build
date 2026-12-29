#!/usr/bin/env python3
# SPDX-License-Identifier: Apache-2.0
"""Decode camera test JPEGs and report their real dimensions and EXIF (Docker only)."""
import argparse
import json
import struct
from pathlib import Path
import cv2

def exif(data):
    offset = 2
    while offset + 4 <= len(data) and data[offset] == 255:
        marker = data[offset + 1]
        if marker in (0xDA, 0xD9):
            break
        length = int.from_bytes(data[offset + 2:offset + 4], "big")
        if length < 2 or offset + length + 2 > len(data):
            break
        segment = data[offset + 4:offset + length + 2]
        offset += length + 2
        if marker != 0xE1 or not segment.startswith(b"Exif\0\0"):
            continue
        tiff = segment[6:]
        endian = "<" if tiff[:2] == b"II" else ">"
        def unpack(fmt, start):
            return struct.unpack_from(endian + fmt, tiff, start)
        def directory(start):
            result = {}
            count = min(unpack("H", start)[0], 1000)
            for index in range(count):
                entry = start + 2 + index * 12
                tag, kind, count, pointer = unpack("HHII", entry)
                size = {1:1, 2:1, 3:2, 4:4, 5:8, 7:1, 9:4, 10:8}.get(kind, 0)
                if not size or count > 65536:
                    continue
                position = entry + 8 if size * count <= 4 else pointer
                raw = tiff[position:position + size * count]
                if len(raw) != size * count:
                    continue
                if kind == 2:
                    value = raw.rstrip(b"\0").decode("utf-8", errors="replace")
                elif count == 1 and kind in (1, 3, 4, 9):
                    value = struct.unpack(endian + {1:"B", 3:"H", 4:"I", 9:"i"}[kind], raw)[0]
                elif count == 1 and kind in (5, 10):
                    numerator, denominator = struct.unpack(endian + ("II" if kind == 5 else "ii"), raw)
                    value = numerator / denominator if denominator else None
                else:
                    continue
                result[tag] = value
            return result
        tags = directory(unpack("I", 4)[0])
        if isinstance(tags.get(0x8769), int):
            tags.update(directory(tags[0x8769]))
        names = {0x10f:"make",0x110:"model",0x112:"orientation",0x131:"software",0x132:"date",
                 0x9003:"date_original",0x829a:"exposure_seconds",0x829d:"f_number",0x8827:"iso",
                 0x920a:"focal_mm",0x9209:"flash"}
        return {name:tags[tag] for tag,name in names.items() if tag in tags}
    return {}

parser = argparse.ArgumentParser()
parser.add_argument("files", nargs="+")
parser.add_argument("--size", help="Expected sensor JPEG size, e.g. 4000x3000")
args = parser.parse_args()
for filename in args.files:
    file = Path(filename)
    image = cv2.imread(str(file), cv2.IMREAD_COLOR | cv2.IMREAD_IGNORE_ORIENTATION)
    if image is None:
        raise SystemExit("JPEG failed to decode: " + str(file))
    height, width = image.shape[:2]
    if args.size and args.size != f"{width}x{height}":
        raise SystemExit(f"Unexpected dimensions {width}x{height}: {file}")
    print(json.dumps({"file":str(file),"width":width,"height":height,"bytes":file.stat().st_size,
                      "pixel_std":float(image.std()),"exif":exif(file.read_bytes())}, ensure_ascii=False))
