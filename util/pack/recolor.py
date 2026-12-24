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
"""Match the third-party textures to the brightness, contrast and hue in colors.json.

colors.json holds [mean L, mean a, mean b, deviation of L, deviation of chroma] per texture in OKLab, weighted by alpha.
Textures that belong together (faces, frames, door halves, item and block) form a family with one color map, so equal
colors stay equal. Textures of several materials reuse the maps of the plain ones for the colors they share.
"""
import cmath
import collections
import functools
import io
import json
import math
import pathlib
import re

from PIL import Image

COLORS = pathlib.Path(__file__).resolve().parent / "colors.json"
SOURCES = ("pp", "fidelity", "derived")

WOOD = "oak|spruce|birch|jungle|acacia|dark_oak|mangrove|cherry|pale_oak|poplar|bamboo|crimson|warped"
DYE = "white|orange|magenta|light_blue|yellow|lime|pink|gray|light_gray|cyan|purple|blue|brown|green|red|black"

# Not for parrots, the book and the hook: those originals fill the unused part of their file, which spoils the numbers.
SKIP = re.compile(
    r"(?!particle/|entity/(copper_golem/copper_golem|enderdragon/dragon|phantom/phantom)_eyes).*_(n|s|e|glow|emissive|eyes\d*|palete_change)"
    r"|(gui|painting|map|font|colormap|palettes|trims|effect)/.*|misc/(?!underwater).*"
    r"|(\w+/)*entity/(player|villager|zombie_villager|wandering_trader)/.*|entity/shield/(?!shield_base).*|entity/wither/wither_armor|entity/guardian/guardian_beam|entity/parrot/.*|entity/enchantment/.*|entity/fishing/.*|entity/warden/warden_(bio|puls|heart).*|entity/end_portal/end_portal"
    r"|block/(soul_)?(fire_\d|campfire_.*)|particle/\w*flame|block/(golden_dandelion|sunflower_(front|back))"  # more contrast makes them pale
    r"|block/(destroy_.*|debug\d*|sculk_and_soul_colours|.*_vegitable|empty_.*|(pink_petals|wildflowers)_stem)|item/(empty_.*|.*_colours|filled_map_markings)|environment/end_sky|particle/(particles|fire_colour_pallet|trial_spawner_detection_.*)"
)

# Our own textures that are matched like the others.
OWN = re.compile(
    r"block/(bamboo_stage0|pitcher_crop_bottom|tripwire)|item/light_\d+|entity/(conduit/wind\w*|end_crystal/end_crystal_beam|wolf/wolf_armor_crackiness_\w+)"
    r"|particle/(cherry|drip|gust|leaf|pale_oak|sculk_charge|sculk_soul|soul|sweep)_\w+"
)
# Textures that share their map with none: their target differs from that of the family.
ALONE = re.compile(
    r"block/(bamboo_stage0|cartography_table_side3|cocoa_stage\d|crafter_bottom|lightning_rod_on|pitcher_crop_\w+)"
    r"|item/(bamboo_raft|dried_kelp|leather_horse_armor|light_\d+)|entity/llama/llama_gray_baby|mob_effect/.*"
    r"|particle/(cherry|drip|explosion|gust|leaf|pale_oak|sculk_charge|sculk_soul|sonic_boom|soul|splash|sweep)_\w+"
)
# Textures that take the hue of the target as a whole, and those with next to no contrast in the target: (texture, least deviation of L).
MONO = [(re.compile(pattern), dev) for pattern, dev in (
    (r"particle/explosion_\d+", 0.07), (r"particle/sweep_\d", 0.05), (r"particle/(sonic_boom|soul)_\d+", 0.08),
    (r"particle/(splash_\d|trial_omen)|item/wheat_seeds|entity/end_portal/end_gateway_beam", 0.03),
)]

# The game adds these to the sky, so their black has to stay black.
ADDED = re.compile(r"environment/(celestial/(sun|moon/\w+)|sun|moon_phases)")

# Greyscale textures that get their color in the game.
TINTED = re.compile(
    r"block/(grass_block_top\d*|grass_block_side_overlay|grass\d*|short_grass|tall_grass_\w+|fern\d*|large_fern_\w+|bush\d*"
    r"|(oak|spruce|birch|jungle|acacia|dark_oak|mangrove)_leaves\d*|betterleaves/better_leaves_(oak|spruce|birch|jungle|acacia|dark_oak|mangrove)"
    r"|vine|lily_pad|leaf_litter|(attached_)?(melon|pumpkin)_stem|water_\w+|redstone_dust_(dot|line\d))"
    r"|item/(leather_(boots|leggings|chestplate|helmet|horse_armor)|potion_overlay|tipped_arrow_head|firework_star_overlay|wolf_armor_overlay|leaf_litter)"
    r"|entity/equipment/\w+/leather|entity/equipment/wolf_body/armadillo_scute_overlay|models/armor/leather_layer_\d"
    r"|entity/(banner/(?!banner_base)\w+|beacon/\w+|experience/\w+|fish/tropical_\w+|cat/cat_collar\w*|wolf/wolf_collar\w*|sheep/sheep_(wool|fur)\w*)"
    r"|particle/(effect|generic|spell|big_smoke|sga|spark|glitter)_\w+"
)

