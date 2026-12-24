#!/usr/bin/env python3
"""Draw LibreBlock's own entity textures: villager clothes, player skins, tropical fish, ghasts and small layers.

Box layouts follow the entity models: a box of w by h by d at (u, v) unfolds to
top, bottom, right, front, left and back.
"""
import json
import math
import pathlib
import random
import sys
import zipfile

from PIL import Image

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import generate_pack

ROOT = pathlib.Path(__file__).resolve().parents[3]
ENTITY = ROOT / "pack" / "assets" / "minecraft" / "textures" / "entity"


def ramp(dark, light, steps=6):
    return [tuple(round(a + (b - a) * i / (steps - 1)) for a, b in zip(dark, light)) for i in range(steps)]


LEATHER = ramp((58, 36, 22), (134, 90, 54))
DARK_LEATHER = ramp((34, 24, 20), (84, 62, 50))
STEEL = ramp((66, 66, 68), (186, 184, 178))
SOOT = ramp((26, 25, 27), (74, 70, 70))
LINEN = ramp((150, 138, 120), (232, 224, 206))
WOOL = ramp((168, 154, 142), (244, 236, 228))
WINE = ramp((66, 20, 26), (148, 58, 56))
YELLOW = ramp((138, 92, 22), (232, 184, 72))
TEAL = ramp((18, 58, 62), (66, 136, 132))
MOSS = ramp((44, 56, 26), (112, 126, 62))
TAN = ramp((112, 74, 42), (198, 150, 98))
PLUM = ramp((58, 28, 56), (134, 80, 122))
RUST = ramp((94, 40, 20), (184, 98, 52))
NAVY = ramp((24, 34, 62), (74, 98, 146))
GOLD = ((255, 224, 120), (212, 154, 48), (134, 84, 26))


def box(u, v, w, h, d):
    return {
        "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h), "back": (u + 2 * d + w, v + d, w, h),
    }


SIDES = ("right", "front", "left", "back")


class Canvas:
    def __init__(self, name, width=64, height=64):
        self.image = Image.new("RGBA", (width, height))
        self.rng = random.Random(name)
        self.lattice = [[self.rng.random() for _ in range(64)] for _ in range(64)]

    def noise(self, x, y, size=3):
        x, y = x / size, y / size
        x0, y0 = int(x), int(y)
        fx, fy = x - x0, y - y0
        at = lambda i, j: self.lattice[j % 64][i % 64]
        top = at(x0, y0) * (1 - fx) + at(x0 + 1, y0) * fx
        low = at(x0, y0 + 1) * (1 - fx) + at(x0 + 1, y0 + 1) * fx
        return top * (1 - fy) + low * fy

    def put(self, x, y, color):
        if 0 <= x < self.image.width and 0 <= y < self.image.height:
            self.image.putpixel((x, y), color + (255,) if len(color) == 3 else color)

    def clear(self, x, y):
        self.put(x, y, (0, 0, 0, 0))

    def fill(self, rect, colors, light=0.0, contrast=0.55, folds=False):
        """Soft cloth shading: blotches, darker borders, lighter upper middle."""
        left, top, width, height = rect
        for y in range(height):
            for x in range(width):
                value = 0.5 + light + (self.noise(left + x, top + y) - 0.5) * contrast
                value += 0.12 - 0.26 * y / max(1, height - 1)
                if x in (0, width - 1):
                    value -= 0.12
                if folds and (left + x) % 4 == 1:
                    value -= 0.14
                self.put(left + x, top + y, colors[max(0, min(len(colors) - 1, int(value * len(colors))))])

    def part(self, faces, names, colors, rows=None, **options):
        for name in names:
            left, top, width, height = faces[name]
            if rows:
                top, height = top + rows[0], rows[1] - rows[0]
            self.fill((left, top, width, height), colors, **options)

    def line(self, faces, row, colors, names=SIDES):
        for name in names:
            left, top, width, _ = faces[name]
            for x in range(width):
                self.put(left + x, top + row, colors[(x + left) % len(colors)] if isinstance(colors[0], tuple) else colors)

    def stamp(self, x, y, rows, colors):
        for j, row in enumerate(rows):
            for i, key in enumerate(row):
                if key == ".":
                    continue
                self.put(x + i, y + j, colors[key])


HEAD = box(0, 0, 8, 10, 8)
HAT = box(32, 0, 8, 10, 8)
BODY = box(16, 20, 8, 12, 6)
ROBE = box(0, 38, 8, 20, 6)
ARMS = box(44, 22, 4, 8, 4)
HANDS = box(40, 38, 8, 4, 4)
BRIM = ((31, 48, 16, 16), (48, 48, 16, 16))


def brim(canvas, colors, radius, crown):
    """Both sides of the 16 by 16 brim, as a rounded disc under the crown."""
    for left, top, width, height in BRIM:
        for y in range(height):
            for x in range(width):
                dx, dy = abs(x - 7.5), abs(y - 7.5)
                reach = max(dx, dy) + min(dx, dy) * 0.35
                if reach > radius:
                    continue
                value = 0.62 - (0.34 if reach > radius - 1.1 else 0) + (canvas.noise(left + x, top + y) - 0.5) * 0.4
                shades = crown if max(dx, dy) < 4 else colors
                canvas.put(left + x, top + y, shades[max(0, min(len(shades) - 1, int(value * len(shades))))])


