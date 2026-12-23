#!/usr/bin/env python3
"""Draw our own versions of the textures that the upstream packs only recolored from the originals.

Usage: python3 util/pack/art/redraws.py. All of them are listed in util/pack/vanilla_overlap.txt, which keeps the upstream files out.
"""
import json
import math
import pathlib
import random

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parents[3]
TEXTURES = ROOT / "pack" / "assets" / "minecraft" / "textures"
DEFAULTS = ROOT / "src/main/resources/assets_defaults/minecraft"


def load(name):
    with Image.open(TEXTURES / f"{name}.png") as image:
        return image.convert("RGBA")


def save(name, image):
    path = TEXTURES / f"{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, format="PNG", optimize=True)


def grid(rows, colors):
    image = Image.new("RGBA", (max(map(len, rows)), len(rows)))
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key in colors:
                image.putpixel((x, y), (*colors[key][:3], colors[key][3] if len(colors[key]) > 3 else 255))
    return image


def mix(a, b, t):
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


def shade(ramp, t):
    """The color at t (0 to 1) of a ramp from dark to light."""
    return ramp[min(len(ramp) - 1, max(0, int(t * len(ramp))))]


def draw(width, height, color):
    image = Image.new("RGBA", (width, height))
    for y in range(height):
        for x in range(width):
            value = color(x, y)
            if value:
                image.putpixel((x, y), value if len(value) == 4 else (*value, 255))
    return image


# --- particles ---------------------------------------------------------------

PETALS = (
    (".aab.", "aaabb", "aaabc", ".abc.", "..c.."),
    ("aa.bb", "aabbb", ".abbc", ".abc.", "..c.."),
    ("..a..", ".aab.", "aaabb", "aabbc", ".bbc."),
)


