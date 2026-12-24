#!/usr/bin/env python3
"""Draw LibreBlock's own world textures.

Armor trims use our own warm key ramp in textures/palettes/libreblock_trim_key.png;
the game swaps each key color for the matching step of a material palette.
Everything is generated from the pixel data below, so run this again after
editing a motif.
"""
import json
import math
import pathlib
import random

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[3]
TEXTURES = ROOT / "pack" / "assets" / "minecraft" / "textures"

# Light to dark; indexes 0..7 are what the trim motifs below refer to.
TRIM_KEY = (
    (232, 226, 214), (204, 196, 184), (176, 168, 158), (146, 140, 132),
    (116, 110, 104), (86, 81, 77), (56, 52, 50), (28, 26, 25),
)

# (light, mid, dark) sampled from the material blocks and ingots in Pixel
# Perfection. The ramp is interpolated through them.
MATERIALS = {
    "amethyst": ((222, 190, 240), (158, 107, 188), (75, 20, 110)),
    "copper": ((239, 151, 122), (195, 100, 71), (79, 46, 36)),
    "diamond": ((219, 238, 252), (95, 174, 216), (61, 98, 135)),
    "emerald": ((159, 247, 197), (49, 188, 109), (24, 79, 63)),
    "gold": ((255, 217, 125), (199, 133, 41), (135, 64, 37)),
    "iron": ((229, 228, 224), (147, 142, 136), (61, 61, 61)),
    "lapis": ((132, 164, 211), (39, 89, 165), (28, 48, 107)),
    "netherite": ((102, 96, 92), (48, 42, 38), (9, 7, 7)),
    "quartz": ((210, 198, 195), (147, 137, 131), (95, 80, 74)),
    "redstone": ((230, 80, 65), (147, 43, 38), (96, 31, 43)),
    "resin": ((255, 192, 104), (219, 95, 50), (96, 42, 42)),
}
DARKER = {"copper", "diamond", "gold", "iron", "netherite"}

# A motif is the 8x12 front of the body. Rows 0 and 11 are the collar and
# belt; the other faces reuse the middle columns and rows.
PATTERNS = {
    "bolt": (
        "11111111",
        "....00..",
        "...002..",
        "..002...",
        "..02....",
        ".000....",
        ".000....",
        "..002...",
        "...002..",
        "....002.",
        ".....00.",
        "33333333",
    ),
    "coast": (
        "11111111",
        "........",
        ".0...0..",
        ".0...0..",
        "..0...0.",
        "..0...0.",
        "...0...0",
        "...0...0",
        "..0...0.",
        "..0...0.",
        "........",
        "33333333",
    ),
    "dune": (
        "11111111",
        "........",
        "...00...",
        "..0110..",
        ".011110.",
        "01111110",
        "..0110..",
        ".011110.",
        "01111110",
        "...00...",
        "........",
        "33333333",
    ),
    "eye": (
        "11111111",
        "........",
        "..0000..",
        ".023320.",
        "02344320",
        "02344320",
        ".023320.",
        "..0000..",
        "........",
        "...00...",
        "........",
        "33333333",
    ),
    "flow": (
        "11111111",
        "...000..",
        "..0...0.",
        ".0....0.",
        ".0..000.",
        "..000...",
        "...000..",
        "..0000..",
        ".0....0.",
        ".0....0.",
        "..0000..",
        "33333333",
    ),
    "host": (
        "11111111",
        "...00...",
        "...00...",
        ".000000.",
        ".000000.",
        "...00...",
        "...00...",
        "..0000..",
        ".0.00.0.",
        "0..00..0",
        "...00...",
        "33333333",
    ),
    "raiser": (
        "11111111",
        "...00...",
        "..0220..",
        ".022220.",
        "02222220",
        "...00...",
        "...00...",
        "..0220..",
        ".022220.",
        "02222220",
        "...00...",
        "33333333",
    ),
    "rib": (
        "11111111",
        "0......0",
        "0.0..0.0",
        "0..00..0",
        "0..00..0",
        "0.0..0.0",
        "0......0",
        ".0....0.",
        "..0..0..",
        "...00...",
        "........",
        "33333333",
    ),
    "sentry": (
        "11111111",
        "0......0",
        "0.0000.0",
        "0.0..0.0",
        "0.0..0.0",
        "0.0000.0",
        "0......0",
        ".0....0.",
        "..0000..",
        "........",
        "........",
        "33333333",
    ),
    "shaper": (
        "11111111",
        "...00...",
        "..0220..",
        ".022220.",
        "02222220",
        ".022220.",
        "..0220..",
        "...00...",
        "..0..0..",
        ".0....0.",
        "0......0",
        "33333333",
    ),
    "silence": (
        "11111111",
        "0.0..0.0",
        "00000000",
        "0.0220.0",
        "00233200",
        "02333320",
        "02322320",
        "00233200",
        "0.0220.0",
        "00000000",
        "0.0..0.0",
        "33333333",
    ),
    "snout": (
        "11111111",
        "........",
        "0.0000.0",
        ".022220.",
        ".024420.",
        ".024420.",
        ".022220.",
        ".000000.",
        "0.0..0.0",
        "........",
        "........",
        "33333333",
    ),
    "spire": (
        "11111111",
        "...00...",
        "...00...",
        "..0220..",
        "..0220..",
        ".022220.",
        ".022220.",
        "02222220",
        "02222220",
        "...00...",
        "...00...",
        "33333333",
    ),
    "tide": (
        "11111111",
        "........",
        "0..0..0.",
        ".0..0..0",
        "..0..0..",
        "0..0..0.",
        ".0..0..0",
        "..0..0..",
        "0..0..0.",
        ".0..0..0",
        "........",
        "33333333",
    ),
    "vex": (
        "11111111",
        "...00...",
        "..0220..",
        ".022220.",
        "02233220",
        "0.2332.0",
        "...00...",
        "..0220..",
        ".0.00.0.",
        "0......0",
        "........",
        "33333333",
    ),
    "ward": (
        "11111111",
        "00000000",
        "02222220",
        "02411420",
        "02411420",
        "02211220",
        "02222220",
        "00222200",
        "..0000..",
        "........",
        "........",
        "33333333",
    ),
    "wayfinder": (
        "11111111",
        "...00...",
        "...00...",
        "..0220..",
        ".022220.",
        "02233220",
        ".022220.",
        "..0220..",
        "...00...",
        "...00...",
        "........",
        "33333333",
    ),
    "wild": (
        "11111111",
        "..0.....",
        ".0.0..0.",
        "..0..0..",
        ".....0..",
        "..0..0..",
        ".0.0....",
        "..0...0.",
        ".....0..",
        "..0.....",
        "........",
        "33333333",
    ),
}

