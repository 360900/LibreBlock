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

    def test_the_leaf_litter_item_keeps_its_color(self):
        """Only the block gets the color of the biome."""
        target = [0.494, 0.037, 0.054, 0.096, 0.018]
        out, _ = run({"item/leaf_litter": png(DIRT), "block/leaf_litter": png(DIRT)}, {"item/leaf_litter": target, "block/leaf_litter": [0.6, 0, 0, 0.05, 0]})
        self.assertLess(abs(stats(out["item/leaf_litter"]).ab - complex(*target[1:3])), 0.01)
        self.assertTrue(all(r == g == b for r, g, b, _ in pixels(out["block/leaf_litter"])))

    def test_highlights_are_not_clipped(self):
        out, _ = run({"block/x": png(((100, 100, 100), (180, 180, 180), (220, 220, 220), (235, 235, 235)))}, {"block/x": [0.93, 0, 0, 0.2, 0]})
        light = [color[0] for color in pixels(out["block/x"])]
        self.assertEqual(light, sorted(set(light)))
        self.assertLess(light[-1], 255)

    def test_black_around_the_sun_stays_black(self):
        """The game adds the sun and the moon to the sky, so any other color shows as a square."""
        colors = ((0, 0, 0),) * 8 + ((250, 220, 90), (255, 250, 200))
        for name in ("environment/celestial/sun", "environment/sun", "environment/celestial/moon/full_moon", "environment/moon_phases"):
            recolored, changed = run({name: png(colors)}, {name: [0.3, 0.0, 0.03, 0.2, 0.03]})
            self.assertEqual(pixels(recolored[name])[0], (0, 0, 0, 255), name)
            self.assertEqual(changed, [f"textures/{name}.png"])

    def test_a_texture_on_its_own_has_its_own_target(self):
        out, changed = run({"block/crafter_bottom": png(STONE), "block/crafter_side": png(STONE)},
                           {"block/crafter_bottom": [0.35, 0, 0, 0.04, 0], "block/crafter_side": [0.6, 0, 0, 0.04, 0]})
        self.assertAlmostEqual(stats(out["block/crafter_bottom"]).l, 0.35, delta=0.02)
        self.assertAlmostEqual(stats(out["block/crafter_side"]).l, 0.6, delta=0.02)

    def test_blocks_and_worn_armor_differ_from_the_ingot(self):
        out, _ = run({name: png(STONE) for name in ("item/iron_ingot", "block/iron_block", "entity/equipment/humanoid/iron", "item/iron_sword")},
                     {"item/iron_ingot": [0.6, 0, 0, 0.05, 0], "block/iron_block": [0.85, 0, 0, 0.05, 0], "entity/equipment/humanoid/iron": [0.8, 0, 0, 0.05, 0]})
        self.assertEqual(out["item/iron_ingot"], out["item/iron_sword"])
        for name, l in (("item/iron_ingot", 0.6), ("block/iron_block", 0.85), ("entity/equipment/humanoid/iron", 0.8)):
            self.assertAlmostEqual(stats(out[name]).l, l, delta=0.02)

    def test_particles_take_the_hue_but_keep_their_shades(self):
        fire = ((250, 200, 60), (230, 90, 30), (60, 40, 35))
        out, _ = run({"particle/explosion_4": png(fire), "particle/sonic_boom_9": png(fire)},
                     {"particle/explosion_4": [1.0, 0, 0, 0, 0], "particle/sonic_boom_9": [0.8, -0.12, -0.04, 0.05, 0.02]})
        for color in pixels(out["particle/explosion_4"]):
            self.assertLessEqual(max(color[:3]) - min(color[:3]), 1)
        for data in out.values():
            self.assertEqual(len(set(pixels(data))), 3)
        self.assertNotIn("warm", [recolor.hue(color[:3]) for color in pixels(out["particle/sonic_boom_9"])])

    def test_effect_icons_keep_the_dark_sign(self):
        sign, field = (60, 60, 60), (150, 90, 140)
        out, _ = run({"mob_effect/speed": png((sign, field))}, {"mob_effect/speed": [0.75, -0.06, -0.05, 0.1, 0.02]})
        result = pixels(out["mob_effect/speed"])
        self.assertEqual(result[0][:3], sign)
        self.assertEqual(recolor.hue(result[1][:3]), "blue")

    def test_materials_within_a_texture(self):
        out, _ = run({"block/dandelion": png(((60, 110, 50), (220, 150, 40)))}, {"block/dandelion": [0.71, -0.07, 0.13, 0.17, 0.07]})
        leaf, flower = (recolor.lab(color[:3]) for color in pixels(out["block/dandelion"]))
        self.assertAlmostEqual(leaf[0], 0.56, delta=0.03)
        self.assertAlmostEqual(flower[0], 0.86, delta=0.03)

    def test_own_textures_are_matched_only_when_listed(self):
        target = [0.45, 0, 0, 0.05, 0]
        _, changed = run({name: png(STONE) for name in ("particle/leaf_0", "particle/geyser_base_01", "block/stone")},
                         {name: target for name in ("particle/leaf_0", "particle/geyser_base_01", "block/stone")}, "own")
        self.assertEqual(changed, ["textures/particle/leaf_0.png"])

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
