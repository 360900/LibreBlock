#!/usr/bin/env python3
"""Build the LibreBlock default resource pack.

Usage: python3 util/pack/generate_pack.py [PIXEL_PERFECTION FIDELITY] [--output ZIP]

Without paths the pinned zips are downloaded into the cache.
"""
import argparse
import hashlib
import io
import json
import math
import os
import pathlib
import re
import urllib.request
import zipfile

from PIL import Image

import derive
import recolor

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
OWN = ROOT / "pack" / "assets" / "minecraft"
MCMETA = ROOT / "pack" / "pack.mcmeta"
EXCLUDE = pathlib.Path(__file__).resolve().parent / "exclude.txt"
FIDELITY = pathlib.Path(__file__).resolve().parent / "fidelity.txt"
VANILLA_OVERLAP = pathlib.Path(__file__).resolve().parent / "vanilla_overlap.txt"
ORIGINS = pathlib.Path(__file__).resolve().parent / "origins.json"
LICENSES = ROOT / "util" / "sounds" / "licenses"
LOGO = ROOT / "doc" / "img" / "LibreBlock_logo.png"
PACK_FORMAT_FILE = ROOT / "src" / "main" / "java" / "org" / "libreblock" / "assets" / "minecraft" / "MinecraftPackFormat.kt"
DEFAULT_OUTPUT = ROOT / "build" / "pack" / "libreblock-pack-3.zip"
CACHE = pathlib.Path(os.environ.get("XDG_CACHE_HOME", pathlib.Path.home() / ".cache")) / "libreblock" / "pack"
PREFIX = "assets/minecraft/"
CLIENT_ASSETS = ROOT / "src" / "main" / "resources"
OLD_PAINTINGS = "Pixel Perfection Legacy Old Paintings/" + PREFIX + "textures/painting/"
# Pixel-identical matches to XSSheep's V3.6 artwork.
LEGACY_PAINTINGS = ("alban", "aztec", "bust", "creebet", "stage", "void")
FIDELITY_ALTERNATES = ("block/cake_top", "painting/pool")

PIXEL_PERFECTION = {
    "file": "pixel-perfection-legacy.zip",
    "url": "https://cdn.modrinth.com/data/6w3F4SEu/versions/UT4foa3M/Pixel%20Perfection%2026.3-97.2.zip",
    "size": 34_824_963,
    "sha512": "ea6a690ac750c01e836ce28c141faa30b0e7b90e4f6236c5873a32ee6c2bf3f290e9cddd5246ff93c3fd01ef42a6f82fb3476fb0dccc5f276e9b67781bcbca86",
}
PIXEL_PERFECTION_FIDELITY = {
    "file": "pixel-perfection-fidelity.zip",
    "url": "https://cdn.modrinth.com/data/JTabr6nO/versions/PKfbrv5x/Pixel%20Perfection%20Fidelity%20vR2.1-104%20%2026.4.zip",
    "size": 27_636_314,
    "sha512": "d3b82d7d74210edb3c8143607c42da5e0347cdfdcdf0174f614ea08a58186aad34204a7675c026ce9dbe939990212ce8985338ca9ad49c8873619a4b2f3dc5b0",
}

