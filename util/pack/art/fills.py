#!/usr/bin/env python3
"""Draw LibreBlock's own textures for paths the source packs only fill with copies: menus, blocks, weather and trims."""
import json
import math
import pathlib
import random
import sys
import zipfile

from PIL import Image, ImageDraw

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
import generate_pack

ROOT = pathlib.Path(__file__).resolve().parents[3]
TEXTURES = ROOT / "pack" / "assets" / "minecraft" / "textures"
SPRITES = pathlib.Path(__file__).resolve().parent / "sprites"


def save(name, image):
    path = TEXTURES / f"{name}.png"
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, optimize=True)


def grid(rows, colors, scale=1):
    image = Image.new("RGBA", (len(rows[0]), len(rows)))
    for y, row in enumerate(rows):
        for x, key in enumerate(row):
            if key != ".":
                image.putpixel((x, y), colors[key] + (255,))
    return image.resize((image.width * scale, image.height * scale), Image.Resampling.NEAREST)


def mix(a, b, t):
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


# --- menus -------------------------------------------------------------------

EDGE, LIGHT, FACE, SHADE, DARK = (52, 46, 43), (190, 184, 176), (158, 150, 142), (120, 111, 104), (89, 78, 71)


def advancement_window():
    """252 by 140 with a 234 by 113 opening at (9, 18). The title is dark, so the frame is light."""
    image = Image.new("RGBA", (256, 256))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((0, 0, 251, 139), 3, FACE + (255,), EDGE + (255,))
    draw.line((3, 1, 248, 1), LIGHT)
    draw.line((1, 3, 1, 136), LIGHT)
    draw.line((3, 138, 248, 138), SHADE)
    draw.line((250, 3, 250, 136), SHADE)
    rng = random.Random("window")
    for _ in range(420):
        x, y = rng.randrange(3, 246), rng.randrange(3, 137)
        shade = rng.choice((mix(FACE, LIGHT, 0.25), mix(FACE, SHADE, 0.25)))
        draw.line((x, y, x + rng.randrange(1, 4), y), shade)
    draw.rectangle((7, 16, 244, 132), DARK)
    draw.rectangle((8, 17, 243, 131), EDGE)
    draw.line((8, 132, 244, 132), LIGHT)
    draw.line((244, 17, 244, 132), LIGHT)
    for x, y in ((4, 4), (246, 4), (4, 134), (246, 134)):
        draw.rectangle((x, y, x + 1, y + 1), DARK)
        draw.point((x, y), LIGHT)
    image.paste((0, 0, 0, 0), (9, 18, 243, 131))
    save("gui/advancements/window", image)


def backgrounds():
    """Darkening layers with a faint weave."""
    for name, color, alpha in (
        ("gui/inworld_menu_background", (14, 11, 10), 104),
        ("gui/inworld_menu_list_background", (10, 8, 7), 132),
        ("gui/menu_list_background", (10, 8, 7), 122),
    ):
        image = Image.new("RGBA", (16, 16))
        for y in range(16):
            for x in range(16):
                image.putpixel((x, y), color + (alpha + (2 if (x + y) % 4 == 0 else 0) - (2 if (x - y) % 8 == 3 else 0),))
        save(name, image)


def checkboxes(archive):
    tick = (
        "..............",
        "...........##.",
        "..........#ab#",
        ".........#abb#",
        "..##....#abb#.",
        ".#ab#..#abb#..",
        ".#bbb##abb#...",
        "..#bbbabb#....",
        "...#bbbb#.....",
        "....#cc#......",
        ".....##.......",
        "..............",
    )
    mark = grid(tick, {"a": (190, 222, 128), "b": (126, 172, 74), "c": (84, 124, 52), "#": (24, 18, 16)})
    for suffix in ("", "_highlighted"):
        with archive.open(f"assets/minecraft/textures/gui/sprites/widget/checkbox{suffix}.png") as file:
            image = Image.open(file).convert("RGBA")
        image.alpha_composite(mark, (3, 4))
        save(f"gui/sprites/widget/checkbox_selected{suffix}", image)