FACES = "top|bottom|side|sides|front|back|end|inner|outer|inside|outside|north|south|east|west|up|down|vertical|tentacles|base|round|pivot|saw|head|foot|stem|tip|middle|frustum|merge|left|right|double|pane|post|hor|extra|alt|old|mirror|corner|small|tall|short|full|item"
STATES = "on|off|lit|powered|active|inactive|ominous|triggered|crafting|ejecting|reward|honey|open|occupied|empty|moist|dead|bloom|baby|angry|tame|nectar|sleep|shooting|charging|cold_baby|pulling|cast|broken|slightly_cracked|very_cracked|not_cracked"
SUFFIX = re.compile(rf"(_({FACES}|{STATES}|stage)|_?\d+[ab]?)+")
METAL = "copper|iron|golden|gold|diamond|netherite"
ARMOR = "boots|leggings|chestplate|helmet|horse_armor|nautilus_armor"
TOOL = "sword|pickaxe|axe|shovel|hoe|spear|spear_in_hand"

# Pattern, family and the plain families whose maps it shares. Flags:
# = those maps are the only ones, ? the texture shows something else than the target.
RULES = [(re.compile(pattern), name, refs) for pattern, name, refs in (
    (r"block/(gold|iron|diamond|emerald)_block", r"\1_block", ()),
    (r"entity/equipment/(?:humanoid\w*|nautilus_body)/(gold|iron|diamond|chainmail|leather)", r"armor/\1", ()),
    (r"block/dried_ghast_hydration_(\d)_\w+", r"block/dried_ghast_\1", ()),
    (r"block/trial_spawner_top_(?:in)?active", "block/trial_spawner_top", ()),
    (r"block/vault_side_\w+_ominous", "block/vault_side_ominous", ()),
    (rf"block/({WOOD})_sign", r"sign/block/\1", ()),
    (rf"item/wooden_({TOOL})", "tool/wooden", ("item/stick",)),
    (rf"item/stone_({TOOL})", "tool/stone", ("item/stick",)),
    (rf"item/gold(?:en)?_({TOOL})", "tool/gold", ("=", "item/stick", "gold")),
    (rf"item/({METAL})_({TOOL})", r"tool/\1", ("=", "item/stick", r"\1")),
    (rf"item/golden_({ARMOR})|item/gold_(ingot|nugget)|block/gold_block|entity/equipment/\w+/gold|models/armor/gold_layer_\d", "gold", ()),
    (rf"item/({METAL})_(?:{ARMOR}|ingot|nugget)|entity/equipment/\w+/({METAL})", r"\1\2", ()),
    (rf"models/armor/({METAL}|chainmail|turtle)_\w+", r"\1", ()),
    (r"(?:item|block)/(iron|diamond|netherite)(?:_block(?:_alt)?)?", r"\1", ()),
    (r"(?:item|block)/(emerald|coal|redstone|lapis)(?:_block|_lazuli)?", r"\1", ()),
    (r"(?:item|block)/(raw_\w+?)(?:_block)?", r"\1", ()),
    (r"item/(leather\w*)_overlay|entity/equipment/\w+/(leather)_overlay|models/armor/(leather)_\w+_overlay", "leather_overlay", ()),
    (rf"item/leather_({ARMOR})|entity/equipment/\w+/leather|models/armor/leather_\w+", "leather", ()),
    (r"item/chainmail_\w+|entity/equipment/\w+/chainmail", "chainmail", ()),
    (r"block/deepslate_(iron|gold|copper)_ore\d*", r"ore/deepslate_\1", ("=", "block/deepslate", r"raw_\1")),
    (r"block/deepslate_(\w+)_ore\d*", r"ore/deepslate_\1", ("=", "block/deepslate", r"\1")),
    (r"block/nether_gold_ore\d*", "ore/nether_gold", ("=", "block/netherrack", "gold")),
    (r"block/nether_quartz_ore\d*", "ore/nether_quartz", ("=", "block/netherrack", "item/quartz")),
    (r"block/(iron|gold|copper)_ore\d*", r"ore/\1", ("=", "block/stone", r"raw_\1")),
    (r"block/(\w+)_ore\d*", r"ore/\1", ("=", "block/stone", r"\1")),
    (r"block/gilded_blackstone", "ore/gilded", ("=", "block/blackstone", "gold")),
    (r"block/stone_(granite|diorite)\d", r"ore/\1", ("=", "block/stone", r"block/\1")),
    (r"block/grass_block_top\d*|block/grass_block_side_overlay", "block/grass_block_top", ()),
    (r"block/(grass_block)_side|block/grass_block_snow|block/grass_path_side", "block/grass_block_side", ("block/dirt", "block/snow")),
    (r"block/(podzol|mycelium|dirt_path)_side", r"block/\1_side", ("=", "block/dirt", r"block/\1_top", r"block/\1_top1")),
    (r"block/(podzol|mycelium|dirt_path)_top", r"block/\1_top", ()),
    (r"block/(?:dirt|grass)_path_top1", "block/dirt_path_top1", ()),
    (r"block/grass_path_top", "block/dirt_path_top", ()),
    (r"block/wheat_stage_?(?:full_)?(\d)a?", r"block/wheat_\1", ()),
    (r"block/sunflower_(?:bottom|top)", "block/sunflower_stem", ()),
    (r"block/(rooted_dirt|farmland)(?:_moist)?", r"block/\1", ("block/dirt",)),
    (r"block/(crimson|warped)_nylium_side", r"block/\1_nylium_side", ("=", "block/netherrack", r"block/\1_nylium")),
    (r"block/mossy_(cobblestone|stone_bricks)\d*", r"block/mossy_\1", (r"block/\1",)),
    (r"block/cracked_(\w+?)\d*", r"block/\1", ()),
    (r"block/cobble_mossy_wall_\w+", "block/mossy_cobblestone", ("block/cobblestone",)),
    (r"block/cobble_wall_\w+", "block/cobblestone", ()),
    (r"block/suspicious_(sand|gravel)\w*", r"block/\1", ()),
    (rf"block/({WOOD})_(?:log|stem)_top\d*", r"block/\1_log_top", ("=", r"block/\1_log", r"block/stripped_\1_log_top")),
    (rf"block/(stripped_)?({WOOD})_(?:log|stem|block)_top\d*", r"block/\1\2_log_top", ()),
    (rf"block/(stripped_)?({WOOD})_(?:log|stem|block)\d*", r"block/\1\2_log", ()),
    (rf"block/({WOOD})_bark_top", r"block/\1_log", ()),
    (r"block/bamboo_fence(?:_gate)?(?:_particle)?", "block/bamboo_fence", ()),
    (rf"block/({WOOD})_(?:planks\d*|fence\w*)|block/fence\w*_({WOOD})", r"block/\1\2_planks", ()),
    (rf"block/({WOOD})_door_\w+|item/({WOOD})_door", r"door/\1\2", (r"block/\1\2_planks",)),
    (rf"block/({WOOD})_trapdoor", r"trapdoor/\1", (r"block/\1_planks",)),
    (rf"block/({WOOD})_shelf", r"shelf/\1", (r"block/stripped_\1_log", r"block/\1_planks")),
    (rf"(?:block|item)/({WOOD})_(?:hanging_)?sign|block/sign_({WOOD})|entity/signs/(?:hanging/)?({WOOD})", r"sign/\1\2\3", (r"block/\1\2\3_planks",)),
    (rf"entity/(?:chest_)?boat/({WOOD})|item/({WOOD})_(?:chest_)?(?:boat|raft)", r"boat/\1\2", (r"block/\1\2_planks",)),
    (r"block/betterleaves/better_leaves_(\w+)", r"block/\1_leaves", ()),
    (rf"block/({DYE})_bed\w*|item/({DYE})_bed|entity/bed/({DYE})", r"bed/\1\2\3", (r"block/oak_planks",)),
    (rf"block/({DYE})_shulker_box|entity/shulker/shulker_({DYE})", r"shulker/\1\2", ()),
    (r"block/shulker_box|entity/shulker/shulker", "shulker/plain", ()),
    (rf"(?:item|block)/({DYE})_candle\w*", r"candle/\1", ()),
    (rf"item/({DYE})_harness|entity/equipment/happy_ghast_body/({DYE})_harness", r"harness/\1\2", ()),
    (rf"item/({DYE})_cushion|entity/cushion/({DYE})_cushion", r"cushion/\1\2", ()),
    (rf"block/({DYE})_stained_glass(?:_pane_top)?", r"glass/\1", ()),
    (rf"block/({DYE})_concrete_powder", r"block/\1_concrete_powder", ()),
    (r"block/glass(?:_pane_top)?", "glass/plain", ()),
    (rf"item/({DYE})_dye", r"dye/\1", ("=", "dye/bowl", r"block/\1_wool")),
    (r"dye/bowl", "dye/bowl", ("=", "item/bowl")),
    (r"item/(\w+)_spawn_egg", r"egg/\1", ("?", r"entity/\1")),
    (r"item/cooked_cod", "item/cooked_cod", ("item/cod",)),
    (r"item/(\w+)_bucket", r"item/\1_bucket", ("item/bucket", r"item/\1")),
    (r"item/tnt_minecart", "item/tnt_minecart", ("=", "item/minecart", "block/tnt")),
    (r"item/(\w+)_minecart", r"item/\1_minecart", ("item/minecart",)),
    (r"item/(music_disc_\w+)", r"item/\1", ()),
    (r"item/crossbow\w*", "item/crossbow", ("item/stick",)),
    (r"item/bow(?:_pulling_\d)?", "item/bow", ("item/stick",)),
    (r"item/\w+_pottery_sherd|item/pottery_sherd", "item/pottery_sherd", ()),
    (r"entity/decorated_pot/\w+", "entity/decorated_pot", ()),
    (r"item/\w+_armor_trim_smithing_template|item/armor_trim_smithing_template", "item/smithing_template", ()),
    (r"item/\w+_banner_pattern|item/banner_pattern_base", "item/banner_pattern", ()),
    (r"item/(\w+)_map|item/map", "item/map", ()),
    (r"entity/banner/(?!banner_base)\w+", "entity/banner", ()),
    (r"entity/fish/(tropical_[ab])\w*", r"entity/fish/\1", ()),
    (r"entity/horse/horse_markings_(\w+?)(?:_baby)?", r"entity/horse/markings_\1", ()),
    (r"entity/(villager|zombie_villager)/profession_level/(\w+)", r"entity/villager/level/\2", ()),
    (r"entity/sheep/sheep_(wool|fur)\w*|entity/sheep/sheep\d+", "entity/sheep/wool", ()),
    (r"environment/(?:celestial/moon/\w+|moon_phases)", "environment/moon", ()),
    (r"environment/(?:celestial/)?sun", "environment/sun", ()),
    (r"particle/([a-z_]+?)_?\d+", r"particle/\1", ()),
    (r"block/(\w+_ice|ice|packed_ice\w*|\w*sandstone\w*?)(?:_[a-z]_sandstone|\d+)", r"block/\1", ()),
    (r"block/(carved_pumpkin|jack_o_lantern)", r"block/\1", ("=", "block/pumpkin")),
    (r"block/(activator|detector)_rail(?:_on)?", r"block/\1_rail", ("block/rail",)),
    (r"block/flowering_azalea_leaves", "block/flowering_azalea_leaves", ("block/azalea_leaves",)),
    (r"block/(potted_)?flowering_azalea_(?:bush_)?(?:side|top|plant)", r"block/\1flowering_azalea", ("block/azalea",)),
    (r"block/powered_rail(?:_on)?", "block/powered_rail", ("=", "block/rail", "gold")),
    (r"block/(\w+_terracotta)", r"block/\1", ()),
)]
# Variants of another hue than the texture with the target.
LIKE = {"block/dirt_path_top1": "block/dirt_path_top", "block/grass_path_top1": "block/dirt_path_top"}
# (chroma, contrast) of the target to aim for where its full strength leaves glaring spots.
SOFT = {r"entity/creeper/creeper": (0.9, 0.65), r"block/wheat_stage[0-3]": (0.72, 0.8)}
# Materials within a texture that get a map of their own: (texture, colors, family whose map they take or texture whose target or target, its change in lightness).
PARTS = [(re.compile(pattern), colors, source, l) for pattern, colors, source, l in (
    (r"item/golden_carrot", "green", "item/carrot", None),
    (r"item/cooked_cod", "blue", "item/cooked_cod", -0.12),
    (r"item/cod_(?:bucket|spawn_egg)", "blue", "item/cod", None),
    (rf"block/((?:{DYE})_stained_glass)(?:_pane_top)?", "grey", r"block/\1", -0.05),
    (r"item/diamond_horse_armor|entity/equipment/horse_body/diamond", "grey", (0.56, 0.0, 0.01, 0.07), 0),
    (r"block/azure_bluet", "blue", (0.93, -0.005, 0.012, 0.04), 0),
    (r"block/beacon", "warm", "block/beacon", 0),
    (r"block/dandelion", "warm", (0.86, -0.02, 0.165, 0.06), 0),
    (r"block/dandelion", "green", (0.56, -0.1, 0.1, 0.07), 0),
    (r"entity/chest/christmas(?:_left|_right)?", "warm", (0.41, 0.125, 0.07, 0.08), 0),
)]
# Plain chromatic families that any texture may share colors with.
COMMON = tuple(f"block/{wood}_planks" for wood in WOOD.split("|")) + ("item/stick", "gold", "copper", "diamond", "emerald", "redstone", "lapis", "block/dirt", "block/netherrack")