SOURCES = {
    "own": {
        "title": "LibreBlock own files",
        "author": "LibreBlock contributors",
        "url": "https://github.com/360900/LibreBlock",
        "license": "GPL-3.0",
    },
    "derived": {
        "title": "LibreBlock derived assets",
        "author": "LibreBlock contributors, derived from Pixel Perfection Legacy/Fidelity",
        "url": "https://github.com/360900/LibreBlock",
        "license": "CC BY-SA 4.0",
    },
    "pp": {
        "title": "Pixel Perfection Legacy",
        "author": "XSSheep, continued by NovaWostra",
        "url": "https://modrinth.com/resourcepack/pixel-perfection-legacy",
        "license": "CC BY-SA 4.0",
    },
    "fidelity": {
        "title": "Pixel Perfection Fidelity",
        "author": "SourAlien, based on XSSheep's Pixel Perfection",
        "url": "https://modrinth.com/resourcepack/pixel-perfection-fidelity",
        "license": "CC BY-SA 4.0",
    },
    "end": {
        "title": "End Poem",
        "author": "Julian Gough",
        "url": "https://en.wikisource.org/wiki/End_Poem",
        "license": "CC0 1.0",
    },
    "met": {
        "title": "The Metropolitan Museum of Art, Open Access",
        "author": "the painters named below, scaled down by LibreBlock contributors",
        "url": "https://www.metmuseum.org/about-the-met/policies-and-documents/open-access",
        "license": "CC0 1.0",
    },
    "cma": {
        "title": "The Cleveland Museum of Art, Open Access",
        "author": "the painters named below, scaled down by LibreBlock contributors",
        "url": "https://www.clevelandart.org/open-access",
        "license": "CC0 1.0",
    },
    "generated": {
        "title": "LibreBlock generated art",
        "author": "LibreBlock contributors, from samples of a model tuned on Pixel Perfection",
        "url": "https://github.com/360900/LibreBlock",
        "license": "CC BY-SA 4.0",
    },
}
SOURCE_ORDER = ("own", "derived", "pp", "fidelity", "end", "met", "cma", "generated")

LICENSE_URLS = {
    "CC0 1.0": "https://creativecommons.org/publicdomain/zero/1.0/",
    "CC BY-SA 4.0": "https://creativecommons.org/licenses/by-sa/4.0/",
    "GPL-3.0": "https://www.gnu.org/licenses/gpl-3.0.html",
}
LICENSE_FILES = {
    "CC0 1.0": "CC0-1.0.txt",
    "CC BY-SA 4.0": "CC-BY-SA-4.0.txt",
    "GPL-3.0": "GPL-3.0.txt",
}

JUNK_NAMES = {"Thumbs.db", "desktop.ini"}
JUNK_SUFFIXES = (".lnk", ".xcf")

ZIP_TIMESTAMP = (1980, 1, 1, 0, 0, 0)
ZIP_MODE = 0o100644
ICON_SIZE = 128


# Texture names in the upstream models that no file has, or whose picture is a copy of one with a plain name.
# With the plain name a resource pack that replaces it changes these models too.
MODEL_TEXTURES = {
    "block/block/block/iron_bars": "#0",
    "block/block/iron_bars": "#0",
    "block/planks_birch": "block/birch_planks",
    "block/item_frame_border": "block/birch_planks",
    "block/rail_normal": "block/rail",
    "block/rail_normal_turned": "block/rail_corner",
    "block/nether_brick_fence": "block/nether_bricks",
    **{f"block/{wood}_fence": f"block/{wood}_planks" for wood in ("cherry", "crimson", "dark_oak", "pale_oak", "poplar", "warped")},
    "block/dark_oak_fence_gate": "block/dark_oak_planks",
    "block/anvil_base": "block/anvil",
    "block/dripstone_block_side": "block/dripstone_block",
    "block/open_eyeblossom_e": "block/open_eyeblossom_emissive",
    "block/vault_front_of": "block/vault_front_off",
    "block/warped_roots_3d_bottom": "block/warped_roots",
    **{f"block/{wood}_leaves1": f"block/{wood}_leaves" for wood in ("acacia", "dark_oak", "jungle", "spruce")},
    **{f"block/{name}1": f"block/{name}" for name in ("cobbled_deepslate", "cobblestone", "jungle_planks", "nether_gold_ore", "poplar_planks", "sculk")},
    **{f"block/{name}2": f"block/{name}" for name in ("cobbled_deepslate", "polished_blackstone_bricks", "sculk")},
    "block/sculk3": "block/sculk",
    "block/sculk4": "block/sculk",
}
# A map does not change the wood of its frame.
MODEL_SLOTS = {
    f"models/block/{frame}_map.json": {"particle": "block/birch_planks", "wood": "block/birch_planks", "back": f"block/{frame}"}
    for frame in ("item_frame", "glow_item_frame")
}