def sky(width, height, top, low):
    image = Image.new("RGB", (width, height))
    draw = ImageDraw.Draw(image)
    steps = -(-height // 3)
    for i in range(steps):
        draw.rectangle((0, i * 3, width, i * 3 + 2), mix(top, low, i / max(1, steps - 1)))
    return image, draw


INK = (46, 34, 34)


def figure(image, x, y, hair, face, cloth):
    draw = ImageDraw.Draw(image)
    draw.rectangle((x, y, x + 7, y + 6), INK)
    draw.rectangle((x + 1, y + 1, x + 6, y + 6), face)
    draw.rectangle((x + 1, y + 1, x + 6, y + 2), hair)
    for eye in (x + 2, x + 5):
        draw.point((eye, y + 4), INK)
    draw.rectangle((x - 1, y + 7, x + 8, y + 15), INK)
    draw.rectangle((x, y + 7, x + 7, y + 14), cloth)
    draw.line((x + 1, y + 8, x + 1, y + 14), mix(cloth, INK, 0.35))
    draw.line((x + 6, y + 8, x + 6, y + 14), mix(cloth, INK, 0.35))


def realms():
    # Friends around a fire at dusk.
    image, draw = sky(64, 36, (52, 54, 86), (206, 142, 108))
    draw.polygon(((0, 23), (12, 13), (24, 21), (38, 11), (52, 21), (63, 15), (63, 35), (0, 35)), (74, 70, 88))
    draw.rectangle((0, 24, 63, 35), (70, 92, 58))
    for x in range(0, 64, 5):
        draw.point((x, 26 + x % 7), (104, 126, 74))
    for x, y in ((6, 4), (20, 7), (31, 3), (47, 6), (58, 3)):
        draw.point((x, y), (236, 226, 200))
    fire = Image.open(SPRITES / "campfire.png").convert("RGBA").resize((16, 16), Image.Resampling.BOX)
    fire.putalpha(fire.getchannel("A").point(lambda a: 255 if a > 110 else 0))
    draw.ellipse((18, 28, 45, 34), (122, 112, 66))
    image.paste(fire, (24, 17), fire)
    figure(image, 9, 17, (92, 56, 34), (222, 172, 134), (86, 130, 124))
    figure(image, 47, 17, (38, 28, 28), (130, 86, 60), (190, 104, 62))
    save("gui/realms/friends", image)
    # A shooting range and a little parkour.
    image, draw = sky(64, 36, (120, 164, 186), (214, 214, 184))
    draw.rectangle((0, 25, 63, 35), (104, 138, 78))
    for x in range(0, 64, 5):
        draw.point((x, 28 + x % 6), (138, 166, 98))
    target = Image.open(SPRITES / "target.png").convert("RGBA")
    image.paste(target, (1, 2), target)
    for x, y in ((37, 26), (46, 20), (55, 14)):
        draw.rectangle((x, y, x + 7, y + 6), INK)
        draw.rectangle((x + 1, y + 1, x + 6, y + 5), (152, 110, 72))
        draw.rectangle((x + 1, y + 1, x + 6, y + 2), (122, 156, 84))
    draw.line((59, 5, 59, 13), INK)
    draw.polygon(((60, 5), (63, 7), (60, 9)), (190, 74, 56))
    save("gui/realms/minigames", image)


def isles():
    """The preset picture: small islands in a calm sea, drawn at half size."""
    image, draw = sky(128, 128, (112, 160, 190), (222, 222, 196))
    draw.ellipse((88, 12, 104, 28), (246, 234, 196))
    for x, y, width in ((14, 16, 18), (52, 8, 13), (60, 26, 16)):
        draw.rectangle((x, y, x + width, y + 3), (228, 226, 212))
        draw.rectangle((x + 4, y - 2, x + width - 5, y), (240, 238, 226))
    rng = random.Random("isles")
    for y in range(48, 128):
        draw.line((0, y, 127, y), mix((112, 158, 172), (38, 92, 124), ((y - 48) // 5 * 5) / 80))
    for _ in range(170):
        y = rng.randrange(50, 127)
        x, length = rng.randrange(128), 1 + (y - 48) // 14
        draw.line((x, y, x + length, y), mix(image.getpixel((x, y)), (206, 226, 220), 0.35))
    for x, y, radius in ((24, 54, 13), (104, 57, 17), (66, 72, 25), (16, 98, 21), (104, 108, 29)):
        depth = radius // 3
        draw.ellipse((x - radius - 4, y - depth - 1, x + radius + 4, y + depth + 4), (104, 172, 170))
        draw.ellipse((x - radius, y - depth, x + radius, y + depth + 2), INK)
        draw.ellipse((x - radius + 1, y - depth, x + radius - 1, y + depth + 1), (220, 196, 142))
        draw.ellipse((x - radius * 3 // 4, y - depth - radius // 6, x + radius * 3 // 4, y + depth // 2), (92, 130, 70))
        draw.ellipse((x - radius // 2, y - depth - radius // 5, x + radius // 3, y), (126, 158, 88))
        for dx in ((0,) if radius < 20 else (-radius // 3, radius // 4)):
            height = 6 + radius // 3
            foot = y - depth // 2 + 1
            draw.line((x + dx, foot, x + dx + 2, foot - height), (112, 76, 48), 2 if radius > 15 else 1)
            for side, drop in ((-1, 2), (1, 2), (-1, -1), (1, -1)):
                reach = 4 + radius // 6
                tip = (x + dx + 2 + side * reach, foot - height + drop)
                draw.line((x + dx + 2, foot - height, *tip), (62, 100, 54), 2)
                draw.point(tip, (126, 158, 88))
    save("gui/presets/isles", image.resize((256, 256), Image.Resampling.NEAREST))


def shaded(image, x, y, width, height, face, rng):
    """A rock mass with a lit left side, darker feet and a few cracks."""
    draw = ImageDraw.Draw(image)
    draw.rectangle((x - 1, y - 1, x + width, y + height), INK)
    for column in range(width):
        draw.line((x + column, y, x + column, y + height - 1), mix(face, INK, 0.05 + 0.4 * (column // 3 * 3) / width))
    for _ in range(width * height // 45):
        cx, cy = min(127, max(0, x + rng.randrange(width))), min(127, y + rng.randrange(height))
        draw.line((cx, cy, min(x + width - 1, cx + rng.randrange(1, 4)), cy), mix(image.getpixel((cx, cy)), INK, 0.3))


GRASS, GRASS_LIGHT, WATER = (92, 130, 70), (126, 158, 88), (104, 160, 178)


def fall(draw, x, y, bottom, width=4):
    draw.rectangle((x, y, x + width - 1, bottom), WATER)
    for i in range(y, bottom, 5):
        draw.line((x + 1, i, x + 1, i + 2), (206, 226, 220))
        draw.line((x + width - 2, i + 2, x + width - 2, i + 4), (160, 200, 206))
    draw.rectangle((x - 2, bottom, x + width + 1, bottom + 1), (206, 226, 220))


def tree(draw, x, y, size):
    draw.rectangle((x, y - size, x + 1, y), (112, 76, 48))
    draw.ellipse((x - size, y - size * 5 // 2, x + size + 1, y - size + 1), (62, 100, 54), INK)
    draw.ellipse((x - size + 2, y - size * 5 // 2 + 1, x + size // 2, y - size - 1), GRASS)


def floating(image, x, y, radius, rng, trees=1):
    draw = ImageDraw.Draw(image)
    for i in range(radius):
        half = radius - i + rng.randrange(-1, 2) - (i * i) // (radius * 3)
        if half <= 0:
            break
        draw.line((x - half, y + i, x + half, y + i), mix((142, 124, 108), INK, 0.1 + 0.5 * i / radius))
        draw.point((x - half - 1, y + i), INK)
        draw.point((x + half + 1, y + i), INK)
    draw.ellipse((x - radius - 1, y - radius // 4 - 1, x + radius + 1, y + radius // 4 + 1), INK)
    draw.ellipse((x - radius, y - radius // 4, x + radius, y + radius // 4), GRASS)
    draw.ellipse((x - radius * 2 // 3, y - radius // 5, x + radius // 3, y + radius // 8), GRASS_LIGHT)
    for i in range(trees):
        tree(draw, x - radius // 2 + i * radius, y, 4 + radius // 7)


def clouds(draw, *spots):
    for x, y, width in spots:
        draw.rectangle((x, y, x + width, y + 3), (228, 226, 212))
        draw.rectangle((x + 4, y - 2, x + width - 5, y), (240, 238, 226))


def presets():
    """The other preset pictures, in the manner of the isles."""
    def store(name, image):
        save(f"gui/presets/{name}", image.resize((256, 256), Image.Resampling.NEAREST))

    # Floating rocks with waterfalls into nowhere.
    rng = random.Random("chaos")
    image, draw = sky(128, 128, (92, 116, 160), (222, 196, 184))
    clouds(draw, (8, 30, 20), (92, 22, 24), (2, 104, 30), (84, 112, 34), (44, 118, 22))
    floating(image, 30, 24, 14, rng)
    floating(image, 100, 44, 19, rng, 2)
    fall(draw, 90, 46, 92, 5)
    floating(image, 50, 66, 27, rng, 2)
    fall(draw, 60, 70, 114, 6)
    floating(image, 108, 94, 12, rng)
    floating(image, 14, 88, 9, rng, 0)
    store("chaos", image)

    # A flower meadow with a brook between groves.
    rng = random.Random("delight")
    image, draw = sky(128, 128, (112, 164, 194), (232, 226, 198))
    draw.ellipse((90, 12, 108, 30), (246, 234, 196))
    clouds(draw, (12, 18, 22), (50, 30, 16))
    draw.polygon(((0, 62), (30, 42), (62, 60), (96, 38), (127, 58), (127, 70), (0, 70)), (138, 158, 150))
    draw.rectangle((0, 62, 127, 127), GRASS)
    for y in range(62, 128):
        middle = 64 + round(16 * math.sin((y - 62) / 11))
        half = 2 + (y - 62) // 8
        draw.line((middle - half - 1, y, middle + half + 1, y), (220, 196, 142))
        draw.line((middle - half, y, middle + half, y), mix(WATER, (62, 118, 146), (y - 62) / 66))
    for x, y, size in ((10, 72, 5), (24, 70, 4), (112, 72, 5), (96, 69, 4), (14, 94, 8), (116, 98, 9), (104, 124, 10)):
        tree(draw, x, y, size)
    for _ in range(170):
        x, y = rng.randrange(127), rng.randrange(74, 126)
        if image.getpixel((x, y)) == GRASS:
            draw.point((x, y), rng.choice((GRASS_LIGHT, GRASS_LIGHT, (228, 154, 150), (232, 200, 104), (232, 226, 208))))
    store("delight", image)

    # Cracked ground, mesas and one last puddle.
    rng = random.Random("drought")
    image, draw = sky(128, 128, (196, 172, 140), (240, 216, 164))
    draw.ellipse((20, 14, 42, 36), (252, 238, 200))
    for x, top, width in ((74, 34, 30), (100, 46, 40), (2, 48, 24)):
        shaded(image, x, top, width, 66 - top, (186, 116, 74), rng)
        for y in range(top + 5, 64, 6):
            draw.line((x, y, x + width - 1, y), (206, 148, 96))
    draw.rectangle((0, 64, 127, 127), (206, 166, 112))
    points = [(rng.randrange(-4, 132), 66 + round(62 * (i / 60) ** 1.3)) for i in range(60)]
    for y in range(65, 128):
        for x in range(128):
            near = sorted((abs(x - a) + 1.8 * abs(y - b), i) for i, (a, b) in enumerate(points))[:2]
            if near[1][0] - near[0][0] < 1.3:
                draw.point((x, y), (136, 98, 70))
            elif near[0][1] % 3 == 0:
                draw.point((x, y), (216, 180, 128))
    draw.ellipse((66, 96, 106, 112), (150, 112, 78), (112, 80, 60))
    draw.ellipse((74, 100, 98, 108), WATER)
    draw.line((78, 103, 88, 103), (206, 226, 220))
    for line in ((30, 108, 32, 74), (32, 88, 20, 76), (31, 82, 44, 70), (20, 76, 18, 68), (44, 70, 46, 62), (32, 74, 28, 64)):
        draw.line(line, INK, 2)
    store("drought", image)

    # A lava lake below dark cliffs, with ore showing in the rock.
    rng = random.Random("luck")
    image, draw = sky(128, 128, (70, 58, 74), (206, 124, 84))
    for x, top, width in ((0, 24, 26), (22, 40, 22), (100, 18, 30), (82, 38, 22), (46, 52, 34)):
        shaded(image, x, top, width, 76 - top, (118, 106, 104), rng)
    for _ in range(26):
        x, y = rng.randrange(2, 124), rng.randrange(28, 70)
        r, g, b = image.getpixel((x, y))
        if 60 < r < 130 and abs(r - b) < 18:
            draw.rectangle((x, y, x + 1, y + 1), rng.choice(((240, 200, 96), (240, 200, 96), (122, 206, 196))))
    for y in range(74, 128):
        draw.line((0, y, 127, y), mix((246, 168, 66), (196, 74, 34), ((y - 74) // 5 * 5) / 54))
    for _ in range(130):
        y = rng.randrange(76, 127)
        x = rng.randrange(128)
        draw.line((x, y, x + 2 + (y - 74) // 9, y), rng.choice(((252, 214, 120), (168, 58, 34), (232, 128, 50))))
    for x, y, radius in ((30, 96, 13), (92, 112, 18)):
        draw.ellipse((x - radius, y - radius // 3, x + radius, y + radius // 3), (74, 62, 62), INK)
        draw.ellipse((x - radius + 3, y - radius // 3 + 1, x + radius // 2, y), (104, 92, 90))
    store("luck", image)

    # Stone spires in mist.
    rng = random.Random("madness")
    image, draw = sky(128, 128, (102, 130, 160), (216, 214, 196))
    for haze, spires in ((0.6, ((8, 34, 10), (48, 20, 12), (86, 28, 9), (112, 42, 11))), (0.3, ((26, 30, 14), (70, 44, 14), (100, 14, 15))), (0, ((0, 58, 20), (44, 50, 20), (84, 66, 26)))):
        for x, top, width in spires:
            shaded(image, x, top, width, 128 - top, mix((138, 126, 114), (206, 206, 192), haze), rng)
            cap = mix(GRASS, (206, 206, 192), haze)
            draw.rectangle((x - 2, top - 3, x + width + 1, top), cap, INK if not haze else None)
            for i in range(x - 1, x + width, 3):
                draw.line((i, top, i, top + rng.randrange(1, 5)), cap)
    fall(draw, 52, 50, 118, 5)
    fall(draw, 106, 14, 64, 4)
    tree(draw, 9, 56, 6)
    tree(draw, 98, 63, 7)
    draw.rectangle((0, 118, 127, 127), WATER)
    for _ in range(26):
        x, y = rng.randrange(124), rng.randrange(119, 127)
        draw.line((x, y, x + 4, y), (160, 200, 206))
    store("madness", image)

    # Open sea, cut at the surface.
    rng = random.Random("water")
    image, draw = sky(128, 128, (126, 176, 200), (226, 228, 206))
    clouds(draw, (16, 12, 24), (82, 18, 18))
    for y in range(40, 128):
        draw.line((0, y, 127, y), mix((86, 158, 176), (22, 62, 98), ((y - 40) // 6 * 6) / 88))
    for x in range(128):
        crest = 40 + round(1.6 * math.sin(x / 5) + math.sin(x / 11))
        draw.line((x, 36, x, crest), image.getpixel((x, 35)))
        draw.line((x, crest, x, crest + 1), (212, 232, 226))
    for x in (20, 52, 94):
        for y in range(44, 96):
            for i in range(5 + (y - 44) // 8):
                spot = (x + i + (y - 44) // 3, y)
                if spot[0] < 128:
                    draw.point(spot, mix(image.getpixel(spot), (206, 232, 224), 0.16 * (1 - (y - 44) / 60)))
    ground = [104 + round(7 * math.sin(x / 17 + 1) + 3 * math.sin(x / 6)) - max(0, 24 - abs(x - 84)) for x in range(128)]
    for x, top in enumerate(ground):
        draw.line((x, top, x, 127), (118, 128, 110))
        draw.line((x, top, x, top + 1), (168, 170, 134))
    for _ in range(24):
        x = rng.randrange(3, 125)
        for i in range(rng.randrange(6, 20)):
            draw.point((x + (i // 3) % 2, ground[x] - i), rng.choice(((58, 112, 80), (84, 140, 84))))
    for x, y, color in ((30, 70, (232, 154, 84)), (38, 76, (232, 154, 84)), (104, 60, (232, 210, 120)), (60, 88, (206, 104, 92))):
        draw.rectangle((x, y, x + 4, y + 2), color)
        draw.polygon(((x - 1, y + 1), (x - 3, y - 1), (x - 3, y + 3)), color)
        draw.point((x + 3, y + 1), INK)
    store("water", image)


def unknown_icons():
    """Grey stand-ins for a server without an icon (a beacon tower) and a pack without one (a tied parcel)."""
    ink, tones = (30, 30, 32), [(v, v, v + 2) for v in (58, 84, 112, 142, 172, 204, 232)]

    def store(name, image):
        ImageDraw.Draw(image).rectangle((0, 0, 31, 31), None, ink)
        save(f"misc/{name}", image.resize((64, 64), Image.Resampling.NEAREST))

    image, draw = sky(32, 32, tones[2], tones[4])
    for side in (-1, 1):
        draw.polygon(((15 + side, 8), (15 + side * 15, 3), (15 + side * 15, 12)), tones[5])
    draw.ellipse((-6, 22, 38, 44), tones[1], ink)
    draw.polygon(((12, 24), (13, 11), (18, 11), (19, 24)), tones[5], ink)
    for y in (14, 19):
        draw.rectangle((13, y, 18, y + 2), tones[2])
    draw.rectangle((12, 6, 19, 10), tones[6], ink)
    draw.polygon(((11, 6), (15, 2), (16, 2), (20, 6)), tones[0], ink)
    draw.rectangle((15, 21, 16, 23), ink)
    store("unknown_server", image)

    image, draw = sky(32, 32, tones[1], tones[2])
    draw.polygon(((4, 11), (15, 6), (16, 6), (27, 11), (16, 16), (15, 16)), tones[6], ink)
    draw.polygon(((4, 11), (15, 16), (15, 28), (4, 22)), tones[4], ink)
    draw.polygon(((27, 11), (16, 16), (16, 28), (27, 22)), tones[3], ink)
    draw.line((9, 9, 21, 14), tones[2], 2)
    draw.line((22, 9, 10, 14), tones[2], 2)
    draw.line((9, 14, 9, 24), tones[1], 2)
    draw.line((22, 14, 22, 24), tones[0], 2)
    draw.ellipse((11, 5, 15, 9), None, tones[0])
    draw.ellipse((16, 5, 20, 9), None, tones[0])
    store("unknown_pack", image)


def social_interactions():
    """Two speech bubbles."""
    save("gui/sprites/toast/social_interactions", grid((
        "....................", "....................", ".aaaaaaaaaaaaa......", "abcccccccccccda.....",
        "acccccccccccdda.....", "accaaccaaccaada.....", "accaaccaaccaada.....", "acccccccccccdda.....",
        "acccccccccccdaaaaaa.", "adddddddddddagggggia", ".aaaccdaaaagggggggia", "...acdaaaagggggggiia",
        "...ada...aggaagaagia", "...aa....aggaagaagia", ".........agggggggiia", ".........aiiiiiiiiia",
        "..........aaaaaggiaa", "...............agia.", "................aia.", ".................a..",
    ), {
        "a": (38, 31, 44), "b": (255, 253, 229), "c": (255, 242, 210), "d": (235, 213, 175),
        "g": (255, 182, 45), "i": (237, 132, 28),
    }))


def right_click():
    """The mouse of the movement tutorial without its arrows, the right button lit."""
    save("gui/sprites/toast/right_click", grid((
        "......aaaaaaaa......", ".....abccaaggga.....", "....abcddaagggia....", "....acdddaaggggia...",
        "...acdddaddagggia...", "...acdddadeagggia...", "...acdddadeagggia...", "...acdddadeaggiia...",
        "...acdddheeagiiia...", "...aedddaaaaiiiia...", "....aaaajjjjaaaa....", "...aacccjjjjcceaa...",
        "....acddddddedha....", "....acdeddddddha....", "....acdddcdddeha....", "....aedddddddeha....",
        ".....aeddddddha.....", "......aeehhhha......", ".......aaaaaa.......", "....................",
    ), {
        "a": (38, 31, 44), "b": (255, 253, 229), "c": (255, 242, 210), "d": (235, 213, 175), "e": (208, 174, 137),
        "g": (255, 182, 45), "h": (173, 137, 111), "i": (237, 132, 28), "j": (116, 83, 77),
    }))


# --- blocks ------------------------------------------------------------------

def blocks(archive):
    with archive.open("assets/minecraft/textures/block/pitcher_crop_top.png") as file:
        top = Image.open(file).convert("RGBA")
    # The underside: the shell colors of the top around a root plate.
    shell = sorted({c for _, c in top.getcolors() if c[3] == 255 and c[0] > c[1] > c[2]}, key=sum)
    rng = random.Random("pitcher")
    image = Image.new("RGBA", top.size)
    for y in range(16):
        for x in range(16):
            if top.getpixel((x, y))[3]:
                ring = max(abs(x - 7.5), abs(y - 7.5))
                index = min(len(shell) - 1, max(0, round(len(shell) * (0.05 + 0.1 * (5 - ring))) + rng.choice((0, 0, 1))))
                image.putpixel((x, y), shell[index])
    for x, y in ((7, 7), (8, 8), (7, 8), (8, 7), (6, 9), (9, 6), (5, 10), (10, 10), (9, 9), (6, 6), (5, 5), (10, 5)):
        image.putpixel((x, y), (112, 72, 50, 255) if (x + y) % 3 else (146, 100, 70, 255))
    save("block/pitcher_crop_bottom", image)

    string = ((206, 200, 190), (184, 176, 166), (222, 218, 210), (160, 152, 144))
    image = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            image.putpixel((x, y), string[(x // 2 + y + (x + y) // 5) % 4] + (255,))
    save("block/tripwire", image)

    for name, a, b in (("block/debug", (64, 122, 132), (226, 214, 180)), ("block/debug2", (150, 74, 60), (226, 214, 180))):
        image = Image.new("RGBA", (16, 16), a + (255,))
        draw = ImageDraw.Draw(image)
        draw.polygon(((0, 0), (15, 0), (0, 15)), mix(a, b, 0.2))
        draw.rectangle((0, 0, 15, 15), None, mix(a, (20, 18, 18), 0.6))
        # An arrow to the top left corner shows the orientation.
        draw.line((3, 3, 11, 11), b)
        draw.line((3, 3, 8, 3), b)
        draw.line((3, 3, 3, 8), b)
        draw.rectangle((12, 12, 13, 13), b)
        save(name, image)


def grass_colormap():
    """Temperature falls to the right, humidity falls downwards; dry and hot is straw, wet and hot is deep green."""
    hot_dry, hot_wet, cold = (186, 178, 92), (72, 178, 66), (124, 172, 142)
    image = Image.new("RGB", (256, 256))
    for y in range(256):
        for x in range(256):
            temperature = 1 - x / 255
            humidity = 1 - y / 255
            wet = min(1, humidity / temperature) if temperature > 0 else 1
            image.putpixel((x, y), mix(cold, mix(hot_dry, hot_wet, wet), temperature ** 0.8))
    save("colormap/grass", image)


# --- effects -----------------------------------------------------------------

def effects():
    # A 4 by 4 threshold tile, thresholds spread so that neighbors differ by at least five steps.
    order = (3, 12, 6, 9, 10, 5, 15, 0, 7, 8, 2, 13, 14, 1, 11, 4)
    image = Image.new("RGB", (4, 4))
    for i, value in enumerate(order):
        image.putpixel((i % 4, i // 4), (value * 16 + 8,) * 3)
    save("effect/dither", image)

    image = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            # Two crossing diagonal bands that wrap at 16.
            level = max(1 - abs((x + y) % 16 - 7.5) / 4, 0.55 - abs((x - y) % 16 - 7.5) / 5, 0)
            tone = 170 + round(85 * level)
            image.putpixel((x, y), (tone, tone, tone, 60 + round(180 * level)))
    save("misc/forcefield", image)

    image = Image.new("RGBA", (16, 16))
    for y in range(16):
        for x in range(16):
            distance = math.hypot(x - 7.5, y - 7.5) / 7.4
            alpha = max(0, 1 - distance ** 2.4)
            image.putpixel((x, y), (0, 0, 0, round(alpha * 165)) if alpha else (0, 0, 0, 0))
    save("misc/shadow", image)
    meta = {"texture": {"clamp": True}}
    (TEXTURES / "misc" / "shadow.png.mcmeta").write_text(json.dumps(meta, indent=2) + "\n")


def snow():
    """64 by 256, wraps on both axes: single flakes, clumps and a few small crystals."""
    rng = random.Random("snow")
    image = Image.new("RGBA", (64, 256))
    shapes = (
        ("a",), ("ab",), ("a", "b"), ("ab", "bc"), (".b.", "bab", ".b."), ("b.b", ".a.", "b.b"),
    )
    tones = {"a": (250, 252, 254, 235), "b": (226, 234, 242, 185), "c": (208, 218, 230, 130)}
    for _ in range(130):
        shape = rng.choices(shapes, (9, 5, 5, 4, 2, 1))[0]
        x, y, far = rng.randrange(64), rng.randrange(256), rng.random() < 0.4
        for j, row in enumerate(shape):
            for i, key in enumerate(row):
                if key != ".":
                    r, g, b, a = tones[key]
                    image.putpixel(((x + i) % 64, (y + j) % 256), (r, g, b, a * 5 // 9 if far else a))
    save("environment/snow", image)


# --- trims -------------------------------------------------------------------

# The keys of the item trim palette, light to dark, as in Pixel Perfection's chestplate and leggings trims.
KEYS = {str(i): (value,) * 3 for i, value in enumerate((224, 192, 160, 128, 96, 64))}


def item_trims():
    save("trims/items/helmet_trim", grid((
        "................", "................", ".......11.......", ".......02.......", "......1023......",
        ".......23.......", "................", "....1......3....", "....12....34....", "................",
        "................", "................", "................", "................", "................", "................",
    ), KEYS))
    save("trims/items/boots_trim", grid((
        "................", "................", "................", "................", "................",
        "...01......12...", "...23......34...", "................", "................", "................",
        "..12........23..", ".23..........34.", "................", "................", "................", "................",
    ), KEYS))


def main():
    pixel_perfection, _ = generate_pack.sources()
    with zipfile.ZipFile(pixel_perfection) as pp:
        checkboxes(pp)
        blocks(pp)
    advancement_window()
    backgrounds()
    realms()
    isles()
    presets()
    unknown_icons()
    right_click()
    social_interactions()
    grass_colormap()
    effects()
    snow()
    item_trims()


if __name__ == "__main__":
    main()
