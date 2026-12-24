#!/usr/bin/env python3
"""Derive the default pack textures that neither Pixel Perfection pack ships.

Every function takes the two open zip files (Legacy first, Fidelity second) and
returns {path: png bytes}. Keep the output deterministic.
"""
import io
import json

from PIL import Image, ImageChops

PREFIX = "assets/minecraft/"
DYE_COLORS = (
    "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink",
    "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black",
)
SNIFFER_STATES = ("not_cracked", "slightly_cracked", "very_cracked")
SHIELD_PATTERNS = ("flow", "globe", "guster")
# Left, top, width and height of the paper under the dark labels of the containers that have none.
INVENTORY_STRIP = (0, 69, 87, 14)
LOW_INVENTORY_STRIP = (0, 70, 87, 13)
LABEL_STRIPS = {
    "inventory": ((89, 3, 80, 14),),
    "dispenser": ((44, 3, 87, 14), INVENTORY_STRIP),
    "hopper": ((0, 3, 87, 14), (0, 37, 87, 13)),
    "brewing_stand": ((44, 3, 87, 14), (0, 69, 77, 14)),
    "enchanting_table": ((0, 3, 60, 14), INVENTORY_STRIP),
    "anvil": ((52, 3, 100, 14), INVENTORY_STRIP),
    "grindstone": ((0, 3, 118, 12), INVENTORY_STRIP),
    "smithing": ((36, 12, 82, 14), INVENTORY_STRIP),
    "stonecutter": ((0, 2, 87, 12), LOW_INVENTORY_STRIP),
    "loom": ((0, 1, 54, 13), LOW_INVENTORY_STRIP),
    "cartography_table": ((0, 1, 112, 13), INVENTORY_STRIP),
    "horse": ((0, 3, 87, 14), LOW_INVENTORY_STRIP),
    "nautilus": ((0, 3, 87, 14), LOW_INVENTORY_STRIP),
    "villager": ((117, 3, 140, 12), (10, 3, 87, 12), (99, 69, 87, 14)),  # the experience bar starts at y 16
    "creative_inventory/tab_items": ((0, 3, 120, 14),),
    "creative_inventory/tab_item_search": ((0, 3, 77, 14),),
}
# Icons that upstream painted into the empty slots, where the game draws its own: target and plain spot, left and top, and size.
PLAIN_SLOTS = {
    "horse": (((7, 17), (7, 35), (18, 18)),),
    "nautilus": (((7, 17), (7, 35), (18, 18)),),
    "brewing_stand": tuple((spot, (17, 17), (16, 16)) for spot in ((56, 51), (79, 58), (102, 51))),
}
PAPER = {(188, 148, 116), (208, 171, 141), (235, 210, 179), (223, 192, 162), (155, 113, 91), (89, 78, 71), (77, 65, 58)}


def read(archives, name):
    for archive in archives:
        try:
            return archive.read(PREFIX + name)
        except KeyError:
            pass
    raise ValueError(f"missing derive source: {name}")


def image(archives, name):
    return Image.open(io.BytesIO(read(archives, name))).convert("RGBA")


def png(image):
    buffer = io.BytesIO()
    image.save(buffer, format="PNG", optimize=True)
    return buffer.getvalue()


def json_bytes(data):
    return (json.dumps(data, indent=2, sort_keys=True) + "\n").encode()


def shulker_boxes(archives):
    result = {}
    for color in DYE_COLORS + ("",):
        suffix = f"_{color}" if color else ""
        border = f"{color}_" if color else ""
        texture = image(archives, f"textures/entity/shulker/shulker{suffix}.png")
        # Lid top face in the standard 64x64 cube layout.
        result[f"textures/block/{border}shulker_box.png"] = png(texture.crop((16, 0, 32, 16)))
    return result


def sniffer_eggs(archives):
    result = {}
    for state in SNIFFER_STATES:
        texture = image(archives, f"textures/block/sniffer_egg_{state}.png")
        # The old 40x32 model layout: body side, body top/bottom, lid top.
        side = texture.crop((0, 4, 14, 16))
        top = texture.crop((0, 16, 14, 32))
        cap = texture.crop((14, 0, 26, 12))
        faces = {
            "top": cap,
            "bottom": top.transpose(Image.Transpose.FLIP_TOP_BOTTOM),
            "north": side,
            "south": side.transpose(Image.Transpose.FLIP_LEFT_RIGHT),
            "east": side.transpose(Image.Transpose.FLIP_TOP_BOTTOM),
            "west": side.transpose(Image.Transpose.ROTATE_180),
        }
        for face, crop in faces.items():
            result[f"textures/block/sniffer_egg_{state}_{face}.png"] = png(
                crop.resize((16, 16), Image.Resampling.NEAREST)
            )
    return result