NEAR = 0.05  # OKLab distance up to which a color counts as one of a plain texture
GREY = 0.03  # chroma below which a color is neutral
WHITE = 0.985
BLACK = 0.06


def lab(color):
    r, g, b = (v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in (c / 255 for c in color))
    l = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b) ** (1 / 3)
    m = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b) ** (1 / 3)
    s = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b) ** (1 / 3)
    return (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            complex(1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s, 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s))


lab = functools.lru_cache(None)(lab)


def _linear(l, ab):
    a, b = ab.real, ab.imag
    x, y, z = (l + 0.3963377774 * a + 0.2158037573 * b) ** 3, (l - 0.1055613458 * a - 0.0638541728 * b) ** 3, (l - 0.0894841775 * a - 1.2914855480 * b) ** 3
    return (4.0767416621 * x - 3.3077115913 * y + 0.2309699292 * z, -1.2684380046 * x + 2.6097574011 * y - 0.3413193965 * z,
            -0.0041960863 * x - 0.7034186147 * y + 1.7076147010 * z)


def rgb(l, ab):
    """The color of (l, ab); one that RGB can not show moves towards a medium grey."""
    l = min(max(l, 0.0), 1.0)
    for step in range(21):
        linear = _linear(l + (0.65 - l) * step / 40, ab * (1 - step / 20))
        if all(-0.002 <= v <= 1.002 for v in linear):
            break
    clipped = (min(max(v, 0.0), 1.0) for v in linear)
    return tuple(round(255 * (12.92 * v if v <= 0.0031308 else 1.055 * v ** (1 / 2.4) - 0.055)) for v in clipped)