# Pictures that may be completely transparent, and why.
EMPTY = {
    **{f"block/{name}": "the game's redstone models draw it over the dust, which is complete without it" for name in ("redstone_dust_overlay", "redstone_dust_cross_overlay", "redstone_dust_line_overlay")},
    **{f"block/{name}": "the variant of the grass block with nothing growing on it" for name in ("grass_block_top_extra", "grass_block_top_extra1")},
    "block/sculk4_e": "the variant of the sculk that does not glow",
}

# Models with holes in the faces of their boxes, and why.
SEE_THROUGH = {
    r"block/(leaves/[\w/]+|\w+_leaves)": "leaves",
    r"block/(\w+_)?rail(_\w+)?": "rails over the ground",
    r"block/\w+_bed_(head|foot)": "gaps in the headboard, fringes, and the sides where both halves meet",
    r"block/brewing_stand\w*": "the arms and bottles",
    r"item/brewing_stand": "the arms and bottles",
    r"block/cactus/\d": "gaps between the spines",
    r"block/\w+_bars_side(_alt)?": "bars",
    r"block/\w+_chain": "links",
    r"block/(\w+_)?lantern(_hanging)?": "the handle and the glow",
    r"block/(\w+_)?torch(_wall)?": "the flame around the head",
    r"block/copper_bulb_lit": "the glow over the lamp",
    r"block/enchanting_table": "the cloth over the sides",
    r"(block|item)/end_crystal": "the glass",
    r"block/grass_block/[24]": "plants on the top",
    r"block/heavy_core": "the caps over the core",
    r"item/(handheld_)?mace": "the caps over the core",
    r"block/(iron|jungle)_(door|trapdoor)_\w+": "windows",
    r"block/jack_o_lantern": "the carved face over the light",
    r"block/pitcher_\w+": "leaves and petals",
    r"item/pitcher_(plant|pod)": "leaves and petals",
    r"block/potted_(flowering_)?azalea_bush": "leaves",
    r"block/sculk_shrieker_can_summon": "the open top",
    r"block/(trial_)?spawner(_\w+)?": "the cage",
    r"block/(template_)?vault(_\w+)?": "the cage",
}
HOLE = 26  # alpha the cutout shader drops (0.1)
BOX_PARENTS = re.compile(r"block/(cube|orientable|template_glazed)\w*")
SIDE_AXIS = {"down": 1, "up": 1, "north": 2, "south": 2, "west": 0, "east": 0}

# Parents of upstream models that draw elements of their own, and the same parent without the textures those never define.
MODEL_PARENTS = {
    "block/cube_bottom_top": ("block/cube", {"bottom", "side", "top"}),
    "block/unshaded_cube_all": ("block/unshaded_cube", {"all"}),
}

# What an editor writes for a face without a texture.
MISSING = "#missing"
FLAT_SIDES = (("east", "west"), ("up", "down"), ("north", "south"))
# The axis and the end of the block each side lies on.
BLOCK_SIDES = {"west": (0, 0), "east": (0, 16), "down": (1, 0), "up": (1, 16), "north": (2, 0), "south": (2, 16)}


def summary(source):
    return PIXEL_PERFECTION if source == "pp" else PIXEL_PERFECTION_FIDELITY


def digest(data):
    return hashlib.sha512(data).hexdigest()


def verify(path, spec):
    path = pathlib.Path(path)
    if not path.is_file() or path.stat().st_size != spec["size"]:
        return False
    return digest(path.read_bytes()) == spec["sha512"]


def fetch(spec, cache=None):
    cache = pathlib.Path(CACHE if cache is None else cache)
    cache.mkdir(parents=True, exist_ok=True)
    target = cache / spec["file"]
    if verify(target, spec):
        return target
    with urllib.request.urlopen(spec["url"]) as response:
        data = response.read()
    if len(data) != spec["size"] or digest(data) != spec["sha512"]:
        raise ValueError(f"invalid download: {spec['url']}")
    target.write_bytes(data)
    return target


def sources(pixel_perfection=None, fidelity=None, cache=None):
    if bool(pixel_perfection) != bool(fidelity):
        raise ValueError("Pass both zips or neither")
    if pixel_perfection:
        paths = [pathlib.Path(pixel_perfection), pathlib.Path(fidelity)]
        for path, spec in zip(paths, (PIXEL_PERFECTION, PIXEL_PERFECTION_FIDELITY)):
            if not verify(path, spec):
                raise ValueError(f"{path}: size or sha512 mismatch")
        return paths
    return fetch(PIXEL_PERFECTION, cache), fetch(PIXEL_PERFECTION_FIDELITY, cache)