def hem(canvas, depth=(0, 1, 0, 2, 1, 0, 0, 1)):
    for x in range(28):
        for y in range(depth[(x * 3 + x // 5) % len(depth)]):
            canvas.clear(x, 63 - y)


def apron(canvas, colors, top=3, bottom=20, back=False, straps=None):
    """A bib with a skirt on the jacket layer, tied at the back."""
    left, start, _, _ = ROBE["front"]
    canvas.fill((left + 1, start + top, 6, 9 - top), colors)
    canvas.part(ROBE, ("front",), colors, (9, bottom))
    for side in ("right", "left"):
        x, y, width, _ = ROBE[side]
        canvas.fill((x, y + 9, width, bottom - 9), colors, light=-0.06)
    if back:
        canvas.part(ROBE, ("back",), colors, (9, bottom), light=-0.1)
    strap = straps or colors[0]
    for y in range(top):
        canvas.put(left + 1, start + y, strap)
        canvas.put(left + 6, start + y, strap)
    for x in (7, 12):
        for y in range(38, 44):
            canvas.put(x, y, strap)
    canvas.line(ROBE, 9, (strap, colors[1]))


def armorer(c):
    apron(c, SOOT, straps=LEATHER[2])
    front = ROBE["front"][0]
    for x, y in ((1, 4), (6, 4), (1, 8), (6, 8)):
        c.put(front + x, 44 + y, GOLD[1])
    c.stamp(front + 2, 57, ("aab.", "abbb", ".bbc"), {"a": RUST[4], "b": RUST[2], "c": RUST[1]})
    c.part(ARMS, SIDES, STEEL, (0, 2))
    c.line(ARMS, 2, STEEL[0])
    # A riveted steel cap with a neck guard.
    c.part(HAT, ("top",), STEEL, light=0.1)
    c.part(HAT, SIDES, STEEL, (0, 3))
    c.line(HAT, 3, (STEEL[1], STEEL[1], GOLD[2], STEEL[1]))
    left, top, width, _ = HAT["back"]
    c.fill((left, top + 4, width, 4), SOOT)
    for side in (HAT["right"][0], HAT["left"][0] + 5):
        c.fill((side, 12, 3, 4), SOOT)


def butcher(c):
    apron(c, LINEN, straps=WINE[2])
    for name in ("right", "front", "left"):
        left, top, width, _ = ROBE[name]
        for x in range(left, left + width):
            if (x - 1) % 3 == 0:
                for y in range(top + 3, top + 20):
                    if c.image.getpixel((x, y))[3]:
                        c.put(x, y, WINE[3 if y % 5 else 2])
    front = ROBE["front"][0]
    c.stamp(front + 1, 55, ("aaab", "aabb", "abb."), {"a": (130, 44, 38), "b": (96, 30, 28)})
    c.part(ARMS, SIDES, LINEN, (5, 8), light=-0.05)
    c.line(ARMS, 5, WINE[2])
    # A folded side cap.
    c.part(HAT, ("top",), LINEN, light=0.1)
    c.part(HAT, SIDES, LINEN, (0, 2))
    c.line(HAT, 2, (WINE[3], WINE[2]))
    for x in range(1, 7):
        c.put(HAT["top"][0] + x, 3 + x % 2, LINEN[1])


def cartographer(c):
    # A short teal cape with a rolled map across the back.
    c.part(ROBE, SIDES, TEAL, (0, 8), folds=True)
    c.part(ROBE, ("top",), TEAL)
    c.line(ROBE, 8, GOLD[1:])
    left, top, _, _ = ROBE["front"]
    for y in range(9):
        for x in (3, 4):
            if y > 1:
                c.clear(left + x, top + y)
    c.put(left + 3, top + 1, GOLD[0])
    c.put(left + 4, top + 1, GOLD[1])
    c.line(ROBE, 11, (LEATHER[1], LEATHER[2]))
    c.stamp(left + 5, top + 11, ("aab", "bbb", ".b."), {"a": GOLD[0], "b": GOLD[2]})
    back = ROBE["back"][0]
    for i in range(8):
        for thick in range(3):
            c.put(back + i, top + 9 - i + thick, (LINEN[5], LINEN[4], LINEN[2])[thick])
    for i in (0, 7):
        c.put(back + i, top + 9 - i, WINE[3])
        c.put(back + i, top + 10 - i, WINE[2])
    # A soft beret, higher on one side.
    c.part(HAT, ("top",), TEAL, light=0.08)
    c.part(HAT, SIDES, TEAL, (0, 2))
    left, top, width, _ = HAT["right"]
    c.fill((left, top, width, 4), TEAL, light=-0.05)
    c.line(HAT, 2, TEAL[0], ("front", "left", "back"))
    c.put(HAT["top"][0] + 4, 4, GOLD[1])


def fisherman(c):
    # An oilskin coat with toggles and an oilskin hat.
    c.part(ROBE, SIDES, YELLOW)
    c.part(ROBE, ("top",), YELLOW)
    left, top, _, _ = ROBE["front"]
    for y in range(20):
        c.put(left + 4, top + y, YELLOW[0])
    for y in (3, 7, 11):
        c.put(left + 3, top + y, LINEN[5])
        c.put(left + 5, top + y, LINEN[4])
    for side in ("right", "left"):
        x, y, _, _ = ROBE[side]
        c.stamp(x + 1, y + 11, ("dddd", "eeee", "eeee", "dddd"), {"d": YELLOW[0], "e": YELLOW[2]})
    c.line(ROBE, 19, (YELLOW[0], YELLOW[1]))
    c.part(ARMS, SIDES, YELLOW)
    c.line(ARMS, 7, YELLOW[0])
    c.part(HAT, ("top",), YELLOW, light=0.1)
    c.part(HAT, SIDES, YELLOW, (0, 3))
    c.line(HAT, 3, NAVY[2])
    brim(c, YELLOW, 7.4, YELLOW[:3])


def fletcher(c):
    # A laced jerkin, a quiver on the back and a feathered headband.
    c.part(ROBE, SIDES, MOSS, (0, 13), folds=True)
    c.part(ROBE, ("top",), MOSS)
    left, top, _, _ = ROBE["front"]
    for y in range(13):
        c.put(left + 3 + y % 2, top + y, LINEN[4] if y % 2 else LEATHER[1])
    c.line(ROBE, 10, (LEATHER[1], LEATHER[3], LEATHER[2]))
    for name in SIDES:
        x, y, width, _ = ROBE[name]
        for i in range(width):
            if (x + i) % 3 == 0:
                c.clear(x + i, y + 12)
    back = ROBE["back"][0]
    c.stamp(back + 2, top - 0, (
        "w.r.", "wwrr", "s.s.", "dddd", "abba", "abba", "abbc", "abba", "abba", "dddd",
    ), {"w": WOOL[5], "r": RUST[4], "s": LINEN[2], "d": LEATHER[0], "a": LEATHER[2], "b": LEATHER[4], "c": LEATHER[1]})
    for i in range(7):
        c.put(left + i, top + 1 + i, LEATHER[1])
    c.part(ARMS, SIDES, LEATHER, (4, 8))
    c.line(HAT, 2, (RUST[3], RUST[2]))
    c.line(HAT, 3, (RUST[2], RUST[1]))
    side = HAT["left"][0]
    c.stamp(side + 1, 6, ("...ab", "..aab", ".aab.", ".ab..", ".b..."), {"a": TEAL[5], "b": TEAL[3]})


def leatherworker(c):
    # A patchwork apron with visible stitches, and work gloves.
    apron(c, TAN, straps=LEATHER[0], back=True)
    patches = (LEATHER, RUST, TAN, DARK_LEATHER)
    for index, (x, y, width, height) in enumerate((
        (6, 54, 4, 5), (10, 58, 4, 6), (0, 56, 4, 4), (15, 55, 5, 5), (22, 56, 4, 6), (9, 48, 3, 4),
    )):
        colors = patches[index % len(patches)]
        c.fill((x, y, width, height), colors)
        for i in range(x, x + width, 2):
            c.put(i, y, LINEN[3])
        for j in range(y, y + height, 2):
            c.put(x, j, LINEN[3])
    c.part(ARMS, SIDES, LEATHER, (5, 8))
    c.part(HANDS, tuple(HANDS), LEATHER)
    c.line(ARMS, 5, LEATHER[0])


def librarian(c):
    # A long buttoned gown, round glasses and a square cap.
    c.part(ROBE, SIDES, PLUM, folds=True)
    c.part(ROBE, ("top",), PLUM)
    left, top, _, _ = ROBE["front"]
    for y in range(20):
        c.put(left + 3, top + y, LINEN[4] if y < 5 else PLUM[0])
        c.put(left + 4, top + y, LINEN[5] if y < 5 else PLUM[1])
    for y in range(6, 18, 3):
        c.put(left + 4, top + y, GOLD[1])
    c.line(ROBE, 18, GOLD[1:])
    c.part(ARMS, SIDES, PLUM)
    c.line(ARMS, 6, GOLD[1:])
    x, y, _, _ = HEAD["front"]
    glasses = {"h": GOLD[2], "s": (214, 230, 232, 110)}
    c.stamp(HAT["front"][0], y + 4, (".hh..hh.", "hsshhssh", ".hh..hh."), glasses)
    c.line(HAT, 4, GOLD[2], ("right", "left"))
    c.part(HAT, ("top",), PLUM, light=-0.1)
    c.part(HAT, SIDES, PLUM, (0, 2), light=-0.1)
    for cx, cy, _, _ in BRIM:
        c.fill((cx + 3, cy + 3, 10, 10), PLUM, light=-0.12)
        c.put(cx + 7, cy + 7, GOLD[0])
        for i in range(3):
            c.put(cx + 8 + i, cy + 8 + i, GOLD[1])


def shepherd(c):
    # A fleece vest over the coat and a wide felt hat.
    c.part(ROBE, SIDES, WOOL, (0, 12), light=0.05, contrast=0.9)
    c.part(ROBE, ("top",), WOOL, contrast=0.9)
    left, top, _, _ = ROBE["front"]
    for y in range(12):
        c.clear(left + 3, top + y)
        c.clear(left + 4, top + y)
    for y in (3, 8):
        c.stamp(left + 2, top + y, ("abba",), {"a": LEATHER[1], "b": LEATHER[3]})
    for name in SIDES:
        x, y, width, _ = ROBE[name]
        for i in range(width):
            if (x + i) % 4 in (1, 2):
                c.clear(x + i, y + 11)
    c.part(HAT, ("top",), LEATHER)
    c.part(HAT, SIDES, LEATHER, (0, 3))
    c.line(HAT, 3, (WOOL[4], WOOL[2]))
    brim(c, LEATHER, 8.2, LEATHER[:2])


def toolsmith(c):
    apron(c, LEATHER, bottom=17, straps=DARK_LEATHER[0])
    left, top, _, _ = ROBE["front"]
    # Hammer and tongs in the loops.
    c.line(ROBE, 10, (DARK_LEATHER[1], DARK_LEATHER[3]))
    c.stamp(left + 1, top + 8, ("sss", "tss", ".h.", ".h.", ".h.", ".h."), {"s": STEEL[4], "t": STEEL[2], "h": TAN[3]})
    c.stamp(left + 5, top + 9, ("s.s", "s.s", ".s.", "s.s"), {"s": STEEL[1]})
    c.fill((left + 2, top + 4, 4, 3), DARK_LEATHER)
    c.part(ARMS, SIDES, LEATHER, (0, 3))
    c.line(ARMS, 3, DARK_LEATHER[0])
    # Goggles pushed up on the forehead.
    c.line(HAT, 2, DARK_LEATHER[1])
    c.line(HAT, 3, DARK_LEATHER[2])
    c.stamp(HAT["front"][0], 9, (".bb..bb.", "bccbbccb", "bcdbbcdb", ".bb..bb."), {
        "b": GOLD[2], "c": TEAL[5], "d": TEAL[3],
    })


def weaponsmith(c):
    # Crossed belts over a studded leather skirt, one shoulder plate, a bandana.
    c.part(ROBE, SIDES, DARK_LEATHER, (10, 17))
    for name in SIDES:
        x, y, width, _ = ROBE[name]
        for i in range(width):
            if (x + i) % 3 == 0:
                for j in range(12, 17):
                    c.clear(x + i, y + j)
            elif (x + i) % 3 == 1:
                c.put(x + i, y + 14, STEEL[4])
    c.line(ROBE, 10, (WINE[2], WINE[3]))
    for name in ("front", "back"):
        x, y, width, _ = ROBE[name]
        for i in range(8):
            for thick in (0, 1):
                c.put(x + i, y + 1 + i + thick, LEATHER[3 - thick * 2])
                c.put(x + 7 - i, y + 1 + i + thick, LEATHER[3 - thick * 2])
        c.stamp(x + 3, y + 4, ("ab", "bc"), {"a": STEEL[5], "b": STEEL[3], "c": STEEL[1]})
    c.part(ARMS, SIDES + ("top",), STEEL, (0, 3))
    c.line(ARMS, 3, STEEL[0])
    c.part(HAT, ("top",), WINE)
    c.part(HAT, SIDES, WINE, (0, 3))
    c.line(HAT, 3, WINE[0])
    x = HAT["back"][0]
    c.stamp(x + 3, 11, ("ab", "ba", "a.", "ba", ".a"), {"a": WINE[3], "b": WINE[1]})


PROFESSIONS = {
    "armorer": (armorer, "partial"), "butcher": (butcher, "partial"), "cartographer": (cartographer, "full"),
    "fisherman": (fisherman, "full"), "fletcher": (fletcher, None), "leatherworker": (leatherworker, None),
    "librarian": (librarian, "full"), "shepherd": (shepherd, "full"), "toolsmith": (toolsmith, None),
    "weaponsmith": (weaponsmith, "partial"),
}


def decay(canvas):
    """The zombie version: faded towards green, stained and torn at the edges."""
    image = canvas.image
    source = image.copy()
    for y in range(image.height):
        for x in range(image.width):
            r, g, b, a = source.getpixel((x, y))
            if not a:
                continue
            gray = (r * 3 + g * 6 + b) // 10
            stain = 0.72 + 0.24 * canvas.noise(x + 31, y + 17, 4)
            mix = [round((v * 0.66 + gray * 0.34) * stain) for v in (r, g, b)]
            mix[1] = min(255, mix[1] + 8)
            image.putpixel((x, y), tuple(mix) + (a,))
            edge = any(not source.getpixel((min(63, max(0, x + i)), min(63, max(0, y + j))))[3] for i, j in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            if a == 255 and y >= 38 and canvas.noise(x, y, 2) > (0.68 if edge or y > 57 else 0.86):
                image.putpixel((x, y), (0, 0, 0, 0))


def save(image, name):
    path = ENTITY / f"{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)


def villagers():
    for name, (draw, hat) in PROFESSIONS.items():
        for kind in ("villager", "zombie_villager"):
            if (kind, name) == ("villager", "shepherd"):
                continue  # Pixel Perfection has its own.
            canvas = Canvas(name)
            draw(canvas)
            if draw in (armorer, butcher, fisherman, leatherworker, librarian):
                hem(canvas)
            if kind == "zombie_villager":
                decay(canvas)
            save(canvas.image, f"{kind}/profession/{name}")
            if hat:
                meta = {"villager": {"hat": hat}}
                (ENTITY / kind / "profession" / f"{name}.png.mcmeta").write_text(json.dumps(meta, indent=2) + "\n")


# --- tropical fish -----------------------------------------------------------

FISH_GRAY = {".": None, "1": (252, 252, 252), "2": (226, 226, 226), "3": (196, 196, 196)}
# Side view, head on the right: tail, then body. Rows from the back to the belly.
SMALL_PATTERNS = (
    ("..1.1.", "..1.1.", "..2.2."),
    ("1111..", ".2222.", "......"),
    ("....11", "....12", "....22"),
    ("1.1.1.", ".2.2.2", "2.2.2."),
    ("......", "1...1.", ".2.2.2"),
    (".1..1.", "......", "2..2.."),
)
LARGE_PATTERNS = (
    ("..11..", "..11..", ".1111.", ".1222.", "..22..", "..22.."),
    ("1.1.1.", "1.1.1.", "1.1.1.", "2.2.2.", "2.2.2.", "2.2.2."),
    (".1...1", "...1..", "1...1.", "..2...", "2...2.", "..2..2"),
    ("111...", "111...", "111...", "222...", "222...", "222..."),
    ("......", ".1111.", ".1..1.", ".2..2.", ".2222.", "......"),
    ("11111.", "11111.", "111...", "......", "......", "......"),
)


def fish_body():
    c = Canvas("tropical_b", 32, 32)
    grays = ramp((168, 164, 166), (240, 238, 238))
    faces = box(0, 20, 2, 6, 6)
    for name in ("right", "left", "front", "back", "top", "bottom"):
        c.fill(faces[name], grays, light=0.12 if name == "top" else 0)
    for name, x in (("right", 4), ("left", 1)):
        left, top, _, _ = faces[name]
        c.put(left + x, top + 2, (24, 24, 26))
        c.put(left + (x - 2 if name == "right" else x + 2), top + 3, grays[1])
    left, top, _, _ = faces["front"]
    c.put(left, top + 4, grays[0])
    c.put(left + 1, top + 4, grays[0])
    # Zero-width fins keep both faces, mirrored.
    tail = ("11..1", "2111.", ".211.", ".211.", "2111.", "22..2")
    top_fin = ("...1..", "..111.", ".11211", "112122")
    low_fin = ("221211", ".11211", "..111.", "...1..")
    for (u, v, depth), rows in (((21, 16, 5), tail), ((20, 11, 6), top_fin), ((20, 21, 6), low_fin)):
        for y, row in enumerate(rows):
            for x, key in enumerate(row):
                if key != ".":
                    color = grays[5 - int(key)]
                    c.put(u + x, v + depth + y, color)
                    c.put(u + 2 * depth - 1 - x, v + depth + y, color)
    for u, v in ((2, 16), (2, 12)):
        c.stamp(u, v, ("ab", "b."), {"a": grays[4], "b": grays[2]})
    return c.image


def fish_pattern(base, rows, faces, fins, index):
    c = Canvas("pattern", 32, 32)
    height, solid = len(rows), base.getchannel("A")
    for name in ("right", "left"):
        left, top, _, _ = faces[name]
        for y, row in enumerate(rows):
            for x, key in enumerate(row):
                if FISH_GRAY[key]:
                    c.put(left + (x if name == "right" else 5 - x), top + y, FISH_GRAY[key])
    # The back and belly repeat the outermost rows; column 5 is the head end.
    for name, row in (("top", rows[0]), ("bottom", rows[-1])):
        left, top, _, _ = faces[name]
        for x, key in enumerate(row):
            if FISH_GRAY[key]:
                for side in (0, 1):
                    c.put(left + side, top + x, FISH_GRAY[key])
    if any(row[5] != "." for row in rows):
        left, top, _, _ = faces["front"]
        for y, row in enumerate(rows):
            for side in (0, 1):
                if row[5] != ".":
                    c.put(left + side, top + y, FISH_GRAY[row[5]])
    for number, (left, top, width, tall) in enumerate(fins):
        for y in range(tall):
            for x in range(width):
                fold = min(x, width - 1 - x)
                if (fold + y + index) % 3 == 0 if number else (y + index) % 2 == 0:
                    c.put(left + x, top + y, FISH_GRAY["2" if y % 2 else "1"])
    clear = Image.new("RGBA", c.image.size)
    image = Image.composite(c.image, clear, solid)
    for left, top, width, tall in (faces["right"], faces["left"]):
        for y in range(height):
            for x in range(width):
                if sum(base.getpixel((left + x, top + y))[:3]) < 90:
                    image.putpixel((left + x, top + y), (0, 0, 0, 0))  # The eyes stay visible.
    return image


def fish(pixel_perfection):
    small, large = read(pixel_perfection, "fish/tropical_a"), fish_body()
    save(large, "fish/tropical_b")
    for index, rows in enumerate(SMALL_PATTERNS):
        image = fish_pattern(small, rows, box(0, 0, 2, 3, 6), ((22, 0, 10, 3), (10, 1, 12, 3)), index)
        save(image, f"fish/tropical_a_pattern_{index + 1}")
    for index, rows in enumerate(LARGE_PATTERNS):
        image = fish_pattern(large, rows, box(0, 20, 2, 6, 6), ((21, 21, 10, 6), (20, 17, 12, 4), (20, 27, 12, 4)), index)
        save(image, f"fish/tropical_b_pattern_{index + 1}")


# --- players -----------------------------------------------------------------

SKINS = {
    # skin dark/light, hair dark/light, hair style, eyes, shirt, trousers, shoes, detail
    "ari": ((150, 98, 66), (214, 162, 120), (26, 20, 20), (72, 54, 46), "short", (72, 48, 30), RUST, NAVY, DARK_LEATHER, "scarf"),
    "efe": ((86, 54, 36), (146, 98, 66), (18, 14, 16), (56, 40, 38), "puffs", (54, 34, 24), YELLOW, PLUM, LEATHER, "collar"),
    "kai": ((172, 122, 84), (228, 180, 138), (32, 30, 40), (84, 80, 98), "fringe", (44, 60, 84), TEAL, SOOT, DARK_LEATHER, "vest"),
    "makena": ((62, 38, 28), (118, 76, 52), (14, 12, 14), (50, 38, 36), "bun", (40, 26, 20), WINE, TAN, LEATHER, "sash"),
    "noor": ((158, 108, 74), (218, 168, 124), None, None, "scarf", (60, 78, 50), PLUM, DARK_LEATHER, SOOT, "belt"),
    "sunny": ((204, 154, 118), (250, 216, 184), (164, 120, 42), (238, 204, 112), "bob", (64, 104, 138), LINEN, TEAL, LEATHER, "scarf"),
    "zuri": ((74, 46, 32), (132, 88, 60), (22, 16, 18), (62, 46, 42), "locs", (46, 30, 22), MOSS, WINE, DARK_LEATHER, "collar"),
}


def head(c, name, skin, hair, style, eyes):
    faces, layer = box(0, 0, 8, 8, 8), box(32, 0, 8, 8, 8)
    for face in faces:
        c.part(faces, (face,), skin, light=-0.12 if face == "bottom" else 0.12, contrast=0.35)
    fx, fy, _, _ = faces["front"]
    if style == "scarf":
        cloth = TEAL
        c.part(faces, ("top", "right", "left", "back"), cloth, folds=True)
        c.fill((fx, fy, 8, 2), cloth)
        for y in range(8):
            c.put(fx, fy + y, cloth[2])
            c.put(fx + 7, fy + y, cloth[2])
        c.fill((fx, fy + 7, 8, 1), cloth)
        c.part(layer, ("back",), cloth, (4, 8), light=-0.1)
        c.line(layer, 1, (GOLD[1], cloth[4]), ("front",))
    else:
        c.part(faces, ("top", "back"), hair, folds=style in ("locs", "braid"))
        length = {"short": 3, "fringe": 4, "bob": 7, "braid": 7, "locs": 7, "puffs": 3, "bun": 3}[style]
        for side in ("right", "left"):
            left, top, _, _ = faces[side]
            c.fill((left, top, 8, length), hair, folds=style == "locs")
            back = range(left, left + 3) if side == "right" else range(left + 5, left + 8)
            for x in back:
                for y in range(length, 7):
                    c.put(x, top + y, hair[1 + (x + y) % 2])
            ear = left + (4 if side == "right" else 3)
            if length < 5:
                c.put(ear, top + 4, skin[2])
                c.put(ear, top + 5, skin[1])
        c.fill((fx, fy, 8, 1), hair)
        fringe = {
            "short": "x......x", "fringe": "xxxxxx.x", "bob": "xxx..xxx", "braid": "xxxx..xx", "locs": "x.x..x.x",
            "puffs": "........", "bun": "x......x",
        }[style]
        for x, key in enumerate(fringe):
            if key == "x":
                c.put(fx + x, fy + 1, hair[2 + x % 2])
        if style in ("bob", "braid", "locs", "fringe"):
            for y in range(2, 7 if style != "fringe" else 4):
                c.put(fx, fy + y, hair[2])
                c.put(fx + 7, fy + y, hair[1 + y % 2])
        if style == "puffs":
            for side in ("right", "left"):
                left, top, _, _ = layer[side]
                c.fill((left + 2, top, 4, 4), hair, contrast=0.9)
        if style == "bun":
            left, top, _, _ = layer["back"]
            c.fill((left + 2, top, 4, 4), hair)
            c.fill((layer["top"][0] + 2, layer["top"][1], 4, 2), hair)
            c.line(faces, 0, GOLD[1], ("front", "right", "left"))
        if style == "braid":
            left, top, _, _ = layer["back"]
            for y in range(1, 8):
                for x in (3, 4):
                    c.put(left + x, top + y, hair[4 - (x + y) % 2 * 2])
        if style == "locs":
            for side in SIDES:
                left, top, _, _ = layer[side]
                if side == "front":
                    continue
                for x in range(0, 8, 2):
                    for y in range(3, 7 + x % 4 // 2):
                        c.put(left + x, top + y, hair[4 - y % 3] if y != 6 else GOLD[1])
    for x, white in ((1, 1), (5, 6)):
        c.put(fx + x, fy + 4, (236, 232, 226) if white == x else eyes)
        c.put(fx + x + 1, fy + 4, eyes if white == x else (236, 232, 226))
    c.put(fx + 3, fy + 5, skin[2])
    c.put(fx + 4, fy + 5, skin[2])
    mouth = tuple(round(a * 0.72) for a in skin[2])
    c.put(fx + 3, fy + 6, mouth)
    c.put(fx + 4, fy + 6, mouth)


def skin(name, slim):
    dark, light, hair_dark, hair_light, style, eyes, shirt, trousers, shoes, detail = SKINS[name]
    tones, hair = ramp(dark, light), ramp(hair_dark, hair_light) if hair_dark else None
    c = Canvas(name)
    head(c, name, tones, hair, style, eyes)
    body = box(16, 16, 8, 12, 4)
    c.part(body, tuple(body), shirt, folds=True)
    fx, fy, _, _ = body["front"]
    c.stamp(fx + 2, fy, ("abba", ".cc."), {"a": shirt[1], "b": tones[3], "c": tones[2]})
    c.line(body, 11, (trousers[1], trousers[2]))
    if detail in ("belt", "vest"):
        c.line(body, 10, (DARK_LEATHER[1], DARK_LEATHER[2]))
        c.put(fx + 3, fy + 10, GOLD[0])
        c.put(fx + 4, fy + 10, GOLD[1])
    if detail == "vest":
        for x in (0, 1, 6, 7):
            c.fill((fx + x, fy, 1, 10), DARK_LEATHER)
        c.part(body, ("right", "left", "back"), DARK_LEATHER, (0, 10))
    if detail == "scarf":
        c.line(body, 0, (WINE[4], WINE[3]))
        c.line(body, 1, (WINE[3], WINE[2]))
        c.fill((fx + 5, fy + 2, 2, 5), WINE)
    if detail == "collar":
        c.line(body, 0, (GOLD[1], WINE[3], TEAL[4]))
        c.line(body, 1, (TEAL[4], GOLD[1], WINE[3]), ("front", "back"))
    if detail == "sash":
        for name_ in ("front", "back"):
            left, top, _, _ = body[name_]
            for i in range(10):
                x = i * 8 // 10
                x = x if name_ == "front" else 7 - x
                c.put(left + x, top + i, GOLD[1])
                c.put(left + x, top + i + 1, GOLD[2])
    width = 3 if slim else 4
    for u, v, seed in ((40, 16, 0), (32, 48, 1)):
        arm = box(u, v, width, 12, 4)
        c.part(arm, tuple(arm), tones, light=0.05, contrast=0.35)
        c.part(arm, SIDES + ("top",), shirt, (0, 6 if detail != "vest" else 4), folds=True)
        c.line(arm, 6 if detail != "vest" else 4, shirt[0])
    for u, v in ((0, 16), (16, 48)):
        leg = box(u, v, 4, 12, 4)
        c.part(leg, tuple(leg), trousers, folds=True)
        c.part(leg, SIDES, shoes, (9, 12))
        c.part(leg, ("bottom",), shoes, light=-0.2)
        c.line(leg, 9, shoes[0])
    return c.image


def change_arms(image, slim):
    """Move Pixel Perfection's own skin to the other arm width."""
    old, new = (4, 3) if slim else (3, 4)
    result = image.copy()
    for u, v in ((40, 16), (40, 32), (32, 48), (48, 48)):
        source, target = box(u, v, old, 12, 4), box(u, v, new, 12, 4)
        result.paste((0, 0, 0, 0), (u, v, u + 16, v + 16))
        for face, (left, top, width, height) in target.items():
            x, y, old_width, _ = source[face]
            columns = range(width) if width == old_width else ((0, 1, 3) if slim else (0, 1, 1, 2))
            for i, column in enumerate(columns):
                result.paste(image.crop((x + column, y, x + column + 1, y + height)), (left + i, top))
    return result


def players(archive):
    for name in SKINS:
        for arms in ("slim", "wide"):
            save(skin(name, arms == "slim"), f"player/{arms}/{name}")
    save(change_arms(read(archive, "player/slim/alex"), False), "player/wide/alex")
    save(change_arms(read(archive, "player/wide/steve"), True), "player/slim/steve")


# --- ghasts and layers -------------------------------------------------------

def read(archive, name):
    with archive.open(f"assets/minecraft/textures/entity/{name}.png") as file:
        return Image.open(file).convert("RGBA")


GHAST_SAD = (
    "................", "................", "................", "................", "................",
    "...a........a...", "..abbb....bbba..", ".aeeee....eeeea.", "...ce......ec...", "...c........c...",
    "...c........c...", "......dddd......", ".....d....d.....", "....c......c....", "................",
    "................",
)
GHAST_SHOOTING = (
    "................", "................", "................", "...e........e...", "..eeb......bee..",
    ".errre....errre.", ".erkre....erkre.", ".errre....errre.", "..eee......eee..", "...c..eeee..c...",
    "...c.ekkkke.c...", ".....ekrrke.....", ".....ekrrke.....", ".....ekkkke.....", "......eeee......",
    "................",
)
GHAST_HAPPY = (
    "................", "................", "................", "................", "................",
    "................", "..eee......eee..", ".e...e....e...e.", "................", ".pp...e..e...pp.",
    ".pp....ee....pp.", "................", "................", "................", "................",
    "................",
)
GHAST_COLORS = {
    "a": (176, 172, 174), "b": (150, 144, 148), "c": (178, 160, 172), "d": (92, 84, 88), "e": (72, 64, 68),
    "k": (58, 22, 26), "r": (176, 54, 46), "p": (228, 168, 166),
}


HIDE = ramp((196, 186, 180), (246, 241, 232), 7)
MEMBRANE = ramp((150, 112, 116), (206, 168, 164))


def ghast(face, height):
    """A pale, soft hide with seams towards the belly; drawn at twice the model's 64 pixel layout."""
    c = Canvas("ghast hide", 128, height)
    faces = {name: tuple(v * 2 for v in rect) for name, rect in box(0, 0, 16, 16, 16).items()}
    for name, (left, top, width, tall) in faces.items():
        for y in range(tall):
            for x in range(width):
                value = 0.62 + (c.noise(left + x // 2 * 2, top + y // 2 * 2, 9) - 0.5) * 0.7
                value += (c.noise(left + x + 9, top + y + 40, 3) - 0.5) * 0.25
                if name in SIDES:
                    value -= 0.3 * max(0, y - 16) / 16
                    if y > 20 and (left + x) % 8 == 2 + (y // 3) % 2:
                        value -= 0.22
                if min(x, width - 1 - x) == 0 or (name in SIDES and y == tall - 1):
                    value -= 0.12
                colors = HIDE
                if name == "bottom":
                    reach = math.hypot(x - 15.5, y - 15.5)
                    if reach < 12.5:
                        colors = MEMBRANE
                        value += 0.2 * math.cos(reach * 1.5) - 0.1
                    else:
                        value -= 0.25
                c.put(left + x, top + y, colors[max(0, min(len(colors) - 1, int(value * len(colors))))])
    # The tentacle shares the corner of the sheet: 2 by up to 14 by 2, banded and darker at the tip.
    for y in range(32):
        for x in range(16):
            if y < 4 and not 4 <= x < 12:
                continue
            value = 0.75 - y / 46 - (0.2 if y % 6 == 5 else 0) - (0.12 if x % 4 == 3 else 0)
            colors = MEMBRANE if y > 20 else HIDE
            c.put(x, y, colors[max(0, min(len(colors) - 1, int((value + (0.3 if y > 20 else 0)) * len(colors))))])
    for y, row in enumerate(face):
        for x, key in enumerate(row):
            if key != ".":
                c.image.paste(GHAST_COLORS[key] + (255,), (32 + x * 2, 32 + y * 2, 34 + x * 2, 34 + y * 2))
    return c.image


def ghasts():
    save(ghast(GHAST_HAPPY, 128), "ghast/happy_ghast")
    save(ghast(GHAST_SAD, 64), "ghast/ghast")
    save(ghast(GHAST_SHOOTING, 64), "ghast/ghast_shooting")


def layers():
    c = Canvas("collar", 64, 32)
    body = box(20, 0, 4, 16, 6)
    c.line(body, 0, ((250, 250, 250), (232, 232, 232)))
    c.line(body, 1, ((214, 214, 214), (196, 196, 196)))
    c.stamp(body["front"][0] + 1, 7, ("ab", "bc"), {"a": (255, 255, 255), "b": (206, 206, 206), "c": (150, 150, 150)})
    save(c.image, "cat/cat_collar")
    c = Canvas("collar", 32, 32)
    for x, y in ((6, 15), (6, 16), (6, 17), (11, 15), (11, 16), (11, 17)):
        c.put(x, y, (232, 232, 232) if y % 2 else (206, 206, 206))
    for x in range(7, 15):
        c.put(x, 14, (246, 246, 246) if x % 2 else (218, 218, 218))
    c.put(12, 14, (255, 255, 255))
    save(c.image, "cat/cat_collar_baby")
    c = Canvas("stinger", 16, 16)
    for x, color in enumerate(((52, 38, 34), (104, 78, 62), (104, 78, 62), (52, 38, 34))):
        c.put(x, 0, color)
    save(c.image, "bee/bee_stinger")


def armor_cracks():
    """Three stages of growing cracks; each one continues the stage before."""
    rng = random.Random("cracks")
    spots = [(x, y, face) for face in ((21, 7, 48, 12), (0, 22, 5, 26), (18, 20, 22, 28), (31, 20, 41, 26))
             for x, y in ((rng.randrange(face[0], face[2] + 1), rng.randrange(face[1], face[3] + 1)) for _ in range(5))]
    image = Image.new("RGBA", (64, 32))
    for stage, length in (("low", 3), ("medium", 4), ("high", 5)):
        chosen, spots = spots[::3] if stage != "high" else spots, [spot for index, spot in enumerate(spots) if index % 3]
        for x, y, (left, top, right, bottom) in chosen:
            for step in range(length):
                if left <= x <= right and top <= y <= bottom:
                    image.putpixel((x, y), (28, 22, 20, 210 if step < length - 1 else 140))
                if rng.random() < 0.5:
                    x += rng.choice((-1, 1))
                else:
                    y += 1
        save(image, f"wolf/wolf_armor_crackiness_{stage}")


def flash():
    image = Image.new("RGBA", (32, 32))
    for y in range(32):
        for x in range(32):
            distance = math.hypot(x - 15.5, y - 15.5) / 15.5
            if distance < 1:
                image.putpixel((x, y), (255, 255, 255, round(255 * (1 - distance ** 2) ** 0.8)))
    save(image, "../particle/flash")


def riptide():
    """Broken water streaks that climb around an open box; the pattern wraps after 64 pixels."""
    c = Canvas("riptide")
    colors = ramp((58, 132, 160), (226, 248, 250))
    for y in range(32):
        for x in range(64):
            phase = (x + y * 2) % 16
            broken = c.noise(x % 64, y, 4)
            strength = 1 - abs(phase - 5) / 4
            fade = min(1, (y + 2) / 8, (34 - y) / 8)
            if strength <= 0 or broken < 0.34:
                continue
            shade = colors[max(0, min(5, int((strength * 0.7 + broken * 0.4) * 6)))]
            c.put(x, 16 + y, shade + (round(210 * strength ** 0.5 * fade),))
    save(c.image, "trident/trident_riptide")


def tile_noise(rng, size, cells):
    grid = [[rng.random() for _ in range(cells)] for _ in range(cells)]
    step = size / cells

    def sample(x, y):
        gx, gy = x / step, y / step
        x0, y0 = int(gx), int(gy)
        fx, fy = (3 - 2 * (gx - x0)) * (gx - x0) ** 2, (3 - 2 * (gy - y0)) * (gy - y0) ** 2
        a = grid[y0 % cells][x0 % cells] * (1 - fx) + grid[y0 % cells][(x0 + 1) % cells] * fx
        b = grid[(y0 + 1) % cells][x0 % cells] * (1 - fx) + grid[(y0 + 1) % cells][(x0 + 1) % cells] * fx
        return a * (1 - fy) + b * fy
    return sample


def portal():
    """Tileable drifting motes; the shader stacks and tints the layers."""
    rng = random.Random("end portal")
    image = Image.new("RGB", (256, 256))
    cloud = tile_noise(rng, 256, 8)
    for y in range(256):
        for x in range(256):
            level = 4 + cloud(x // 2 * 2, y // 2 * 2) * 22
            image.putpixel((x, y), (round(level * 0.8), round(level), round(level * 1.2)))
    for _ in range(420):
        x, y, light = rng.randrange(128) * 2, rng.randrange(128) * 2, rng.choice((70, 95, 130, 175, 235))
        cells = [(0, 0)]
        if light > 170:
            cells += [(1, 0), (0, 1), (-1, 0), (0, -1)]
        for i, j in cells:
            level = light if (i, j) == (0, 0) else light // 3
            for k in range(4):
                spot = ((x + i * 2 + k % 2) % 256, (y + j * 2 + k // 2) % 256)
                old = image.getpixel(spot)
                image.putpixel(spot, tuple(max(a, b) for a, b in zip(old, (level * 9 // 10, level, level))))
    save(image, "end_portal/end_portal")


def dragon_dissolve():
    """Alpha is the point of the death animation at which a pixel disappears, spread evenly over 0 to 255."""
    rng = random.Random("dissolve")
    layers_ = [(tile_noise(rng, 256, cells), weight) for cells, weight in ((8, 0.5), (24, 0.3), (64, 0.2))]
    values = {(x, y): sum(f(x // 2 * 2, y // 2 * 2) * w for f, w in layers_) for y in range(256) for x in range(256)}
    order = sorted(values, key=lambda spot: (values[spot], spot))
    image = Image.new("RGBA", (256, 256))
    for rank, spot in enumerate(order):
        alpha = rank * 256 // len(order)
        image.putpixel(spot, (alpha // 3, alpha // 4, alpha // 2, alpha))
    save(image, "enderdragon/dragon_exploding")


def main():
    pixel_perfection, _ = generate_pack.sources()
    with zipfile.ZipFile(pixel_perfection) as pp:
        villagers()
        players(pp)
        fish(pp)
    ghasts()
    layers()
    armor_cracks()
    flash()
    riptide()
    portal()
    dragon_dissolve()


if __name__ == "__main__":
    main()
