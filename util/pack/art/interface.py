#!/usr/bin/env python3
#  LibreBlock
#  Copyright (C) 2026 LibreBlock contributors
#
#  This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
#  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
#  You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
#  This software is not affiliated with Mojang AB, the original developer of Minecraft.
#
"""Draw the interface pictures that are empty upstream or hard to read, from other pictures of the pack.

Usage: python3 util/pack/art/interface.py
"""
import functools
import io
import pathlib
import sys
import zipfile

from PIL import Image

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1]))
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import generate_pack  # noqa: E402
import redraws  # noqa: E402

SPRITES = "gui/sprites/"
INK = (45, 34, 32)
STONE = (94, 89, 87)
CREAM = (235, 210, 179)
GOLD = "gui/sprites/recipe_book/slot_highlight_front"

# Icon of an empty slot: the item whose shape it shows.
ICONS = {
    "helmet": "iron_helmet", "chestplate": "iron_chestplate", "leggings": "iron_leggings", "boots": "iron_boots",
    "sword": "iron_sword", "pickaxe": "iron_pickaxe", "axe": "iron_axe", "hoe": "iron_hoe", "shovel": "iron_shovel", "spear": "iron_spear",
    "ingot": "iron_ingot", "redstone_dust": "redstone", "quartz": "quartz", "diamond": "diamond", "emerald": "emerald",
    "lapis_lazuli": "lapis_lazuli", "amethyst_shard": "amethyst_shard", "potion": "potion", "brewing_fuel": "blaze_powder", "saddle": "saddle",
    "horse_armor": "iron_horse_armor", "nautilus_armor": "iron_nautilus_armor", "nautilus_armor_inventory": "iron_nautilus_armor",
    "dye": "red_dye", "banner_pattern": "banner_pattern_base",
    "smithing_template_armor_trim": "sentry_armor_trim_smithing_template", "smithing_template_netherite_upgrade": "netherite_upgrade_smithing_template",
}
# No flat item picture exists for these: a round-topped board with a boss, a cloth on its pole and a folded carpet with tassels.
SHAPES = {
    "shield": (
        "................", "...##########...", "...#........#...", "...#........#...", "...#........#...", "...#...##...#...", "...#..####..#...", "...#..####..#...",
        "...#...##...#...", "...#........#...", "...#........#...", "...#........#...", "....#......#....", ".....#....#.....", "......####......", "................",
    ),
    "banner": (
        "................", "...##########...", "....#......#....", "....#......#....", "....#......#....", "....#......#....", "....#......#....", "....#......#....",
        "....#......#....", "....#......#....", "....#......#....", "....#..##..#....", "....#.#..#.#....", "....##....##....", "................", "................",
    ),
    "llama_armor": (
        "................", "................", "................", "...##########...", "..#..........#..", "..#..######..#..", "..#..........#..", "..#..#.##.#..#..",
        "..#..........#..", "..#..######..#..", "..#..........#..", "..############..", "..#.#.#..#.#.#..", "..#.#.#..#.#.#..", "................", "................",
    ),
}
OLD_ARMOR = ("helmet", "chestplate", "leggings", "boots", "shield")
OLD_ITEMS = ("amethyst_shard", "axe", "diamond", "emerald", "hoe", "ingot", "lapis_lazuli", "pickaxe", "quartz", "redstone_dust", "shovel", "smithing_template_armor_trim", "smithing_template_netherite_upgrade", "sword")
HEARTS = ("", "absorbing_", "frozen_", "poisoned_", "withered_")


@functools.cache
def files():
    pixel_perfection, fidelity = generate_pack.sources()
    with zipfile.ZipFile(pixel_perfection) as pp, zipfile.ZipFile(fidelity) as fid:
        return generate_pack.collect(pp, fid)


def picture(name):
    return Image.open(io.BytesIO(files()[f"textures/{name}.png"][0])).convert("RGBA")


def upstream(name):
    """A picture this script replaces, as Pixel Perfection has it."""
    with zipfile.ZipFile(generate_pack.sources()[0]) as archive:
        return Image.open(io.BytesIO(archive.read(f"{generate_pack.PREFIX}textures/{name}.png"))).convert("RGBA")


def mix(a, b, t):
    return tuple(round(x + (y - x) * t) for x, y in zip(a, b))


def light(color):
    return 0.299 * color[0] + 0.587 * color[1] + 0.114 * color[2]


def recolored(image, change):
    """The visible pixels through change(x, y, color)."""
    return redraws.draw(image.width, image.height, lambda x, y: change(x, y, image.getpixel((x, y))) if image.getpixel((x, y))[3] else None)


def stretched(image, border, width, height):
    """A frame at another size: the corners stay, the edges and the middle repeat."""
    def source(at, size, full):
        if at < border:
            return at
        if at >= size - border:
            return full - size + at
        return border + (at - border) % (full - 2 * border)
    return redraws.draw(width, height, lambda x, y: image.getpixel((source(x, width, image.width), source(y, height, image.height))))


# --- empty slots -------------------------------------------------------------