def read_list(path):
    return {line.strip() for line in pathlib.Path(path).read_text().splitlines() if line.strip()}


def pack_format(path=PACK_FORMAT_FILE):
    match = re.search(r"const val LATEST = (\d+)", pathlib.Path(path).read_text())
    if not match:
        raise ValueError(f"no pack format in {path}")
    return int(match.group(1))


def own_files(root=OWN):
    root = pathlib.Path(root)
    return {str(path.relative_to(root)): path.read_bytes() for path in sorted(root.rglob("*")) if path.is_file()}


def zip_files(archive):
    return {
        name[len(PREFIX):]: archive.read(name)
        for name in archive.namelist()
        if name.startswith(PREFIX) and not name.endswith("/")
    }


def junk(name):
    if name.startswith(("textures/", "models/")) and not re.fullmatch(r"[-a-z0-9_./]+", name):
        return True
    return name.rsplit("/", 1)[-1] in JUNK_NAMES or name.endswith(JUNK_SUFFIXES)


def overlaps(name, overlap):
    return name in overlap or name.endswith(".mcmeta") and name[:-len(".mcmeta")] in overlap


def legacy_asset(name, data):
    if name.startswith("models/block/") and b'"block/untinted_leaves"' in data and b'"block/dark_oak_leaves' in data:
        return data.replace(b"block/untinted_leaves", b"block/leaves"), "derived"  # recolor.py makes them greyscale
    if name.startswith("blockstates/") and name.endswith(("_log.json", "_stem.json")) and b'"axis=none"' in data:
        state = json.loads(data)
        del state["variants"]["axis=none"]
        return derive.json_bytes(state), "derived"
    if name.startswith("items/") and name.endswith(".json") and b'"dnt:item/' in data:
        item = json.loads(data)
        model = item["model"]
        # The pack excludes the DNT namespace.
        model["cases"] = [case for case in model["cases"] if not case["model"].get("model", "").startswith("dnt:")]
        if not model["cases"]:
            item["model"] = model["fallback"]
        return derive.json_bytes(item), "derived"
    return data, "pp"


def sprite(texture):
    """The name in a texture entry of a model, which is a name or an object with one."""
    return (texture["sprite"] if isinstance(texture, dict) else texture).removeprefix("minecraft:")


def back_face(face, vertical):
    """The face on the other side of a flat element that shows the same picture at the same place."""
    face = dict(face)
    if "uv" in face:
        u0, v0, u1, v1 = face["uv"]
        turned = face.get("rotation", 0) % 180 != 0
        face["uv"] = [u0, v1, u1, v0] if turned == vertical else [u1, v0, u0, v1]
    return face


def fill_missing(element):
    """Give the empty side of a flat element the picture of the other one and leave out every other empty face; true if the element changed."""
    faces = element.get("faces", {})
    empty = [side for side, face in faces.items() if face.get("texture") == MISSING]
    if not empty:
        return False
    flat = [axis for axis in range(3) if element["from"][axis] == element["to"][axis]]
    for side in empty:
        pair = next(pair for pair in FLAT_SIDES if side in pair)
        other = faces.get(pair[1 - pair.index(side)], {})
        if flat == [FLAT_SIDES.index(pair)] and other.get("texture", MISSING) != MISSING:
            faces[side] = back_face(other, side not in ("up", "down"))
    for side in empty:
        if faces[side]["texture"] == MISSING:
            del faces[side]
    return True


def outer_faces(element):
    """The faces of an unrotated element that fill a whole side of the block."""
    if "rotation" in element:
        return []
    return [side for side in element.get("faces", {}) for axis, end in [BLOCK_SIDES[side]]
            if element["to" if end else "from"][axis] == end and all(element["from"][other] == 0 and element["to"][other] == 16 for other in range(3) if other != axis)]


