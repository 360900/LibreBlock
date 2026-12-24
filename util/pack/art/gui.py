#!/usr/bin/env python3
"""Draw LibreBlock's own GUI textures and their metadata."""
import argparse
import json
import math
import pathlib

from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parents[3]
TEX = ROOT / "pack" / "assets" / "minecraft" / "textures"

INK = (45, 34, 32, 255)
DARK = (60, 59, 59, 255)
PANEL = (94, 89, 87, 255)
PANEL2 = (89, 78, 71, 255)
MID = (109, 110, 106, 255)
LIGHT = (119, 116, 115, 255)
PALE = (142, 140, 136, 255)
CREAM = (235, 210, 179, 255)
CREAM2 = (223, 192, 162, 255)
NAVY = (32, 34, 46, 255)
NAVY2 = (40, 39, 54, 255)
PAPER_LIGHT = (246, 228, 203, 255)
PAPER_DARK = (188, 148, 116, 255)
GOLD = dict(
    ink=INK,
    light=(234, 193, 98, 255),
    mid=(212, 167, 53, 255),
    dark=(150, 100, 36, 255),
    deep=(135, 86, 18, 255),
)
DIM = dict(
    ink=INK,
    light=(186, 140, 42, 255),
    mid=(150, 100, 36, 255),
    dark=(135, 86, 18, 255),
    deep=(107, 68, 14, 255),
)
BONE = dict(
    ink=INK,
    light=(229, 228, 224, 255),
    mid=(175, 172, 165, 255),
    dark=(117, 109, 103, 255),
    deep=(84, 81, 79, 255),
)
BAYER = ((0, 8, 2, 10), (12, 4, 14, 6), (3, 11, 1, 9), (15, 7, 13, 5))


def new(w, h):
    return Image.new("RGBA", (w, h), (0, 0, 0, 0))


def px(im, x, y, color):
    if 0 <= x < im.width and 0 <= y < im.height:
        im.putpixel((x, y), color)


def rect(im, x0, y0, x1, y1, color):
    for y in range(y0, y1):
        for x in range(x0, x1):
            px(im, x, y, color)


def line(im, x0, y0, x1, y1, color):
    dx = abs(x1 - x0)
    dy = -abs(y1 - y0)
    sx = 1 if x0 < x1 else -1
    sy = 1 if y0 < y1 else -1
    err = dx + dy
    while True:
        px(im, x0, y0, color)
        if x0 == x1 and y0 == y1:
            return
        e2 = 2 * err
        if e2 >= dy:
            err += dy
            x0 += sx
        if e2 <= dx:
            err += dx
            y0 += sy


def mix(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(4))


def save(im, rel):
    path = TEX / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path, optimize=True)


def metadata(rel, data):
    path = TEX / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2, sort_keys=True) + "\n")


def scaling(rel, w, h, border):
    metadata(rel, {"gui": {"scaling": {"type": "nine_slice", "width": w, "height": h, "border": border}}})