def destroy_oit_stages(archives):
    result = {}
    for stage in range(10):
        texture = image(archives, f"textures/block/destroy_stage_{stage}.png")
        # OIT blends premultiplied colours; the vanilla cracks are opaque, so
        # premultiplying is a no-op but keeps the derivation explicit.
        red, green, blue, alpha = texture.split()
        premultiplied = Image.merge("RGBA", (
            ImageChops.multiply(red, alpha),
            ImageChops.multiply(green, alpha),
            ImageChops.multiply(blue, alpha),
            alpha,
        ))
        result[f"textures/block/destroy_oit_stage_{stage}.png"] = png(premultiplied)
    return result


def jukebox_bottom(archives):
    side = image((archives[1], archives[0]), "textures/block/jukebox_side.png")
    bottom = side.transpose(Image.Transpose.ROTATE_90)
    red, green, blue, alpha = bottom.split()
    darken = lambda value: value * 9 // 10
    bottom = Image.merge("RGBA", (red.point(darken), green.point(darken), blue.point(darken), alpha))
    return {"textures/block/jukebox_bottom.png": png(bottom)}


def lightning_rod_on(archives):
    rod = image(archives, "textures/block/lightning_rod.png")
    source = rod.load()
    width, height = rod.size
    opaque = {(x, y) for y in range(height) for x in range(width) if source[x, y][3]}
    result = Image.new("RGBA", rod.size)
    target = result.load()
    for y in range(height):
        for x in range(width):
            r, g, b, a = source[x, y]
            if a:
                # Warm the live rod towards a bright copper glow.
                target[x, y] = (
                    min(255, (r * 2 + 255) // 3),
                    min(255, (g * 2 + 220) // 3),
                    min(255, (b * 2 + 110) // 3),
                    a,
                )
                continue
            distance = min((max(abs(x - px), abs(y - py)) for px, py in opaque), default=99)
            if distance == 1:
                target[x, y] = (255, 190, 90, 110)
            elif distance == 2:
                target[x, y] = (255, 170, 70, 55)
    return {"textures/block/lightning_rod_on.png": png(result)}


def open_eyeblossom_emissive(archives):
    base = image(archives, "textures/block/open_eyeblossom.png")
    glow = image(archives, "textures/block/open_eyeblossom_e.png")
    result = Image.new("RGBA", base.size)
    for y in range(base.height):
        for x in range(base.width):
            r, g, b, a = glow.getpixel((x, y))
            if a:
                result.putpixel((x, y), (r, g, b, 255))
                continue
            r, g, b, a = base.getpixel((x, y))
            if a and r > b + 25 and r > g + 10:
                result.putpixel((x, y), (r, g, b, 255))
    return {"textures/block/open_eyeblossom_emissive.png": png(result)}


def redstone_dust_overlay(archives):
    frame = image(archives, "textures/block/redstone_dust_line_overlay.png")
    frames = 2
    strip = Image.new("RGBA", (16, 16 * frames), (0, 0, 0, 0))
    for index in range(frames):
        strip.paste(frame, (0, index * 16))
    return {
        "textures/block/redstone_dust_overlay.png": png(strip),
        "textures/block/redstone_dust_overlay.png.mcmeta": json_bytes({"animation": {"frametime": 2}}),
    }


def shield_patterns(archives):
    result = {}
    for name in SHIELD_PATTERNS:
        banner = image(archives, f"textures/entity/banner/{name}.png")
        box = banner.getchannel("A").getbbox()
        # Banner textures hold two copies side by side; use the left one.
        design = banner.crop((box[0], box[1], box[0] + (box[2] - box[0]) // 2, box[3]))
        mask = design.getchannel("A").resize((10, 20), Image.Resampling.LANCZOS)
        mask = mask.point(lambda value: 255 if value > 96 else 0)
        shield = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
        shield.paste((255, 255, 255, 255), (2, 2), mask)
        result[f"textures/entity/shield/{name}.png"] = png(shield)
    return result


def shield_mask(data):
    """The upstream patterns are white on opaque black, which would cover the shield: brightness becomes alpha."""
    texture = Image.open(io.BytesIO(data)).convert("RGBA")
    result = Image.new("RGBA", texture.size, (255, 255, 255, 0))
    result.putalpha(ImageChops.multiply(texture.convert("L"), texture.getchannel("A")))
    return png(result)


def paper_strip(paper, width, height):
    """The strip of the chest, resized between its roll, its torn end and its lower edge."""
    left, right, lower = 10, 6, 7
    row = Image.new("RGBA", (width, paper.height))
    body = paper.crop((left, 0, paper.width - right, paper.height))
    for x in range(left, width - right, body.width):
        row.paste(body, (x, 0))
    row.paste(paper.crop((0, 0, left, paper.height)), (0, 0))
    row.paste(paper.crop((paper.width - right, 0, paper.width, paper.height)), (width - right, 0))
    strip = row.crop((0, 0, width, height))
    strip.paste(row.crop((0, paper.height - lower, width, paper.height)), (0, height - lower))
    return strip


def label_strips(archives):
    paper = image(archives, "textures/gui/container/generic_54.png").crop((0, 3, 87, 17))
    for y in range(paper.height):
        for x in range(paper.width):
            if paper.getpixel((x, y))[:3] not in PAPER:
                paper.putpixel((x, y), (0, 0, 0, 0))
    result = {}
    for name, strips in LABEL_STRIPS.items():
        path = f"textures/gui/container/{name}.png"
        texture = image(archives, path)
        for target, (left, top), (width, height) in PLAIN_SLOTS.get(name, ()):
            texture.paste(texture.crop((left, top, left + width, top + height)), target)
        for left, top, width, height in strips:
            strip = paper_strip(paper, width, height)
            texture.paste(strip, (left, top), strip)
        result[path] = png(texture)
    return result


def baby_leather_overlay(archives):
    """The baby layer has no undyed parts upstream: a belt around the waist and cuffs at the arms, as on the adult."""
    leather = image(archives, "textures/entity/equipment/humanoid_baby/leather.png")
    adult = image(archives, "textures/entity/equipment/humanoid_leggings/leather_overlay.png")
    box = adult.getchannel("A").getbbox()
    overlay = Image.new("RGBA", leather.size)
    for left, top, width, row in ((0, 39, 18, 3), (34, 22, 5, 3), (39, 30, 1, 3)):
        for x in range(left, left + width):
            if leather.getpixel((x, top))[3]:
                color = adult.getpixel((box[0] + (x - left) % (box[2] - box[0]), box[1] + row))
                overlay.putpixel((x, top), (*color[:3], 255))
    return {"textures/entity/equipment/humanoid_baby/leather_overlay.png": png(overlay)}


def small_dripleaf_side(archives):
    """The rim of the leaves, empty upstream. The game shows the first row, 8 wide: the front edge of the leaf goes there."""
    leaf = image(archives, "textures/block/small_dripleaf_top.png")
    side = Image.new("RGBA", (16, 16))
    side.paste(leaf.crop((0, 7, 8, 8)), (0, 0))
    return {"textures/block/small_dripleaf_side.png": png(side)}


def flame_frames(source, count=5):
    frames = []
    sizes = (7, 8, 9, 8, 7)
    offsets = (0, 1, 0, -1, 0)
    for index in range(count):
        height = sizes[index]
        resized = source.resize((source.width, height), Image.Resampling.NEAREST)
        frame = Image.new("RGBA", source.size, (0, 0, 0, 0))
        frame.paste(resized, (offsets[index], (source.height - height) // 2))
        frames.append(frame)
    return frames


def spawner_detection(archives):
    normal = flame_frames(image(archives, "textures/particle/flame.png"))
    ominous = flame_frames(image(archives, "textures/particle/soul_fire_flame.png"))
    result = {}
    for index, frame in enumerate(normal):
        result[f"textures/particle/trial_spawner_detection_{index}.png"] = png(frame)
    for index, frame in enumerate(ominous):
        result[f"textures/particle/trial_spawner_detection_ominous_{index}.png"] = png(frame)
    return result


def ominous_spawning(archives):
    flame = image(archives, "textures/particle/soul_fire_flame.png")
    flame = flame.resize((16, 16), Image.Resampling.NEAREST)
    luminance = flame.convert("L")
    return {"textures/particle/ominous_spawning.png": png(Image.merge("LA", (luminance, flame.getchannel("A"))))}


def derive(pixel_perfection, fidelity):
    archives = (pixel_perfection, fidelity)
    result = {}
    for make in (
        shulker_boxes,
        sniffer_eggs,
        destroy_oit_stages,
        jukebox_bottom,
        lightning_rod_on,
        open_eyeblossom_emissive,
        redstone_dust_overlay,
        shield_patterns,
        label_strips,
        baby_leather_overlay,
        small_dripleaf_side,
        spawner_detection,
        ominous_spawning,
    ):
        result.update(make(archives))
    return result