def clamp(value, low, high):
    return min(max(value, low), high)


def ramp(value, low, high):
    x = clamp((value - low) / (high - low), 0.0, 1.0)
    return x * x * (3 - 2 * x)


def hue(color):
    _, ab = lab(color)
    angle = math.degrees(cmath.phase(ab)) % 360
    return "grey" if abs(ab) < GREY else "green" if 105 < angle < 190 else "blue" if 190 <= angle < 300 else "warm"


def turn(source, target, scale, angle):
    """The factor that turns the chroma source into target, within the given limits."""
    factor = target / source
    return cmath.rect(clamp(abs(factor), 1 / scale, scale), clamp(cmath.phase(factor), -angle, angle))


class Stats:
    """Weighted moments of [(l, ab, weight)]."""

    def __init__(self, colors):
        self.weight = sum(w for _, _, w in colors) or 1e-9
        self.l = sum(l * w for l, _, w in colors) / self.weight
        self.ab = sum((ab * w for _, ab, w in colors), 0j) / self.weight
        self.dev = math.sqrt(sum((l - self.l) ** 2 * w for l, _, w in colors) / self.weight)
        self.low = min((l for l, _, _ in colors), default=0.0)
        self.high = max((l for l, _, _ in colors), default=1.0)
        self.grey = sum(w for _, ab, w in colors if abs(ab) < GREY) / self.weight
        chroma = sum(abs(ab) * w for _, ab, w in colors) / self.weight
        self.coherence = abs(self.ab) / chroma if chroma else 1.0

    @property
    def plain(self):
        return self.grey > 0.92 or abs(self.ab) > GREY and self.coherence > 0.94