def button(colors, fill=(0, 0, 0, 0)):
    im = new(200, 20)
    ink, light, mid, dark, deep = (colors[k] for k in ("ink", "light", "mid", "dark", "deep"))
    for x in range(200):
        px(im, x, 0, ink)
        px(im, x, 19, ink)
    for y in range(20):
        px(im, 0, y, ink)
        px(im, 199, y, ink)
    for x in range(1, 199):
        px(im, x, 1, light)
        px(im, x, 2, mid)
        px(im, x, 17, mid)
        px(im, x, 18, dark)
    for x in range(3, 197):
        px(im, x, 3, ink)
        px(im, x, 16, ink)
    for x in (1, 198):
        px(im, x, 2, light)
        px(im, x, 3, light)
        px(im, x, 16, light)
    for y in range(4, 16):
        px(im, 1, y, light if (y // 2) % 2 else dark)
        px(im, 2, y, mid)
        px(im, 197, y, mid)
        px(im, 198, y, deep if (y // 2) % 2 else light)
        for x in range(3, 197):
            px(im, x, y, fill)
    for x in (19, 180):
        for y in (1, 2, 17, 18):
            px(im, x, y, deep)
    for x in (4, 5, 194, 195):
        px(im, x, 1, light)
    return im


def text_field():
    im = new(200, 20)
    for y in range(20):
        for x in range(200):
            px(im, x, y, NAVY if (x + y) % 2 else NAVY2)
    edge, shade, deep = (201, 188, 185, 255), (186, 171, 165, 255), (112, 108, 102, 255)
    for x in range(200):
        px(im, x, 0, edge if x % 7 else shade)
        px(im, x, 1, shade)
        px(im, x, 18, (135, 128, 124, 255) if x % 5 else (165, 151, 144, 255))
        px(im, x, 19, deep if x % 4 else (107, 97, 97, 255))
    for y in range(20):
        px(im, 0, y, edge if y % 5 else shade)
        px(im, 1, y, shade)
        px(im, 198, y, (135, 128, 124, 255) if y % 4 else (112, 108, 102, 255))
        px(im, 199, y, deep)
    for x in range(2, 198):
        px(im, x, 2, NAVY)
        px(im, x, 3, NAVY2)
        px(im, x, 16, NAVY)
        px(im, x, 17, NAVY2)
    return im


def friends_background(light):
    if light:
        edge, pale, mid, shade, fill, deep = (
            (178, 174, 166, 255),
            (196, 191, 181, 255),
            (168, 163, 154, 255),
            (126, 121, 115, 255),
            (142, 140, 136, 255),
            (100, 95, 90, 255),
        )
    else:
        edge, pale, mid, shade, fill, deep = LIGHT, PALE, MID, PANEL2, PANEL, DARK
    im = new(236, 34)
    for y in range(34):
        for x in range(236):
            px(im, x, y, fill)
    for x in range(236):
        px(im, x, 0, pale)
        px(im, x, 1, pale)
        px(im, x, 2, fill)
        px(im, x, 3, mid)
        px(im, x, 30, pale)
        px(im, x, 31, pale)
        px(im, x, 32, fill)
        px(im, x, 33, mid)
    for y in range(34):
        px(im, 0, y, edge)
        px(im, 1, y, pale if y in (0, 1, 30, 31) else fill)
        px(im, 234, y, pale if y in (0, 1, 30, 31) else fill)
        px(im, 235, y, edge)
    for x in range(2, 234):
        px(im, x, 4, shade)
        px(im, x, 29, shade)
    for y in range(5, 29):
        px(im, 2, y, shade)
        px(im, 233, y, deep)
    return im


def loom_error():
    im = new(28, 21)
    rect(im, 0, 0, 28, 21, PANEL)
    for x in range(28):
        px(im, x, 0, INK)
        px(im, x, 20, PANEL2)
        px(im, x, 19, DARK)
    for y in range(21):
        px(im, 0, y, INK)
        px(im, 27, y, PANEL2)
        px(im, 26, y, DARK)
    for x in range(1, 27):
        px(im, x, 1, PALE)
    for y in range(1, 20):
        px(im, 1, y, PALE)
    for x in range(3, 25):
        px(im, x, 3, PANEL2)
        px(im, x, 17, PANEL2)
    red, red_d, red_l = (161, 76, 60, 255), (112, 48, 42, 255), (198, 113, 88, 255)
    for i in range(9):
        for t in range(2):
            px(im, 8 + i + t, 6 + i, INK)
            px(im, 19 - i - t, 6 + i, INK)
    for i in range(9):
        px(im, 9 + i, 7 + i, red)
        px(im, 10 + i, 8 + i, red_l if i < 3 else red)
        px(im, 18 - i, 7 + i, red)
        px(im, 17 - i, 8 + i, red_l if i < 3 else red)
    for i in range(7):
        px(im, 12 + i, 13, red_d)
    return im


def checkmark():
    im = new(9, 8)
    points = ((1, 4), (2, 5), (3, 6), (4, 5), (5, 4), (6, 3), (7, 2))
    for x, y in points:
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                if abs(dx) + abs(dy) <= 1:
                    px(im, x + dx, y + dy, INK)
    for x, y in points:
        px(im, x, y, CREAM)
        px(im, x, y - 1, (247, 232, 204, 255))
    for x, y in ((1, 4), (2, 5), (3, 6), (4, 5), (5, 4), (6, 3)):
        px(im, x, y, CREAM)
    return im


def music_frame(offset):
    im = new(16, 16)
    ink, gold, light = INK, (212, 167, 53, 255), (247, 232, 204, 255)
    # left note
    for x, y in ((3, 11), (4, 11), (5, 12), (4, 12)):
        px(im, x, y + offset, ink)
    for x, y in ((3, 12), (4, 13), (5, 12), (4, 11)):
        px(im, x, y + offset, gold)
    line(im, 6, 5 + offset, 6, 12 + offset, ink)
    px(im, 5, 4 + offset, ink)
    # right note
    for x, y in ((9, 8), (10, 8), (11, 9), (10, 9)):
        px(im, x, y + offset, ink)
    for x, y in ((9, 9), (10, 10), (11, 9), (10, 8)):
        px(im, x, y + offset, gold)
    line(im, 12, 3 + offset, 12, 9 + offset, ink)
    line(im, 6, 4 + offset, 12, 2 + offset, ink)
    line(im, 6, 5 + offset, 12, 3 + offset, ink)
    for x in range(6, 13):
        px(im, x, 4 + offset - (x - 6) * 2 // 6, light)
    px(im, 7, 3 + offset, light)
    px(im, 2, 9 + offset, (186, 140, 42, 255))
    px(im, 13, 7 + offset, (186, 140, 42, 255))
    return im


def music_notes():
    offsets = (0, -1, -1, 0, 1, 1, 0, -1)
    strip = new(16, 16 * len(offsets))
    for i, offset in enumerate(offsets):
        strip.paste(music_frame(offset), (0, i * 16))
    return strip


def loading():
    strip = new(5, 6)
    for frame in range(3):
        for dot in range(3):
            x = dot * 2
            color = CREAM if dot == frame else (135, 86, 18, 255)
            px(strip, x, frame * 2, color)
            px(strip, x, frame * 2 + 1, color if dot == frame else (77, 65, 58, 255))
    return strip


def light(level):
    im = new(16, 16)
    t = level / 15
    body = mix((58, 52, 48, 255), (150, 120, 76, 255), t)
    glow = mix((120, 86, 42, 255), (255, 247, 218, 255), t)
    halo = mix((150, 100, 36, 255), (247, 232, 204, 255), t)
    # body
    for y in range(2, 12):
        for x in range(3, 13):
            if (x in (3, 12) and y in (2, 11)):
                continue
            px(im, x, y, body)
    for x in range(4, 12):
        px(im, x, 1, INK)
        px(im, x, 12, INK)
    for y in range(2, 12):
        px(im, 2, y, INK)
        px(im, 13, y, INK)
    for x in range(4, 12):
        px(im, x, 2, PALE if level > 7 else PANEL2)
    for y in range(3, 11):
        px(im, 3, y, PALE if level > 7 else PANEL2)
        px(im, 12, y, DARK)
    # core
    core = mix((94, 89, 87, 255), glow, t)
    for y in range(4, 10):
        for x in range(5, 11):
            if abs(x - 7.5) + abs(y - 6.5) < 4.1:
                px(im, x, y, core)
    shine = mix((94, 89, 87, 255), (255, 247, 218, 255), t)
    for x, y in ((7, 5), (8, 5), (7, 6), (8, 6)):
        px(im, x, y, shine)
    # rays
    rays = 0 if level == 0 else 1 + level // 2
    directions = ((0, -1), (1, -1), (1, 0), (1, 1), (0, 1), (-1, 1), (-1, 0), (-1, -1))
    for i, (dx, dy) in enumerate(directions):
        if i * 2 >= rays:
            continue
        length = 1 + (level - 1) // 8
        for step in range(1, length + 1):
            x = 8 + dx * (5 + step)
            y = 6 + dy * (5 + step)
            px(im, x, y, halo if step == 1 else (186, 140, 42, 255))
    # 4-bit level pips
    for bit in range(4):
        x = 3 + bit * 3
        on = level & (1 << bit)
        col = halo if on else (60, 59, 59, 255)
        px(im, x, 14, col)
        px(im, x + 1, 14, col)
        px(im, x, 15, (77, 65, 58, 255))
        px(im, x + 1, 15, (77, 65, 58, 255))
    return im


def vignette(strong=False):
    """The screen is multiplied by one minus this colour: black leaves it alone, and alpha plays no part."""
    im = new(256, 256)
    for y in range(256):
        for x in range(256):
            dx = (x - 127.5) / 127.5
            dy = (y - 127.5) / 127.5
            d = math.sqrt(dx * dx + dy * dy) / math.sqrt(2)
            t = max(0.0, min(1.0, (d - 0.36) / 0.64))
            t = t * t * (3 - 2 * t)
            level = max((255 if strong else 235) * t, 24 if strong else 0)
            if level:
                level += (BAYER[y % 4][x % 4] - 7) / 4
            level = max(0, min(255, round(level)))
            px(im, x, y, (level, level, level, 255))
    return im


def nausea():
    im = new(256, 256)
    for y in range(256):
        for x in range(256):
            wave = math.sin(y * 0.16 + math.sin(x * 0.055) * 2.2)
            wave += math.sin(y * 0.071 - x * 0.031 + 1.7) * 0.5
            dx = (x - 127.5) / 127.5
            dy = (y - 127.5) / 127.5
            edge = min(1.0, (dx * dx + dy * dy) / 1.7)
            alpha = int(max(0, wave) * 20 + edge * 48 + 8)
            alpha += BAYER[y % 4][x % 4] - 7
            px(im, x, y, (72, 99, 65, max(0, min(150, alpha))))
    return im


def panorama_overlay():
    im = new(16, 128)
    for y in range(128):
        t = y / 127
        alpha = 70 + 55 * (1 - math.sin(t * math.pi)) + 45 * t
        for x in range(16):
            px(im, x, y, (14, 13, 17, int(max(0, min(180, alpha)))))
    return im


def scroller_background():
    im = new(8, 48)
    for y in range(48):
        px(im, 0, y, INK)
        px(im, 7, y, INK)
        px(im, 1, y, PANEL2)
        px(im, 6, y, LIGHT if y in (0, 1, 46, 47) else MID)
        for x in range(2, 6):
            px(im, x, y, (73, 67, 64, 255) if 2 <= y < 46 else (77, 65, 58, 255))
    for x in range(2, 6):
        px(im, x, 0, DARK)
        px(im, x, 47, PALE)
    return im


def sky(im, top, bottom, horizon):
    d = ImageDraw.Draw(im)
    for y in range(im.height):
        d.line([(0, y), (im.width, y)], fill=mix(top, bottom, min(1, y / max(1, horizon - 1))))


def sun(d, cx, cy, radius, color, halo=None):
    if halo:
        d.ellipse([cx - radius - 3, cy - radius - 3, cx + radius + 3, cy + radius + 3], fill=halo)
    d.ellipse([cx - radius, cy - radius, cx + radius, cy + radius], fill=color)
    d.ellipse([cx - radius + 2, cy - radius + 2, cx + radius - 3, cy + radius - 3], fill=mix(color, (255, 255, 255, 255), 0.22))


def cloud(d, x, y, s=1.0, color=(196, 193, 184, 255)):
    shade = (168, 166, 160, 255)
    boxes = ((0, 3, 16, 7), (3, 1, 9, 4), (9, 2, 14, 5))
    for x0, y0, x1, y1 in boxes:
        d.rectangle([x + x0 * s, y + y0 * s, x + x1 * s, y + y1 * s], fill=color)
    d.rectangle([x + 1 * s, y + 6 * s, x + 15 * s, y + 7 * s], fill=shade)


def mountain(d, points, color):
    d.polygon(points, fill=color, outline=INK)
    x0 = min(p[0] for p in points)
    x1 = max(p[0] for p in points)
    ybase = max(p[1] for p in points)
    d.polygon([(x0, ybase), ((x0 + x1) // 2, ybase - 8), (x1, ybase)], fill=mix(color, (255, 255, 255, 255), 0.12))


def hill(d, y, color, amp=5):
    points = [(0, 128), (0, y)]
    for x in range(0, 129, 16):
        points.append((x, y + (amp if (x // 16) % 2 else -amp)))
    points.append((128, 128))
    d.polygon(points, fill=color)


def tree(d, x, ground, height=24, leaf=(111, 132, 92, 255), leaf2=(139, 156, 110, 255)):
    trunk = (97, 69, 50, 255)
    d.rectangle([x - 2, ground - height // 2, x + 2, ground], fill=trunk, outline=INK)
    d.rectangle([x - 1, ground - height // 2, x, ground], fill=(126, 96, 72, 255))
    r = height // 3
    d.ellipse([x - r, ground - height, x + r, ground - height + 2 * r], fill=leaf, outline=INK)
    d.ellipse([x - r - 4, ground - height + 6, x + r - 2, ground - height + 2 * r + 3], fill=leaf, outline=INK)
    d.ellipse([x - r + 2, ground - height + 4, x + r + 5, ground - height + 2 * r + 2], fill=leaf2, outline=INK)


def house(d, x, ground, w=26, h=18, roof=(150, 84, 66, 255)):
    wall = (223, 192, 162, 255)
    d.rectangle([x, ground - h, x + w, ground], fill=wall, outline=INK)
    d.polygon([(x - 4, ground - h), (x + w // 2, ground - h - 12), (x + w + 4, ground - h)], fill=roof, outline=INK)
    d.rectangle([x + w // 2 - 3, ground - 11, x + w // 2 + 3, ground], fill=(86, 63, 44, 255), outline=INK)
    d.rectangle([x + 4, ground - h + 4, x + 9, ground - h + 9], fill=(112, 150, 160, 255), outline=INK)
    d.rectangle([x + w - 9, ground - h + 4, x + w - 4, ground - h + 9], fill=(112, 150, 160, 255), outline=INK)
    d.rectangle([x + w - 7, ground - h - 14, x + w - 5, ground - h - 9], fill=(126, 96, 72, 255), outline=INK)


def castle(d, x, ground):
    stone = (137, 137, 133, 255)
    stone2 = (116, 116, 112, 255)
    d.rectangle([x, ground - 24, x + 34, ground], fill=stone, outline=INK)
    d.rectangle([x + 2, ground - 22, x + 32, ground - 18], fill=stone2)
    for i in range(5):
        d.rectangle([x + 2 + i * 7, ground - 28, x + 6 + i * 7, ground - 24], fill=stone, outline=INK)
    for tx in (x - 5, x + 30):
        d.rectangle([tx, ground - 40, tx + 10, ground], fill=stone, outline=INK)
        for i in range(2):
            d.rectangle([tx + i * 6, ground - 44, tx + 4 + i * 6, ground - 40], fill=stone, outline=INK)
        d.polygon([(tx + 5, ground - 44), (tx + 5, ground - 55), (tx + 13, ground - 50)], fill=(150, 84, 66, 255), outline=INK)
    d.rectangle([x + 13, ground - 12, x + 21, ground], fill=(58, 55, 54, 255), outline=INK)
    d.rectangle([x + 16, ground - 18, x + 18, ground - 12], fill=(77, 65, 58, 255))


def waterfall(d, x, top, bottom, width=10):
    d.rectangle([x, top, x + width, bottom], fill=(124, 150, 160, 255))
    for i in range(2, width, 3):
        for offset, color in ((0, (168, 185, 190, 255)), (1, (87, 113, 126, 255))):
            points = []
            for y in range(top, bottom + 1, 3):
                points.append((x + i + offset + round(1.6 * math.sin(y * 0.33 + i)), y))
            d.line(points, fill=color)


def scene_adventure():
    im = new(128, 128)
    d = ImageDraw.Draw(im)
    sky(im, (76, 91, 118, 255), (214, 178, 145, 255), 78)
    sun(d, 30, 38, 7, (240, 216, 176, 255), (224, 190, 150, 255))
    cloud(d, 78, 24, 0.8)
    cloud(d, 14, 20, 0.6)
    d.rectangle([0, 78, 128, 128], fill=(82, 101, 70, 255))
    mountain(d, [(0, 78), (22, 44), (44, 78)], (85, 92, 104, 255))
    mountain(d, [(26, 78), (58, 38), (90, 78)], (96, 104, 113, 255))
    mountain(d, [(74, 78), (102, 50), (128, 78)], (86, 94, 105, 255))
    hill(d, 84, (100, 118, 86, 255), 3)
    hill(d, 96, (82, 101, 70, 255), 4)
    castle(d, 78, 94)
    d.polygon([(57, 128), (68, 128), (78, 98), (84, 96), (88, 100), (76, 128)], fill=(151, 124, 95, 255))
    d.line([(58, 122), (67, 122)], fill=(126, 96, 72, 255))
    tree(d, 20, 112, 30, (92, 116, 76, 255), (122, 144, 96, 255))
    tree(d, 38, 118, 22, (100, 124, 82, 255), (132, 151, 104, 255))
    return im.resize((256, 256), Image.NEAREST)


def scene_experience():
    im = new(128, 128)
    d = ImageDraw.Draw(im)
    sky(im, (78, 110, 114, 255), (198, 204, 176, 255), 80)
    sun(d, 96, 32, 6, (240, 226, 178, 255))
    cloud(d, 18, 26, 0.7)
    d.rectangle([0, 80, 128, 128], fill=(88, 109, 74, 255))
    mountain(d, [(0, 80), (30, 50), (60, 80)], (96, 112, 102, 255))
    mountain(d, [(56, 80), (90, 42), (128, 80)], (110, 124, 108, 255))
    hill(d, 84, (112, 134, 92, 255), 4)
    hill(d, 102, (88, 109, 74, 255), 3)
    # glow
    for r in range(27, 9, -3):
        t = 1 - (r - 10) / 18
        d.ellipse([64 - r, 58 - r, 64 + r, 58 + r], fill=mix((150, 154, 116, 255), (247, 232, 204, 255), 0.25 + 0.65 * t))
    d.ellipse([55, 49, 73, 67], fill=(247, 232, 204, 255), outline=INK)
    d.ellipse([59, 53, 69, 63], fill=(234, 193, 98, 255))
    for dx, dy in ((0, -1), (1, 0), (0, 1), (-1, 0)):
        d.line([(64 + dx * 12, 58 + dy * 12), (64 + dx * 20, 58 + dy * 20)], fill=(234, 193, 98, 255))
    d.polygon([(48, 104), (80, 104), (74, 94), (54, 94)], fill=(137, 137, 133, 255), outline=INK)
    d.rectangle([55, 98, 73, 101], fill=(116, 116, 112, 255))
    tree(d, 18, 116, 24, (96, 122, 78, 255), (128, 150, 100, 255))
    tree(d, 110, 116, 22, (96, 122, 78, 255), (128, 150, 100, 255))
    return im.resize((256, 256), Image.NEAREST)


def scene_inspiration():
    im = new(128, 128)
    d = ImageDraw.Draw(im)
    sky(im, (102, 103, 136, 255), (231, 178, 132, 255), 72)
    sun(d, 94, 34, 8, (247, 225, 180, 255), (238, 194, 150, 255))
    cloud(d, 42, 20, 0.7, (218, 202, 190, 255))
    d.rectangle([0, 72, 128, 128], fill=(87, 113, 126, 255))
    mountain(d, [(40, 76), (78, 40), (116, 76)], (104, 100, 112, 255))
    mountain(d, [(86, 78), (110, 54), (128, 78)], (90, 88, 102, 255))
    # cliff
    d.polygon([(0, 60), (24, 58), (50, 72), (52, 128), (0, 128)], fill=(126, 116, 106, 255), outline=INK)
    d.polygon([(0, 60), (24, 58), (34, 63), (8, 66)], fill=(111, 132, 92, 255))
    d.line([(12, 70), (18, 90), (14, 108)], fill=(100, 88, 78, 255))
    waterfall(d, 30, 64, 104, 12)
    # lake
    d.rectangle([0, 102, 128, 128], fill=(87, 113, 126, 255))
    for y in (108, 116, 122):
        d.line([(4, y), (124, y)], fill=(124, 150, 160, 255))
        d.line([(16, y + 3), (110, y + 3)], fill=(70, 96, 108, 255))
    d.polygon([(0, 102), (18, 98), (38, 104), (60, 100), (92, 106), (128, 102), (128, 128), (0, 128)], fill=(94, 118, 130, 255))
    # birch
    d.rectangle([16, 36, 20, 62], fill=(226, 220, 204, 255), outline=INK)
    for y in (42, 50, 57):
        d.line([(17, y), (20, y)], fill=(86, 80, 72, 255))
    d.ellipse([5, 20, 31, 42], fill=(139, 156, 110, 255), outline=INK)
    d.ellipse([9, 16, 27, 32], fill=(160, 174, 124, 255), outline=INK)
    # flowers
    for x, y in ((8, 88), (15, 92), (42, 114), (50, 118), (108, 96)):
        d.rectangle([x, y, x, y + 3], fill=(82, 101, 70, 255))
        d.rectangle([x - 1, y - 2, x + 1, y], fill=(226, 170, 150, 255))
    return im.resize((256, 256), Image.NEAREST)


def scene_new_world():
    im = new(128, 128)
    d = ImageDraw.Draw(im)
    sky(im, (128, 161, 184, 255), (207, 212, 192, 255), 80)
    sun(d, 28, 28, 7, (247, 234, 200, 255), (234, 214, 178, 255))
    cloud(d, 72, 26, 0.8)
    cloud(d, 108, 18, 0.6)
    d.rectangle([0, 80, 128, 128], fill=(96, 120, 78, 255))
    mountain(d, [(0, 80), (32, 48), (64, 80)], (126, 136, 134, 255))
    mountain(d, [(48, 80), (86, 42), (128, 80)], (112, 126, 126, 255))
    hill(d, 86, (126, 148, 100, 255), 3)
    hill(d, 104, (96, 120, 78, 255), 4)
    tree(d, 82, 118, 44, (104, 130, 84, 255), (144, 164, 112, 255))
    d.polygon([(20, 128), (34, 128), (68, 104), (74, 104), (54, 128)], fill=(171, 143, 108, 255))
    for x, y in ((14, 106), (24, 114), (44, 118), (102, 112), (112, 120), (58, 98)):
        d.rectangle([x, y, x, y + 3], fill=(82, 101, 70, 255))
        d.rectangle([x - 1, y - 2, x + 1, y], fill=(226, 196, 120, 255))
    return im.resize((256, 256), Image.NEAREST)


def scene_private_server():
    im = new(128, 128)
    d = ImageDraw.Draw(im)
    sky(im, (112, 151, 180, 255), (190, 209, 206, 255), 74)
    sun(d, 100, 26, 6, (247, 234, 200, 255))
    cloud(d, 16, 22, 0.7)
    cloud(d, 62, 14, 0.5)
    # sea
    d.rectangle([0, 72, 128, 128], fill=(87, 113, 126, 255))
    for y in (81, 93, 105, 118):
        d.line([(0, y), (128, y)], fill=(124, 150, 160, 255))
        d.line([(0, y + 4), (128, y + 4)], fill=(70, 96, 108, 255))
    # island
    d.ellipse([22, 78, 106, 112], fill=(214, 190, 146, 255), outline=INK)
    d.ellipse([30, 76, 98, 98], fill=(111, 132, 92, 255), outline=INK)
    house(d, 46, 84, 32, 20)
    tree(d, 88, 88, 20, (104, 130, 84, 255), (140, 160, 108, 255))
    # dock
    d.rectangle([78, 96, 120, 100], fill=(126, 96, 72, 255), outline=INK)
    for x in (82, 94, 106, 118):
        d.rectangle([x, 100, x + 2, 106], fill=(97, 69, 50, 255))
    # boat
    d.polygon([(102, 110), (120, 110), (116, 116), (106, 116)], fill=(150, 100, 36, 255), outline=INK)
    d.line([(111, 104), (111, 110)], fill=(86, 63, 44, 255))
    d.polygon([(111, 104), (118, 107), (111, 109)], fill=CREAM, outline=INK)
    return im.resize((256, 256), Image.NEAREST)


def scene_survival_spawn():
    im = new(128, 128)
    d = ImageDraw.Draw(im)
    sky(im, (132, 166, 184, 255), (222, 214, 184, 255), 76)
    sun(d, 38, 24, 6, (247, 234, 200, 255))
    cloud(d, 78, 18, 0.7)
    d.rectangle([0, 76, 128, 128], fill=(214, 190, 146, 255))
    # sea on the right
    d.rectangle([88, 70, 128, 128], fill=(87, 113, 126, 255))
    for y in (78, 88, 101, 116):
        d.line([(88, y), (128, y)], fill=(124, 150, 160, 255))
    # beach
    d.polygon([(0, 76), (88, 72), (128, 86), (128, 128), (0, 128)], fill=(214, 190, 146, 255))
    d.polygon([(0, 76), (88, 72), (88, 78), (0, 84)], fill=(190, 166, 124, 255))
    d.polygon([(0, 86), (56, 82), (88, 88), (128, 102), (128, 112), (72, 100), (0, 104)], fill=(126, 148, 102, 255))
    # tent
    d.polygon([(34, 108), (50, 88), (68, 108)], fill=(160, 126, 96, 255), outline=INK)
    d.polygon([(50, 88), (58, 108), (68, 108)], fill=(135, 102, 78, 255), outline=INK)
    d.line([(50, 88), (50, 108)], fill=(86, 63, 44, 255))
    # campfire
    d.rectangle([74, 108, 88, 112], fill=(97, 69, 50, 255), outline=INK)
    d.polygon([(76, 108), (81, 96), (86, 108)], fill=(212, 167, 53, 255), outline=INK)
    d.polygon([(79, 108), (82, 101), (84, 108)], fill=(247, 232, 204, 255))
    tree(d, 20, 100, 28, (96, 122, 78, 255), (132, 151, 104, 255))
    tree(d, 108, 90, 20, (104, 130, 84, 255), (140, 160, 108, 255))
    return im.resize((256, 256), Image.NEAREST)


def scene_upload():
    im = new(128, 128)
    d = ImageDraw.Draw(im)
    sky(im, (102, 142, 176, 255), (188, 209, 209, 255), 84)
    cloud(d, 16, 18, 0.8)
    cloud(d, 82, 28, 0.7)
    cloud(d, 44, 8, 0.5)
    # floating island
    d.polygon([(30, 82), (98, 82), (90, 94), (82, 100), (72, 110), (58, 104), (50, 94), (38, 90)], fill=(126, 96, 72, 255), outline=INK)
    d.polygon([(28, 80), (56, 76), (84, 80), (100, 84), (98, 88), (60, 92), (30, 88)], fill=(111, 132, 92, 255), outline=INK)
    d.polygon([(42, 94), (58, 100), (54, 108), (44, 102)], fill=(116, 116, 112, 255), outline=INK)
    house(d, 46, 80, 24, 16)
    tree(d, 84, 84, 18, (104, 130, 84, 255), (140, 160, 108, 255))
    # upload beam
    d.polygon([(58, 74), (70, 74), (66, 16), (62, 16)], fill=(211, 216, 201, 255))
    d.polygon([(65, 26), (55, 52), (61, 52), (61, 70), (69, 70), (69, 52), (75, 52)], fill=(234, 193, 98, 255), outline=INK)
    for x, y in ((28, 56), (96, 62), (40, 42), (104, 40), (70, 12)):
        d.rectangle([x, y, x + 3, y + 3], fill=(223, 192, 162, 255), outline=INK)
    return im.resize((256, 256), Image.NEAREST)


def paper_toast():
    """The text of these toasts is dark, so their panel is paper."""
    im = new(160, 32)
    rect(im, 0, 0, 160, 32, INK)
    rect(im, 1, 1, 159, 31, PAPER_DARK)
    rect(im, 1, 1, 158, 30, PAPER_LIGHT)
    rect(im, 2, 2, 158, 30, CREAM)
    for x, y in ((0, 0), (159, 0), (0, 31), (159, 31)):
        px(im, x, y, (0, 0, 0, 0))
    return im


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=pathlib.Path, default=ROOT)
    args = parser.parse_args()
    global TEX
    TEX = args.output / "pack" / "assets" / "minecraft" / "textures"
    realms = {
        "adventure": scene_adventure,
        "experience": scene_experience,
        "inspiration": scene_inspiration,
        "new_world": scene_new_world,
        "private_server": scene_private_server,
        "survival_spawn": scene_survival_spawn,
        "upload": scene_upload,
    }
    for name, draw in realms.items():
        save(draw(), f"gui/realms/{name}.png")
    save(loom_error(), "gui/sprites/container/loom/error.png")
    save(friends_background(True), "gui/sprites/friends/background_light.png")
    for name in ("recipe", "tutorial"):
        save(paper_toast(), f"gui/sprites/toast/{name}.png")
    save(checkmark(), "gui/sprites/icon/checkmark.png")
    save(music_notes(), "gui/sprites/icon/music_notes.png")
    metadata("gui/sprites/icon/music_notes.png.mcmeta", {"animation": {"frametime": 2}})
    for name in ("back", "front"):
        im = new(25, 25)
        if name == "back":
            for y in range(4, 21):
                for x in range(4, 21):
                    px(im, x, y, (79, 67, 66, 200))
        else:
            for x in range(25):
                for y in range(25):
                    edge = min(x, y, 24 - x, 24 - y)
                    if edge == 0:
                        px(im, x, y, INK)
                    elif edge == 1:
                        px(im, x, y, GOLD["light"] if x < 12 or y < 12 else GOLD["deep"])
                    elif edge == 2:
                        px(im, x, y, GOLD["mid"] if x < 12 or y < 12 else GOLD["dark"])
        save(im, f"gui/sprites/recipe_book/slot_highlight_{name}.png")
    save(loading(), "gui/sprites/widget/loading.png")
    metadata("gui/sprites/widget/loading.png.mcmeta", {"animation": {"frametime": 2, "width": 5, "height": 2, "frames": [0, 1, 2, 1]}})
    save(text_field(), "gui/sprites/widget/preedit.png")
    scaling("gui/sprites/widget/preedit.png.mcmeta", 200, 20, {"left": 4, "top": 4, "right": 4, "bottom": 4})
    for name, colors, fill in (
        ("realms_button", GOLD, (0, 0, 0, 0)),
        ("realms_button_highlighted", BONE, (0, 0, 0, 0)),
        ("realms_button_disabled", DIM, INK),
    ):
        save(button(colors, fill), f"gui/sprites/widget/{name}.png")
        scaling(f"gui/sprites/widget/{name}.png.mcmeta", 200, 20, {"left": 20, "top": 4, "right": 20, "bottom": 4})
    save(scroller_background(), "gui/sprites/widget/scroller_background.png")
    scaling("gui/sprites/widget/scroller_background.png.mcmeta", 8, 48, {"left": 2, "top": 2, "right": 2, "bottom": 2})
    save(panorama_overlay(), "gui/title/background/panorama_overlay.png")
    for level in range(16):
        save(light(level), f"item/light_{level:02d}.png")
    save(vignette(), "misc/vignette.png")
    save(vignette(True), "misc/credits_vignette.png")
    save(nausea(), "misc/nausea.png")
    for name in ("vignette", "credits_vignette", "nausea"):
        metadata(f"misc/{name}.png.mcmeta", {"texture": {"blur": True}})


if __name__ == "__main__":
    main()