def upstream_model(name, model):
    """Bring a model to the current format and to texture names that exist; true if it changed."""
    changed = False
    for element in model.get("elements", ()):
        if "shade" in element:
            changed = True
            if element.pop("shade") is False:
                element.setdefault("shade_direction_override", "up")
        changed |= fill_missing(element)
        if name.startswith("models/block/"):
            for side in outer_faces(element):
                if "cullface" not in element["faces"][side]:
                    changed = True
                    element["faces"][side]["cullface"] = side
    textures = model.get("textures", {})
    parent, inputs = MODEL_PARENTS.get(model.get("parent", "").removeprefix("minecraft:"), (None, set()))
    if parent and model.get("elements") and not inputs & textures.keys():
        changed = True
        model["parent"] = parent
    slots = MODEL_SLOTS.get(name, {})
    for slot, texture in textures.items():
        target = slots.get(slot) or MODEL_TEXTURES.get(sprite(texture))
        if target:
            changed = True
            textures[slot] = {**texture, "sprite": target} if isinstance(texture, dict) else target
    return changed


def upstream_asset(name, data, source):
    """Bring a file of either upstream pack to the current format."""
    if name.startswith("models/") and name.endswith(".json") and (b'"elements"' in data or b'"textures"' in data):
        model = json.loads(data)
        return (derive.json_bytes(model), "derived") if upstream_model(name, model) else (data, source)
    if re.fullmatch(r"textures/entity/shield/(?!shield_base)\w+\.png", name):
        return derive.shield_mask(data), "derived"
    return data, source


def read_origins(path=ORIGINS):
    """The own files that are not drawn from scratch, with their source and what the credits say about them."""
    return json.loads(pathlib.Path(path).read_text())


def merge(own, pixel_perfection, fidelity, excludes, fidelity_paths, derived=None, overlap=None, origins=None):
    overlap = read_list(VANILLA_OVERLAP) if overlap is None else overlap
    origins = read_origins() if origins is None else origins
    merged = {name: (data, origins.get(name, {}).get("source", "own")) for name, data in own.items()}
    for name, data in sorted((derived or {}).items()):
        if name not in merged and not overlaps(name, overlap):
            merged[name] = (data, "derived")
    for name, data in sorted(zip_files(pixel_perfection).items()):
        if name in excludes or name in merged or name in fidelity_paths:
            continue
        if not junk(name) and not overlaps(name, overlap):
            merged[name] = upstream_asset(name, *legacy_asset(name, data))
    files = zip_files(fidelity)
    for name in fidelity_paths:
        if name not in files:
            raise ValueError(f"fidelity file missing: {name}")
        if name not in merged and not overlaps(name, overlap):
            merged[name] = upstream_asset(name, files[name], "fidelity")
    if "texts/end.txt" in merged:
        merged["texts/end.txt"] = (merged["texts/end.txt"][0], "end")
    return merged


def restore_alternates(files, legacy, fidelity):
    for name in LEGACY_PAINTINGS:
        path = f"textures/painting/{name}.png"
        if path not in files:
            files[path] = (legacy.read(f"{OLD_PAINTINGS}{name}.png"), "pp")
    for name in FIDELITY_ALTERNATES:
        path = f"textures/{name}.png"
        if path not in files:
            files[path] = (fidelity.read(PREFIX + path), "fidelity")


def drop_missing_sounds(files):
    """Take the sounds without a file, and the events left without a sound, out of sounds.json."""
    if "sounds.json" not in files:
        return
    old = json.loads(files["sounds.json"][0])
    events = {}
    for name, event in old.items():
        named = [(sound, {"name": sound} if isinstance(sound, str) else sound) for sound in event.get("sounds", ())]
        sounds = [sound for sound, entry in named if entry.get("type") == "event" or f"sounds/{entry['name'].removeprefix('minecraft:')}.ogg" in files]
        if sounds or not named:
            events[name] = {**event, "sounds": sounds} if named else event
    if events != old:
        files["sounds.json"] = (derive.json_bytes(events), "derived")


