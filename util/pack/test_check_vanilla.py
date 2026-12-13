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
"""Run with: python3 util/pack/test_check_vanilla.py"""
import contextlib
import io
import pathlib
import shutil
import tempfile
import unittest
import zipfile

from PIL import Image

import check_vanilla as check

PATH = "assets/minecraft/textures/block/a.png"


def png(size, pixel, mode="RGBA"):
    image = Image.new(mode, size, (0, 0, 0, 0))
    for y in range(size[1]):
        for x in range(size[0]):
            color = pixel(x, y)
            if color is not None:
                image.putpixel((x, y), color)
    buffer = io.BytesIO()
    image.save(buffer, format="PNG")
    return buffer.getvalue()


def pattern(x, y):
    return (x * 30 % 256, y * 50 % 256, (x + y) * 20 % 256, 255)


def other(x, y):
    return (255 - x, 7, 200 - y, 255)


def mixed(share):
    return lambda x, y: pattern(x, y) if y * 8 + x < share * 64 else other(x, y)


def row(colors, alpha=None):
    return png((len(colors), 1), lambda x, y: (colors[x], 0, 0, 255 if alpha is None else alpha[x]))


class CheckVanillaTest(unittest.TestCase):
    def test_identical_bytes_anywhere(self):
        data = png((4, 4), pattern)
        identical, pixels = check.check({"assets/minecraft/textures/item/b.png": data}, {PATH: data, "pack.mcmeta": b"{}"})
        self.assertEqual(identical, [(PATH, "assets/minecraft/textures/item/b.png")])
        self.assertEqual(pixels, [])

    def test_renamed_png_matches_despite_different_transparent_rgb(self):
        game = png((8, 8), lambda x, y: pattern(x, y) if x else None)
        copy = png((8, 8), lambda x, y: pattern(x, y) if x else (50, 5, 15, 0))
        self.assertNotEqual(game, copy)
        self.assertEqual(check.check({PATH: game}, {"old.png": copy}), ([("old.png", PATH)], []))

    def test_renamed_png_must_have_the_same_dimensions_and_visible_content(self):
        game = {PATH: png((8, 8), lambda x, y: (4, 1, 9, 255)), "empty.png": png((2, 2), lambda x, y: None)}
        pack = {"strip.png": png((4, 16), lambda x, y: (4, 1, 9, 255)), "blank.png": png((2, 2), lambda x, y: (1, 0, 0, 0))}
        self.assertEqual(check.check(game, pack), ([], []))

    def test_scaled_copy_is_found(self):
        game = png((8, 8), pattern)
        scaled = png((16, 16), lambda x, y: pattern(x // 2, y // 2))
        _, pixels = check.check({PATH: game}, {PATH: scaled})
        self.assertEqual(pixels, [(PATH, 1.0)])

    def test_threshold(self):
        game = {PATH: png((8, 8), pattern)}
        self.assertEqual(check.check(game, {PATH: png((8, 8), mixed(0.25))})[1], [(PATH, 0.25)])
        self.assertEqual(check.check(game, {PATH: png((8, 8), mixed(0.1))})[1], [])
        self.assertEqual(check.check(game, {PATH: png((8, 8), mixed(0.1))}, threshold=0.05)[1], [(PATH, 0.109375)])

    def test_only_visible_pixels_count(self):
        game = png((8, 8), lambda x, y: pattern(x, y) if x < 2 else None)
        pack = png((8, 8), lambda x, y: pattern(x, y) if x < 2 else (0, 0, 0, 0) if x < 4 else other(x, y))
        self.assertAlmostEqual(check.overlap(pack, game), 16 / 48)
        hidden = png((8, 8), lambda x, y: None if x < 2 else other(x, y))
        self.assertEqual(check.overlap(hidden, game), 0.0)

    def test_tolerance(self):
        game = png((8, 8), pattern)
        shifted = png((8, 8), lambda x, y: tuple(min(255, value + 2) for value in pattern(x, y)[:3]) + (255,))
        self.assertEqual(check.overlap(shifted, game), 0.0)
        self.assertEqual(check.overlap(shifted, game, tolerance=2), 1.0)

    def test_animation_strip_against_single_frame(self):
        game = png((4, 4), pattern)
        strip = png((4, 12), lambda x, y: pattern(x, y) if y < 4 else other(x, y))
        self.assertEqual(check.overlap(strip, game), 1.0)

    def test_different_paths_require_exact_image_matches(self):
        game = {PATH: png((8, 8), pattern)}
        pack = {"assets/minecraft/textures/block/c.png": png((8, 8), lambda x, y: (*pattern(x, y)[:3], 254)), "assets/minecraft/a.txt": b"text"}
        self.assertEqual(check.check(game, pack), ([], []))

    def test_palette_recoloring_cli(self):
        source = png((2, 2), lambda x, y: pattern(x ^ y, 0))
        target = png((2, 2), lambda x, y: other(x ^ y, 0))
        self.assertEqual(check.check({PATH: source}, {PATH: target}), ([], []))
        with tempfile.TemporaryDirectory() as root:
            game, pack = pathlib.Path(root) / "source.zip", pathlib.Path(root) / "pack.zip"
            for path, data in ((game, source), (pack, target)):
                with zipfile.ZipFile(path, "w") as zipped:
                    zipped.writestr(PATH, data)
            output = io.StringIO()
            with contextlib.redirect_stdout(output):
                self.assertEqual(check.main([str(game), str(pack)]), 1)
            self.assertEqual(output.getvalue(), f"palette {PATH}\n")

    def test_palette_can_collapse_colors(self):
        game = {PATH: row([1, 2, 3, 1])}
        pack = {PATH: row([7, 7, 8, 7])}
        self.assertEqual(check.audit(game, pack), ([], [], [PATH]))

    def test_palette_ignores_hidden_rgb_but_requires_the_same_alpha(self):
        alpha = [255, 128, 255, 0, 0]
        game = {PATH: row([1, 2, 1, 3, 3], alpha)}
        colors = [7, 8, 7, 8, 9]
        self.assertEqual(check.audit(game, {PATH: row(colors, alpha)}), ([], [], [PATH]))
        for changed in ([255, 128, 255, 255, 0], [255, 127, 255, 0, 0]):
            with self.subTest(alpha=changed):
                self.assertEqual(check.audit(game, {PATH: row(colors, changed)}), ([], [], []))

    def test_palette_requires_consistent_mapping_and_visible_detail(self):
        for source, target in (
            ([1, 2, 1, 2], [7, 7, 8, 8]),  # Same frequencies, inconsistent positions.
            ([1, 2, 3], [7, 8, 7]),  # Only the output repeats.
            ([1, 1, 1], [7, 7, 7]),
            ([1, 2, 1], [7, 7, 7]),
        ):
            with self.subTest(source=source, target=target):
                self.assertEqual(check.audit({PATH: row(source)}, {PATH: row(target)}), ([], [], []))

    def test_palette_requires_same_path_and_original_dimensions(self):
        game = {PATH: png((2, 2), lambda x, y: pattern(x, 0))}
        renamed = {"other.png": png((2, 2), lambda x, y: other(x, 0))}
        self.assertEqual(check.audit(game, renamed), ([], [], []))
        scaled = png((4, 4), lambda x, y: other(x // 2, 0))
        strip = png((2, 4), lambda x, y: other(x, 0))
        for image in (scaled, strip):
            self.assertEqual(check.audit(game, {PATH: image}), ([], [], []))

    def test_palette_does_not_duplicate_alias_or_pixel_findings(self):
        source = row([10, 20, 10, 20])
        target = row([11, 80, 11, 80])
        game = {PATH: source, "alias.png": target, "b.png": source}
        pack = {PATH: target, "b.png": row([11, 90, 11, 90])}
        self.assertEqual(check.audit(game, pack, threshold=0.5, tolerance=1),
                         ([(PATH, "alias.png")], [("b.png", 0.5)], []))
        self.assertEqual(check.audit(game, pack, threshold=0.6, tolerance=1),
                         ([(PATH, "alias.png")], [], ["b.png"]))

    def test_main(self):
        root = pathlib.Path(tempfile.mkdtemp())
        try:
            jar, pack = root / "client.jar", root / "pack.zip"
            with zipfile.ZipFile(jar, "w") as zipped:
                zipped.writestr(PATH, png((8, 8), pattern))
                zipped.writestr("net/Game.class", b"class")
            with zipfile.ZipFile(pack, "w") as zipped:
                zipped.writestr(PATH, png((8, 8), mixed(0.5)))
                zipped.writestr("assets/minecraft/class.bin", b"class")
            output = io.StringIO()
            with contextlib.redirect_stdout(output):
                self.assertEqual(check.main([str(jar), str(pack)]), 1)
            self.assertEqual(output.getvalue(), f"pixels {PATH} 0.500\n")
            with zipfile.ZipFile(pack, "w") as zipped:
                zipped.writestr(PATH, png((8, 8), other))
            with contextlib.redirect_stdout(io.StringIO()):
                self.assertEqual(check.main([str(jar), str(pack)]), 0)
        finally:
            shutil.rmtree(root)


if __name__ == "__main__":
    unittest.main()