# Opaque pixels from Pixel Perfection's iron armor, one string per texture
# row. Trims are only drawn on these pixels.
HUMAN_IRON = {
    0: "........########................................................",
    1: "........########................................................",
    2: "........########................................................",
    3: "........########................................................",
    4: "........########................................................",
    5: "........########................................................",
    6: "........########...........................##...................",
    7: "........########...........................##...................",
    8: "################################...........##...................",
    9: "################################...........##...................",
    10: "################################...........##...................",
    11: "#########......#################...........#....................",
    12: "#########......#################................................",
    13: "#########....###################................................",
    14: "##########...###################................................",
    15: "......####...####...............................................",
    16: "........####.........#....#.................###.................",
    17: "........####.........##...#.................###.................",
    18: "........####.........#....#.................###.................",
    19: "........####.........#....#.................###.................",
    20: "................######..#.########....#########......###........",
    21: "................###############################......###........",
    22: "................###############################......###........",
    23: "................###############################......###........",
    24: "................##############################........##........",
    25: "................########################........................",
    26: ".....##.........########################........................",
    27: "########################################........................",
    28: "########################################........................",
    29: "########################################........................",
    30: "###################################..###........................",
    31: "################.#####....#####.................................",
}
LEG_IRON = {
    16: "....####........................................................",
    17: "....####........................................................",
    18: "....####........................................................",
    19: "....####........................................................",
    20: "################................................................",
    21: "################................................................",
    22: "################................................................",
    23: "################................................................",
    24: "################................................................",
    25: "################................................................",
    26: "################................................................",
    27: "########################################........................",
    28: "########################################........................",
    29: "########################################........................",
    30: "................########################........................",
    31: "................########################........................",
}