def collect(pixel_perfection, fidelity):
    """All files of the pack before the colors are matched."""
    files = merge(own_files(), pixel_perfection, fidelity, read_list(EXCLUDE), read_list(FIDELITY), derive.derive(pixel_perfection, fidelity))
    restore_alternates(files, pixel_perfection, fidelity)
    drop_missing_sounds(files)
    return files


def client_textures(root=CLIENT_ASSETS):
    """The texture names of the client's own assets."""
    names = set()
    for assets in ("assets", "assets_defaults", "assets_override"):
        for path in pathlib.Path(root, assets).glob("*/textures/**/*.png"):
            namespace, _, name = path.relative_to(pathlib.Path(root, assets)).as_posix().removesuffix(".png").split("/", 2)
            names.add(f"{namespace}:{name}".removeprefix("minecraft:"))
    return names


def check_textures(files, client=None):
    """Every texture a model names has to be in the pack or in the client's own assets, and every face has to name one."""
    known = client_textures() if client is None else client
    missing = {}
    for name, (data, _) in files.items():
        if not name.startswith("models/") or not name.endswith(".json"):
            continue
        model = json.loads(data)
        if any(face.get("texture") == MISSING for element in model.get("elements", ()) for face in element.get("faces", {}).values()):
            missing.setdefault(MISSING, set()).add(name)
        for texture in map(sprite, model.get("textures", {}).values()):
            if not texture.startswith("#") and texture not in known and f"textures/{texture}.png" not in files:
                missing.setdefault(texture, set()).add(name)
    if missing:
        raise ValueError("models name textures that do not exist:\n" + "\n".join(f"{texture}: {', '.join(sorted(names))}" for texture, names in sorted(missing.items())))


def check_pictures(files, empty=None):
    """Nothing the player looks for may be invisible, and a blinking heart has to differ from the plain one."""
    empty = EMPTY if empty is None else empty
    problems, blank = [], set()
    for name, (data, _) in sorted(files.items()):
        if not name.startswith("textures/") or not name.endswith(".png"):
            continue
        with Image.open(io.BytesIO(data)) as image:
            image = image.convert("RGBA")
        texture = name[len("textures/"):-len(".png")]
        if not image.getchannel("A").getbbox():
            blank.add(texture)
            if texture not in empty:
                problems.append(f"{texture}: completely transparent")
        if texture.endswith("_blinking") and (plain := files.get(f"textures/{texture.removesuffix('_blinking')}.png")):
            with Image.open(io.BytesIO(plain[0])) as other:
                if image.size == other.size and image.tobytes() == other.convert("RGBA").tobytes():
                    problems.append(f"{texture}: the same as without blinking")
    problems += [f"{texture}: not transparent any more, or gone" for texture in sorted(set(empty) - blank)]
    if problems:
        raise ValueError("pictures that do not show what they should:\n" + "\n".join(problems))


def resolve_model(files, name):
    """The textures and elements of a model with those of its parents, and the first parent that is not in the pack."""
    textures, elements, seen = {}, None, set()
    while name not in seen:
        seen.add(name)
        if f"models/{name}.json" not in files:
            return textures, elements, name
        model = json.loads(files[f"models/{name}.json"][0])
        textures = {**model.get("textures", {}), **textures}
        elements = model.get("elements") if elements is None else elements
        if "parent" not in model:
            break
        name = model["parent"].removeprefix("minecraft:")
    return textures, elements, None


def texture_name(textures, texture):
    seen = set()
    while (name := sprite(texture)).startswith("#"):
        if name in seen or name[1:] not in textures:
            return None
        seen.add(name)
        texture = textures[name[1:]]
    return name


def face_uv(element, side):
    """The part of the picture a face shows without one of its own: the place of the face in the block."""
    (x0, y0, z0), (x1, y1, z1) = element["from"], element["to"]
    return {
        "down": (x0, 16 - z1, x1, 16 - z0), "up": (x0, z0, x1, z1),
        "north": (16 - x1, 16 - y1, 16 - x0, 16 - y0), "south": (x0, 16 - y1, x1, 16 - y0),
        "west": (z0, 16 - y1, z1, 16 - y0), "east": (16 - z1, 16 - y1, 16 - z0, 16 - y0),
    }[side]


