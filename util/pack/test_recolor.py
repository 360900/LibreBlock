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
"""Run with: python3 util/pack/test_recolor.py"""
import io
import unittest

from PIL import Image

import recolor

STONE = ((120, 110, 104), (134, 122, 115), (106, 98, 92))
DIRT = ((133, 90, 67), (112, 76, 57), (150, 104, 78))
GEM = ((90, 200, 230), (150, 230, 250))


def png(colors, alpha=255):
    image = Image.new("RGBA", (len(colors), 2))
    for x, color in enumerate(colors):
        image.putpixel((x, 0), (*color, alpha))
    buffer = io.BytesIO()
    image.save(buffer, format="PNG")
    return buffer.getvalue()


def pixels(data):
    image = Image.open(io.BytesIO(data)).convert("RGBA")
    return [image.getpixel((x, 0)) for x in range(image.width)]


def stats(data):
    return recolor.Stats([(*recolor.lab(color[:3]), color[3] / 255) for color in pixels(data)])


def run(textures, targets, source="pp"):
    files = {f"textures/{name}.png": (data, source) for name, data in textures.items()}
    changed = recolor.recolor(files, targets)
    return {name: files[f"textures/{name}.png"][0] for name in textures}, changed


class RecolorTest(unittest.TestCase):
    def test_lab_round_trip(self):
        for color in STONE + DIRT + GEM + ((0, 0, 0), (255, 255, 255), (255, 0, 0), (0, 0, 255)):
            self.assertEqual(recolor.rgb(*recolor.lab(color)), color)

    def test_villagers_stay(self):
        names = ("entity/villager/type/plains", "entity/zombie_villager/zombie_villager", "entity/wandering_trader/wandering_trader")
        _, changed = run({name: png(DIRT) for name in names}, {name: [0.3, 0.0, 0.0, 0.05, 0.01] for name in names})
        self.assertEqual(changed, [])

    def test_stained_glass_frame_takes_the_color(self):
        out, _ = run({"block/lime_stained_glass": png(((25, 25, 25), (53, 53, 53), (167, 214, 136)))}, {"block/lime_stained_glass": [0.77, -0.14, 0.15, 0.0, 0.0]})
        self.assertEqual([recolor.hue(color[:3]) for color in pixels(out["block/lime_stained_glass"])], ["green"] * 3)

    def test_cooked_cod_has_no_blue(self):
        out, _ = run({"item/cooked_cod": png(((30, 60, 130), (50, 90, 160), (150, 90, 70)))}, {"item/cooked_cod": [0.7, 0.03, 0.06, 0.1, 0.02]})
        self.assertNotIn("blue", [recolor.hue(color[:3]) for color in pixels(out["item/cooked_cod"])])

    def test_plain_texture_matches(self):
        out, _ = run({"block/dirt": png(DIRT, 128)}, {"block/dirt": [0.55, 0.03, 0.06, 0.05, 0.01]})
        result = stats(out["block/dirt"])
        self.assertAlmostEqual(result.l, 0.55, delta=0.01)
        self.assertAlmostEqual(result.dev, 0.05, delta=0.01)
        self.assertLess(abs(result.ab - complex(0.03, 0.06)), 0.01)
        self.assertEqual({color[3] for color in pixels(out["block/dirt"])}, {128})

    def test_shared_colors_change_alike(self):
        targets = {"block/dirt": [0.55, 0.03, 0.06, 0.05, 0.01], "block/stone": [0.6, 0, 0, 0.03, 0], "item/diamond": [0.85, -0.1, 0, 0.05, 0.02],
                   "block/diamond_ore": [0.7, -0.03, 0, 0.1, 0.03], "block/grass_block_side": [0.5, 0, 0.07, 0.07, 0.04]}
        out, _ = run({"block/dirt": png(DIRT), "block/stone": png(STONE), "item/diamond": png(GEM), "block/diamond_ore": png(STONE + GEM),
                      "block/grass_block_side": png(DIRT + ((60, 120, 50),))}, targets)
        self.assertEqual(pixels(out["block/diamond_ore"]), pixels(out["block/stone"]) + pixels(out["item/diamond"]))
        self.assertEqual(pixels(out["block/grass_block_side"])[:3], pixels(out["block/dirt"]))

    def test_neutral_colors_of_mixed_textures_stay_neutral(self):
        grey = (90, 90, 90)
        out, _ = run({"entity/x/x": png((grey, grey, (180, 60, 50), (60, 90, 200)))}, {"entity/x/x": [0.6, 0.06, 0.05, 0.12, 0.05]})
        r, g, b, _ = pixels(out["entity/x/x"])[0]
        self.assertLessEqual(max(r, g, b) - min(r, g, b), 1)

    def test_faces_and_variants_share_a_map(self):
        out, _ = run({"block/oak_door_top": png(DIRT), "block/oak_door_bottom": png(DIRT), "item/oak_door": png(DIRT), "block/dirt": png(DIRT), "block/dirt3": png(DIRT)},
                     {"block/oak_door_top": [0.5, 0.02, 0.07, 0.05, 0.01], "block/oak_door_bottom": [0.55, 0.02, 0.07, 0.05, 0.01], "block/dirt": [0.45, 0.03, 0.05, 0.05, 0.01]})
        self.assertEqual(out["block/oak_door_top"], out["block/oak_door_bottom"])
        self.assertEqual(out["block/oak_door_top"], out["item/oak_door"])
        self.assertEqual(out["block/dirt"], out["block/dirt3"])

    def test_tinted_textures_end_neutral(self):
        for source in ("pp", "own"):
            out, _ = run({"block/grass_block_top": png(DIRT), "block/grass_block_top1": png(DIRT)}, {"block/grass_block_top": [0.6, 0, 0, 0.05, 0]}, source)
            for data in out.values():
                self.assertTrue(all(r == g == b for r, g, b, _ in pixels(data)))

    def test_highlights_are_not_clipped(self):
        out, _ = run({"block/x": png(((100, 100, 100), (180, 180, 180), (220, 220, 220), (235, 235, 235)))}, {"block/x": [0.93, 0, 0, 0.2, 0]})
        light = [color[0] for color in pixels(out["block/x"])]
        self.assertEqual(light, sorted(set(light)))
        self.assertLess(light[-1], 255)

    def test_left_alone(self):
        target = [0.3, 0, 0.1, 0.05, 0.02]
        names = ("block/dirt_n", "block/dirt_s", "block/open_eyeblossom_emissive", "entity/spider/spider_eyes", "gui/x", "painting/x", "map/x", "font/x", "colormap/x",
                 "palettes/trim/x", "entity/player/wide/steve", "entity/shield/cross")
        _, changed = run({name: png(DIRT) for name in names}, {name: target for name in names})
        self.assertEqual(changed, [])
        for source in ("own", "met", "cma", "generated", "end"):
            self.assertEqual(run({"block/dirt": png(DIRT)}, {"block/dirt": target}, source)[1], [])

    def test_deterministic(self):
        textures = {f"block/{name}": png(colors) for name, colors in (("dirt", DIRT), ("stone", STONE), ("coal_ore", STONE + ((20, 20, 20),)))}
        targets = {"block/dirt": [0.55, 0.03, 0.06, 0.05, 0.01], "block/stone": [0.6, 0, 0, 0.03, 0], "block/coal_ore": [0.5, 0, 0, 0.1, 0]}
        self.assertEqual(run(textures, targets), run(dict(reversed(textures.items())), targets))


if __name__ == "__main__":
    unittest.main()