def imprint(item):
    """A shadow in one color: a dark rim, and inside it only the darker third of the item."""
    solid = {(x, y): light(item.getpixel((x, y))) for y in range(16) for x in range(16) if item.getpixel((x, y))[3] > 127}
    inner = {spot for spot in solid if all((spot[0] + dx, spot[1] + dy) in solid for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))}
    limit = sorted(solid[spot] for spot in inner)[len(inner) // 3] if inner else 0
    return redraws.draw(16, 16, lambda x, y: None if (x, y) not in solid else (*INK, 150 if (x, y) not in inner else 95 if solid[x, y] < limit else 35))


def shape(rows):
    outside, queue = set(), [(-1, -1)]
    while queue:
        x, y = queue.pop()
        if (x, y) in outside or not (-1 <= x <= 16 and -1 <= y <= 16) or 0 <= x < 16 and 0 <= y < 16 and rows[y][x] == "#":
            continue
        outside.add((x, y))
        queue += ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1))
    return redraws.draw(16, 16, lambda x, y: (*INK, 150) if rows[y][x] == "#" else None if (x, y) in outside else (*INK, 35))


def slot_icons():
    icons = {name: imprint(picture(f"item/{item}")) for name, item in ICONS.items()}
    icons.update({name: shape(rows) for name, rows in SHAPES.items()})
    for name, icon in icons.items():
        yield f"{SPRITES}container/slot/{name}", icon
    for name in OLD_ARMOR:
        yield f"item/empty_armor_slot_{name}", icons[name]
        yield f"block/empty_armor_slot_{name}", icons[name]
    for name in OLD_ITEMS:
        yield f"item/empty_slot_{name}", icons[name]
    for name, icon in (("saddle_slot", "saddle"), ("llama_armor_slot", "llama_armor")):
        slot = picture(f"{SPRITES}container/slot")
        slot.alpha_composite(icons[icon], (1, 1))
        yield f"{SPRITES}container/horse/{name}", slot


# --- buttons and fields ------------------------------------------------------

def highlights():
    """Behind the item of the slot under the pointer: the gold frame is drawn above it."""
    glow = Image.new("RGBA", (24, 24))
    glow.paste((*CREAM, 64), (4, 4, 20, 20))
    yield f"{SPRITES}container/slot_highlight_back", glow
    cell = picture(f"{SPRITES}container/bundle/slot_background")  # drawn instead of it
    cell.alpha_composite(glow)
    yield f"{SPRITES}container/bundle/slot_highlight_back", cell


def text_fields():
    field = stretched(picture(f"{SPRITES}widget/text_field"), 4, 110, 16)
    yield f"{SPRITES}container/anvil/text_field", field
    yield f"{SPRITES}container/anvil/text_field_disabled", recolored(field, lambda x, y, color: (*mix(color, STONE, 0.7), color[3]))


def beacon_buttons():
    for state, look in {
        "": ((92, 86, 82), (128, 121, 115), (66, 60, 57), (38, 31, 29), False),
        "_highlighted": ((118, 111, 104), (170, 161, 150), (84, 77, 72), (232, 222, 200), False),
        "_selected": ((50, 40, 36), (112, 78, 28), (34, 27, 24), (212, 167, 53), True),
        "_disabled": ((70, 61, 56), (76, 67, 61), (64, 55, 50), (52, 44, 40), False),
    }.items():
        yield f"{SPRITES}container/beacon/button{state}", redraws.panel(22, 22, *look)


def enchantment_slots():
    """A slip of paper for the name, with a dark plate for the green price at the lower right."""
    for state, (fill, bright, dark, border) in {
        "": ((226, 199, 168), (244, 224, 198), (188, 148, 116), (120, 84, 66)),
        "_highlighted": ((96, 66, 50), (134, 96, 70), (70, 47, 37), (234, 193, 98)),
        "_disabled": ((160, 141, 124), (174, 155, 137), (140, 121, 106), (112, 92, 80)),
    }.items():
        slip = redraws.panel(108, 19, fill, bright, dark, border)
        if state == "_highlighted":  # the red level number needs paper under it
            slip.alpha_composite(redraws.panel(17, 17, (226, 199, 168), (244, 224, 198), (188, 148, 116), dark), (1, 1))
        plate = redraws.panel(17, 10, mix(fill, (24, 18, 16), 0.97), INK, mix(fill, INK, 0.6), mix(fill, INK, 0.7), True)
        slip.alpha_composite(plate, (90, 8))
        yield f"{SPRITES}container/enchanting_table/enchantment_slot{state}", slip
    for level in (1, 2, 3):
        yield f"{SPRITES}container/enchanting_table/level_{level}_disabled", recolored(picture(f"{SPRITES}container/enchanting_table/level_{level}"), lambda x, y, color: (*mix((58, 44, 38), (120, 100, 86), light(color) / 255), color[3]))