def petals():
    tones = (((255, 205, 232), (246, 180, 217), (222, 138, 184)), ((246, 176, 214), (232, 151, 194), (204, 112, 164)))
    for index in range(12):
        rows = PETALS[index % 3]
        colors = dict(zip("abc", tones[index // 3 % 2]))
        save(f"particle/cherry_{index}", grid(rows, colors).rotate(90 * (index // 3), expand=True))


def poplar_leaves():
    """A broad leaf with a pointed tip and a straight stem, unlike the slanted oval of the original."""
    leaf = ("...a...", "..abb..", ".aambb.", "aaambbc", "aammbbc", ".aambc.", "...m...", "...m...")
    curled = ("....a..", "..aab..", ".aabbb.", ".amabbc", "aamabbc", ".amabc.", "..m....", "..m....")
    tones = {
        "orange": ((238, 132, 44), (206, 92, 22), (164, 62, 14), (112, 42, 16)),
        "red": ((206, 74, 52), (172, 46, 38), (128, 30, 34), (84, 20, 32)),
        "yellow": ((252, 196, 78), (232, 150, 44), (196, 112, 30), (142, 78, 28)),
    }
    for name, (a, b, c, m) in tones.items():
        for index in range(4):
            image = grid(curled if index % 2 else leaf, {"a": a, "b": b, "c": c, "m": m})
            square = Image.new("RGBA", (8, 8))
            square.alpha_composite(image.transpose(Image.Transpose.FLIP_LEFT_RIGHT) if index > 1 else image, (index // 2, 0))
            save(f"particle/{name}_poplar_{index + 1}", square)


def small_leaves():
    """Leaves that the game tints, and those of the pale oak, in four turns."""
    shapes = (("..ab.", ".aab.", "aabbc", ".bbc.", ".c..."), (".ab..", "aabb.", ".abbc", "..bcc", "...c."), ("...a.", ".aabb", "aabbc", "abbc.", ".cc.."))
    for index in range(12):
        for name, tones in (("leaf", ((224, 224, 224), (196, 196, 196), (166, 166, 166))), ("pale_oak", ((216, 211, 200), (195, 189, 178), (170, 164, 154)))):
            save(f"particle/{name}_{index}", grid(shapes[index % 3], dict(zip("abc", tones))).rotate(90 * (index // 3), expand=True))


def freezing():
    """A hexagonal ice plate that breaks into splinters."""
    frames = (
        ("..aaab..", ".abbbbc.", "abh..hbc", "ab.hh.bc", "ab.hh.bc", "abh..hbc", ".bbbbcc.", "..cccc.."),
        ("...ab...", ".aahhbb.", ".ah..hb.", "ah.hh.hc", "bh.hh.hc", ".bh..hc.", ".bbhhcc.", "...bc..."),
        ("........", "..aab...", ".ahhhbb.", ".ah.bhc.", ".bhb.hc.", ".bbhhhc.", "...bcc..", "........"),
        ("........", "..a.....", ".ahb..a.", "..bb.hb.", "....bb..", ".ab..bc.", ".b....c.", "........"),
        ("........", ".....a..", "..a.hb..", ".hb.....", "........", ".....ab.", "...b....", "........"),
        ("........", "........", "..h.....", "........", ".....a..", "...b....", "........", "........"),
    )
    colors = {"a": (196, 248, 255), "b": (166, 230, 246), "c": (136, 206, 234), "h": (232, 255, 255)}
    for index, rows in enumerate(frames):
        save(f"particle/freezing_{index}", grid(rows, colors))


def puff(seed, blobs, size=16, holes=0.0, ramp=((176, 176, 180), (200, 200, 203), (219, 219, 221), (238, 238, 239))):
    """Steam: overlapping balls (x, y, radius), each lit from the upper left."""
    rng = random.Random(seed)
    noise = [[rng.random() for _ in range(size)] for _ in range(size)]

    def color(x, y):
        best = None
        for cx, cy, radius in blobs:
            dx, dy = x + 0.5 - cx, y + 0.5 - cy
            if math.hypot(dx, dy) < radius:
                height = math.sqrt(radius ** 2 - dx ** 2 - dy ** 2)
                light = 0.5 + (-0.45 * dx - 0.65 * dy + 0.3 * height) / radius / 1.7
                if best is None or height + cy * 0.2 > best[0]:
                    best = height + cy * 0.2, light
        if best is None or noise[y][x] < holes:
            return None
        return shade(ramp, best[1] + (noise[y][x] - 0.5) * 0.16)
    return draw(size, size, color)


def geyser():
    for index in range(8):
        rng = random.Random(100 + index)
        grow = 0.75 + index * 0.05
        # Spray that fans out along the ground.
        base = [(8 + side * (1.2 + step * 2.2), 13 - step * (0.6 + index * 0.12) - rng.random(), (3.4 - step * 0.6) * grow) for side in (-1, 1) for step in range(3)]
        save(f"particle/geyser_base_{index + 1:02}", puff(200 + index, base, holes=0.02 * index))
        # A column with a broad head.
        head = 3.2 + index * 0.3
        plume = [(8 + rng.uniform(-0.8, 0.8), 13.2 - step * 2.4, 2.1 + step * 0.35) for step in range(3)]
        plume += [(8 + math.cos(turn) * head * 0.7, 5.6 + math.sin(turn) * head * 0.45, head * 0.72) for turn in (rng.uniform(0, 1) + k * 1.57 for k in range(4))]
        save(f"particle/geyser_plume_{index + 1:02}", puff(300 + index, plume))
        # Single clouds that drift apart and thin out.
        spread = 1.2 + index * 0.62
        poof = [(8 + math.cos(turn) * spread, 8 + math.sin(turn) * spread * 0.85, 4.1 - index * 0.36) for turn in (0.6 * index + k * 2.09 for k in range(3))]
        save(f"particle/geyser_poof_{index + 1:02}", puff(400 + index, poof, holes=0.03 * index))


def swirl(size, frame, frames, arms, light, dark):
    """Arms of wind that open from the middle, one turn in all, and fade from the inside."""
    middle, reach = size / 2, size / 2 - 0.6
    time = (frame + 1) / frames
    outer, inner = reach * min(1, 0.25 + 1.05 * time), reach * max(0, 1.45 * time - 0.55)
    width = 0.5 * (1 - 0.75 * max(0, time - 0.35))

    def color(x, y):
        dx, dy = x + 0.5 - middle, y + 0.5 - middle
        distance = math.hypot(dx, dy)
        if not inner <= distance <= outer:
            return None
        phase = (math.atan2(dy, dx) / math.tau * arms - 1.15 * distance / reach - time * 1.5) % 1
        taper = width * (1 - 0.55 * distance / outer) + (0.6 if frame == 0 else 0)
        if phase > taper:
            return None
        return (*mix(light, dark, phase / max(taper, 0.01)), 255 if time < 0.95 else 140)
    return draw(size, size, color)


def gusts():
    for index in range(12):
        save(f"particle/gust_{index}", swirl(32, index, 12, 3, (244, 244, 244), (156, 156, 156)))
    for index in range(7):
        save(f"particle/small_gust_{index}", swirl(12, index, 7, 2, (206, 212, 234), (150, 158, 196)))


def sculk():
    ramp = ((4, 44, 54), (8, 82, 88), (14, 124, 122), (40, 178, 168), (140, 236, 214))
    # A mote with four points that swells and spins off specks.
    for index, radius in enumerate((2.0, 2.8, 3.6, 5.0, 6.0, 5.0, 3.0)):
        turn = index * 0.26

        def mote(x, y):
            dx, dy = x - 7.5, y - 7.5
            distance, angle = math.hypot(dx, dy), math.atan2(dy, dx) - turn
            edge = max(1, radius * (0.62 + 0.38 * math.cos(4 * angle)))
            if distance <= edge:
                return shade(ramp, 1 - distance / radius * 0.95)
            if index > 2 and abs(distance - radius - 0.9) < 0.5 and math.cos(3 * angle + index) > 0.8:
                return ramp[3]
        save(f"particle/sculk_charge_{index}", draw(16, 16, mote))
    # It bursts into shards.
    for index in range(4):
        def shard(x, y):
            dx, dy = x - 7.5, y - 7.5
            distance, angle = math.hypot(dx, dy), math.atan2(dy, dx)
            start = 1.2 + index * 1.7
            if start <= distance <= start + 3.4 - index * 0.7 and math.cos(5 * angle + 0.7) > 0.25 + 0.17 * index:
                return shade(ramp, 1 - (distance - start) / 3.6)
        save(f"particle/sculk_charge_pop_{index}", draw(16, 16, shard))


def souls():
    """The missing first and last frame of our soul wisp, and the same wisp in sculk colors."""
    first = load("particle/soul_1")
    small = Image.new("RGBA", (16, 16))
    small.alpha_composite(first.crop(first.getbbox()).resize((4, 5), Image.Resampling.NEAREST), (6, 10))
    save("particle/soul_0", small)
    specks = {(7, 2): 0.9, (10, 4): 0.7, (5, 5): 0.5, (8, 7): 0.35}
    save("particle/soul_10", draw(16, 16, lambda x, y: mix((20, 72, 88), (196, 248, 240), specks[x, y]) if (x, y) in specks else None))
    ramp = ((3, 16, 22), (6, 30, 38), (10, 46, 54), (16, 74, 80), (60, 176, 168))
    for index in range(11):
        wisp = load(f"particle/soul_{index}").transpose(Image.Transpose.FLIP_LEFT_RIGHT)

        def color(x, y):
            r, g, b, a = wisp.getpixel((x, y))
            return (*shade(ramp, (0.3 * r + 0.6 * g + 0.1 * b) / 256), a) if a else None
        save(f"particle/sculk_soul_{index}", draw(16, 16, color))


def runes():
    """The letters of our own rune font, one per particle."""
    with Image.open(DEFAULTS / "textures/font/sga.png") as image:
        sheet = image.convert("RGBA")
    rows = json.loads((DEFAULTS / "font/alt.json").read_text())["providers"][0]["chars"]
    size = sheet.width // len(rows[0])
    for letter in "abcdefghijklmnopqrstuvwxyz":
        row, column = next((y, line.index(letter)) for y, line in enumerate(rows) if letter in line)
        cell = sheet.crop((column * size, row * size, (column + 1) * size, (row + 1) * size))
        glyph = cell.crop(cell.getbbox())
        image = Image.new("RGBA", (size, size))
        image.alpha_composite(glyph, ((size - glyph.width) // 2, (size - glyph.height) // 2))
        save(f"particle/sga_{letter}", image)


# --- blocks and items --------------------------------------------------------

IRON = {"h": (98, 108, 128), "l": (70, 79, 98), "m": (52, 59, 76), "d": (36, 41, 55), "k": (23, 26, 37)}


def iron_chain():
    # The model of the chain fixes where its links lie; columns 0 to 2 are one direction, 3 to 5 the other.
    link = ("hlm", "l.d", "m.k", "mdk")
    image = Image.new("RGBA", (16, 16))
    for x, y, rows in ((3, 0, ("m.d", "mdk")), (0, 1, ("lhm", "m.d", "ddk")), (3, 3, link), (0, 6, ("mhl", "d.m", "k.l", "kdm")), (3, 9, link), (0, 12, ("lhm", "m.d", "ddk")), (3, 14, ("hlm", "l.d"))):
        image.alpha_composite(grid(rows, IRON), (x, y))
    save("block/iron_chain", image)

    def hanging(x, y):  # three open links and, between them, links seen from the side
        along, across = (x + 15 - y) / 2, (x - 15 + y) / 2
        for middle in (2.4, 7.5, 12.6):
            ring = math.hypot((along - middle) / 2.3, across / 1.75)
            if 0.62 < ring < 1.15:
                return IRON["hlmdk"[min(4, max(0, round(2 + across * 1.1 + (along - middle) * 0.2)))]]
        if abs(across) < 0.6 and any(abs(along - middle) < 1.4 for middle in (5, 10)):
            return IRON["l" if across <= 0 else "d"]
    save("item/iron_chain", draw(16, 16, hanging))


def bamboo_leaves():
    """Narrow blades that hang in fans from two nodes."""
    tones = ((44, 78, 16), (68, 112, 28), (96, 142, 40), (134, 176, 62))
    image = Image.new("RGBA", (16, 16))
    for node, (cx, cy, blades) in enumerate(((5, 0, (2.6, 2.05, 1.5, 0.95)), (12, 4, (2.6, 2.0, 1.4)), (6, 8, (2.75, 2.1, 1.45, 0.7)))):
        for index, angle in enumerate(blades):
            length = 7.5 - (index % 2) * 1.6
            for step in range(int(length * 2)):
                along = step / 2
                x, y = cx + math.cos(angle) * along, cy + math.sin(angle) * along + along * along * 0.02
                for side in range(2 if 1 < along < length * 0.6 else 1):
                    if 0 <= x + side < 16 and 0 <= y < 16:
                        image.putpixel((int(x + side), int(y)), (*tones[(index + node + side) % 3 + (along < 2)], 255))
    save("block/bamboo_small_leaves", image)


def compost():
    rng = random.Random(7)
    ground = ((62, 41, 16), (78, 53, 21), (92, 63, 26), (106, 75, 32))
    cells = [[rng.random() for _ in range(16)] for _ in range(16)]
    image = draw(16, 16, lambda x, y: shade(ground, (cells[y][x] * 2 + cells[y][x - 1] + cells[y - 1][x]) / 4 * 1.5 - 0.25))
    for _ in range(9):  # leaves and straw
        x, y, color = rng.randrange(1, 14), rng.randrange(1, 15), rng.choice(((96, 110, 40), (72, 88, 30), (152, 122, 62)))
        dx, dy = rng.choice(((1, 0), (1, 1), (0, 1), (1, -1)))
        for step in range(rng.choice((2, 3))):
            if 0 <= x + dx * step < 16 and 0 <= y + dy * step < 16:
                image.putpixel((x + dx * step, y + dy * step), (*color, 255))
    save("block/composter_compost", image)


def glazed_terracotta():
    """Four tiles that make one figure when turned around a corner, as the block does."""
    def corner(x, y):
        return math.hypot(x + 0.5, y + 0.5)

    def green(x, y):  # fern leaves in quarter rings
        radius, angle = corner(x, y), math.atan2(y + 0.5, x + 0.5)
        if radius > 19:
            return 0
        if abs(radius - 16.5) < 1.1 or radius < 3:
            return 4
        return (3 if math.sin(angle * 12 + radius * 0.9) > 0.25 else 2) if radius < 15 else 1

    def light_blue(x, y):  # waves that run to the corner
        wave = (x + y + 2.4 * math.sin((x - y) / 2.6)) % 11
        return 4 if wave < 1.6 else 3 if wave < 4 else 1 if wave > 9 else 2

    def red(x, y):  # nested diamonds with a stud
        ring = abs(x - 7.5) + abs(y - 7.5)
        if ring < 2.5:
            return 4
        return 1 if 5 <= ring < 7 else 3 if 7 <= ring < 9 else 0 if ring > 13 else 2

    def yellow(x, y):  # a quarter sun
        radius, angle = corner(x, y), math.atan2(y + 0.5, x + 0.5)
        if radius < 6:
            return 4 if radius < 4 else 1
        if radius < 15.5 and math.cos(angle * 16) > 0.15 + (radius - 6) * 0.06:
            return 4 if radius < 10 else 3
        return 2 if radius < 17 else 0

    ramps = {
        "green": ((60, 84, 30), (84, 112, 40), (104, 136, 52), (142, 170, 84), (222, 228, 196)),
        "light_blue": ((28, 72, 140), (44, 108, 186), (72, 156, 218), (134, 200, 238), (232, 246, 252)),
        "red": ((126, 32, 34), (150, 40, 38), (184, 56, 50), (212, 88, 74), (238, 172, 150)),
        "yellow": ((196, 132, 44), (222, 164, 62), (238, 196, 102), (248, 216, 138), (255, 242, 204)),
    }
    for name, pattern in (("green", green), ("light_blue", light_blue), ("red", red), ("yellow", yellow)):
        rng = random.Random(name)
        save(f"block/{name}_glazed_terracotta", draw(16, 16, lambda x, y: mix(ramps[name][pattern(x, y)], (0, 0, 0), rng.choice((0, 0, 0.03, 0.05)))))


def lectern_sides():
    """Oak: a rail along the top, a panel below and the end grain of the slab."""
    rng = random.Random(3)
    wood = ((96, 72, 36), (122, 94, 48), (146, 114, 62), (164, 130, 74), (184, 150, 92))
    grain = [rng.random() for _ in range(16)]
    bend = [rng.random() for _ in range(16)]

    def color(x, y):
        if y in (2, 7, 15) or 8 <= y < 15 and x in (0, 15):
            return wood[0]
        if y < 2 or 3 <= y < 7:
            return shade(wood[1:], 0.35 + 0.5 * grain[y] + (0.2 if (x + int(bend[y] * 16)) % 9 < 5 else 0) - (0.3 if y == 6 else 0))
        return shade(wood, 0.25 + 0.5 * grain[x] + (0.15 if (y + int(bend[x] * 9)) % 6 < 3 else 0) + (0.15 if y == 8 else 0))
    save("block/lectern_sides", draw(16, 16, color))


def black_concrete():
    """Dark patches that wrap around the block."""
    waves = ((1, 2, 0.4), (2, -1, 2.1), (3, 1, 4.0), (-2, 3, 5.2))
    tones = ((7, 9, 14), (8, 10, 15), (9, 11, 17), (10, 12, 18))
    save("block/black_concrete", draw(16, 16, lambda x, y: shade(tones, 0.5 + sum(math.sin(math.tau * (u * x + v * y) / 16 + phase) for u, v, phase in waves) / 6)))


def petal_stems():
    """Three pixels in the grey that the game tints."""
    for name, tones in (("pink_petals", (128, 152, 184)), ("wildflowers", (142, 120, 172))):
        image = Image.new("RGBA", (16, 16))
        for y, tone in enumerate(tones, 4):
            image.putpixel((0, y), (tone, tone, tone, 255))
        save(f"block/{name}_stem", image)


def shelf_mushroom():
    rng = random.Random(11)
    ramp = ((150, 92, 46), (184, 124, 66), (212, 156, 92), (232, 186, 124), (246, 214, 164))

    def color(x, y):  # growth rings around a corner
        ring = math.hypot(x - 18, y + 5) + rng.uniform(-0.7, 0.7)
        return shade(ramp, 0.5 + 0.42 * math.sin(ring * 0.75))
    save("block/shelf_mushroom_particle", draw(16, 16, color))


# --- entities ----------------------------------------------------------------

def breeze_wind():
    """Broken streaks that close around every cube."""
    rng = random.Random(21)
    image = Image.new("RGBA", (128, 128))
    for y in range(0, 128, 2):
        x = rng.randrange(12)
        while x < 128:
            length = rng.randrange(5, 19)
            tone, lift = rng.choice(((250, 251, 255), (228, 232, 250), (204, 210, 242))), rng.randrange(length)
            for step in range(length):
                if x + step < 128:
                    image.putpixel((x + step, y + (step > lift)), (*tone, 90 + round(130 * math.sin(math.pi * (step + 0.5) / length))))
            x += length + rng.randrange(6, 26)
    save("entity/breeze/breeze_wind", image)


def llama_spit():
    rng = random.Random(5)
    ramp = ((190, 232, 230), (212, 246, 243), (228, 255, 252), (246, 255, 254))
    save("entity/llama/llama_spit", draw(64, 32, lambda x, y: rng.choice(ramp) if y < 2 and 2 <= x < 6 or 2 <= y < 4 and x < 8 else None))


# --- interface ---------------------------------------------------------------

def panel(width, height, fill, light, dark, border, dent=False):
    """A plate with cut corners, a lit edge and a brushed face."""
    def color(x, y):
        right, low = width - 1 - x, height - 1 - y
        if min(x, right) + min(y, low) == 0:
            return None
        if min(x, y, right, low) == 0 or min(x, right) == 1 and min(y, low) == 1:
            return border
        if y == 1 or x == 1:
            return dark if dent else light
        if low == 1 or right == 1:
            return light if dent else dark
        return mix(fill, light, 0.12 if (x * 3 + y) % 7 == 0 else 0)
    return draw(width, height, color)


def buttons():
    states = {
        "": ((92, 86, 82), (128, 121, 115), (66, 60, 57), (38, 31, 29), False),
        "_highlighted": ((118, 111, 104), (170, 161, 150), (84, 77, 72), (232, 222, 200), False),
        "_selected": ((66, 52, 45), (96, 80, 70), (42, 33, 29), (24, 19, 18), True),
    }
    for state, look in states.items():
        save(f"gui/sprites/container/stonecutter/recipe{state}", panel(16, 18, *look))
        save(f"gui/sprites/container/loom/pattern{state}", panel(14, 14, *look))
    for state, border in (("", (12, 9, 9)), ("_highlighted", (240, 232, 214))):
        save(f"gui/sprites/widget/checkbox{state}", panel(20, 20, (44, 34, 32), (62, 50, 46), (28, 21, 21), border, True))


GOLD = {"k": (60, 48, 14), "d": (112, 90, 26), "m": (166, 136, 44), "l": (210, 180, 82), "w": (248, 238, 206)}


def badge(size, rows, disc="m", left=0, top=0):
    middle, radius = (size - 1) / 2, size / 2 - 0.2

    def color(x, y):
        distance = math.hypot(x - middle, y - middle)
        if distance > radius:
            return None
        if distance > radius - 1.3:
            return GOLD["k"]
        return GOLD["l"] if distance > radius - 2.4 and x + y < size - 2 else GOLD[disc]
    image = draw(size, size, color)
    image.alpha_composite(grid(rows, GOLD), (left, top))
    return image


def icons():
    save("gui/sprites/icon/info", badge(20, (".ww.", "wwww", ".ww.", "....", "www.", ".ww.", ".ww.", ".ww.", ".ww.", "wwww"), left=8, top=5))
    save("gui/sprites/icon/unseen_notification", badge(10, ("ww", "ww", "ww", "..", "ww"), left=4, top=2))
    # Two links of a chain.
    rows = (
        "...............",
        "........kkkkk..",
        ".......kabbbak.",
        "......kabkkkbak",
        ".......kk...kbk",
        ".....kkkkk..kbk",
        "....kabbbakkbak",
        "...kabkkkbabak.",
        "..kabak..kbkk..",
        ".kabk..kkbak...",
        "kabk..kabbk....",
        "kbk..kkkkk.....",
        "kabkkkbak......",
        ".kabbbak.......",
        "..kkkkk........",
    )
    save("gui/sprites/icon/link", grid(rows, {"k": GOLD["k"], "a": GOLD["l"], "b": GOLD["m"]}))
    save("gui/sprites/icon/link_highlighted", grid(rows, {"k": GOLD["d"], "a": GOLD["w"], "b": GOLD["l"]}))
    # An island with a flag under a rising star.
    save("gui/sprites/icon/new_realm", grid((
        "........................................",
        "......................l.................",
        "......................w.................",
        "....................lwwwl...............",
        "......................w.................",
        "...............k......l.................",
        "...............krrr.....................",
        "...............krrrrr...................",
        "...............krrr.....................",
        "...............k........................",
        "............gggkgggg....................",
        "..........gggggggggggggg................",
        ".........hgggghgggghggggg...............",
        "..........eeheeeeeeeeeee................",
        "...........eeefeeeefeee.................",
        ".............eeeeeefe...................",
        "..............feeeee....................",
        "................eef.....................",
        ".................e......................",
        "........................................",
    ), {**GOLD, "r": (196, 62, 48), "g": (112, 160, 62), "h": (150, 194, 88), "e": (124, 88, 56), "f": (92, 64, 42)}))
    save("gui/sprites/hud/locator_bar_dot/default_3", grid((
        ".........", ".........", ".........", "....k....", "...kwk...", "....k....", ".........", ".........", ".........",
    ), {"k": (34, 26, 26), "w": (236, 230, 226)}))
    save("gui/sprites/container/villager/discount_strikethrough", grid(("ra.ra.rar", "arrarrar."), {"r": (176, 44, 36), "a": (206, 70, 52)}))


def dry_foliage():
    """Browns between a hot dry, a hot wet and a cold corner."""
    dry, wet, cold = (150, 114, 70), (122, 92, 62), (128, 116, 98)

    def color(x, y):
        heat, rain = 1 - x / 255, 1 - y / 255
        return mix(cold, mix(dry, wet, min(1, rain / heat) if heat else 1), heat ** 0.9)
    save("colormap/dry_foliage", draw(256, 256, color).convert("RGB"))


def glints():
    """Seamless bands of light; every wave fits the sheet a whole number of times."""
    for name, seed, dark, light, power in (("armor", 1, (10, 5, 2), (196, 140, 46), 3.4), ("item", 2, (70, 48, 12), (226, 184, 84), 2.2)):
        rng = random.Random(seed)
        waves = [(rng.randrange(1, 4), rng.randrange(-5, -1), rng.uniform(0, math.tau), rng.uniform(0.5, 1)) for _ in range(4)]
        waves += [(rng.randrange(5, 12), rng.randrange(-9, -3), rng.uniform(0, math.tau), 0.35) for _ in range(3)]
        total = sum(wave[3] for wave in waves)

        def color(x, y):
            value = sum(weight * math.sin(math.tau * (u * x + v * y) / 128 + phase) for u, v, phase, weight in waves) / total
            return mix(dark, light, min(1, ((value + 1) / 2) ** power * 1.6))
        save(f"misc/enchanted_glint_{name}", draw(128, 128, color))


def main():
    for make in (petals, poplar_leaves, small_leaves, freezing, geyser, gusts, sculk, souls, runes, iron_chain, bamboo_leaves, compost, glazed_terracotta, lectern_sides, black_concrete, petal_stems, shelf_mushroom,
                 breeze_wind, llama_spit, buttons, icons, dry_foliage, glints):
        make()


if __name__ == "__main__":
    main()