# Standard 64x32 humanoid armor UV boxes: (u, v, width, height).
HEAD_FACES = {
    "top": (8, 0, 8, 8), "front": (8, 8, 8, 8), "left": (0, 8, 8, 8),
    "right": (16, 8, 8, 8), "back": (24, 8, 8, 8),
}
BODY_FACES = {
    "top": (20, 16, 8, 4), "right": (16, 20, 4, 12), "front": (20, 20, 8, 12),
    "left": (28, 20, 4, 12), "back": (32, 20, 8, 12),
}
ARM_FACES = {
    "top": (44, 16, 4, 4), "right": (40, 20, 4, 12), "front": (44, 20, 4, 12),
    "left": (48, 20, 4, 12), "back": (52, 20, 4, 12),
}
LEG_FACES = {
    "top": (4, 16, 4, 4), "right": (0, 20, 4, 12), "front": (4, 20, 4, 12),
    "left": (8, 20, 4, 12), "back": (12, 20, 4, 12),
}

SOUL_STONE = (
    (136, 116, 104), (118, 100, 90), (102, 86, 78), (88, 74, 68),
    (74, 63, 59), (60, 52, 50), (46, 40, 39),
)
SOUL_FIRE = ((146, 235, 238), (63, 180, 188), (38, 120, 126))
SOULSHALE = (
    "6665666666665666",
    "6555555555555556",
    "5444445444444445",
    "5433333333333345",
    "5432222222222345",
    "5432211111122345",
    "543221cc0cc22345",
    "543221cc0cc22345",
    "54322110c1122345",
    "5432211111122345",
    "5432214444122345",
    "5432211111122345",
    "5433333333333345",
    "5444444444454445",
    "6555555555555556",
    "6666666666666666",
)


def blend(a, b, t):
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


def ramp(stops, count=8):
    out = []
    for i in range(count):
        pos = i / (count - 1) * (len(stops) - 1)
        low = min(int(pos), len(stops) - 2)
        out.append(blend(stops[low], stops[low + 1], pos - low))
    return out


def color_step(color, scale):
    return tuple(max(0, min(255, round(channel * scale))) for channel in color)


def save(name, image):
    path = TEXTURES / name
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)


def save_mcmeta(name, data):
    path = TEXTURES / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n")


def grid(width, height):
    return [[None] * width for _ in range(height)]


def center(rows, width=4):
    start = (len(rows[0]) - width) // 2
    return [row[start:start + width] for row in rows]


def mask_to_image(mask, colors):
    image = Image.new("RGBA", (len(mask[0]), len(mask)))
    pixels = image.load()
    for y, row in enumerate(mask):
        for x, key in enumerate(row):
            if key is not None:
                color = colors[key]
                pixels[x, y] = (*color, 255)
    return image


def iron_mask(rows):
    return [rows.get(y, "." * 64) for y in range(32)]


def stamp(mask, rect, rows, dx=0, dy=0):
    u, v, width, height = rect
    out = {}
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key == ".":
                continue
            lx = x + dx
            ly = y + dy
            if 0 <= lx < width and 0 <= ly < height and mask[v + ly][u + lx] == "#":
                out[(u + lx, v + ly)] = int(key, 16)
    return out


def edge_rim(mask, rect, sides, key=2):
    u, v, width, height = rect
    out = {}

    def put(x, y):
        if 0 <= x < width and 0 <= y < height and mask[v + y][u + x] == "#":
            out[(u + x, v + y)] = key

    if "t" in sides:
        for x in range(width):
            put(x, 0)
    if "b" in sides:
        for x in range(width):
            put(x, height - 1)
    if "l" in sides:
        for y in range(height):
            put(0, y)
    if "r" in sides:
        for y in range(height):
            put(width - 1, y)
    return out


# Simple patterns stay a light accent; silence may be denser.
SIMPLE_TRIMS = {"coast", "dune", "rib", "sentry", "tide", "wild"}