def effect_backgrounds():
    """The names on them are white and the times grey, so the paper gets a dark face; beacon effects have a gold edge."""
    paper = upstream(f"{SPRITES}container/inventory/effect_background")
    faces = {}
    for state, edge in (("", None), ("_ambient", (222, 172, 62))):
        def dark(x, y, color):
            if light(color) > 190:
                return (*mix((0, 0, 0), color, 0.22)[:3], color[3])
            return (*mix(mix((0, 0, 0), color, 0.75), edge or color, 0.65 if edge else 0)[:3], color[3])
        faces[state] = recolored(paper, dark)
        yield f"{SPRITES}container/inventory/effect_background{state}", faces[state]
    yield f"{SPRITES}container/inventory/effect_background_large", faces[""]
    paper = faces[""]
    small = Image.new("RGBA", (32, 32))
    small.paste(paper.crop((0, 0, 16, 32)), (0, 0))
    small.paste(paper.crop((paper.width - 16, 0, paper.width, 32)), (16, 0))
    yield f"{SPRITES}container/inventory/effect_background_small", small
    # The frames of the hotbar around its dark glass; gold for the effects of a beacon.
    plain = picture(f"{SPRITES}hud/hotbar_offhand_left").crop((0, 1, 22, 23))
    plate = stretched(plain, 6, 24, 24)
    yield f"{SPRITES}hud/effect_background", plate
    gold = stretched(picture(f"{SPRITES}hud/hotbar_selection").crop((0, 0, 24, 23)), 6, 24, 24)
    ambient = redraws.draw(24, 24, lambda x, y: (26, 30, 43, 135) if 3 < x < 20 and 3 < y < 20 else None)
    ambient.alpha_composite(gold)
    yield f"{SPRITES}hud/effect_background_ambient", ambient


def recipe_overlays():
    """The game draws the ingredients in cells of 7 by 7 that start at 2, that of a furnace in the middle one."""
    ring = stretched(picture(GOLD), 4, 24, 24)
    for state, slot, shadow in (("", "slot_craftable", (155, 113, 91, 70)), ("_disabled", "slot_uncraftable", (176, 44, 36, 90))):
        paper = stretched(picture(f"{SPRITES}recipe_book/{slot}"), 4, 24, 24)
        for kind in ("crafting", "furnace"):
            image = paper.copy()
            for cell in range(9) if kind == "crafting" else (4,):
                left, top = 2 + 7 * (cell % 3), 2 + 7 * (cell // 3)
                image.alpha_composite(Image.new("RGBA", (6, 6), shadow), (left, top))
            if kind == "furnace":
                image.alpha_composite(redraws.grid(("..a...", ".aa.a.", ".abaa.", "abbba.", ".bcb.."), {"a": (196, 84, 32), "b": (236, 148, 48), "c": (250, 214, 120)}), (9, 16))
            yield f"{SPRITES}recipe_book/{kind}_overlay{state}", image
            image = image.copy()
            image.alpha_composite(ring)
            yield f"{SPRITES}recipe_book/{kind}_overlay{state}_highlighted", image


# --- hearts and items --------------------------------------------------------

def blinking_hearts():
    """Bright hearts; the empty one gets a light rim, which also shows around the hearts that are drawn over it."""
    for kind in HEARTS:
        for hardcore in ("", "hardcore_"):
            for fill in ("full", "half"):
                name = f"{SPRITES}hud/heart/{kind}{hardcore}{fill}"
                yield f"{name}_blinking", recolored(picture(name), lambda x, y, color: (*(min(255, round(value * 1.45 + 60)) for value in color[:3]), color[3]))
    for hardcore in ("", "_hardcore"):
        name = f"{SPRITES}hud/heart/container{hardcore}"
        heart = picture(name)
        solid = {(x, y) for y in range(9) for x in range(9) if heart.getpixel((x, y))[3]}
        rim = {(x + dx, y + dy) for x, y in solid for dx in (-1, 0, 1) for dy in (-1, 0, 1) if not dx or not dy} - solid
        yield f"{name}_blinking", redraws.draw(9, 9, lambda x, y: (247, 234, 200) if (x, y) in rim else mix(heart.getpixel((x, y)), (255, 255, 255), 0.3) if (x, y) in solid else None)


def chestplate_straps():
    """What a dye leaves alone: a collar and a belt with a buckle, in the browns of the leggings."""
    chest = picture("item/leather_chestplate")
    browns = sorted({color for _, color in picture("item/leather_leggings_overlay").getcolors() if color[3]}, key=light)
    dark, middle, bright, buckle = browns[0], browns[2], browns[-2], browns[-1]
    spots = {(x, 10): buckle if x in (7, 8) else bright if x in (5, 6, 9) else middle for x in range(4, 12)}
    spots.update({(x, 11): dark for x in range(4, 12)})
    spots.update({(6, 4): middle, (9, 4): middle, (7, 5): bright, (8, 5): bright})
    yield "item/leather_chestplate_overlay", redraws.draw(16, 16, lambda x, y: spots.get((x, y)) if chest.getpixel((x, y))[3] else None)


def pictures():
    result = {}
    for make in (slot_icons, highlights, text_fields, beacon_buttons, enchantment_slots, effect_backgrounds, recipe_overlays, blinking_hearts, chestplate_straps):
        result.update(make())
    return result


def main():
    for name, image in pictures().items():
        redraws.save(name, image)


if __name__ == "__main__":
    main()
