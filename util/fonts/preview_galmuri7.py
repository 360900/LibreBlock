#!/usr/bin/env python3
"""Render a preview from the generated Galmuri7 sheets and default.json."""

import argparse
import json
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
FONT = ROOT / "src/main/resources/assets_defaults/minecraft/font"
TEXTURES = ROOT / "src/main/resources/assets_defaults/minecraft/textures/font"
ROW = 16
LINE_HEIGHT = 11
CHAR_HEIGHT = 8
SHADOW = 1
COLOR = (255, 255, 255)
SHADOW_COLOR = (64, 64, 64)
BACKGROUND = (24, 24, 24)

LINES = [
    "Singleplayer / Multiplayer / Mods & Packs / Options... / Quit Game",
    "<Alex> Anyone up for the nether? Bring 12 iron & 3 diamonds!",
    "".join(chr(code) for code in range(0x20, 0x7F)),
    "Ünïcödé çåñ ğö: ÄÖÜß éèê ñ ł ő",
]


def read_png(path: Path) -> tuple[int, int, list[bytearray]]:
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    position = 8
    compressed = b""
    width = height = 0
    while position < len(data):
        length = struct.unpack(">I", data[position:position + 4])[0]
        kind = data[position + 4:position + 8]
        payload = data[position + 8:position + 8 + length]
        position += length + 12
        if kind == b"IHDR":
            width, height, depth, color = struct.unpack(">IIBB", payload[:10])
            assert depth == 8 and color == 6
        elif kind == b"IDAT":
            compressed += payload

    raw = zlib.decompress(compressed)
    stride = width * 4
    rows = []
    previous = bytearray(stride)
    offset = 0
    for _ in range(height):
        filter_type = raw[offset]
        offset += 1
        row = bytearray(raw[offset:offset + stride])
        offset += stride
        if filter_type == 1:
            for i in range(4, stride):
                row[i] = (row[i] + row[i - 4]) & 0xFF
        elif filter_type == 2:
            for i in range(stride):
                row[i] = (row[i] + previous[i]) & 0xFF
        elif filter_type == 3:
            for i in range(stride):
                left = row[i - 4] if i >= 4 else 0
                row[i] = (row[i] + ((left + previous[i]) >> 1)) & 0xFF
        elif filter_type == 4:
            for i in range(stride):
                left = row[i - 4] if i >= 4 else 0
                up = previous[i]
                up_left = previous[i - 4] if i >= 4 else 0
                estimate = left + up - up_left
                pa, pb, pc = abs(estimate - left), abs(estimate - up), abs(estimate - up_left)
                predictor = left if pa <= pb and pa <= pc else up if pb <= pc else up_left
                row[i] = (row[i] + predictor) & 0xFF
        rows.append(row)
        previous = row
    return width, height, rows


def write_png(path: Path, width: int, height: int, rows: list[bytearray]) -> None:
    def chunk(kind: bytes, payload: bytes) -> bytes:
        return struct.pack(">I", len(payload)) + kind + payload + struct.pack(">I", zlib.crc32(kind + payload))

    raw = b"".join(b"\x00" + bytes(row) for row in rows)
    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    path.write_bytes(png)


def load_font() -> tuple[dict, dict]:
    providers = json.loads((FONT / "default.json").read_text())["providers"]
    glyphs = {}
    spaces = {}
    for provider in providers:
        if provider["type"] == "space":
            for char, advance in provider["advances"].items():
                spaces[ord(char)] = advance
            continue
        if provider["type"] != "bitmap":
            continue

        width, height, pixels = read_png(TEXTURES / provider["file"].rsplit("/", 1)[-1])
        chars = provider["chars"]
        cell_width = width // ROW
        cell_height = height // len(chars)
        ascent = provider.get("ascent", 7)
        for line_index, line in enumerate(chars):
            for column, char in enumerate(line):
                code = ord(char)
                if code in glyphs:
                    continue
                start, end = cell_width, -1
                for y in range(cell_height):
                    row = pixels[line_index * cell_height + y]
                    for x in range(cell_width):
                        offset = (column * cell_width + x) * 4
                        if row[offset + 3] and any(row[offset:offset + 3]):
                            start = min(start, x)
                            end = max(end, x)
                if end >= start:
                    glyphs[code] = (pixels, line_index * cell_height, column * cell_width, start, end, cell_height, ascent)
    return glyphs, spaces


def advance(code: int, glyphs: dict, spaces: dict) -> int:
    if code in glyphs:
        glyph = glyphs[code]
        return glyph[4] - glyph[3] + 1 + SHADOW
    return spaces.get(code, 4)


def text_width(text: str, glyphs: dict, spaces: dict) -> int:
    return sum(advance(ord(char), glyphs, spaces) for char in text)


def render(glyphs: dict, spaces: dict, scale: int) -> tuple[int, int, list[bytearray]]:
    min_top = min((CHAR_HEIGHT - glyph[6] for glyph in glyphs.values()))
    max_bottom = max((CHAR_HEIGHT - glyph[6] + glyph[5] for glyph in glyphs.values()))
    top = 2 + max(0, -min_top)
    margin = 2
    width = max(text_width(line, glyphs, spaces) for line in LINES) + margin * 2
    height = top + (len(LINES) - 1) * LINE_HEIGHT + max_bottom + 2

    rows = [bytearray(bytes(BACKGROUND) * (width * scale)) for _ in range(height * scale)]
    for line_index, text in enumerate(LINES):
        base = top + line_index * LINE_HEIGHT
        cursor = margin
        for char in text:
            code = ord(char)
            if code not in glyphs:
                cursor += spaces.get(code, 4)
                continue
            pixels, cell_y, cell_x, start, end, cell_height, ascent = glyphs[code]
            y_start = base + CHAR_HEIGHT - ascent
            for y in range(cell_height):
                row = pixels[cell_y + y]
                for x in range(start, end + 1):
                    if not row[(cell_x + x) * 4 + 3]:
                        continue
                    for shadow, color in ((True, SHADOW_COLOR), (False, COLOR)):
                        draw_x = cursor + (x - start) + (SHADOW if shadow else 0)
                        draw_y = y_start + y
                        for dy in range(scale):
                            target = rows[draw_y * scale + dy]
                            for dx in range(scale):
                                pixel = (draw_x * scale + dx) * 3
                                target[pixel:pixel + 3] = bytes(color)
            cursor += end - start + 1 + SHADOW

    return width * scale, height * scale, rows


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=ROOT / "build/fonts/galmuri7-preview.png")
    parser.add_argument("--scale", type=int, default=4)
    args = parser.parse_args()

    glyphs, spaces = load_font()
    width, height, rows = render(glyphs, spaces, args.scale)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    write_png(args.output, width, height, rows)
    print(f"wrote {width}x{height} preview to {args.output}")


if __name__ == "__main__":
    main()
