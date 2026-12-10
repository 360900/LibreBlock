#!/usr/bin/env python3
"""Draw LibreBlock's own world textures.

Armor trims use the grayscale key ramp in textures/palettes/trim_base.png;
the game swaps each key color for the matching step of a material palette.
Everything is generated from the pixel data below, so run this again after
editing a motif.
"""
import json
import math
import pathlib

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[3]
TEXTURES = ROOT / "pack" / "assets" / "minecraft" / "textures"

# Light to dark; indexes 0..7 are what the trim motifs below refer to.
TRIM_BASE = (
    (224, 224, 224), (192, 192, 192), (160, 160, 160), (128, 128, 128),
    (96, 96, 96), (64, 64, 64), (32, 32, 32), (0, 0, 0),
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


def blit(target, x0, y0, rows, mirror=False, shade=None):
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key == ".":
                continue
            tx = x0 + (len(row) - 1 - x if mirror else x)
            target[y0 + y][tx] = shade[key] if shade else int(key, 16)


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


def trim_mask(pattern, legs=False):
    mask = grid(64, 32)
    motif = PATTERNS[pattern]
    waist = motif[7:]
    if legs:
        for x in (0, 4, 8, 12):
            blit(mask, x, 20, center(motif))
        # The leggings model only shows the lower waist of the body box.
        for x, mirrored in ((20, False), (32, True)):
            blit(mask, x, 27, waist, mirror=mirrored)
        for x in (16, 28):
            blit(mask, x, 27, center(waist))
    else:
        for x, mirrored in ((20, False), (32, True)):
            blit(mask, x, 20, motif, mirror=mirrored)
        for x in (16, 28):
            blit(mask, x, 20, center(motif))
        for x in (40, 44, 48, 52):
            blit(mask, x, 20, center(motif))
        for x in (0, 4, 8, 12):
            blit(mask, x, 20, center(motif))
        head = motif[2:10]
        for x in (0, 8, 16, 24):
            blit(mask, x, 8, head)
        # Helmet crown and shoulder plates get a plain outer rim.
        for x in range(8):
            mask[0][8 + x] = 2
            mask[7][8 + x] = 2
        for y in range(8):
            mask[y][8] = 2
            mask[y][15] = 2
        for x in range(8):
            mask[16][20 + x] = 2
            mask[19][20 + x] = 2
        for y in range(4):
            mask[16 + y][20] = 2
            mask[16 + y][27] = 2
    return mask


def make_trims():
    colors = TRIM_BASE
    for leg_layer in (False, True):
        folder = "humanoid_leggings" if leg_layer else "humanoid"
        for pattern in PATTERNS:
            name = f"trims/entity/{folder}/{pattern}.png"
            save(name, mask_to_image(trim_mask(pattern, leg_layer), colors))
            save_mcmeta(name + ".mcmeta", {"palette": {"base_palette": "minecraft:trim_base"}})


def make_palettes():
    save("palettes/trim_base.png", mask_to_image([[0, 1, 2, 3, 4, 5, 6, 7]], TRIM_BASE))
    for name, stops in MATERIALS.items():
        colors = ramp(stops)
        save(f"palettes/trim/{name}.png", mask_to_image([[0, 1, 2, 3, 4, 5, 6, 7]], colors))
        if name in DARKER:
            dark = [color_step(color, 0.74) for color in colors]
            save(f"palettes/trim/{name}_darker.png", mask_to_image([[0, 1, 2, 3, 4, 5, 6, 7]], dark))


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
    palette = {0: (255, 251, 238), 1: (251, 243, 229), 2: (242, 233, 222), 3: (226, 214, 201)}
    image = Image.new("RGBA", (64, 64))
    pixels = image.load()
    for y, row in enumerate(mask):
        for x, key in enumerate(row):
            if key is not None:
                pixels[x, y] = (*palette[int(key)], 255)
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


def wind_frame(phase, vertical=False):
    width, height = 64, 32
    field = [[0.0] * width for _ in range(height)]
    if not vertical:
        for band in range(3):
            for x in range(width):
                y = 5.5 + band * 10.0 + 4.5 * math.sin(2 * math.pi * x / width + phase + band * 2.1)
                y += 1.6 * math.sin(4 * math.pi * x / width - phase * 1.3)
                for dy in range(-2, 3):
                    field[int(y + dy) % height][x] += math.exp(-(dy / 1.35) ** 2)
    else:
        for band in range(3):
            for y in range(height):
                x = 10.5 + band * 21.5 + 9.0 * math.sin(2 * math.pi * y / height + phase + band * 2.1)
                x += 3.0 * math.sin(4 * math.pi * y / height - phase * 1.3)
                for dx in range(-3, 4):
                    field[y][int(x + dx) % width] += math.exp(-(dx / 1.8) ** 2)
    image = Image.new("RGBA", (width, height))
    pixels = image.load()
    for y in range(height):
        for x in range(width):
            value = field[y][x]
            if value > 1.55:
                color, alpha = (219, 238, 252), 245
            elif value > 0.95:
                color, alpha = (168, 226, 255), 225
            elif value > 0.45:
                color, alpha = (119, 206, 251), 195
            elif value > 0.18:
                color, alpha = (83, 151, 193), 140
            elif value > 0.06:
                color, alpha = (69, 125, 158), 70
            else:
                continue
            pixels[x, y] = (*color, alpha)
    # A few drifting sparks.
    for i in range(7):
        x = (i * 17 + round(phase * 9)) % width
        y = (i * 11 + round(phase * 5)) % height
        pixels[x, y] = (235, 250, 255, 255)
    return image


def wind_strip(vertical=False):
    frames = 22
    image = Image.new("RGBA", (64, 32 * frames))
    for frame in range(frames):
        image.paste(wind_frame(frame / frames * 2 * math.pi, vertical), (0, frame * 32))
    return image


def make_conduit():
    for name, vertical in (("wind", False), ("wind_vertical", True)):
        save(f"entity/conduit/{name}.png", wind_strip(vertical))
        save_mcmeta(f"entity/conduit/{name}.png.mcmeta", {"animation": {"frametime": 3, "height": 32}})


def make_beam():
    width, height = 16, 256
    image = Image.new("RGBA", (width, height))
    pixels = image.load()
    for y in range(height):
        center = 7.5 + 1.1 * math.sin(y * 0.13) + 0.5 * math.sin(y * 0.41)
        pulse = 0.86 + 0.14 * math.sin(y * 0.23)
        for x in range(width):
            distance = abs(x - center)
            if distance < 1.3:
                color, alpha = (255, 255, 255), 255
            elif distance < 2.8:
                color, alpha = (230, 244, 255), 240
            elif distance < 4.4:
                color, alpha = (205, 175, 255), 195
            elif distance < 5.8:
                color, alpha = (177, 132, 230), 140
            elif distance < 7.2:
                color, alpha = (150, 100, 210), 70
            else:
                continue
            pixels[x, y] = (*color, round(alpha * pulse))
    # Slow bright knots running up the beam.
    for y in range(0, height, 64):
        for dy in range(10):
            if y + dy < height:
                pixels[7, y + dy] = (255, 255, 255, 255)
                pixels[8, y + dy] = (245, 250, 255, 255)
    save("entity/end_crystal/end_crystal_beam.png", image)


def make_end_flash():
    size = 64
    image = Image.new("RGBA", (size, size))
    pixels = image.load()
    for y in range(size):
        for x in range(size):
            dx, dy = x - 31.5, y - 31.5
            radius = math.hypot(dx, dy) / 32
            if radius >= 1:
                continue
            glow = (1 - radius) ** 2.1
            core = max(0.0, 1 - radius * 2.4) ** 2
            alpha = round(255 * min(1.0, glow * 0.9 + core * 0.6))
            tint = blend((238, 226, 255), (255, 255, 250), core)
            pixels[x, y] = (*tint, alpha)
    # Four soft rays.
    for step in range(1, 31):
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            x, y = 32 + dx * step, 32 + dy * step
            if 0 <= x < size and 0 <= y < size:
                r, g, b, a = pixels[x, y]
                pixels[x, y] = (r, g, b, min(255, a + max(0, 90 - step * 3)))
    save("environment/celestial/end_flash.png", image)


def make_soulshale():
    palette = {0: SOUL_STONE[0], 1: SOUL_STONE[1], 2: SOUL_STONE[2], 3: SOUL_STONE[3],
               4: SOUL_STONE[4], 5: SOUL_STONE[5], 6: SOUL_STONE[6], 7: SOUL_FIRE[2],
               8: SOUL_FIRE[1], 9: SOUL_FIRE[0]}
    shade = {"0": 0, "1": 1, "2": 2, "3": 3, "4": 4, "5": 5, "6": 6, "C": 9, "c": 8}
    image = mask_to_image([[shade[key] for key in row] for row in SOULSHALE], palette)
    save("block/chiseled_soulshale.png", image)


def main():
    make_trims()
    make_palettes()
    make_banner()
    make_shield()
    make_conduit()
    make_beam()
    make_end_flash()
    make_soulshale()


if __name__ == "__main__":
    main()
