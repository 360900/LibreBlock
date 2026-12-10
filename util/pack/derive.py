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
        front = Image.new("RGBA", (10, 20), (0, 0, 0, 255))
        front.paste(Image.new("RGBA", (10, 20), (255, 255, 255, 255)), (0, 0), mask)
        shield = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
        shield.paste(front, (2, 2))
        result[f"textures/entity/shield/{name}.png"] = png(shield)
    return result


def leaf_frames(archives):
    result = {}
    for index in range(12):
        petal = image(archives, f"textures/particle/cherry_{index}.png")
        petal = petal.resize((5, 5), Image.Resampling.NEAREST)
        frame = Image.new("LA", (5, 5))
        for y in range(5):
            for x in range(5):
                r, g, b, a = petal.getpixel((x, y))
                if not a:
                    frame.putpixel((x, y), (0, 0))
                    continue
                shade = min(235, 165 + ((r + g + b) // 3) // 8 + index % 3 * 10)
                frame.putpixel((x, y), (shade, a))
        result[f"textures/particle/leaf_{index}.png"] = png(frame)
    return result


def pale_oak_frames(archives):
    palette = ((216, 211, 200), (195, 189, 178), (170, 164, 154))
    result = {}
    for index in range(12):
        petal = image(archives, f"textures/particle/cherry_{index}.png")
        petal = petal.resize((5, 5), Image.Resampling.NEAREST)
        frame = Image.new("RGBA", (5, 5))
        for y in range(5):
            for x in range(5):
                r, g, b, a = petal.getpixel((x, y))
                if not a:
                    frame.putpixel((x, y), (0, 0, 0, 0))
                    continue
                shade = min(2, (r + g + b) // 384 + index % 3)
                frame.putpixel((x, y), (*palette[shade], a))
        result[f"textures/particle/pale_oak_{index}.png"] = png(frame)
    return result


def small_gust_frames(archives):
    result = {}
    for index in range(7):
        gust = image(archives, f"textures/particle/gust_{index}.png").convert("LA")
        gust = gust.resize((8, 8), Image.Resampling.LANCZOS)
        luminance, alpha = gust.split()
        alpha = alpha.point(lambda value: 255 if value > 48 else 0)
        frame = Image.merge("RGBA", (luminance, luminance, luminance, alpha))
        result[f"textures/particle/small_gust_{index}.png"] = png(frame)
    return result


def gust_11(archives):
    gust = image(archives, "textures/particle/gust_10.png").convert("LA")
    luminance, alpha = gust.split()
    alpha = alpha.point(lambda value: value // 2)
    return {"textures/particle/gust_11.png": png(Image.merge("LA", (luminance, alpha)))}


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
        leaf_frames,
        pale_oak_frames,
        small_gust_frames,
        gust_11,
        spawner_detection,
        ominous_spawning,
    ):
        result.update(make(archives))
    return result