class Target:
    def __init__(self, rows):
        count = len(rows)
        self.l = sum(row[0] for row in rows) / count
        self.ab = sum(complex(row[1], row[2]) for row in rows) / count
        self.dev = math.sqrt(sum(row[3] ** 2 + (row[0] - self.l) ** 2 for row in rows) / count)
        self.spread = math.sqrt(sum(row[4] ** 2 + abs(complex(row[1], row[2]) - self.ab) ** 2 for row in rows) / count)


def lightness(stats, l, dev, limit):
    """Move and stretch the lightness; no color becomes white or black that was not."""
    k = clamp(dev / max(stats.dev, 1e-3), 1 / limit, limit)
    white, black = max(WHITE, stats.high), min(BLACK, stats.low)
    above = min(k, max(white - l, 0) / max(stats.high - stats.l, 1e-3))
    below = min(k, max(l - black, 0) / max(stats.l - stats.low, 1e-3))
    # Colors beyond those of stats (of a texture that shares this map) stay between its extremes and white or black.
    top, bottom = l + (stats.high - stats.l) * above, l - (stats.l - stats.low) * below

    def convert(value):
        if value > stats.high:
            return top + (value - stats.high) * min(above, max(white - top, 0) / (1.001 - stats.high) / 2)
        if value < stats.low:
            return bottom - (stats.low - value) * min(below, max(bottom - black, 0) / (stats.low + 0.001) / 2)
        return l + (value - stats.l) * (above if value > stats.l else below)
    return convert


