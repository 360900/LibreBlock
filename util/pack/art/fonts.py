#!/usr/bin/env python3
"""Generate LibreBlock's own pack font sheets and definitions.

The SGA and illageralt alphabets are drawn here. The accented and non-Latin
European sheets rasterize GNU Unifont's 1 bpp strike (already in the repo) to
the pack's bitmap font grid.
"""

import json
import struct
import zipfile
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
PACK = ROOT / "pack/assets/minecraft"
DEFAULT_JSON = ROOT / "src/main/resources/assets_defaults/minecraft/font/default.json"
UNIFONT = ROOT / "src/main/resources/assets_defaults/minecraft/font/unifont.zip"

ROW = 16
CELL = 8
NORMAL = (8, 7)
ACCENTED = (15, 14)
INK = b"\xff\xff\xff\xff"

# Latin Extended-B/Additional/C/D; accented.png only carries what Galmuri7 lacks.
LATIN = ((0x00C0, 0x024F), (0x1E00, 0x1EFF), (0x2C60, 0x2C7F), (0xA720, 0xA7FF))
# Greek, Cyrillic, Cyrillic Supplement and Greek Extended.
EUROPEAN = ((0x0370, 0x03FF), (0x0400, 0x052F), (0x1F00, 0x1FFF))

SGA = {
    "A": (".##..", "#..#.", "#....", ".###.", "....#", "#...#", ".###."),
    "B": ("####.", "...#.", "...#.", ".###.", "...#.", "...#.", "####."),
    "C": ("####.", "...#.", "...#.", "...#.", "...#.", "...#.", "###.."),
    "D": ("#####", "...#.", "..#..", ".#...", "#....", ".....", "....."),
    "E": (".#..#.", ".#....", ".#....", ".#....", ".#....", ".#....", ".###.."),
    "F": ("#####", "#...#", ".....", "#####", ".....", ".....", "....."),
    "G": ("#####", "..#..", "#####", "..#..", "..#..", "..#..", "..#.."),
    "H": ("#####", "#...#", "#####", "..#..", "..#..", "..#..", "..#.."),
    "I": ("..#..", "..#..", ".....", "..#..", "..#..", ".....", "....."),
    "J": ("..#..", ".....", "..#..", ".....", "..#..", ".....", "....."),
    "K": (".#...", ".#...", ".#.#.", ".#...", ".#.#.", ".#...", ".#..."),
    "L": (".#...", ".#...", ".#...", ".#.#.", ".#...", ".#...", ".###."),
    "M": (".#....", ".#....", ".#....", ".#....", ".#....", ".#..#.", ".###.."),
    "N": (".#...#.", ".#...#.", ".#...#.", ".#...#.", "..#..#.", "..#.#..", "...#..."),
    "O": (".####", ".#...", ".#...", ".#...", ".#...", ".#...", "###.."),
    "P": (".#..#.", ".#..#.", ".#..#.", "......", "......", ".#..#.", ".#..#."),
    "Q": ("#####", "....#", "....#", "....#", "...#.", "..#..", ".#..."),
    "R": (".#.#.", ".....", ".#.#.", ".....", ".....", ".....", "....."),
    "S": (".####", ".#...", ".#...", ".###.", "....#", "....#", "####."),
    "T": ("#####", "..#..", "..#..", "..#..", "..#..", ".....", "..#.."),
    "U": ("#...#", "#...#", "#...#", "#...#", "#...#", "#...#", "#####"),
    "V": ("#...#", "#...#", "#...#", ".#.#.", ".#.#.", "..#..", "..#.."),
    "W": (".....", "..#..", ".....", ".#.#.", ".....", ".....", "....."),
    "X": ("....#", "...#.", "..#..", ".#...", "#....", ".....", ".#..."),
    "Y": (".#.#.", ".#.#.", ".#.#.", ".#.#.", ".#.#.", ".#.#.", ".#.#."),
    "Z": ("#####", "#.#.#", "#.#.#", "#.#.#", "#.#.#", "#.#.#", "#####"),
}

