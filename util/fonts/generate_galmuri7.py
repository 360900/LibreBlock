#!/usr/bin/env python3
"""Generate LibreBlock's integrated Galmuri7 bitmap font.

The pinned release ships Galmuri7.bdf, the font's native 1 bpp pixel strike.
Using it directly keeps every glyph on the designed pixel grid (no outline
rasterizer, hinting or anti-aliasing).
"""

import argparse
import hashlib
import json
import struct
import tempfile
import urllib.request
import zipfile
import zlib
from dataclasses import dataclass
from pathlib import Path

RELEASE = "v2.40.4"
URL = f"https://github.com/quiple/galmuri/releases/download/{RELEASE}/Galmuri-v2.40.4.zip"
SHA256 = "c8b3d9861a62ae73c8b1178091401cd79994812437ef386413f6dd54856e60e7"
BDF = "Galmuri7.bdf"
LICENSE = "LICENSE.txt"

ROW = 16
CELL_WIDTH = 16
CELL_PAD = 4
SHEET_ROWS = 128
NORMAL_HEIGHT = 8
NORMAL_ASCENT = 7
TALL_HEIGHT = 15
TALL_ASCENT = 12

ROOT = Path(__file__).resolve().parents[2]
FONT_OUTPUT = ROOT / "src/main/resources/assets_defaults/minecraft/font"
TEXTURE_OUTPUT = ROOT / "src/main/resources/assets_defaults/minecraft/textures/font"


@dataclass
class Glyph:
    code: int
    advance: int
    width: int
    height: int
    x: int
    y: int
    rows: list[str]

    @property
    def top(self) -> int:
        return self.y + self.height

    def ink(self, row: int, x: int) -> bool:
        return self.rows[row][x] == "1"


def parse_bdf(data: str) -> list[Glyph]:
    glyphs: list[Glyph] = []
    code = advance = None
    width = height = x = y = 0
    rows: list[str] = []
    bitmap = False

    for line in data.splitlines():
        if line.startswith("ENCODING "):
            code = int(line.split()[1])
        elif line.startswith("DWIDTH "):
            advance = int(line.split()[1])
        elif line.startswith("BBX "):
            width, height, x, y = map(int, line.split()[1:])
        elif line == "BITMAP":
            bitmap = True
            rows = []
        elif line == "ENDCHAR":
            if code is not None and code >= 0:
                assert advance is not None
                assert len(rows) == height, (code, len(rows), height)
                glyphs.append(Glyph(code, advance, width, height, x, y, rows))
            code = advance = None
            bitmap = False
        elif bitmap and line:
            value = int(line, 16)
            padding = len(line) * 4 - width
            assert padding >= 0 and value & ((1 << padding) - 1) == 0, hex(code)
            rows.append(bin(value >> padding)[2:].zfill(width))
    return glyphs


def validate(data: str, glyphs: list[Glyph]) -> None:
    assert "FONT " in data and "Galmuri7" in data
    assert 'FONT_VERSION "2.404"' in data
    assert 'COPYRIGHT "Copyright (c) 2019' in data
    assert min(g.code for g in glyphs) >= 0
    assert max(g.top for g in glyphs) <= TALL_ASCENT
    assert min(g.y for g in glyphs) >= -(TALL_HEIGHT - TALL_ASCENT)
    assert min(g.x for g in glyphs) >= -CELL_PAD
    assert max(g.x + g.width for g in glyphs) <= CELL_WIDTH - CELL_PAD


def write_png(path: Path, width: int, height: int, rows: list[bytearray]) -> None:
    def chunk(kind: bytes, payload: bytes) -> bytes:
        return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload))

    raw = b"".join(b"\x00" + bytes(row) for row in rows)
    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    path.write_bytes(png)


def draw(glyph: Glyph, rows: list[bytearray], cell_x: int, cell_y: int, ascent: int) -> None:
    # bitmap advances count from the cell's first column, so the ink starts there
    left = min(x for row in range(glyph.height) for x in range(glyph.width) if glyph.ink(row, x))
    for row in range(glyph.height):
        baseline_y = glyph.y + glyph.height - 1 - row
        y = cell_y + ascent - 1 - baseline_y
        for x in range(glyph.width):
            if not glyph.ink(row, x):
                continue
            offset = ((cell_x + x - left) * 4)
            rows[y][offset:offset + 4] = b"\xff\xff\xff\xff"


