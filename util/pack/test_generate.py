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
import pathlib
import shutil
import sys
import tempfile
import unittest
import zipfile
from unittest import mock

import generate_pack as pack
import derive

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent / "art"))
import redraws  # noqa: E402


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
        self.assertEqual(pack.mcmeta(104), b'{\n  "pack": {\n    "description": "LibreBlock default pack",\n    "pack_format": 104\n  }\n}\n')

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

    def test_derived_files_are_credited(self):
        files = {"models/derived.json": (b"derived", "derived")}
        self.assertIn("derived from Pixel Perfection Legacy/Fidelity", pack.credits(files))
        self.assertIn("CC BY-SA 4.0", pack.credits(files))

    def derive_sources(self):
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

        self.assertEqual(len(derived), 64)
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


if __name__ == "__main__":
    unittest.main()