# Illageralt: angular runes carved from staves and diagonals, not Latin shapes.
ILLAGERALT = {
    "A": ("#....", "#....", "##...", "#.#..", "#..#.", "#...#", "#...."),
    "B": ("....#", "....#", "...##", "..#.#", ".#..#", "#...#", "....#"),
    "C": ("#....", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...."),
    "D": ("....#", ".#..#", "..#.#", "...##", "..#.#", ".#..#", "....#"),
    "E": ("..#..", ".#.#.", "#...#", "..#..", "..#..", "..#..", "..#.."),
    "F": ("..#..", "..#..", "..#..", "..#..", "#...#", ".#.#.", "..#.."),
    "G": ("..#..", "..#..", ".#.#.", "#...#", ".#.#.", "..#..", "..#.."),
    "H": ("..#..", "..#..", "#.#..", "..#..", "#.#..", "..#..", "..#.."),
    "I": ("..#..", ".#.#.", "..#..", "#.#.#", "..#..", ".#.#.", "..#.."),
    "J": ("#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#", "#...#"),
    "K": ("..#..", "#.#..", "..#..", "#.#..", "..#..", "#.#..", "..#.."),
    "L": ("#....", "#....", "#.#..", "#..#.", "#...#", "#..#.", "#...."),
    "M": ("#....", ".#...", "..#..", "...#.", "..#..", ".#...", "#...."),
    "N": ("....#", "...#.", "..#..", ".#...", "..#..", "...#.", "....#"),
    "O": ("#.#.#", "#.#.#", "#.#.#", "..#..", "#.#.#", "#.#.#", "#.#.#"),
    "P": ("#...#", "#...#", "##.##", "#.#.#", "#...#", "#...#", "#...#"),
    "Q": ("#...#", ".#.#.", "..#..", ".#.#.", "#...#", ".#.#.", "..#.."),
    "R": ("..#..", ".###.", "#.#.#", "..#..", "..#..", "..#..", "..#.."),
    "S": ("..#..", "..#..", "..#..", "..#..", "#.#.#", ".###.", "..#.."),
    "T": ("#....", "##...", ".##..", "..#..", "..##.", "...##", "....#"),
    "U": ("....#", "...##", "..##.", "..#..", ".##..", "##...", "#...."),
    "V": ("..#..", ".#...", "#....", "#....", "#....", ".#...", "..#.."),
    "W": ("..#..", "...#.", "....#", "....#", "....#", "...#.", "..#.."),
    "X": ("#....", "#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#"),
    "Y": ("....#", "#...#", "#...#", "#..##", "#.#.#", "##..#", "#...#"),
    "Z": ("..#..", ".###.", "#.#..", "..#..", "..#..", ".###.", "..#.."),
    "0": ("..#..", ".#.#.", "#.#.#", "#.#.#", "#.#.#", ".#.#.", "..#.."),
    "1": ("..#..", "..#..", ".##..", "..#..", ".##..", "..#..", "..#.."),
    "2": ("#....", "#....", "##...", "#.#..", "#..#.", "#...#", "#..#."),
    "3": ("....#", "....#", "...##", "..#.#", ".#..#", "#...#", ".#..#"),
    "4": ("#####", "..#..", "..#..", ".###.", "..#..", "..#..", "#####"),
    "5": ("..#..", ".#.#.", "#...#", ".#.#.", "..#..", ".#.#.", "#...#"),
    "6": ("..##.", ".#...", "#....", "#.##.", "##..#", "#...#", ".###."),
    "7": ("##...", "..#..", "...#.", "..#..", "...#.", "..#..", "##..."),
    "8": (".#.#.", ".#.#.", "#####", ".#.#.", ".#.#.", "#####", ".#.#."),
    "9": ("#...#", "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#"),
}


def write_png(path, width, height, rows):
    def chunk(kind, payload):
        return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload))

    raw = b"".join(b"\x00" + bytes(row) for row in rows)
    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)


def left_aligned(points):
    # bitmap advances count from the cell's first column, so the ink starts there
    left = min((x for x, _ in points), default=0)
    return {(x - left, y) for x, y in points}


def text_points(rows):
    return left_aligned({(x, y) for y, row in enumerate(rows) for x, pixel in enumerate(row) if pixel == "#"})