def write_sheet(name: str, glyphs: list[Glyph], height: int, ascent: int) -> dict:
    chars: list[str] = []
    lines = [glyphs[index:index + ROW] for index in range(0, len(glyphs), ROW)]
    pixels = [bytearray(ROW * CELL_WIDTH * 4) for _ in range(len(lines) * height)]
    for line, line_glyphs in enumerate(lines):
        chars.append("".join(chr(glyph.code) for glyph in line_glyphs).ljust(ROW, "\0"))
        for column, glyph in enumerate(line_glyphs):
            draw(glyph, pixels, column * CELL_WIDTH, line * height, ascent)

    write_png(TEXTURE_OUTPUT / name, ROW * CELL_WIDTH, len(lines) * height, pixels)
    return {
        "type": "bitmap",
        "file": f"minecraft:font/{name}",
        "height": height,
        "ascent": ascent,
        "chars": chars,
    }


def sheets(glyphs: list[Glyph], prefix: str, height: int, ascent: int) -> list[dict]:
    per_sheet = ROW * SHEET_ROWS
    chunks = [glyphs[index:index + per_sheet] for index in range(0, len(glyphs), per_sheet)]
    return [write_sheet(f"{prefix}_{index}.png", chunk, height, ascent) for index, chunk in enumerate(chunks)]


def fetch(cache: Path) -> Path:
    if cache.exists():
        if hashlib.sha256(cache.read_bytes()).hexdigest() == SHA256:
            return cache
        cache.unlink()
    cache.parent.mkdir(parents=True, exist_ok=True)
    with urllib.request.urlopen(URL) as response, cache.open("wb") as target:
        target.write(response.read())
    digest = hashlib.sha256(cache.read_bytes()).hexdigest()
    assert digest == SHA256, f"sha256 mismatch: {digest}"
    return cache


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--archive", type=Path, help="use an already downloaded release archive")
    parser.add_argument("--cache", type=Path, default=Path(tempfile.gettempdir()) / "libreblock-fonts")
    args = parser.parse_args()

    archive = args.archive or fetch(args.cache / f"Galmuri-{RELEASE}.zip")
    if args.archive:
        digest = hashlib.sha256(archive.read_bytes()).hexdigest()
        assert digest == SHA256, f"sha256 mismatch: {digest}"

    with zipfile.ZipFile(archive) as source:
        data = source.read(BDF).decode("utf-8")
        license_text = source.read(LICENSE)

    glyphs = parse_bdf(data)
    validate(data, glyphs)

    inkless = [glyph for glyph in glyphs if glyph.width == 0 or not any("1" in row for row in glyph.rows)]
    inkless_codes = {glyph.code for glyph in inkless}
    normal = sorted((g for g in glyphs if g.code not in inkless_codes and g.y >= -1 and g.top <= NORMAL_ASCENT), key=lambda g: g.code)
    normal_codes = {glyph.code for glyph in normal}
    tall = sorted((g for g in glyphs if g.code not in inkless_codes and g.code not in normal_codes), key=lambda g: g.code)
    assert len(normal) + len(tall) + len(inkless) == len(glyphs)

    FONT_OUTPUT.mkdir(parents=True, exist_ok=True)
    TEXTURE_OUTPUT.mkdir(parents=True, exist_ok=True)
    for directory in (FONT_OUTPUT, TEXTURE_OUTPUT):
        for old in directory.glob("galmuri7*.png"):
            old.unlink()
    (FONT_OUTPUT / "Galmuri7-LICENSE.txt").unlink(missing_ok=True)
    (TEXTURE_OUTPUT / "Galmuri7-LICENSE.txt").unlink(missing_ok=True)

    providers = sheets(normal, "galmuri7", NORMAL_HEIGHT, NORMAL_ASCENT)
    providers += sheets(tall, "galmuri7_tall", TALL_HEIGHT, TALL_ASCENT)
    providers = [{**provider, "filter": {"uniform": False}} for provider in providers]
    providers.append({
        "type": "space",
        "advances": {chr(glyph.code): glyph.advance for glyph in inkless},
    })
    providers.append({"type": "reference", "id": "minecraft:include/unifont"})

    (FONT_OUTPUT / "default.json").write_text(json.dumps({"providers": providers}, ensure_ascii=True, indent=2) + "\n")
    (TEXTURE_OUTPUT / "galmuri7-license.txt").write_bytes(license_text)

    print(f"{len(normal)} normal glyphs, {len(tall)} tall glyphs, {len(inkless)} space glyphs")
    print(f"wrote {len(providers) - 2} sheets to {TEXTURE_OUTPUT}")


if __name__ == "__main__":
    main()