def has_hole(alpha, uv):
    """Whether the part of a picture has a pixel that is not drawn."""
    u0, v0, u1, v1 = uv
    spans = []
    for start, end, size in ((*sorted((u0, u1)), alpha.width), (*sorted((v0, v1)), alpha.height)):
        first = min(size - 1, max(0, math.floor(start * size / 16 + 0.01)))
        spans.append((first, min(size, max(first + 1, math.ceil(end * size / 16 - 0.01)))))
    (x0, x1), (y0, y1) = spans
    return alpha.crop((x0, y0, x1, y1)).getextrema()[0] < HOLE


def behind(plane, other, gap=0.11):
    """Whether the face [other] fills [plane] or lies right behind it."""
    return (plane[0] == other[0] and abs(plane[1] - other[1]) <= gap and all(a <= b + gap for a, b in zip(other[2], plane[2]))
            and all(a >= b - gap for a, b in zip(other[3], plane[3])))


def holes(files):
    """The models with box faces that show transparent pixels and nothing solid behind them, by the textures of these faces."""
    alphas, found = {}, {}

    def alpha(texture):
        if texture not in alphas:
            alphas[texture] = None
            if texture and (picture := files.get(f"textures/{texture}.png")):
                with Image.open(io.BytesIO(picture[0])) as image:
                    channel = image.convert("RGBA").getchannel("A")
                if b'"animation"' in files.get(f"textures/{texture}.png.mcmeta", (b"",))[0]:
                    channel = channel.crop((0, 0, channel.width, min(channel.size)))
                alphas[texture] = channel
        return alphas[texture]

    for path in sorted(files):
        if not path.startswith("models/") or not path.endswith(".json"):
            continue
        name = path[len("models/"):-len(".json")]
        textures, elements, missing = resolve_model(files, name)
        bad = set()
        if elements is None and missing and BOX_PARENTS.fullmatch(missing):  # the shape of the game's own parent is known, its elements are not
            for slot in textures:
                texture = texture_name(textures, f"#{slot}")
                if slot != "particle" and alpha(texture) and has_hole(alpha(texture), (0, 0, 16, 16)):
                    bad.add(texture)
        solid, open_faces = [], []
        for element in elements or ():
            start, end = element["from"], element["to"]
            for side, face in element.get("faces", {}).items():
                texture = texture_name(textures, face["texture"])
                if not alpha(texture):
                    continue
                axis = SIDE_AXIS[side]
                rest = [index for index in range(3) if index != axis]
                turn = json.dumps(element.get("rotation"), sort_keys=True)
                plane = ((side, turn), (end if side in ("up", "south", "east") else start)[axis], [start[index] for index in rest], [end[index] for index in rest])
                if not has_hole(alpha(texture), face.get("uv") or face_uv(element, side)):
                    solid.append(plane)
                elif all(a != b for a, b in zip(start, end)):  # flat elements are cut out pictures
                    open_faces.append((plane, texture))
        bad.update(texture for plane, texture in open_faces if not any(behind(plane, other) for other in solid))
        if bad:
            found[name] = bad
    return found


def check_faces(files, allowed=None):
    """A box may only have holes where the block is meant to be cut out; else a picture does not fit its model."""
    allowed = SEE_THROUGH if allowed is None else allowed
    found, used, problems = holes(files), set(), []
    for name, textures in found.items():
        reasons = {pattern for pattern in allowed if re.fullmatch(pattern, name)}
        used |= reasons
        if not reasons:
            problems.append(f"{name}: {', '.join(sorted(textures))}")
    problems += [f"{pattern}: no such model has holes any more" for pattern in allowed if pattern not in used]
    if problems:
        raise ValueError("models with see-through faces:\n" + "\n".join(problems))


def mcmeta(format, path=MCMETA):
    """Formats above 64 are named by min_format and max_format; the client's tests read the same file."""
    data = pathlib.Path(path).read_bytes()
    pack = json.loads(data)["pack"]
    if not pack["min_format"] <= format <= pack["max_format"]:
        raise ValueError(f"{path} does not name format {format}")
    return data