def unifont_points(data, height):
    raw = bytes.fromhex(data)
    if len(raw) != 16:
        return set()
    return left_aligned({
        (x, y)
        for y in range(height)
        for source_y in range(y * 16 // height, (y + 1) * 16 // height)
        for x in range(8)
        if raw[source_y] & (0x80 >> x)
    })


def write_sheet(path, chars, glyphs, height):
    pixels = [bytearray(ROW * CELL * 4) for _ in range(len(chars) * height)]
    for line, row in enumerate(chars):
        for column, char in enumerate(row):
            if char == "\0":
                continue
            points = glyphs.get(char) or glyphs[char.upper()]
            for x, y in points:
                offset = (column * CELL + x) * 4
                pixels[line * height + y][offset:offset + 4] = INK
    write_png(path, ROW * CELL, len(chars) * height, pixels)


def unifont_sheet(path, codes, size, data):
    height, _ = size
    glyphs = {chr(code): unifont_points(data[code], height) for code in codes}
    rows = pad(["".join(map(chr, codes[index:index + ROW])) for index in range(0, len(codes), ROW)])
    write_sheet(path, rows, glyphs, height)
    return rows


def pad(rows):
    # every row of a bitmap provider has the same length; U+0000 cells are skipped
    return [row.ljust(ROW, "\0") for row in rows]


def bitmap(file, size, chars):
    height, ascent = size
    return {"type": "bitmap", "file": f"minecraft:font/{file}", "height": height, "ascent": ascent, "chars": chars}


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=True, indent=2) + "\n")


def main():
    default = json.loads(DEFAULT_JSON.read_text())
    galmuri = {char for provider in default["providers"] if provider["type"] == "bitmap" for row in provider["chars"] for char in row}
    space = next(provider for provider in default["providers"] if provider["type"] == "space")["advances"]

    data = {}
    with zipfile.ZipFile(UNIFONT) as archive:
        for line in archive.read("unifont.hex").decode("ascii").splitlines():
            code, _, raw = line.partition(":")
            data[int(code, 16)] = raw
    ink = {code for code, raw in data.items() if int(raw, 16)}
    latin = sorted(code for code in ink if chr(code) not in galmuri and any(start <= code <= end for start, end in LATIN))
    european = sorted(code for code in ink if any(start <= code <= end for start, end in EUROPEAN))

    letters = pad(["ABCDEFGHIJKLMNOP", "QRSTUVWXYZ", "abcdefghijklmnop", "qrstuvwxyz"])
    runes = letters + pad(["0123456789"])
    write_sheet(PACK / "textures/font/ascii_sga.png", letters, {key: text_points(rows) for key, rows in SGA.items()}, NORMAL[0])
    write_sheet(PACK / "textures/font/asciillager.png", runes, {key: text_points(rows) for key, rows in ILLAGERALT.items()}, NORMAL[0])
    accented = unifont_sheet(PACK / "textures/font/accented.png", latin, ACCENTED, data)
    nonlatin = unifont_sheet(PACK / "textures/font/nonlatin_european.png", european, NORMAL, data)

    write_json(PACK / "font/alt.json", {"providers": [bitmap("ascii_sga.png", NORMAL, letters), {"type": "reference", "id": "minecraft:include/space"}]})
    write_json(PACK / "font/illageralt.json", {"providers": [bitmap("asciillager.png", NORMAL, runes), {"type": "reference", "id": "minecraft:include/space"}]})
    providers = [{key: value for key, value in provider.items() if key != "filter"} for provider in default["providers"] if provider["type"] == "bitmap" and provider["file"].startswith("minecraft:font/galmuri7")]
    providers += [bitmap("accented.png", ACCENTED, accented), bitmap("nonlatin_european.png", NORMAL, nonlatin)]
    write_json(PACK / "font/include/default.json", {"providers": providers})
    write_json(PACK / "font/include/space.json", {"providers": [{"type": "space", "advances": space}]})
    write_json(PACK / "font/uniform.json", {"providers": [{"type": "reference", "id": "minecraft:include/unifont"}]})

    print(f"accented {len(latin)}, nonlatin {len(european)}")


if __name__ == "__main__":
    main()
