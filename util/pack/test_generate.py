#  LibreBlock
#  Copyright (C) 2020-2026 Moritz Zwerger
#
#  This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
#  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
#  You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
#  This software is not affiliated with Mojang AB, the original developer of Minecraft.
#
"""Run with: python3 util/pack/test_generate.py"""
import io
import json
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile
from unittest import mock

import generate_pack as pack
import derive

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent / "art"))
import interface  # noqa: E402
import redraws  # noqa: E402

LABEL = (0x40, 0x40, 0x40)


def luminance(color):
    r, g, b = (v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in (c / 255 for c in color[:3]))
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(a, b):
    a, b = sorted((luminance(a), luminance(b)))
    return (b + 0.05) / (a + 0.05)


def average(image, box):
    from PIL import ImageStat

    return ImageStat.Stat(image.convert("RGB").crop(box)).mean


def archive(entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as zipped:
        for name, data in entries.items():
            zipped.writestr(name, data)
    return zipfile.ZipFile(io.BytesIO(buffer.getvalue()))


def image_bytes(size, palette=((120, 120, 120, 255), (200, 200, 200, 255))):
    from PIL import Image

    image = Image.new("RGBA", size, (0, 0, 0, 0))
    for y in range(size[1]):
        for x in range(size[0]):
            if (x + y) % 3:
                image.putpixel((x, y), palette[(x + y) % len(palette)])
    buffer = io.BytesIO()
    image.save(buffer, format="PNG")
    return buffer.getvalue()


class GeneratePackTest(unittest.TestCase):
    def setUp(self):
        self.root = pathlib.Path(tempfile.mkdtemp())

    def tearDown(self):
        shutil.rmtree(self.root)

    def test_merge_priority_and_excludes(self):
        own = {"models/a.json": b"own"}
        pp = archive({
            "assets/minecraft/models/a.json": b"pp",
            "assets/minecraft/models/b.json": b"pp",
            "assets/minecraft/models/c.json": b"excluded",
            "assets/other/x.json": b"other",
        })
        fid = archive({
            "assets/minecraft/models/a.json": b"fidelity",
            "assets/minecraft/models/b.json": b"fidelity",
            "assets/minecraft/models/d.json": b"fidelity",
        })
        with pp, fid:
            merged = pack.merge(own, pp, fid, {"models/c.json"}, {"models/a.json", "models/b.json"})

        self.assertEqual(merged["models/a.json"], (b"own", "own"))
        self.assertEqual(merged["models/b.json"], (b"fidelity", "fidelity"))
        self.assertNotIn("models/c.json", merged)
        self.assertNotIn("models/d.json", merged)
        self.assertNotIn("other/x.json", merged)

    def test_end_poem_has_its_own_source(self):
        with archive({}) as pp, archive({}) as fid:
            merged = pack.merge({"texts/end.txt": b"poem", "models/a.json": b"own"}, pp, fid, set(), set())
        self.assertEqual(merged["texts/end.txt"], (b"poem", "end"))
        self.assertEqual(merged["models/a.json"], (b"own", "own"))

    def test_drops_junk_files(self):
        pp = archive({
            "assets/minecraft/textures/block/Thumbs.db": b"thumbs",
            "assets/minecraft/textures/block/desktop.ini": b"ini",
            "assets/minecraft/textures/map/textures - Shortcut.lnk": b"lnk",
            "assets/minecraft/textures/block/lamp.xcf": b"xcf",
            "assets/minecraft/textures/block/lamp (2).png": b"copy",
            "assets/minecraft/models/block/Lamp.json": b"draft",
            "assets/minecraft/models/block/lamp-2.json": b"model",
            "assets/minecraft/textures/block/lamp.png": b"png",
        })
        with pp, archive({}) as fid:
            merged = pack.merge({}, pp, fid, set(), set())
        self.assertEqual(set(merged), {"textures/block/lamp.png", "models/block/lamp-2.json"})

    def test_branding_is_excluded_or_redrawn(self):
        excludes = pack.read_list(pack.EXCLUDE)
        fidelity = pack.read_list(pack.FIDELITY)
        own = pack.own_files()
        for name in ("edition", "minecraft", "mojang", "mojangstudios", "realms"):
            self.assertIn(f"textures/gui/title/{name}.png", excludes)
        for index in range(6):
            self.assertIn(f"textures/gui/title/background/panorama_{index}.png", excludes)
        for name in ("texts/credits.txt", "texts/splashes.txt", "texts/end.txt", "mcpatcher/color.properties", "optifine/color.properties"):
            self.assertIn(name, excludes)
        for name in ("textures/entity/banner/mojang.png", "textures/entity/shield/mojang.png", "textures/item/mojang_banner_pattern.png"):
            self.assertIn(name, excludes)
            self.assertIn(name, own)
        self.assertFalse([name for name in fidelity if name.startswith(("texts/", "textures/gui/title/")) or "mojang" in name])
        self.assertFalse([name for name in own if name.startswith("textures/gui/title/") and not name.endswith("panorama_overlay.png")])

    def test_no_friends_list_pictures(self):
        prefix = "textures/gui/sprites/friends/"
        used = {"background", "background_light", "list_separator_top", "profile", "profile_highlighted", "sort_alphabetical", "sort_presence",
                "tab", "tab_focused", "tab_highlighted", "tab_selected"}
        names = {name.removeprefix(prefix).split(".")[0] for name in [*pack.read_list(pack.FIDELITY), *pack.own_files()] if name.startswith(prefix)}
        self.assertEqual(names, used)
        for name in ("1", "2", "3", "4", "5", "more"):  # the badge with the number of requests
            self.assertIn(f"textures/gui/sprites/notification/{name}.png", pack.read_list(pack.EXCLUDE))

    def test_redraws_replace_upstream(self):
        from PIL import Image

        drawn = {}
        with mock.patch.object(redraws, "save", lambda name, image: drawn.update({f"textures/{name}.png": image})):
            redraws.main()
        own = pack.own_files()
        with archive(self.derive_sources()) as pp, archive({}) as fid:
            derived = derive.derive(pp, fid)
        overlap = pack.read_list(pack.VANILLA_OVERLAP)
        self.assertEqual(len(drawn), 180)
        for name, image in drawn.items():
            self.assertIn(name, overlap)
            self.assertNotIn(name, derived)
            with Image.open(io.BytesIO(own[name])) as file:
                self.assertEqual(file.convert("RGBA").tobytes(), image.convert("RGBA").tobytes(), name)

    def test_vanilla_overlap_stays_out(self):
        overlap = pack.read_list(pack.VANILLA_OVERLAP)
        self.assertEqual(len(overlap), 376)
        self.assertFalse(overlap & pack.read_list(pack.FIDELITY))
        name = "textures/painting/kebab.png"
        self.assertIn(name, overlap)
        entries = {f"assets/minecraft/{name}": b"pp", f"assets/minecraft/{name}.mcmeta": b"{}", "assets/minecraft/textures/painting/other.png": b"pp"}
        with archive(entries) as pp, archive(entries) as fid:
            merged = pack.merge({}, pp, fid, set(), {name}, {name: b"derived"})
        self.assertEqual(set(merged), {"textures/painting/other.png"})
        with archive(entries) as pp, archive(entries) as fid:
            merged = pack.merge({name: b"ours"}, pp, fid, set(), {name}, {name: b"derived"}, origins={})
        self.assertEqual(merged[name], (b"ours", "own"))

    def test_upstream_screenshots_and_unsourced_paintings_stay_out(self):
        names = {f"textures/gui/presets/{name}.png" for name in ("chaos", "delight", "drought", "luck", "madness", "water")}
        names |= {f"textures/painting/{name}.png" for name in ("dennis", "donkey_kong", "orb", "pointer", "skeleton", "sunset")}
        names |= {f"textures/gui/sprites/toast/{name}.png" for name in ("right_click", "social_interactions")}
        names |= {"textures/misc/unknown_pack.png", "textures/misc/unknown_server.png"}
        self.assertFalse(names - pack.read_list(pack.EXCLUDE))
        self.assertFalse(names & pack.read_list(pack.FIDELITY))
        self.assertFalse(names - set(pack.own_files()))
        self.assertFalse(names & {f"textures/{name}.png" for name in pack.FIDELITY_ALTERNATES})

    def test_grass_top_is_tinted(self):
        model = json.loads(pack.own_files()["models/block/grass_block.json"])
        self.assertEqual(model["elements"][0]["faces"]["up"]["tintindex"], 0)

    def test_origins_name_own_files_and_known_sources(self):
        origins = pack.read_origins()
        own = pack.own_files()
        self.assertFalse(set(origins) - set(own))
        self.assertFalse({origin["source"] for origin in origins.values()} - set(pack.SOURCES))
        for name, origin in origins.items():
            if origin["source"] in ("met", "cma"):
                self.assertTrue(all(origin[key] for key in ("title", "artist", "year", "url")), name)
                self.assertIn(origin["url"], pack.credit_line(name, origin))
            if origin["source"] == "generated":
                self.assertTrue(all(origin[key] for key in ("model", "prompt", "seed")), name)
        paintings = {name for name in own if name.startswith("textures/painting/")}
        self.assertFalse({name for name in paintings if origins.get(name, {}).get("source") not in ("met", "cma")})

    def test_rejects_missing_fidelity_file(self):
        with archive({}) as pp, archive({}) as fid:
            with self.assertRaises(ValueError):
                pack.merge({}, pp, fid, set(), {"models/missing.json"})

    def test_legacy_aliases_of_excluded_textures_stay_out(self):
        names = ["textures/block/trip_wire.png", "textures/trims/color_palettes/trim_palette.png"]
        with archive({pack.PREFIX + name: b"copy" for name in names}) as pp, archive({}) as fid:
            self.assertEqual(pack.merge({}, pp, fid, pack.read_list(pack.EXCLUDE), set()), {})

    def test_verified_alternates_are_source_specific(self):
        entries = {f"{pack.OLD_PAINTINGS}{name}.png": b"classic" for name in pack.LEGACY_PAINTINGS}
        entries[f"{pack.OLD_PAINTINGS}back.png"] = b"other"
        entries["assets/minecraft/textures/painting/alban.png"] = b"overlap"
        entries["assets/minecraft/textures/painting/pool.png"] = b"overlap"
        entries["assets/minecraft/textures/block/cake_top.png"] = b"overlap"
        fidelity = {f"{pack.PREFIX}textures/{name}.png": b"alternate" for name in pack.FIDELITY_ALTERNATES}
        fidelity["assets/minecraft/textures/painting/sea.png"] = b"duplicate"
        own = {"textures/painting/aztec.png": b"own", "textures/painting/pool.png": b"own"}
        with archive(entries) as pp, archive(fidelity) as fid:
            merged = pack.merge(own, pp, fid, set(), set())
            pack.restore_alternates(merged, pp, fid)
        self.assertEqual(merged, {
            "textures/painting/aztec.png": (b"own", "own"),
            "textures/painting/pool.png": (b"own", "own"),
            **{f"textures/painting/{name}.png": (b"classic", "pp")
               for name in pack.LEGACY_PAINTINGS if name != "aztec"},
            "textures/block/cake_top.png": (b"alternate", "fidelity"),
        })

    def test_legacy_models_keep_valid_variants_and_map_tints(self):
        logs = {"axis=y": [{"model": "block/log"}, {"model": "block/alternate"}]}
        fallback = {"model": "minecraft:item/filled_map", "tints": [{"type": "minecraft:dye", "default": 4603950}]}
        case = {"when": "dnt:chart", "model": {"model": "dnt:item/chart"}}
        with archive({
            "assets/minecraft/blockstates/oak_log.json": json.dumps({"variants": {**logs, "axis=none": {}}}),
            "assets/minecraft/items/filled_map.json": json.dumps({"model": {"cases": [case], "fallback": fallback}}),
        }) as pp, archive({}) as fid:
            merged = pack.merge({}, pp, fid, set(), set())
        self.assertEqual(json.loads(merged["blockstates/oak_log.json"][0]), {"variants": logs})
        self.assertEqual(json.loads(merged["items/filled_map.json"][0]), {"model": fallback})
        self.assertEqual(merged["items/filled_map.json"][1], "derived")

    def test_legacy_models_preserve_other_select_cases_and_fidelity_overrides(self):
        path = "items/trial_key.json"
        keep = {"when": "hide", "model": {"type": "minecraft:empty"}}
        drop = {"when": "dnt:key", "model": {"model": "dnt:item/key"}}
        model = {"cases": [drop, keep], "fallback": {"model": "minecraft:item/trial_key"}}
        with archive({pack.PREFIX + path: json.dumps({"model": model})}) as pp, \
                archive({pack.PREFIX + path: b"fidelity"}) as fid:
            merged = pack.merge({}, pp, fid, set(), set())
            override = pack.merge({}, pp, fid, set(), {path})
        self.assertEqual(json.loads(merged[path][0]), {"model": {**model, "cases": [keep]}})
        self.assertEqual(override[path], (b"fidelity", "fidelity"))

    def files(self):
        return {
            "models/a.json": (b"own", "own"),
            "texts/end.txt": (b"poem", "end"),
            "models/b.json": (b"pp", "pp"),
            "models/c.json": (b"fidelity", "fidelity"),
        }

    def test_archive_layout_and_metadata(self):
        data = pack.build_zip(pack.archive_entries(self.files(), 104))

        with zipfile.ZipFile(io.BytesIO(data)) as zipped:
            names = zipped.namelist()
            self.assertEqual(names, sorted(names))
            self.assertIn("assets/minecraft/models/a.json", names)
            self.assertIn("pack.mcmeta", names)
            self.assertIn("pack.png", names)
            self.assertIn("CREDITS.md", names)
            self.assertIn("licenses/CC0-1.0.txt", names)
            self.assertIn("licenses/CC-BY-SA-4.0.txt", names)
            self.assertIn("licenses/GPL-3.0.txt", names)
            for info in zipped.infolist():
                self.assertEqual(info.date_time, pack.ZIP_TIMESTAMP)
                self.assertEqual(info.external_attr, pack.ZIP_MODE << 16)

    def test_output_is_deterministic(self):
        entries = pack.archive_entries(self.files(), 104)
        self.assertEqual(pack.build_zip(entries), pack.build_zip(entries))

    def test_pack_mcmeta(self):
        section = json.loads(pack.mcmeta(pack.pack_format()))["pack"]
        self.assertEqual(section, {"description": "LibreBlock default pack", "min_format": pack.pack_format(), "max_format": pack.pack_format()})
        with self.assertRaises(ValueError):
            pack.mcmeta(pack.pack_format() + 1)

    def test_trim_coverage_stays_an_accent(self):
        from art import world

        simple = {"coast", "dune", "rib", "sentry", "tide", "wild"}
        for legs in (False, True):
            mask = world.iron_mask(world.LEG_IRON if legs else world.HUMAN_IRON)
            total = sum(row.count("#") for row in mask)
            for pattern in world.PATTERNS:
                trim = world.trim_mask(pattern, legs)
                covered = sum(pixel is not None for row in trim for pixel in row)
                ratio = covered / total
                if pattern in simple:
                    low, high = 0.15, 0.25
                elif pattern == "silence":
                    low, high = 0.25, 0.45
                else:
                    low, high = 0.25, 0.35
                self.assertGreaterEqual(ratio, low, f"{pattern} {'legs' if legs else 'body'}: {ratio:.1%}")
                self.assertLessEqual(ratio, high, f"{pattern} {'legs' if legs else 'body'}: {ratio:.1%}")

    def test_icon_is_small(self):
        from PIL import Image

        image = Image.open(io.BytesIO(pack.icon()))
        self.assertEqual(image.size, (pack.ICON_SIZE, pack.ICON_SIZE))
        self.assertEqual(image.format, "PNG")

    def test_credits_list_sources_and_licenses(self):
        text = pack.credits(self.files())

        self.assertIn("Pixel Perfection Legacy", text)
        self.assertIn("XSSheep, continued by NovaWostra", text)
        self.assertIn("Pixel Perfection Fidelity", text)
        self.assertIn("SourAlien", text)
        self.assertIn("End Poem", text)
        self.assertIn("Julian Gough", text)
        self.assertIn("CC0 1.0", text)
        self.assertIn("`models/a.json`", text)
        self.assertIn("`models/b.json`", text)
        self.assertIn("`models/c.json`", text)
        self.assertIn("`texts/end.txt`", text)

    def test_pack_format(self):
        target = self.root / "MinecraftPackFormat.kt"
        target.write_text('object MinecraftPackFormat {\n    const val LATEST = 104\n}\n')
        self.assertEqual(pack.pack_format(target), 104)
        target.write_text("object MinecraftPackFormat {\n}\n")
        with self.assertRaises(ValueError):
            pack.pack_format(target)

    def test_verify(self):
        target = self.root / "pack.zip"
        data = b"pack"
        target.write_bytes(data)
        spec = {"size": len(data), "sha512": pack.digest(data)}
        self.assertTrue(pack.verify(target, spec))
        self.assertFalse(pack.verify(target, {"size": len(data) + 1, "sha512": pack.digest(data)}))
        self.assertFalse(pack.verify(target, {"size": len(data), "sha512": pack.digest(b"other")}))
        self.assertFalse(pack.verify(self.root / "missing.zip", spec))

    def test_own_files(self):
        root = self.root / "minecraft"
        (root / "models").mkdir(parents=True)
        (root / "models/a.json").write_bytes(b"a")
        (root / "texts").mkdir()
        (root / "texts/end.txt").write_bytes(b"end")
        self.assertEqual(pack.own_files(root), {"models/a.json": b"a", "texts/end.txt": b"end"})

    def test_derived_files_between_own_and_pixel_perfection(self):
        pp = archive({"assets/minecraft/models/pp.json": b"pp"})
        fid = archive({})
        derived = {"models/derived.json": b"derived", "models/pp.json": b"derived"}
        with pp, fid:
            merged = pack.merge({"models/own.json": b"own"}, pp, fid, set(), set(), derived)
        self.assertEqual(merged["models/own.json"], (b"own", "own"))
        self.assertEqual(merged["models/derived.json"], (b"derived", "derived"))
        self.assertEqual(merged["models/pp.json"], (b"derived", "derived"))

    def test_credits_name_the_recoloring(self):
        text = pack.credits({"textures/a.png": (b"", "pp"), "textures/b.png": (b"", "pp")}, recolored={"textures/a.png"})
        self.assertIn("the brightness, contrast and hue of the files marked *recolored*", text)
        self.assertIn("`textures/a.png` *recolored*", text)
        self.assertNotIn("`textures/b.png` *recolored*", text)

    def test_dark_oak_leaves_are_tinted(self):
        data = b'{"parent": "block/untinted_leaves","textures": {"all": "block/dark_oak_leaves"}}'
        self.assertEqual(pack.legacy_asset("models/block/dark_oak_leaves.json", data)[0], data.replace(b"untinted_leaves", b"leaves", 1))

    def test_unshaded_elements_use_the_up_shade(self):
        path = "models/block/template_torch.json"
        element = {"from": [0, 0, 0], "to": [1, 1, 1], "faces": {}}
        data = json.dumps({"elements": [{**element, "shade": False}, {**element, "shade": True}, element]})
        expected = [{**element, "shade_direction_override": "up"}, element, element]
        for entries, paths in ((({pack.PREFIX + path: data}, {}), set()), (({}, {pack.PREFIX + path: data}), {path})):
            with archive(entries[0]) as pp, archive(entries[1]) as fid:
                merged = pack.merge({}, pp, fid, set(), paths)
            self.assertEqual(json.loads(merged[path][0])["elements"], expected)
            self.assertEqual(merged[path][1], "derived")
        for name, data in pack.own_files().items():
            if name.startswith("models/") and name.endswith(".json"):
                self.assertFalse([element for element in json.loads(data).get("elements", ()) if "shade" in element], name)

    def upstream(self, name, model):
        with archive({pack.PREFIX + name: json.dumps(model)}) as pp, archive({}) as fid:
            return json.loads(pack.merge({}, pp, fid, set(), set())[name][0])

    def test_the_other_side_of_a_flat_element_has_a_texture(self):
        """The underside of a stem's leaves shows the same leaf at the same place."""
        missing = {"uv": [0, 0, 2, 2], "texture": "#missing"}
        for sides, other, rotation, uv in (
            ("up", "down", 0, [0, 16, 3, 12]), ("up", "down", 90, [3, 12, 0, 16]), ("up", "down", 180, [0, 16, 3, 12]), ("up", "down", 270, [3, 12, 0, 16]),
            ("north", "south", 0, [3, 12, 0, 16]), ("north", "south", 90, [0, 16, 3, 12]),
        ):
            flat = {"from": [4, -1, 6], "to": [8, -1, 9]} if sides == "up" else {"from": [4, 0, 6], "to": [8, 4, 6]}
            face = {"uv": [0, 12, 3, 16], "texture": "#1", "tintindex": 0, "rotation": rotation}
            model = {"textures": {"1": "block/stem_leaf"}, "elements": [{**flat, "faces": {"east": missing, sides: face, other: {**missing, "rotation": 180}}}]}
            faces = self.upstream("models/block/melon_stem_stage1.json", model)["elements"][0]["faces"]
            self.assertEqual(faces, {sides: face, other: {**face, "uv": uv}}, (sides, rotation))

    def test_outer_faces_are_culled(self):
        """A face that fills a side of the block is hidden with it; every other face stays without a cull face."""
        face = {"texture": "#1"}
        def culled(**element):
            faces = self.upstream("models/block/x.json", {"textures": {"1": "block/stone"}, "elements": [element]})["elements"][0]["faces"]
            return {side: face["cullface"] for side, face in faces.items() if "cullface" in face}

        faces = {side: face for side in ("down", "up", "north", "south", "west", "east")}
        self.assertEqual(culled(**{"from": [0, 0, 0], "to": [16, 16, 16]}, faces=faces), {side: side for side in faces})
        self.assertEqual(culled(**{"from": [0, 0, 0], "to": [16, 1, 16]}, faces=faces), {"down": "down"})
        self.assertEqual(culled(**{"from": [1, 0, 0], "to": [15, 16, 16]}, faces=faces), {})
        self.assertEqual(culled(**{"from": [0, 0, 0], "to": [16, 16, 16]}, rotation={"origin": [8, 8, 8], "axis": "y", "angle": 45}, faces=faces), {})
        self.assertEqual(culled(**{"from": [0, 0, 0], "to": [16, 16, 16]}, faces={"up": {**face, "cullface": "down"}}), {"up": "down"})

    def test_a_face_without_a_texture_fails(self):
        model = {"elements": [{"from": [0, 0, 0], "to": [1, 1, 1], "faces": {"up": {"texture": "#missing"}}}]}
        with self.assertRaisesRegex(ValueError, "#missing: models/block/x.json"):
            pack.check_textures({"models/block/x.json": (json.dumps(model).encode(), "own")}, set())

    def test_sound_events_name_files_that_exist(self):
        events = {
            "random.door_open": {"category": "block", "sounds": ["random/door_open", {"name": "random/gone", "volume": 0.5}]},
            "entity.endermite.death": {"sounds": ["mob/endermite/death1"]},
            "random.alias": {"sounds": [{"name": "random.door_open", "type": "event"}]},
        }
        files = {"sounds.json": (json.dumps(events).encode(), "pp"), "sounds/random/door_open.ogg": (b"", "pp")}
        pack.drop_missing_sounds(files)
        data, origin = files["sounds.json"]
        self.assertEqual(json.loads(data), {"random.door_open": {"category": "block", "sounds": ["random/door_open"]}, "random.alias": events["random.alias"]})
        self.assertEqual(origin, "derived")
        kept = dict(files)
        pack.drop_missing_sounds(files)
        self.assertEqual(files, kept)

    def test_models_take_textures_that_exist(self):
        """Old names, copies of a plain picture and the wood of a frame with a map."""
        models = {
            "models/block/iron_bars_post.json": ({"0": "block/iron_bars", "particle": "block/block/block/iron_bars"}, {"0": "block/iron_bars", "particle": "#0"}),
            "models/block/item_frame.json": ({"wood": "block/item_frame_border", "back": "block/item_frame"}, {"wood": "block/birch_planks", "back": "block/item_frame"}),
            "models/block/item_frame_map.json": ({"wood": "block/oak_planks", "back": "block/itemframe_border"}, {"wood": "block/birch_planks", "back": "block/item_frame"}),
            "models/block/glow_item_frame_map.json": ({"wood": "block/oak_planks", "back": "block/itemframe_border"}, {"wood": "block/birch_planks", "back": "block/glow_item_frame"}),
            "models/block/skulk/1.json": ({"1": {"sprite": "minecraft:block/sculk1", "force_translucent": True}}, {"1": {"sprite": "block/sculk", "force_translucent": True}}),
        }
        plain = b'{"textures": {"all":"block/oak_planks"}}'
        entries = {pack.PREFIX + name: json.dumps({"textures": old}) for name, (old, _) in models.items()}
        with archive({**entries, pack.PREFIX + "models/block/oak_planks.json": plain}) as pp, archive({}) as fid:
            merged = pack.merge({}, pp, fid, set(), set())
        for name, (_, new) in models.items():
            self.assertEqual(json.loads(merged[name][0])["textures"], new, name)
            self.assertEqual(merged[name][1], "derived")
        self.assertEqual(merged["models/block/oak_planks.json"], (plain, "pp"))

    def test_models_leave_out_faces_without_a_texture(self):
        """An editor marks a face without a texture as missing; the client would draw the missing texture and warn."""
        path = "models/block/lantern.json"
        element = {"from": [0, 0, 0], "to": [1, 0, 1]}
        data = json.dumps({"textures": {"0": "block/lantern"}, "elements": [{**element, "faces": {"up": {"texture": "#0"}, "north": {"texture": "#missing"}}}]})
        expected = [{**element, "faces": {"up": {"texture": "#0"}}}]
        for entries, paths in ((({pack.PREFIX + path: data}, {}), set()), (({}, {pack.PREFIX + path: data}), {path})):
            with archive(entries[0]) as pp, archive(entries[1]) as fid:
                merged = pack.merge({}, pp, fid, set(), paths)
            self.assertEqual(json.loads(merged[path][0])["elements"], expected)
            self.assertEqual(merged[path][1], "derived")
        for name, data in pack.own_files().items():
            if name.startswith("models/") and name.endswith(".json"):
                self.assertNotIn(b"#missing", data, name)

    def test_models_with_own_elements_take_a_parent_without_open_textures(self):
        element = {"from": [0, 0, 0], "to": [1, 1, 1], "faces": {"up": {"texture": "#0"}}}
        own = {"textures": {"0": "block/spawner"}, "elements": [element]}
        models = {
            "models/block/spawner.json": ({"parent": "block/cube_bottom_top", **own}, "block/cube"),
            "models/block/trial_spawner_active.json": ({"parent": "minecraft:block/cube_bottom_top", **own}, "block/cube"),
            "models/block/end_crystal.json": ({"parent": "block/unshaded_cube_all", **own}, "block/unshaded_cube"),
            "models/block/sandstone.json": ({"parent": "block/cube_bottom_top", "textures": {"side": "block/sandstone"}}, "block/cube_bottom_top"),
            "models/block/podzol.json": ({"parent": "block/cube_bottom_top", "textures": {"side": "block/a", "top": "block/b", "bottom": "block/c"}, "elements": [element]}, "block/cube_bottom_top"),
        }
        with archive({pack.PREFIX + name: json.dumps(model) for name, (model, _) in models.items()}) as pp, archive({}) as fid:
            merged = pack.merge({}, pp, fid, set(), set())
        for name, (_, parent) in models.items():
            self.assertEqual(json.loads(merged[name][0])["parent"], parent, name)

    def test_a_texture_that_does_not_exist_fails(self):
        files = {"models/block/stone.json": (b'{"textures": {"all": "minecraft:block/stone", "side": "#all", "top": {"sprite": "libreblock:debug"}}}', "own"),
                 "textures/block/stone.png": (b"", "own")}
        pack.check_textures(files, {"libreblock:debug"})
        with self.assertRaisesRegex(ValueError, "libreblock:debug: models/block/stone.json"):
            pack.check_textures(files, set())
        files["models/block/stone_bricks/4.json"] = (b'{"textures": {"all": "block/stone_bricks4"}}', "pp")
        with self.assertRaisesRegex(ValueError, "block/stone_bricks4: models/block/stone_bricks/4.json"):
            pack.check_textures(files, {"libreblock:debug"})

    def picture_files(self, **pictures):
        from PIL import Image

        files = {}
        for name, color in pictures.items():
            buffer = io.BytesIO()
            Image.new("RGBA", (2, 2), color).save(buffer, format="PNG")
            files[f"textures/{name.replace('__', '/')}.png"] = (buffer.getvalue(), "own")
        return files

    def test_a_transparent_picture_fails_without_a_reason(self):
        files = self.picture_files(gui__a=(1, 2, 3, 255), gui__b=(1, 2, 3, 0))
        pack.check_pictures(files, {"gui/b": "a reason"})
        with self.assertRaisesRegex(ValueError, "gui/b: completely transparent"):
            pack.check_pictures(files, {})
        with self.assertRaisesRegex(ValueError, "gui/a: not transparent any more"):
            pack.check_pictures(files, {"gui/a": "a reason", "gui/b": "a reason"})
        self.assertTrue(all(pack.EMPTY.values()))

    def test_a_box_with_holes_fails_without_a_reason(self):
        from PIL import Image

        def picture(hole):
            image = Image.new("RGBA", (16, 16), (200, 180, 140, 255))
            if hole:
                image.putpixel((3, 3), (0, 0, 0, 0))
            buffer = io.BytesIO()
            image.save(buffer, format="PNG")
            return buffer.getvalue(), "own"

        def model(start, end, uv, texture="#shell", parent=None):
            element = {"from": start, "to": end, "faces": {"up": {"uv": uv, "texture": texture}}}
            return {**({"parent": parent} if parent else {}), "textures": {"shell": "block/egg", "base": "block/base"}, "elements": [element]}

        def files(**models):
            return {**{f"models/block/{name}.json": (json.dumps(data).encode(), "own") for name, data in models.items()},
                    "textures/block/egg.png": picture(True), "textures/block/base.png": picture(False)}

        hit = model([5, 0, 5], [8, 3, 8], [2, 2, 6, 6])
        with self.assertRaisesRegex(ValueError, "block/egg_1: block/egg"):
            pack.check_faces(files(egg_1=hit), {})
        pack.check_faces(files(egg_1=hit), {r"block/egg_\d": "a reason"})
        with self.assertRaisesRegex(ValueError, "block/other: no such model"):
            pack.check_faces(files(egg_1=hit), {r"block/egg_\d": "a reason", "block/other": "a reason"})
        child = {"parent": "minecraft:block/egg_1"}
        self.assertEqual(set(pack.holes(files(egg_1=hit, child=child))), {"block/egg_1", "block/child"})

        self.assertEqual(pack.holes(files(beside=model([5, 0, 5], [8, 3, 8], [4, 4, 8, 8]))), {})
        self.assertEqual(pack.holes(files(flat=model([0, 1, 0], [16, 1, 16], [0, 0, 16, 16]))), {})
        overlay = model([0, 0, 0], [16, 16, 16], [0, 0, 16, 16])
        overlay["elements"] += model([0, 0, 0], [16, 16, 16], [0, 0, 16, 16], "#base")["elements"]
        self.assertEqual(pack.holes(files(overlay=overlay)), {})
        self.assertEqual(set(pack.holes(files(cube={"parent": "block/cube_all", "textures": {"all": "block/egg"}}))), {"block/cube"})
        self.assertTrue(all(pack.SEE_THROUGH.values()))

    def test_turtle_egg_shells_have_no_holes(self):
        from PIL import Image

        from art import world

        pictures = [Image.open(pack.OWN / f"textures/block/turtle_egg{suffix}.png").convert("RGBA") for suffix in ("", "_slightly_cracked", "_very_cracked")]
        self.assertEqual([image.getchannel("A").getextrema() for image in pictures], [(255, 255)] * 3)
        self.assertEqual(len({image.tobytes() for image in pictures}), 3)
        drawn = {}
        with mock.patch.object(world, "save", lambda name, image: drawn.update({name: image})):
            world.make_turtle_eggs()
        self.assertEqual([image.tobytes() for image in drawn.values()], [image.tobytes() for image in pictures])

    def test_own_models_name_no_shader_maps(self):
        for name, data in pack.own_files().items():
            if name.startswith("models/"):
                self.assertNotRegex(data.decode(), r'"block/\w+_[ns]"', name)

    def test_a_blinking_heart_differs_from_the_plain_one(self):
        pack.check_pictures(self.picture_files(heart__full=(200, 0, 0, 255), heart__full_blinking=(255, 90, 90, 255)), {})
        with self.assertRaisesRegex(ValueError, "heart/full_blinking: the same as without blinking"):
            pack.check_pictures(self.picture_files(heart__full=(200, 0, 0, 255), heart__full_blinking=(200, 0, 0, 255)), {})

    def test_client_textures(self):
        names = pack.client_textures()
        self.assertIn("libreblock:debug", names)
        self.assertIn("font/galmuri7_0", names)

    def test_shield_patterns_are_white_on_nothing(self):
        from PIL import Image

        path = "textures/entity/shield/circle.png"
        mask = Image.new("RGBA", (64, 64))
        for x, value in enumerate((0, 51, 255)):
            mask.putpixel((x, 0), (value, value, value, 255))
        buffer = io.BytesIO()
        mask.save(buffer, format="PNG")
        for sources, paths in ((({pack.PREFIX + path: buffer.getvalue()}, {}), set()), (({}, {pack.PREFIX + path: buffer.getvalue()}), {path})):
            with archive(sources[0]) as pp, archive(sources[1]) as fid:
                data, source = pack.merge({}, pp, fid, set(), paths)[path]
            image = Image.open(io.BytesIO(data)).convert("RGBA")
            self.assertEqual([image.getpixel((x, 0)) for x in range(4)], [(255, 255, 255, 0), (255, 255, 255, 51), (255, 255, 255, 255), (255, 255, 255, 0)])
            self.assertEqual(source, "derived")
        base = "textures/entity/shield/shield_base.png"
        with archive({pack.PREFIX + base: buffer.getvalue()}) as pp, archive({}) as fid:
            self.assertEqual(pack.merge({}, pp, fid, set(), set())[base], (buffer.getvalue(), "pp"))

    def test_sniffer_egg_sheets_stay_out(self):
        """They are 40 by 32 and would lower the mipmap level of the whole block atlas."""
        excludes = pack.read_list(pack.EXCLUDE)
        for state in derive.SNIFFER_STATES:
            self.assertIn(f"textures/block/sniffer_egg_{state}.png", excludes)
            self.assertIn(f"models/block/sniffer_egg_{state}.json", excludes)
        self.assertIn("models/block/sniffer_egg.json", excludes)

    def test_container_labels_are_readable(self):
        from PIL import Image

        labels = {  # left, top and width of the dark labels
            "inventory": ((97, 6, 44),),
            "dispenser": ((62, 6, 52), (8, 72, 47)),
            "hopper": ((8, 6, 64), (8, 39, 47)),
            "brewing_stand": ((50, 6, 76), (8, 72, 47)),
            "enchanting_table": ((8, 6, 45), (8, 72, 47)),
            "anvil": ((60, 6, 74), (8, 72, 47)),
            "grindstone": ((8, 6, 100), (8, 72, 47)),
            "smithing": ((44, 15, 68), (8, 72, 47)),
            "stonecutter": ((8, 5, 62), (8, 72, 47)),
            "loom": ((8, 4, 26), (8, 72, 47)),
            "cartography_table": ((8, 4, 92), (8, 72, 47)),
            "horse": ((8, 6, 64), (8, 72, 47)),
            "nautilus": ((8, 6, 64), (8, 72, 47)),
            "villager": ((128, 6, 118), (37, 6, 34), (107, 72, 47)),
            "creative_inventory/tab_items": ((8, 6, 100),),
            "creative_inventory/tab_item_search": ((8, 6, 64),),
        }
        with archive(self.derive_sources()) as pp, archive({}) as fid:
            derived = derive.derive(pp, fid)
        for name, boxes in labels.items():
            image = Image.open(io.BytesIO(derived[f"textures/gui/container/{name}.png"])).convert("RGBA")
            for left, top, width in boxes:
                self.assertGreater(contrast(LABEL, average(image, (left, top, left + width, top + 8))), 4.5, (name, left, top))
                self.assertGreater(contrast(LABEL, average(image, (left + width, top, left + width + 3, top + 8))), 4.5, (name, left, top, "right margin"))

    def test_no_paper_under_the_trade_experience_bar(self):
        from PIL import Image

        sources = self.derive_sources()
        with archive(sources) as pp, archive({}) as fid:
            derived = derive.derive(pp, fid)
        name, box = "textures/gui/container/villager.png", (136, 15, 238, 22)
        images = [Image.open(io.BytesIO(data)).convert("RGBA").crop(box).tobytes() for data in (sources[pack.PREFIX + name], derived[name])]
        self.assertEqual(*images)

    def test_vignettes_darken_only_the_edges(self):
        """The game multiplies the screen by one minus the colour, whatever the alpha."""
        from PIL import Image

        for name, middle in (("vignette", 0), ("credits_vignette", 26)):
            image = Image.open(io.BytesIO(pack.own_files()[f"textures/misc/{name}.png"])).convert("RGBA")
            self.assertEqual(image.getchannel("A").getextrema(), (255, 255), name)
            width, height = image.size
            ray = [average(image, (x, height // 2 - 4, x + 8, height // 2 + 4)) for x in range(width // 2 - 8, -1, -8)]
            for channel in range(3):
                levels = [color[channel] for color in ray]
                self.assertEqual(levels, sorted(levels), name)
                self.assertLessEqual(levels[0], middle, name)
                self.assertGreater(levels[-1], middle + 80, name)
            corners = [average(image, (x, y, x + 8, y + 8)) for x in (0, width - 8) for y in (0, height - 8)]
            self.assertGreater(min(map(min, corners)), 180, name)

    def test_toast_text_is_readable(self):
        from PIL import Image

        own = pack.own_files()
        for name in ("recipe", "tutorial"):
            image = Image.open(io.BytesIO(own[f"textures/gui/sprites/toast/{name}.png"]))
            self.assertEqual(image.size, (160, 32))
            for color in ((0x50, 0x00, 0x50), (0, 0, 0)):
                self.assertGreater(contrast(color, average(image, (4, 4, 156, 28))), 4.5, name)

    def test_end_sky_is_visible(self):
        from PIL import Image
        import recolor

        target = json.loads(recolor.COLORS.read_text())["environment/end_sky"]
        image = Image.open(io.BytesIO(pack.own_files()["textures/environment/end_sky.png"])).convert("RGB")
        colors = [(count, *recolor.lab(color)) for count, color in image.getcolors(1 << 16)]
        total = sum(count for count, _, _ in colors)
        self.assertAlmostEqual(sum(count * l for count, l, _ in colors) / total, target[0], delta=0.03)
        mean = sum(count * ab for count, _, ab in colors) / total
        self.assertAlmostEqual(abs(mean - complex(target[1], target[2])), 0.0, delta=0.03)

    def test_end_flash_fades_smoothly(self):
        from PIL import Image

        alpha = Image.open(io.BytesIO(pack.own_files()["textures/environment/celestial/end_flash.png"])).convert("RGBA").getchannel("A")
        self.assertEqual(alpha.getpixel((0, 0)), 0)
        self.assertGreater(alpha.getpixel((32, 32)), 200)
        ray = [alpha.getpixel((32 + step, 32 + step // 2)) for step in range(32)]
        self.assertLess(max(abs(a - b) for a, b in zip(ray, ray[1:])), 32)

    def test_empty_upstream_textures_are_drawn(self):
        from PIL import Image

        own = pack.own_files()
        visible = lambda name: sum(alpha > 25 for alpha in Image.open(io.BytesIO(own[f"textures/{name}.png"])).convert("RGBA").getchannel("A").tobytes())
        low, medium, high = (visible(f"entity/wolf/wolf_armor_crackiness_{name}") for name in ("low", "medium", "high"))
        self.assertTrue(10 < low < medium < high < 200, (low, medium, high))
        self.assertGreater(visible("particle/flash"), 300)

    def test_derived_files_are_credited(self):
        files = {"models/derived.json": (b"derived", "derived")}
        self.assertIn("derived from Pixel Perfection Legacy/Fidelity", pack.credits(files))
        self.assertIn("CC BY-SA 4.0", pack.credits(files))

    def derive_sources(self):
        from PIL import Image

        entries = {}
        prefix = "assets/minecraft/"
        add = lambda path, size, palette=None: entries.__setitem__(
            prefix + path, image_bytes(size, palette or ((120, 120, 120, 255), (200, 200, 200, 255)))
        )
        for color in ("", *derive.DYE_COLORS):
            add(f"textures/entity/shulker/shulker{'_' + color if color else ''}.png", (64, 64))
        for state in derive.SNIFFER_STATES:
            add(f"textures/block/sniffer_egg_{state}.png", (40, 32))
        for stage in range(10):
            add(f"textures/block/destroy_stage_{stage}.png", (16, 16))
        add("textures/block/jukebox_side.png", (16, 16))
        add("textures/block/lightning_rod.png", (16, 16))
        add("textures/block/open_eyeblossom.png", (16, 16), ((220, 220, 220, 255), (220, 80, 40, 255)))
        add("textures/block/open_eyeblossom_e.png", (16, 16), ((255, 150, 70, 255),))
        add("textures/block/redstone_dust_line_overlay.png", (16, 16), ((0, 0, 0, 0),))
        for name in derive.SHIELD_PATTERNS:
            add(f"textures/entity/banner/{name}.png", (64, 64), ((240, 240, 230, 200),))
        for name in derive.LABEL_STRIPS:
            add(f"textures/gui/container/{name}.png", (512 if name == "villager" else 256, 256), ((93, 88, 84, 255),))
        paper = io.BytesIO()
        Image.new("RGBA", (256, 256), (235, 210, 179, 255)).save(paper, format="PNG")
        entries[prefix + "textures/gui/container/generic_54.png"] = paper.getvalue()
        add("textures/entity/equipment/humanoid_baby/leather.png", (64, 64), ((200, 200, 200, 255),))
        add("textures/entity/equipment/humanoid_leggings/leather_overlay.png", (64, 32), ((103, 65, 41, 255),))
        add("textures/block/small_dripleaf_top.png", (16, 16), ((110, 150, 60, 255),))
        add("textures/particle/flame.png", (8, 8), ((240, 180, 80, 255),))
        add("textures/particle/soul_fire_flame.png", (8, 8), ((80, 180, 190, 255),))
        return entries

    def test_derive_layouts_and_determinism(self):
        from PIL import Image

        with archive(self.derive_sources()) as pp, archive({}) as fid:
            derived = derive.derive(pp, fid)
            again = derive.derive(pp, fid)

        self.assertEqual(derived.keys(), again.keys())
        for name in derived:
            self.assertEqual(derived[name], again[name], name)

        self.assertEqual(len(derived), 82)
        expected = {
            "textures/block/shulker_box.png": (16, 16),
            "textures/block/black_shulker_box.png": (16, 16),
            "textures/block/sniffer_egg_very_cracked_west.png": (16, 16),
            "textures/block/destroy_oit_stage_9.png": (16, 16),
            "textures/block/jukebox_bottom.png": (16, 16),
            "textures/block/lightning_rod_on.png": (16, 16),
            "textures/block/open_eyeblossom_emissive.png": (16, 16),
            "textures/block/redstone_dust_overlay.png": (16, 32),
            "textures/entity/shield/flow.png": (64, 64),
            "textures/particle/trial_spawner_detection_4.png": (8, 8),
            "textures/particle/trial_spawner_detection_ominous_4.png": (8, 8),
            "textures/particle/ominous_spawning.png": (16, 16),
        }
        for name, size in expected.items():
            self.assertEqual(Image.open(io.BytesIO(derived[name])).size, size, name)

        self.assertIn(b'"animation"', derived["textures/block/redstone_dust_overlay.png.mcmeta"])
        shield = Image.open(io.BytesIO(derived["textures/entity/shield/flow.png"])).convert("RGBA")
        self.assertEqual(shield.getchannel("A").getbbox(), (2, 2, 12, 22))
        self.assertEqual(shield.getpixel((2, 2)), (255, 255, 255, 255))
        self.assertFalse([color for _, color in shield.getcolors() if color[3] and color[:3] != (255, 255, 255)])


def cached():
    return all(pack.verify(pack.CACHE / spec["file"], spec) for spec in (pack.PIXEL_PERFECTION, pack.PIXEL_PERFECTION_FIDELITY))


@unittest.skipUnless(cached(), "needs both upstream packs in the cache")
class BuiltPackTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        """Two builds in processes of their own, with another hash seed each."""
        with tempfile.TemporaryDirectory() as directory:
            paths = [pathlib.Path(directory, f"{seed}.zip") for seed in (1, 2)]
            script = pathlib.Path(pack.__file__)
            builds = [subprocess.Popen([sys.executable, str(script), "--output", str(path)], env={**os.environ, "PYTHONHASHSEED": path.stem}, stdout=subprocess.DEVNULL) for path in paths]
            codes = [build.wait() for build in builds]
            if any(codes):
                raise RuntimeError(f"the build failed: {codes}")
            cls.builds = [path.read_bytes() for path in paths]
        cls.zip = zipfile.ZipFile(io.BytesIO(cls.builds[0]))

    def test_a_second_build_is_the_same(self):
        self.assertEqual(*map(pack.digest, self.builds))

    def test_every_file_has_a_credit(self):
        credits = self.zip.read("CREDITS.md").decode()
        for name in self.zip.namelist():
            if name.startswith(pack.PREFIX):
                self.assertIn(f"- `{name[len(pack.PREFIX):]}`", credits)

    def test_models_name_plain_textures(self):
        """A copy under a name of our own would keep the old picture when a resource pack replaces the plain one."""
        from PIL import Image

        prefix = pack.PREFIX + "textures/"
        plain, copies = set(json.loads(pack.recolor.COLORS.read_text())), {}

        def picture(name):
            image = Image.open(io.BytesIO(self.zip.read(f"{prefix}{name}.png"))).convert("RGBA")
            visible = Image.new("RGBA", image.size)
            visible.paste(image, (0, 0), image.getchannel("A").point(lambda alpha: 255 if alpha else 0))
            return image.size, visible.tobytes()

        for name in self.zip.namelist():
            texture = name[len(prefix):-len(".png")]
            if name.startswith((prefix + "block/", prefix + "item/")) and name.endswith(".png") and texture in plain:
                copies.setdefault(picture(texture), set()).add(texture)
        used = {pack.sprite(texture) for name in self.zip.namelist() if name.startswith(pack.PREFIX + "models/") and name.endswith(".json")
                for texture in json.loads(self.zip.read(name)).get("textures", {}).values()}
        # The mace may not mix block and item textures, and a plain bookshelf is not a chiseled one.
        keep = {"item/heavy_core", "block/bookshelf_top"}
        self.assertEqual({texture: copies[picture(texture)] for texture in used - plain - keep if not texture.startswith("#") and picture(texture) in copies}, {})

    def test_faces_between_full_blocks_are_culled(self):
        """Else they are drawn inside of every wall of such blocks."""
        prefix = pack.PREFIX + "models/block/"
        for name in self.zip.namelist():
            if name.startswith(prefix) and name.endswith(".json"):
                for element in json.loads(self.zip.read(name)).get("elements", ()):
                    self.assertEqual([side for side in pack.outer_faces(element) if "cullface" not in element["faces"][side]], [], name)

    def test_every_drawn_texture_is_defined(self):
        """A model with a texture has to define every texture its faces and entries name."""
        prefix = pack.PREFIX + "models/"
        models = {name[len(prefix):-len(".json")]: json.loads(self.zip.read(name)) for name in self.zip.namelist() if name.startswith(prefix) and name.endswith(".json")}

        def chain(name):
            while name in models:
                yield models[name]
                name = models[name].get("parent", "").removeprefix("minecraft:")

        def defined(textures, slot):
            seen = set()
            while slot in textures and slot not in seen:
                seen.add(slot)
                texture = pack.sprite(textures[slot])
                if not texture.startswith("#"):
                    return True
                slot = texture[1:]
            return False

        open_slots = {}
        # The game's own models take the last two as a parent.
        templates = {model.get("parent", "").removeprefix("minecraft:") for model in models.values()} | {"block/flower_pot_cross", "block/stem_growth0"}
        for name in models.keys() - templates:
            textures, elements = {}, None
            for model in chain(name):
                textures = {**model.get("textures", {}), **textures}
                elements = model.get("elements") if elements is None else elements
            if not any(defined(textures, slot) for slot in textures):
                continue  # a template of the game's models
            names = set(textures) | {face["texture"].removeprefix("#") for element in elements or () for face in element["faces"].values()}
            missing = {slot for slot in names if not defined(textures, slot)}
            if missing:
                open_slots[name] = missing
        self.assertEqual(open_slots, {})

    def test_no_texture_is_empty(self):
        from PIL import Image

        colors = json.loads(pack.recolor.COLORS.read_text())
        for name in colors:
            image = Image.open(io.BytesIO(self.zip.read(f"{pack.PREFIX}textures/{name}.png"))).convert("RGBA")
            self.assertIsNotNone(image.getchannel("A").getbbox(), name)

    def picture(self, name):
        from PIL import Image

        return Image.open(io.BytesIO(self.zip.read(f"{pack.PREFIX}textures/{name}.png"))).convert("RGBA")

    def test_interface_pictures_are_up_to_date(self):
        from PIL import Image

        own = pack.own_files()
        for name, image in interface.pictures().items():
            self.assertEqual(Image.open(io.BytesIO(own[f"textures/{name}.png"])).convert("RGBA").tobytes(), image.tobytes(), name)

    def test_added_sky_pictures_end_in_black(self):
        """The game adds them to the sky, so any other edge shows as a square."""
        names = [name[len(pack.PREFIX) + len("textures/"):-len(".png")] for name in self.zip.namelist() if name.startswith(f"{pack.PREFIX}textures/environment/celestial/") and name.endswith(".png")]
        self.assertGreater(len(names), 9)
        for name in [*names, "environment/sun", "environment/moon_phases"]:
            image = self.picture(name)
            for x in range(image.width):
                for y in range(image.height):
                    if x in (0, image.width - 1) or y in (0, image.height - 1):
                        r, g, b, a = image.getpixel((x, y))
                        self.assertEqual((r * a, g * a, b * a), (0, 0, 0), (name, x, y))

    def test_blinking_hearts_are_brighter(self):
        def brightness(image):
            visible = [(count, color) for count, color in image.getcolors() if color[3]]
            return sum(count * sum(color[:3]) for count, color in visible) / sum(count for count, _ in visible)

        names = [name for name in self.zip.namelist() if "/hud/heart/" in name and name.endswith("_blinking.png")]
        self.assertEqual(len(names), 22)
        for name in names:
            name = name[len(pack.PREFIX) + len("textures/"):-len("_blinking.png")]
            self.assertGreater(brightness(self.picture(f"{name}_blinking")), brightness(self.picture(name)) + 30, name)

    def test_states_can_be_told_apart(self):
        groups = (
            [f"container/beacon/button{state}" for state in ("", "_highlighted", "_selected", "_disabled")],
            [f"container/enchanting_table/enchantment_slot{state}" for state in ("", "_highlighted", "_disabled")],
            [f"container/anvil/text_field{state}" for state in ("", "_disabled")],
            [f"hud/effect_background{state}" for state in ("", "_ambient")],
            [f"recipe_book/{kind}_overlay{state}" for kind in ("crafting", "furnace") for state in ("", "_highlighted", "_disabled", "_disabled_highlighted")],
        )
        for group in groups:
            self.assertEqual(len({self.picture(f"gui/sprites/{name}").tobytes() for name in group}), len(group), group)

    def test_enchantment_text_is_readable(self):
        for state, name, cost in (("", (0x68, 0x5E, 0x4A), (0x80, 0xFF, 0x20)), ("_highlighted", (0xFF, 0xFF, 0x80), (0x80, 0xFF, 0x20)), ("_disabled", (0x34, 0x2F, 0x25), (0x40, 0x7F, 0x10))):
            slot = self.picture(f"gui/sprites/container/enchanting_table/enchantment_slot{state}")
            self.assertGreater(contrast(name, average(slot, (20, 2, 86, 11))), 3, state)
            self.assertGreater(contrast(cost, average(slot, (91, 9, 106, 16))), 3, state)

    def test_effect_text_is_readable(self):
        for state in ("", "_ambient", "_large", "_small"):
            panel = self.picture(f"gui/sprites/container/inventory/effect_background{state}")
            for color in ((255, 255, 255), (0x80, 0x80, 0x80)):
                self.assertGreater(contrast(color, average(panel, (10, 7, 26, 24))), 3, state)

    def test_interface_pictures_do_not_read_themselves(self):
        drawn, read = interface.pictures(), []
        with mock.patch.object(interface, "picture", side_effect=lambda name, picture=interface.picture: read.append(name) or picture(name)):
            interface.pictures()
        self.assertFalse(set(read) & set(drawn))

    def test_no_icon_is_painted_into_a_slot(self):
        """The game draws its own, and none while the slot is missing."""
        for name, spots in derive.PLAIN_SLOTS.items():
            image = self.picture(f"gui/container/{name}")
            for (left, top), _, (width, height) in spots:
                inner = image.crop((left + 2, top + 2, left + width - 2, top + height - 2))
                self.assertLessEqual(len(inner.getcolors()), 2, (name, left, top))

    def test_baby_armor_has_undyed_parts(self):
        from PIL import Image

        overlay = Image.open(io.BytesIO(self.zip.read(f"{pack.PREFIX}textures/entity/equipment/humanoid_baby/leather_overlay.png"))).convert("RGBA")
        self.assertEqual(overlay.size, (64, 64))
        self.assertEqual(overlay.getchannel("A").histogram()[255], 18 + 5 + 1)  # belt and cuffs


if __name__ == "__main__":
    unittest.main()
