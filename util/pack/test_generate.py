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
import pathlib
import shutil
import tempfile
import unittest
import zipfile

import generate_pack as pack


def archive(entries):
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as zipped:
        for name, data in entries.items():
            zipped.writestr(name, data)
    return zipfile.ZipFile(io.BytesIO(buffer.getvalue()))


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

    def test_rejects_missing_fidelity_file(self):
        with archive({}) as pp, archive({}) as fid:
            with self.assertRaises(ValueError):
                pack.merge({}, pp, fid, set(), {"models/missing.json"})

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


if __name__ == "__main__":
    unittest.main()