def trim_mask(pattern, legs=False):
    mask = iron_mask(LEG_IRON if legs else HUMAN_IRON)
    motif = PATTERNS[pattern]
    level = 2 if pattern == "silence" else 0 if pattern in SIMPLE_TRIMS else 1
    if legs and pattern == "silence":
        level = 1
    trim = {}

    def put(rect, rows, dx=0, dy=0):
        trim.update(stamp(mask, rect, rows, dx=dx, dy=dy))

    def rim(rect, sides, key=2):
        trim.update(edge_rim(mask, rect, sides, key))

    for name, rect in BODY_FACES.items():
        if name == "front":
            put(rect, motif[2:9 + level])
            rim(rect, "t", 1)
            if level:
                rim(rect, "b", 4)
            if level > 1:
                rim(rect, "lr", 2)
            if level == 0 and not legs:
                put(rect, [".222222."], dy=rect[3] - 2)
        elif name == "back":
            put(rect, motif[0:1])
            put(rect, center(motif[3:9], 4))
            if level > 1:
                put(rect, center(motif[2:10], 4))
            rim(rect, "b", 4)
        elif name in ("left", "right"):
            rim(rect, "tb", 2)
            if level:
                rim(rect, "l" if name == "left" else "r", 3)
        else:
            rim(rect, "lr", 1)
            if level:
                rim(rect, "tb", 2)

    if not legs:
        for name, rect in HEAD_FACES.items():
            if name == "front":
                put(rect, center(motif[2:7 + level], 4))
                if level == 0:
                    rim(rect, "b", 4)
            elif name == "top":
                put(rect, center(motif[3:7 + level], 4))
            else:
                rim(rect, "t", 1)
                if level:
                    rim(rect, "b", 4)
        for name, rect in ARM_FACES.items():
            if name in ("front", "back"):
                put(rect, center(motif[3:5 + min(level, 2) * 2], 4))
                rim(rect, "b" if name == "front" else "t", 4 if name == "front" else 1)
                if level:
                    rim(rect, "lr" if name == "front" else "tb", 2)
            elif name in ("left", "right"):
                rim(rect, "tb", 2)
                if level:
                    rim(rect, "l" if name == "left" else "r", 3)
            else:
                rim(rect, "lr", 2)

    for name, rect in LEG_FACES.items():
        if name in ("front", "back"):
            put(rect, center(motif[4:6 + level], 4))
            rim(rect, "b", 4)
            if level:
                rim(rect, "tb", 2)
            if level > 1:
                rim(rect, "lr", 3)
        elif name in ("left", "right"):
            rim(rect, "tb", 2)
            if level:
                rim(rect, "l" if name == "left" else "r", 3)
            if level > 1:
                rim(rect, "r" if name == "left" else "l", 2)
        else:
            rim(rect, "lr", 2)
            if level:
                rim(rect, "tb", 1)
        if legs and (level == 0 or pattern == "silence"):
            put(rect, [("3" if pattern == "silence" else "2") * 4], dy=rect[3] - 3)

    out = grid(64, 32)
    for (x, y), key in trim.items():
        out[y][x] = key
    return out


def make_trims():
    colors = TRIM_KEY
    for leg_layer in (False, True):
        folder = "humanoid_leggings" if leg_layer else "humanoid"
        for pattern in PATTERNS:
            name = f"trims/entity/{folder}/{pattern}.png"
            save(name, mask_to_image(trim_mask(pattern, leg_layer), colors))
            save_mcmeta(name + ".mcmeta", {"palette": {"base_palette": "minecraft:libreblock_trim_key"}})


def make_palettes():
    save("palettes/libreblock_trim_key.png", mask_to_image([[0, 1, 2, 3, 4, 5, 6, 7]], TRIM_KEY))
    for name, stops in MATERIALS.items():
        colors = ramp(stops)
        save(f"palettes/trim/{name}.png", mask_to_image([[0, 1, 2, 3, 4, 5, 6, 7]], colors))
        if name in DARKER:
            dark = [color_step(color, 0.74) for color in colors]
            save(f"palettes/trim/{name}_darker.png", mask_to_image([[0, 1, 2, 3, 4, 5, 6, 7]], dark))


BANNER_COLORS = {0: (255, 251, 238), 1: (251, 243, 229), 2: (242, 233, 222), 3: (226, 214, 201)}


def banner_put(mask, x, y, key):
    if 0 <= y < 41 and 0 <= x < 42:
        mask[y][x] = key


def banner_rect(mask, x0, y0, x1, y1, key):
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            banner_put(mask, x, y, key)