def plain_map(colors, target):
    stats = Stats(colors)
    factor = turn(stats.ab, target.ab, 1.8, math.pi) if abs(stats.ab) > GREY and abs(target.ab) > 0.01 else clamp(abs(target.ab) / max(abs(stats.ab), 1e-3), 0.3, 1)
    shift = target.ab - factor * stats.ab
    if target.spread > max(0.03, abs(target.ab)):  # of several hues, their mean says nothing
        factor, shift = 1, 0
    level = target.l
    for _ in range(4):
        light = lightness(stats, min(level, WHITE - min(target.dev, 0.03)), target.dev, 2)
        level += target.l - sum(light(l) * w for l, _, w in colors) / stats.weight
    # Dark colors take less of a cast.
    return lambda l, ab: (light(l), ab * factor + shift * min(1.2, light(l) / max(level, 0.05)))


def mixed_map(colors, target, mapped):
    """The map of what is left of a texture after mapped = [(l, ab, weight)] took their share."""
    stats = Stats(colors)
    share = stats.weight / (stats.weight + sum(w for _, _, w in mapped))
    trust = min(1.0, share / 0.4)
    total = stats.weight / share
    rest_l = (target.l * total - sum(l * w for l, _, w in mapped)) / stats.weight
    rest_ab = (target.ab * total - sum((ab * w for _, ab, w in mapped), 0j)) / stats.weight
    reach = 0.12 if mapped else 0.25
    level = stats.l + clamp((rest_l - stats.l) * trust, -reach, reach)
    light = lightness(stats, level, target.dev if share > 0.99 else stats.dev, 1.6)
    goal = stats.ab + (rest_ab - stats.ab) * trust
    factor = turn(stats.ab, goal, 1.6 ** trust, math.radians(30) * ramp(stats.coherence, 0.9, 0.98)) if abs(stats.ab) > 0.015 and abs(goal) > 0.005 else 1
    return lambda l, ab: (light(l), ab * (1 + (factor - 1) * ramp(abs(ab), 0.01, GREY)))


def mono_map(colors, target, dev):
    stats = Stats(colors)
    goal = min(target.l, WHITE - dev)
    light = lightness(stats, goal, max(target.dev, dev), 2)
    return lambda l, ab: (light(l), target.ab * min(1.2, light(l) / max(goal, 0.05)))


def icon_map(colors, target):
    """Only the field of an effect icon takes the color, the sign on it and the frame stay dark."""
    sign = min(colors)[0]
    field = [(l, ab, weight) for l, ab, weight in colors if l > sign + 0.03]
    if not field or abs(target.ab) < 0.02 and target.l < 0.7:
        return lambda l, ab: (l, ab)
    mean = Stats(field)
    level = clamp(target.l, sign + 0.22, 0.85)
    return lambda l, ab: (level + l - mean.l, target.ab * 1.15) if l > sign + 0.03 else (l, ab)


def family(name):
    """(family, plain families it shares colors with, flags)."""
    if ALONE.fullmatch(name) or any(pattern.fullmatch(name) for pattern, _ in MONO):
        return "alone/" + name, (), ""
    for pattern, group, refs in RULES:
        match = pattern.fullmatch(name)
        if match:
            return match.expand(group), tuple(match.expand(ref) for ref in refs if ref not in "=?"), "".join(ref for ref in refs if ref in "=?")
    kind, _, rest = name.partition("/")
    folder, _, leaf = rest.rpartition("/")
    leaf = SUFFIX.sub("", leaf) or leaf if not SUFFIX.fullmatch("_" + leaf) else leaf
    return "/".join(part for part in (kind, folder, leaf) if part), (), ""


def texture_name(path):
    match = re.fullmatch(r"(?:textures/(?=.*\.png)|(?=(?:mcpatcher|optifine)/))(.+)\.png", path)
    return match.group(1) if match else None


def histogram(image):
    colors = collections.Counter()
    for count, (r, g, b, a) in image.getcolors(image.width * image.height):
        if a:
            colors[r, g, b] += count * a / 255
    return colors