def icon(path=LOGO, size=ICON_SIZE):
    with Image.open(path) as image:
        image = image.convert("RGBA").resize((size, size), getattr(Image, "Resampling", Image).LANCZOS)
        buffer = io.BytesIO()
        image.save(buffer, format="PNG", optimize=True)
    return buffer.getvalue()


def credit_line(name, origin):
    if "title" in origin:
        return f"- `{name}`: *{origin['title']}*, {origin['artist']}, {origin['year']}, <{origin['url']}>"
    if "prompt" in origin:
        return f"- `{name}`: {origin['model']}, prompt \"{origin['prompt']}\", seed {origin['seed']}; {origin['note']}"
    return f"- `{name}`"


def credits(files, origins=None, recolored=()):
    origins = read_origins() if origins is None else origins
    rows = {source: [] for source in SOURCE_ORDER}
    for name, (_, source) in files.items():
        rows[source].append(name)
    lines = [
        "# LibreBlock default pack",
        "",
        "Generated by `util/pack/generate_pack.py`; do not edit manually.",
        "",
        "## Sources",
        "",
    ]
    for source in SOURCE_ORDER:
        if not rows[source]:
            continue
        info = SOURCES[source]
        count = len(rows[source])
        changed = sum(name in recolored for name in rows[source])
        lines += [
            f"### [{info['title']}]({info['url']})",
            "",
            f"By {info['author']}. [{info['license']}]({LICENSE_URLS[info['license']]}).",
            "",
            *([f"Changed by LibreBlock contributors: the brightness, contrast and hue of the files marked *recolored* (`util/pack/recolor.py`).", ""] if changed else []),
            f"{count} file{'s' if count != 1 else ''}:",
            "",
        ]
        lines += [credit_line(name, origins.get(name, {}) if source in ("met", "cma", "generated") else {}) + (" *recolored*" if name in recolored else "")
                  for name in sorted(rows[source])]
        lines.append("")
    lines += ["## Licenses", "", "Full license texts are in `licenses/`:", ""]
    used = sorted({SOURCES[source]["license"] for source in SOURCE_ORDER if rows[source]})
    for license in used:
        lines.append(f"- [{license}]({LICENSE_URLS[license]}) (`licenses/{LICENSE_FILES[license]}`)")
    return "\n".join(lines) + "\n"


def archive_entries(files, format, logo=LOGO, credits_text=None):
    entries = {
        "pack.mcmeta": mcmeta(format),
        "pack.png": icon(logo),
        "CREDITS.md": (credits_text or credits(files)).encode(),
    }
    for name, (data, _) in files.items():
        entries[f"{PREFIX}{name}"] = data
    used = sorted({SOURCES[source]["license"] for _, source in files.values()})
    for license in used:
        name = LICENSE_FILES[license]
        entries[f"licenses/{name}"] = (LICENSES / name).read_bytes()
    return entries


def build_zip(entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as archive:
        for name in sorted(entries):
            info = zipfile.ZipInfo(name, date_time=ZIP_TIMESTAMP)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.create_system = 3
            info.external_attr = ZIP_MODE << 16
            archive.writestr(info, entries[name])
    return buffer.getvalue()


def write(files, output=DEFAULT_OUTPUT, format=None, logo=LOGO, recolored=()):
    text = credits(files, recolored=set(recolored))
    data = build_zip(archive_entries(files, pack_format() if format is None else format, logo, text))
    output = pathlib.Path(output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_bytes(data)
    return len(data), hashlib.sha256(data).hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("pixel_perfection", nargs="?")
    parser.add_argument("fidelity", nargs="?")
    parser.add_argument("--output", type=pathlib.Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--cache", type=pathlib.Path, default=CACHE)
    args = parser.parse_args()
    pixel_perfection, fidelity = sources(args.pixel_perfection, args.fidelity, args.cache)
    with zipfile.ZipFile(pixel_perfection) as pp, zipfile.ZipFile(fidelity) as fid:
        files = collect(pp, fid)
    check_textures(files)
    recolored = recolor.recolor(files)
    check_pictures(files)
    check_faces(files)
    size, sha = write(files, args.output, recolored=recolored)
    print(f"{args.output}: {size} bytes sha256={sha}")


if __name__ == "__main__":
    main()
