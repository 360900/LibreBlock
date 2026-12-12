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
"""Run with: python3 util/sounds/test_generate.py"""
import hashlib
import io
import pathlib
import shutil
import tempfile
import unittest
import zipfile

import generate_sounds as sounds

COMMIT = "0123456789abcdef"


def entry(path, license="CC0", repo="mineclonia", author="Tester"):
    return {"author": author, "commit": COMMIT, "license": license, "path": path, "repo": repo}


class GenerateSoundsTest(unittest.TestCase):
    def setUp(self):
        self.root = pathlib.Path(tempfile.mkdtemp())
        self.repos = {}
        for repo in sounds.REPOS:
            root = self.root / repo
            root.mkdir()
            self.repos[repo] = root

    def tearDown(self):
        shutil.rmtree(self.root)

    def file(self, repo, path, data=b"sound"):
        target = self.root / repo / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)

    def build(self, mapping):
        files, events = sounds.build(mapping, self.repos)
        return files, events, sounds.build_zip(files, events, self.repos)

    def test_output_is_deterministic(self):
        self.file("mineclonia", "a.ogg", b"one")
        self.file("mineclonia", "b.ogg", b"two")
        mapping = {"z.event": [entry("b.ogg")], "a.event": [entry("a.ogg")]}

        first = self.build(mapping)
        second = self.build(mapping)

        self.assertEqual(sounds.dump({"files": first[0]}), sounds.dump({"files": second[0]}))
        self.assertEqual(sounds.dump(sounds.overlay(first[1])), sounds.dump(sounds.overlay(second[1])))
        self.assertEqual(first[2], second[2])

    def test_archive_layout_and_metadata(self):
        self.file("mineclonia", "a.ogg", b"one")
        files, events, data = self.build({"a.event": [entry("a.ogg", license="CC BY-SA 3.0")]})
        sha = next(iter(files))

        with zipfile.ZipFile(io.BytesIO(data)) as archive:
            names = archive.namelist()
            self.assertEqual(names, sorted(names))
            self.assertIn("assets/minecraft/sounds.json", names)
            self.assertIn(f"assets/libreblock/sounds/{sha}.ogg", names)
            self.assertIn("SOUNDS.md", names)
            self.assertIn("licenses/CC-BY-SA-3.0.txt", names)
            for info in archive.infolist():
                self.assertEqual(info.date_time, sounds.ZIP_TIMESTAMP)
                self.assertEqual(info.external_attr, sounds.ZIP_MODE << 16)

    def test_manifest_fields_and_music_stream(self):
        self.file("mineclonia", "music.ogg", b"music")
        files, events = sounds.build({"music.game": [entry("music.ogg")], "block.stone.break": [entry("music.ogg")]}, self.repos)

        file = next(iter(files.values()))
        self.assertEqual(file["size"], 5)
        self.assertEqual(file["sha256"], hashlib.sha256(b"music").hexdigest())
        self.assertIn(COMMIT, file["url"])
        self.assertIn("mineclonia/mineclonia/raw", file["url"])

        overlay = sounds.overlay(events)
        self.assertTrue(overlay["music.game"]["replace"])
        self.assertTrue(overlay["block.stone.break"]["replace"])
        self.assertTrue(overlay["music.game"]["sounds"][0]["stream"])
        self.assertFalse(overlay["block.stone.break"]["sounds"][0]["stream"])

    def test_track_names_of_music_files(self):
        self.file("VoxeLibre", "music/Artist-home_in_the_wilderness.ogg", b"song")
        self.file("mineclonia", "stone.ogg", b"stone")
        files, events = sounds.build({
            "music.game": [entry("music/Artist-home_in_the_wilderness.ogg", repo="VoxeLibre", author="Some Artist")],
            "block.stone.break": [entry("stone.ogg")],
        }, self.repos)

        self.assertEqual(sounds.track_names(files, events), {f"libreblock.{hashlib.sha256(b'song').hexdigest()}": "Some Artist - Home in the Wilderness"})
        self.assertEqual(sounds.track_name({"author": "A", "path": "x/A-of_the_cube_2.ogg"}), "A - Of the Cube 2")

    def test_credits_list_file_and_licenses(self):
        self.file("mineclonia", "a.ogg", b"one")
        files, _ = sounds.build({"a.event": [entry("a.ogg", license="CC BY-SA 3.0", author="Author")]}, self.repos)
        text = sounds.credits(files)

        self.assertIn("`a.ogg`", text)
        self.assertIn("Author", text)
        self.assertIn("[CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/)", text)
        self.assertIn(COMMIT[:7], text)
        self.assertIn("licenses/CC-BY-SA-3.0.txt", text)

    def test_rejects_incompatible_license(self):
        self.file("mineclonia", "a.ogg")
        for license in ("unknown", "CC BY-NC 4.0", "CC BY-ND 4.0", "Mixed CC0/CC BY 4.0/Sampling+"):
            with self.assertRaises(ValueError):
                sounds.build({"a.event": [entry("a.ogg", license=license)]}, self.repos)

    def test_mapping_only_uses_compatible_licenses(self):
        for entries in sounds.load_mapping().values():
            for file in entries:
                self.assertTrue(sounds.compatible(file["license"]), file)
                self.assertIn(file["license"], sounds.LICENSE_FILES)
                self.assertTrue((sounds.LICENSES / sounds.LICENSE_FILES[file["license"]]).is_file())


if __name__ == "__main__":
    unittest.main()