def nearest(color, palette):
    l, ab = lab(color)
    return min(math.hypot(l - x, abs(ab - y)) for x, y in palette)


class Recolor:
    def __init__(self, textures, targets):
        """textures: {name: histogram}"""
        dyes = collections.Counter(color for name, colors in textures.items() if name.endswith("_dye") for color in colors)
        textures = {**textures, "dye/bowl": {color: 1 for color, count in sorted(dyes.items()) if count > 8}}  # every dye lies in the same one
        self.textures = textures
        self.targets = {**{name: targets[like] for name, like in LIKE.items() if like in targets}, **targets}
        for pattern, (chroma, dev) in SOFT.items():
            for name in filter(re.compile(pattern).fullmatch, targets):
                l, a, b, *spread = targets[name]
                self.targets[name] = [l, a * chroma, b * chroma, spread[0] * dev, spread[1]]
        self.members = collections.defaultdict(list)
        self.refs = {}
        for name in sorted(textures):
            group, refs, flags = family(name)
            if TINTED.fullmatch(name):
                group = "tint/" + group
            elif name.startswith("item/") and group.startswith("item/"):
                block = "block/" + group[5:]
                if any(block + end in textures and not TINTED.fullmatch(block + end) for end in ("", "_top", "_side", "_front", "_bottom")):
                    group = block
            self.members[group].append(name)
            self.refs.setdefault(group, (refs, flags))
        for group, (refs, flags) in self.refs.items():
            if group.startswith("egg/"):
                self.refs[group] = tuple(ref for ref in sorted(self.members) if re.match(rf"entity/(.+/)?{group[4:]}(_[^/]*)?$", ref)), flags

    def colors(self, group):
        """[(rgb, weight)] of a family; every texture with a target counts the same."""
        members = self.members[group] + (self.members["armor/gold"] + self.members["gold_block"] if group == "gold" else [])  # the items alone are too few to tell its hue
        known = [name for name in members if name in self.targets and self.textures[name]]
        merged = collections.Counter()
        for name in known or members:
            total = sum(self.textures[name].values())
            for color, weight in self.textures[name].items():
                merged[color] += weight / total
        return sorted(merged.items()), [self.targets[name] for name in known]

    @functools.lru_cache(None)
    def palette(self, group):
        """The colors of a family without its rare ones."""
        colors, _ = self.colors(group)
        total = sum(weight for _, weight in colors)
        return {color: lab(color) for color, weight in colors if weight > total * 0.004}

    def common(self, group, colors):
        """The common families whose very colors make up a part of these."""
        left = {color: weight for color, weight in colors if abs(lab(color)[1]) > GREY}
        total = sum(weight for _, weight in colors)
        found = []
        while left:
            shares = [(sum(left[c] for c in left if c in self.palette(ref)), sum(c in self.palette(ref) for c in left), -i, ref)
                      for i, ref in enumerate(COMMON) if ref in self.members and ref != group]
            share, count, _, ref = max(shares, default=(0, 0, 0, None))
            if share < total * 0.12 or count < 2:
                break
            found.append(ref)
            left = {c: w for c, w in left.items() if c not in self.palette(ref)}
        return tuple(found)

    @functools.lru_cache(None)
    def map(self, group):
        colors, rows = self.colors(group)
        labs = [(*lab(color), weight) for color, weight in colors]
        refs, flags = self.refs[group]
        closed = "=" in flags
        refs = tuple(ref for ref in refs if ref in self.members and self.palette(ref))
        if not labs:
            return lambda color: color
        target = Target(rows) if rows and "?" not in flags else None
        if group.startswith("tint/"):
            stats = Stats(labs)
            light = plain_map(labs, target) if target else lambda l, ab: (l, ab)
            return lambda color: rgb(light(*lab(color))[0], 0j)
        if target and group.startswith("alone/"):
            name = group.removeprefix("alone/")
            dev = next((dev for pattern, dev in MONO if pattern.fullmatch(name)), None)
            if dev is not None or name.startswith("mob_effect/"):
                own = icon_map(labs, target) if dev is None else mono_map(labs, target, dev)
                return lambda color: rgb(*own(*lab(color)))
        if target and not closed and Stats(labs).plain:
            own = plain_map(labs, target)
            return lambda color: rgb(*own(*lab(color)))
        if not closed:
            refs = refs or self.common(group, colors) if group.startswith(("block/", "item/", "shelf/")) else refs
        if not refs and not target and not flags:
            refs, closed = self.lookalike(group, colors), True
        maps = [(self.palette(ref).values(), self.lab_map(ref)) for ref in refs]

        def shares(color):
            distances = [min(math.hypot(lab(color)[0] - x, abs(lab(color)[1] - y)) for x, y in palette) for palette, _ in maps]
            if not distances:
                return [], 1.0
            least = min(distances)
            weights = [max(0.0, 1 - (d - least) / (NEAR / 4)) for d in distances]
            total = sum(weights)
            rest = 0.0 if closed else ramp(least, 0.2 * NEAR, NEAR)
            return [w / total * (1 - rest) for w in weights], rest

        def shared(color):
            weights, rest = shares(color)
            points = [(w, m(color)) for w, (_, m) in zip(weights, maps) if w]
            return sum(w * p[0] for w, p in points), sum((w * p[1] for w, p in points), 0j), rest

        own = None
        if not closed:
            left, taken = [], []
            for (color, weight), (l, ab, _) in zip(colors, labs):
                x, y, rest = shared(color)
                if rest:
                    left.append((l, ab, weight * rest))
                if rest < 1:
                    taken.append((x / (1 - rest), y / (1 - rest), weight * (1 - rest)))
            if left and target:
                own = mixed_map(left, target, taken)

        def apply(color):
            if closed and not maps:
                return color
            x, y, rest = shared(color)
            if rest:
                l, ab = own(*lab(color)) if own else lab(color)
                x, y = x + l * rest, y + ab * rest
            return rgb(x, y)
        return apply

    @functools.lru_cache(None)
    def lab_map(self, group):
        convert = self.map(group)
        return functools.lru_cache(None)(lambda color: lab(convert(color)))

    def parts(self, name, convert):
        """convert, except for the colors that PARTS treats on their own."""
        for pattern, kind, source, change in PARTS:
            match = pattern.fullmatch(name)
            if not match:
                continue
            source = match.expand(source) if isinstance(source, str) else source
            inside = [color for color in self.textures[name] if hue(color) == kind]
            if change is None:
                part = self.map(source) if source in self.members else None
            elif inside and (source in self.targets or not isinstance(source, str)):
                l, a, b, dev = (self.targets[source] if isinstance(source, str) else source)[:4]
                light = plain_map([(*lab(color), self.textures[name][color]) for color in sorted(inside)], Target([[l + change, a, b, min(dev, 0.07), 0]]))
                part = lambda color, light=light: rgb(*light(*lab(color)))
            else:
                part = None
            if part:
                convert = lambda color, part=part, inside=frozenset(inside), convert=convert: part(color) if color in inside else convert(color)
        return convert

    def lookalike(self, group, colors):
        """The families with a target that share the most colors with one without."""
        total = sum(weight for _, weight in colors)
        words = set(re.split(r"[/_]", group))
        best = []
        for ref in sorted(self.members):
            if ref == group or not any(name in self.targets and not ref.startswith("tint/") for name in self.members[ref]):
                continue
            share = sum(weight for color, weight in colors if color in self.palette(ref)) / total
            common = len(words & set(re.split(r"[/_]", ref)) - {"block", "item", "entity"})
            if share >= (0.3 if common else 0.6):
                best.append((share + 0.1 * common, ref))
        return (max(best)[1],) if best else ()


