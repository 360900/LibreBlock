#!/usr/bin/env python3
"""Generate LibreBlock's own font sheets and definitions besides Galmuri7.

The SGA and illageralt alphabets are drawn here. The accented and non-Latin
European sheets fit GNU Unifont's 1 bpp strike (already in the repo) to
the bitmap font grid and follow the Galmuri7 sheets in include/default. All of
it belongs to the built-in assets: font definitions of every pack are joined, so
the sheets need names that no sheet of the game has.
"""

import json
import struct
import zipfile
import zlib
from itertools import combinations
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
DEFAULTS = ROOT / "src/main/resources/assets_defaults/minecraft"
DEFAULT_JSON = DEFAULTS / "font/include/default.json"
UNIFONT = DEFAULTS / "font/unifont.zip"

ROW = 16
CELL = 8
NORMAL = (8, 7)
# three accent rows, seven for a capital, two below the baseline
SMALL = (12, 10)
INK = b"\xff\xff\xff\xff"

# Latin Extended-B/Additional/C/D; unifont_latin.png only carries what Galmuri7 lacks.
LATIN = ((0x00C0, 0x024F), (0x1D77, 0x1D77), (0x1E00, 0x1EFF), (0x2132, 0x2132), (0x2141, 0x2144), (0x2C60, 0x2C7F), (0xA720, 0xA7FF))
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


def difference(first, second):
    return sum(a != b for a, b in zip(first, second))


def drop_rows(rows, first, last, count):
    """Rows without the count rows in first..last that the kept rows next to them stand in for best."""
    best = None
    for cut in combinations(range(first, last + 1), count):
        kept = [y for y in range(len(rows)) if y not in cut]
        cost = 0
        for y in cut:
            above = [k for k in kept if k < y][-1:]
            below = [k for k in kept if k > y][:1]
            replaced = min(difference(rows[y], rows[k]) for k in above + below)
            # a row unlike both its neighbours is a stroke of its own
            own = min(difference(rows[y], rows[k]) if 0 <= k < len(rows) else CELL + 1 for k in (y - 1, y + 1))
            stroke = 0 < y < len(rows) - 1 and sum(rows[y]) > max(sum(rows[y - 1]), sum(rows[y + 1]))
            cost += (replaced + own) * 4 + (64 if stroke else 0) + (1 if y + 1 in cut else 0)
        if best is None or cost < best[0]:
            best = (cost, kept)
    return [rows[y] for y in best[1]]


def unifont_points(data):
    """The 8 by 16 strike on the SMALL grid: whole rows and columns leave, so strokes keep their one pixel."""
    raw = bytes.fromhex(data)
    if len(raw) != 16:
        return set()
    grid = [[(row >> (7 - x)) & 1 for x in range(8)] for row in raw]
    rows = drop_rows(grid[:4], 0, 3, 1) + drop_rows(grid[4:14], 2, 9, 3) + grid[14:]
    columns = [column for column in zip(*rows)]
    while columns and not any(columns[0]):
        columns.pop(0)
    while columns and not any(columns[-1]):
        columns.pop()
    if len(columns) > 5:
        doubled = next((x for x in range(1, len(columns)) if columns[x] == columns[x - 1]), None)
        if doubled is not None:
            columns.pop(doubled)
    return {(x, y) for x, column in enumerate(columns) for y, pixel in enumerate(column) if pixel}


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


def unifont_sheet(path, codes, data):
    glyphs = {chr(code): unifont_points(data[code]) for code in codes}
    rows = pad(["".join(map(chr, codes[index:index + ROW])) for index in range(0, len(codes), ROW)])
    write_sheet(path, rows, glyphs, SMALL[0])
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
    sheets = [provider for provider in default["providers"] if "font/unifont_" not in provider["file"]]
    galmuri = {char for provider in sheets for row in provider["chars"] for char in row}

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
    write_sheet(DEFAULTS / "textures/font/sga.png", letters, {key: text_points(rows) for key, rows in SGA.items()}, NORMAL[0])
    write_sheet(DEFAULTS / "textures/font/runes.png", runes, {key: text_points(rows) for key, rows in ILLAGERALT.items()}, NORMAL[0])
    accented = unifont_sheet(DEFAULTS / "textures/font/unifont_latin.png", latin, data)
    nonlatin = unifont_sheet(DEFAULTS / "textures/font/unifont_european.png", european, data)

    write_json(DEFAULTS / "font/alt.json", {"providers": [bitmap("sga.png", NORMAL, letters), {"type": "reference", "id": "minecraft:include/space"}]})
    write_json(DEFAULTS / "font/illageralt.json", {"providers": [bitmap("runes.png", NORMAL, runes), {"type": "reference", "id": "minecraft:include/space"}]})
    write_json(DEFAULTS / "font/include/default.json", {"providers": sheets + [bitmap("unifont_latin.png", SMALL, accented), bitmap("unifont_european.png", SMALL, nonlatin)]})
    write_json(DEFAULTS / "font/uniform.json", {"providers": [{"type": "reference", "id": "minecraft:include/space"}, {"type": "reference", "id": "minecraft:include/unifont"}]})

    print(f"accented {len(latin)}, nonlatin {len(european)}")


if __name__ == "__main__":
    main()