def make_banner():
    mask = grid(42, 41)
    # Ears.
    for row in range(7):
        left = 5 + row // 2
        right = 12 - row // 2
        for x in range(left, right + 1):
            banner_put(mask, x, 5 + row, "0")
            banner_put(mask, 41 - x, 5 + row, "0")
    # Head.
    for y in range(10, 34):
        inset = 1 if y in (10, 11, 32, 33) else 0
        banner_rect(mask, 8 + inset, y, 33 - inset, y, "1")
    for x in range(8, 34):
        banner_put(mask, x, 10, "2")
        banner_put(mask, x, 33, "2")
    for y in range(10, 34):
        banner_put(mask, 8, y, "2")
        banner_put(mask, 33, y, "2")
    # Brow, eyes and snout.
    banner_rect(mask, 10, 12, 31, 13, "0")
    banner_rect(mask, 11, 16, 14, 18, "3")
    banner_rect(mask, 27, 16, 30, 18, "3")
    banner_rect(mask, 13, 20, 28, 31, "2")
    banner_rect(mask, 14, 21, 27, 30, "0")
    banner_rect(mask, 16, 23, 18, 27, "3")
    banner_rect(mask, 23, 23, 25, 27, "3")
    banner_rect(mask, 19, 29, 22, 30, "3")
    # Tusks.
    banner_rect(mask, 9, 30, 11, 35, "0")
    banner_rect(mask, 30, 30, 32, 35, "0")
    banner_rect(mask, 8, 35, 11, 36, "2")
    banner_rect(mask, 30, 35, 33, 36, "2")
    image = Image.new("RGBA", (64, 64))
    pixels = image.load()
    for y, row in enumerate(mask):
        for x, key in enumerate(row):
            if key is not None:
                pixels[x, y] = (*BANNER_COLORS[int(key)], 255)
    save("entity/banner/piglin.png", image)


def make_shield():
    mask = grid(10, 20)
    # Ears.
    for y, xs in ((2, (1, 2, 7, 8)), (3, (0, 1, 2, 7, 8, 9))):
        for x in xs:
            mask[y][x] = 1
    # Face.
    for y in range(4, 17):
        for x in range(1, 9):
            mask[y][x] = 1
    for x in range(1, 9):
        mask[4][x] = 0
    # Eyes.
    for x in (2, 3, 6, 7):
        mask[6][x] = 0
        mask[7][x] = 0
    # Snout.
    for y in range(9, 15):
        for x in range(2, 8):
            mask[y][x] = 0
    for y in range(10, 14):
        for x in (3, 4, 5, 6):
            mask[y][x] = 1
    for y in (10, 11, 12, 13):
        mask[y][3] = 0
        mask[y][6] = 0
    # Tusks.
    for x in (1, 8):
        mask[15][x] = 0
        mask[16][x] = 0
    image = Image.new("RGBA", (64, 64))
    pixels = image.load()
    for y, row in enumerate(mask):
        for x, key in enumerate(row):
            if key is not None:
                pixels[x + 2, y + 2] = (255, 255, 255, 255) if key == 0 else (191, 191, 191, 255)
    save("entity/shield/piglin.png", image)


STAR_BANNER = (
    ".......33.......",
    ".......00.......",
    "......3003......",
    "......0110......",
    "..3...0110...3..",
    "...3.301103.3...",
    "....30111103....",
    "3300111221110033",
    "3300111221110033",
    "....30111103....",
    "...3.301103.3...",
    "..3...0110...3..",
    "......0110......",
    "......3003......",
    ".......00.......",
    ".......33.......",
)
STAR_SHIELD = (
    "...00...",
    "...00...",
    ".1.00.1.",
    "00011000",
    "00011000",
    ".1.00.1.",
    "...00...",
    "...00...",
)
SCROLL = (
    "................",
    "..0222222222220.",
    ".632444444444236",
    "..0111111111110.",
    "...24444444441..",
    "...24444444441..",
    "...24444444441..",
    "...24444444441..",
    "...24444444441..",
    "...24444444441..",
    "...24444444411..",
    "..0222222222220.",
    ".632444444444236",
    "..0111111111000.",
    "................",
    "................",
)
STAR_SCROLL = (
    "...5...",
    ".0.5.0.",
    "..555..",
    "5554555",
    "..555..",
    ".0.5.0.",
    "...5...",
)
SCROLL_COLORS = {
    "0": (188, 148, 116), "1": (208, 171, 141), "2": (223, 192, 162), "3": (101, 62, 44),
    "4": (235, 210, 179), "5": (155, 113, 91), "6": (91, 53, 35),
}


def draw_rows(image, rows, x0, y0, colors):
    pixels = image.load()
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key != ".":
                pixels[x0 + x, y0 + y] = (*colors[key], 255)