def recolor_image(image, convert, keep_black=False):
    pixels = image.load()
    cache = {(0, 0, 0): (0, 0, 0)} if keep_black else {}
    for y in range(image.height):
        for x in range(image.width):
            r, g, b, a = pixels[x, y]
            if a:
                if (r, g, b) not in cache:
                    cache[r, g, b] = convert((r, g, b))
                pixels[x, y] = (*cache[r, g, b], a)
    return any(old != new for old, new in cache.items())


def recolor(files, targets=None):
    """Recolor the third-party textures in files = {path: (bytes, source)} in place and return their paths."""
    targets = json.loads(COLORS.read_text()) if targets is None else targets
    images = {}
    for path, (data, source) in files.items():
        name = texture_name(path)
        if name and (source in SOURCES or source in ("own", "generated") and (TINTED.fullmatch(name) or OWN.fullmatch(name))) and not SKIP.fullmatch(name):
            with Image.open(io.BytesIO(data)) as image:
                images[path] = image.convert("RGBA")
    work = Recolor({texture_name(path): histogram(image) for path, image in images.items()}, targets)
    group = {name: key for key, names in work.members.items() for name in names}
    changed = []
    for path, image in sorted(images.items()):
        name = texture_name(path)
        if recolor_image(image, work.parts(name, work.map(group[name])), ADDED.fullmatch(name)):
            buffer = io.BytesIO()
            image.save(buffer, format="PNG", optimize=True)
            files[path] = (buffer.getvalue(), files[path][1])
            changed.append(path)
    return changed