def make_star_pattern():
    banner = Image.new("RGBA", (64, 64))
    colors = {str(key): color for key, color in BANNER_COLORS.items()}
    for face in (0, 21):
        draw_rows(banner, STAR_BANNER, 3 + face, 13, colors)
    save("entity/banner/mojang.png", banner)
    shield = Image.new("RGBA", (64, 64))
    draw_rows(shield, STAR_SHIELD, 3, 8, {"0": (255, 255, 255), "1": (191, 191, 191)})
    save("entity/shield/mojang.png", shield)
    item = Image.new("RGBA", (16, 16))
    draw_rows(item, SCROLL, 0, 0, SCROLL_COLORS)
    draw_rows(item, STAR_SCROLL, 5, 4, SCROLL_COLORS)
    save("item/mojang_banner_pattern.png", item)


WIND_SHADES = ((196, 216, 210), (152, 184, 180), (110, 148, 150), (76, 104, 112))


def wind_frame(frame, frames, vertical=False):
    width, height = 64, 32
    image = Image.new("RGBA", (width, height))
    pixels = image.load()
    span = height if vertical else width
    for band in range(4):
        base = 6 + band * 17 if vertical else 5 + band * 7
        for i in range(span):
            if (i + band * 5) % 13 > 8:
                continue
            phase = 2 * math.pi * (i / span + frame / frames) + band * 1.7
            offset = round(2.4 * math.sin(phase) + 1.2 * math.sin(2 * phase + band))
            for thick in range(3):
                if thick == 2 and (i + band) % 4:
                    continue
                if vertical:
                    x, y = (base + offset + thick) % width, i
                else:
                    x, y = i, (base + offset + thick) % height
                key = (0 if band % 2 == 0 else 1) if thick == 0 else (2 if thick == 1 else 3)
                pixels[x, y] = (*WIND_SHADES[key], 255)
    for i in range(8):
        if vertical:
            x, y = (i * 19 + frame * 4) % width, (i * 11 + frame * 8) % height
        else:
            x, y = (i * 17 + frame * 4) % width, (i * 13 + frame * 8) % height
        pixels[x, y] = (*WIND_SHADES[0], 255)
    return image


def wind_strip(vertical=False):
    frames = 16
    image = Image.new("RGBA", (64, 32 * frames))
    for frame in range(frames):
        image.paste(wind_frame(frame, frames, vertical), (0, frame * 32))
    return image


def make_conduit():
    for name, vertical in (("wind", False), ("wind_vertical", True)):
        save(f"entity/conduit/{name}.png", wind_strip(vertical))
        save_mcmeta(f"entity/conduit/{name}.png.mcmeta", {"animation": {"frametime": 3, "height": 32}})


BEAM_SHADES = ((250, 247, 240), (228, 220, 214), (198, 184, 188), (160, 140, 154), (116, 98, 124))
BEAM_ALPHA = (255, 255, 235, 185, 125)
BEAM_PATH = (-1, 0, 0, 1, 1, 1, 0, -1)
BEAM_BANDS = ((1.1, 0), (2.6, 1), (4.1, 2), (5.6, 3), (6.6, 4))


def make_beam():
    width, height = 16, 256
    image = Image.new("RGBA", (width, height))
    pixels = image.load()
    for y in range(height):
        center = 7.5 + BEAM_PATH[(y // 8) % 8]
        for x in range(width):
            distance = abs(x - center)
            for limit, key in BEAM_BANDS:
                if distance <= limit:
                    pixels[x, y] = (*BEAM_SHADES[key], BEAM_ALPHA[key])
                    break
    for y in range(0, height, 64):
        for dy in range(6):
            for x, key in ((6, 1), (7, 0), (8, 0), (9, 1)):
                pixels[x, (y + dy) % height] = (*BEAM_SHADES[key], 255)
    save("entity/end_crystal/end_crystal_beam.png", image)


FLASH_CENTER = (250, 244, 255)
FLASH_EDGE = (132, 104, 170)
END_SKY = ((77, 49, 114), (99, 72, 138), (116, 89, 157), (137, 109, 179), (158, 130, 202))
END_STAR = (222, 206, 240, 255)


def make_end_flash():
    """A soft glow with eight faint rays."""
    size = 64
    image = Image.new("RGBA", (size, size))
    for y in range(size):
        for x in range(size):
            dx, dy = x - 31.5, y - 31.5
            distance = math.hypot(dx, dy) / 31.5
            if distance >= 1:
                continue
            ray = max(0.0, math.cos(4 * math.atan2(dy, dx))) ** 6 * 0.3 * distance
            glow = min(1.0, (1 - distance) ** 1.6 + ray * (1 - distance))
            image.putpixel((x, y), (*blend(FLASH_EDGE, FLASH_CENTER, glow), round(255 * glow)))
    save("environment/celestial/end_flash.png", image)


def make_end_sky():
    """Purple noise that repeats at the edges; the game darkens it a lot."""
    size = 128
    rng = random.Random("end sky")
    values = [[0.0] * size for _ in range(size)]
    for cells, weight in ((4, 0.2), (16, 0.3), (64, 0.5)):
        points = [[rng.random() for _ in range(cells)] for _ in range(cells)]
        step = size // cells
        for y in range(size):
            for x in range(size):
                values[y][x] += weight * points[y // step][x // step]
    image = Image.new("RGBA", (size, size))
    for y in range(size):
        for x in range(size):
            image.putpixel((x, y), (*END_SKY[min(len(END_SKY) - 1, int(values[y][x] * len(END_SKY)))], 255))
    for _ in range(90):
        image.putpixel((rng.randrange(size), rng.randrange(size)), END_STAR)
    save("environment/end_sky.png", image)


def make_soulshale():
    palette = {0: SOUL_STONE[0], 1: SOUL_STONE[1], 2: SOUL_STONE[2], 3: SOUL_STONE[3],
               4: SOUL_STONE[4], 5: SOUL_STONE[5], 6: SOUL_STONE[6], 7: SOUL_FIRE[2],
               8: SOUL_FIRE[1], 9: SOUL_FIRE[0]}
    shade = {"0": 0, "1": 1, "2": 2, "3": 3, "4": 4, "5": 5, "6": 6, "C": 9, "c": 8}
    image = mask_to_image([[shade[key] for key in row] for row in SOULSHALE], palette)
    save("block/chiseled_soulshale.png", image)


def make_turtle_eggs():
    """Speckled shell over the whole picture: the egg models take parts of every corner of it."""
    shell = ((206, 184, 146), (222, 203, 162), (234, 219, 178), (243, 231, 196), (250, 241, 215))
    spots = {(2, 3): 0, (3, 3): 1, (8, 1): 1, (13, 2): 0, (13, 3): 1, (5, 7): 1, (6, 7): 0, (6, 8): 1, (11, 6): 1, (1, 10): 1, (9, 11): 0, (10, 11): 1, (14, 9): 1, (4, 13): 0, (4, 14): 1, (13, 14): 1}
    tones = ((68, 92, 92), (112, 146, 128))
    cracks = (
        ((0, 5), (1, 6), (2, 5), (3, 6), (4, 5), (8, 13), (9, 14), (10, 13), (11, 13), (12, 12), (9, 4), (10, 3), (11, 4), (12, 5), (7, 9), (8, 9)),
        ((5, 4), (6, 5), (7, 4), (8, 5), (13, 5), (14, 6), (15, 5), (0, 12), (1, 13), (2, 12), (3, 11), (5, 12), (6, 13), (7, 13), (13, 11), (14, 12), (15, 12), (9, 8), (10, 9), (11, 8), (12, 9), (3, 0), (4, 1), (5, 0), (10, 0), (2, 8), (3, 8)),
    )
    rng = random.Random(7)
    noise = [[rng.random() for _ in range(16)] for _ in range(16)]

    plain = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            near = sum(noise[(y + dy) % 16][(x + dx) % 16] for dx, dy in ((0, 0), (0, 0), (1, 0), (-1, 0), (0, 1), (0, -1))) / 6
            step = min(len(shell) - 1, max(0, int(((near - 0.5) * 1.9 + 0.55) * len(shell))))
            plain.putpixel((x, y), (*(tones[spots[x, y]] if (x, y) in spots else shell[step]), 255))
    for name, count in (("turtle_egg", 0), ("turtle_egg_slightly_cracked", 1), ("turtle_egg_very_cracked", 2)):
        image = plain.copy()
        for line in cracks[:count]:
            for x, y in line:
                image.putpixel((x, y), (124, 100, 80, 255))
                if y < 15 and (x, y + 1) not in line:
                    image.putpixel((x, y + 1), (*shell[4], 255))  # the lit lower edge
        save(f"block/{name}", image)


def main():
    make_trims()
    make_palettes()
    make_banner()
    make_shield()
    make_star_pattern()
    make_conduit()
    make_beam()
    make_end_flash()
    make_soulshale()
    make_end_sky()
    make_turtle_eggs()


if __name__ == "__main__":
    main()
