#!/usr/bin/env python3
#  LibreBlock
#  Copyright (C) 2026 LibreBlock contributors
#
#  This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
#  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
#  You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
#  This software is not affiliated with Mojang AB, the original developer of Minecraft.
#
"""Build the tables of the block and item files of resource packs that Minecraft renamed, for the packs of older servers.

Usage: python3 util/data/renamed_files.py PAGE [--output DIR]

Source: the Minecraft Wiki (https://minecraft.wiki). flattened_files.json holds the renames of 1.13 as {directory: {old: new}}, from the pinned
revision 3776859 of the page "Java Edition 1.13/Resource pack changes", with the slips of that page in CORRECTIONS. PAGE is its wikitext, saved from
https://minecraft.wiki/w/Java_Edition_1.13/Resource_pack_changes?oldid=3776859&action=raw
renamed_files.json holds the later ones as {release: {directory: {old: new}}}, from RENAMES, whose comments name their pages.
A new name that the client's own tables do not have stops the script.
The wiki's text is under CC BY-NC-SA 3.0; only the names of files are taken from it, which are facts, none of its text.
"""
import argparse
import json
import pathlib
import re

import spec

OUTPUT = spec.DATA.parent / "mapping"
SECTIONS = {
    "models/block": ("== Models ==", "=== Block model files ==="),
    "models/item": ("== Models ==", "=== Item model files ==="),
    "textures/block": ("== Textures ==", "=== Blocks ==="),
    "textures/item": ("== Textures ==", "=== Items ==="),
}
NAME = re.compile(r"[a-z0-9_]+")
GONE = {"filled_map_markings"}  # since 26.3

# Slips of the page, as (old, new) of the page: (old, new).
CORRECTIONS = {
    "models/block": {
        # A gate between walls hangs lower and has models of its own: template_fence_gate_wall and template_fence_gate_wall_open, and so for oak, spruce and dark oak.
        **{(f"{wood}_wall_gate_open", f"{wood}_fence_gate_open_wall"): (f"{wood}_wall_gate_open", f"{wood}_fence_gate_wall_open") for wood in ("acacia", "birch")},
        ("jungle_wall_gate_closed", "jungle_fence_gate"): ("jungle_wall_gate_closed", "jungle_fence_gate_wall"),
        ("jungle_wall_gate_open", "jungle_fence_gate_open"): ("jungle_wall_gate_open", "jungle_fence_gate_wall_open"),
        ("light_pressure_plate_up", "light_weigted_pressure_plate"): ("light_pressure_plate_up", "light_weighted_pressure_plate"),
        ("activator_rail_active_rasied_sw", "activator_rail_on_raised_sw"): ("activator_rail_active_raised_sw", "activator_rail_on_raised_sw"),
        # The state and the textures of 1.12 spell it paeonia.
        **{(f"double_peaonia_{half}", f"peony_{half}"): (f"double_paeonia_{half}", f"peony_{half}") for half in ("bottom", "top")},
        # The default pack's upstream, made for current releases, replaces them under these names.
        **{(f"repeater_locked_on_{delay}tick", f"repeater_{delay}tick_locked_on"): (f"repeater_locked_on_{delay}tick", f"repeater_{delay}tick_on_locked") for delay in range(1, 5)},
    },
    "models/item": {
        ("hardened_clay", "terraoctta"): ("hardened_clay", "terracotta"),
        ("light_blue_stained_hardned_clay", "light_blue_terracotta"): ("light_blue_stained_hardened_clay", "light_blue_terracotta"),
        ("mossy_stonebrick", "mossy_stone_brick"): ("mossy_stonebrick", "mossy_stone_bricks"),
        ("peaonie", "peony"): ("paeonia", "peony"),
    },
}


def both(kind, **names):
    """The same renames for the models and the textures."""
    return {f"models/{kind}": names, f"textures/{kind}": names}


SHERDS = {f"pottery_shard_{name}": f"{name}_pottery_sherd" for name in ("archer", "arms_up", "prize", "skull")}

# The page of each release is "Java Edition <release>" unless noted. The ids agree with the item and block mappings of ViaVersion 5.13.0.
RENAMES = {
    # The dyes, "Smooth Stone Slab" and "Sign". "Java Edition 1.6.1/Resource pack changes" has the names of the two slab textures; the top is that of "Smooth Stone".
    "1.14": {
        "blockstates": {"stone_slab": "smooth_stone_slab"},
        "models/block": {"stone_slab": "smooth_stone_slab", "stone_slab_top": "smooth_stone_slab_top", "stone_slab_double": "smooth_stone_slab_double"},
        "models/item": {"stone_slab": "smooth_stone_slab", "sign": "oak_sign", "rose_red": "red_dye", "cactus_green": "green_dye", "dandelion_yellow": "yellow_dye"},
        "textures/block": {"stone_slab_side": "smooth_stone_slab_side", "stone_slab_top": "smooth_stone"},
        "textures/item": {"sign": "oak_sign", "rose_red": "red_dye", "cactus_green": "green_dye", "dandelion_yellow": "yellow_dye"},
    },
    "1.16": {"models/item": {"zombie_pigman_spawn_egg": "zombified_piglin_spawn_egg"}},
    "1.17": {
        "blockstates": {"grass_path": "dirt_path"},
        "models/block": {"grass_path": "dirt_path"},
        "models/item": {"grass_path": "dirt_path"},
        "textures/block": {"grass_path_side": "dirt_path_side", "grass_path_top": "dirt_path_top"},
    },
    "1.20": both("item", **SHERDS),
    "1.20.3": {"blockstates": {"grass": "short_grass"}, "models/item": {"grass": "short_grass"}, **both("block", grass="short_grass")},
    "1.20.5": both("item", scute="turtle_scute"),
    "1.21.4": both("item", broken_elytra="elytra_broken"),
    "1.21.9": {"blockstates": {"chain": "iron_chain"}, "items": {"chain": "iron_chain"}, **both("block", chain="iron_chain"), **both("item", chain="iron_chain")},
    "26.2": {"textures/block": {"quartz_pillar": "quartz_pillar_side", "purpur_pillar": "purpur_pillar_side"}},
    "26.3": {"textures/item": {"trial_chamber_map": "buried_trial_chambers_map", "jungle_temple_map": "jungle_pyramid_map"}},
}

# Models are named after their block or item, a part of a block, or a group of them; those of items also after their texture.
PART = r"(_(inner|outer|double|wall|down|pressed|inventory|on|off|corner|subtract|locked|side|side_alt|post|noside|noside_alt|head|short|ew|ns|\d+tick|stage\d+|slice\d+|raised_(ne|sw)|(top|bottom)(_hinge)?|attached|snow))*(_open)?"
# The parents of all slabs; the dust of redstone wire; the inside of every mushroom block.
SHARED = re.compile(r"slab(_top)?|redstone_dust_(dot|up|side(_alt)?[01]?)|mushroom_block_inside")


def rows(text):
    """The cells of a wiki table, by row."""
    row = []
    for line in text.splitlines():
        if line.startswith(("|-", "|}")):
            if row:
                yield row
            row = []
        elif line.startswith("|"):
            row += [cell.strip() for cell in line[1:].split("||")]


def flattened(page):
    result = {}
    for directory, (chapter, heading) in SECTIONS.items():
        text = page.split(f"\n{chapter}\n", 1)[1].split(f"{heading}\n", 1)[1]
        text = re.split(r"^==", text, maxsplit=1, flags=re.MULTILINE)[0]
        corrections = dict(CORRECTIONS.get(directory, {}))
        names = {}
        for row in rows(text):
            if len(row) != 2 or not all(NAME.fullmatch(cell) for cell in row):
                continue  # files without a counterpart
            old, new = corrections.pop(tuple(row), row)
            if old != new and new not in GONE:
                names.setdefault(old, new)
        if corrections:
            raise ValueError(f"{directory}: the page does not have {list(corrections)}")
        result[directory] = dict(sorted(names.items()))
    return result


def later(name, directory, releases=RENAMES):
    """The name of today of a name of 1.13."""
    for tables in releases.values():
        name = tables.get(directory, {}).get(name, name)
    return name


class Known:
    """The names the client's own tables have."""

    def __init__(self):
        self.blocks = {entry[0] for entry in json.loads((spec.DATA / "block_states.json").read_text())["blocks"]}
        self.items = {entry[0] for entry in json.loads((spec.DATA / "item_defaults.json").read_text())["items"]}
        self.textures = set(json.loads((spec.ROOT / "util/pack/colors.json").read_text()))

    def has(self, directory, name):
        if directory.startswith("textures/"):
            return f"{directory.removeprefix('textures/')}/{name}" in self.textures
        if directory == "blockstates":
            return name in self.blocks
        if directory == "items":
            return name in self.items
        return self.model(name, self.blocks if directory == "models/block" else self.items, directory == "models/block")

    def model(self, name, ids, parts):
        if name in ids or not parts and f"item/{name}" in self.textures:
            return True
        if parts and SHARED.fullmatch(name):
            return True
        group = name.removeprefix("template_")
        for id in ids:
            if name.startswith(id) and parts and re.fullmatch(PART, name[len(id):]):
                return True
            for index in [0] + [match.end() for match in re.finditer("_", id)]:
                if name != group and group.startswith(id[index:]) and re.fullmatch(PART, group[len(id) - index:]):
                    return True
        return False


def unknown(flat, renames, known):
    """The new names, as they are today, that the client does not have."""
    releases = list(renames)
    result = []
    for index, tables in enumerate([flat] + [renames[release] for release in releases]):
        rest = {release: renames[release] for release in releases[index:]}
        for directory, names in tables.items():
            result += [(directory, old, new) for old, new in names.items() if not known.has(directory, later(new, directory, rest))]
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("page", type=pathlib.Path)
    parser.add_argument("--output", type=pathlib.Path, default=OUTPUT)
    arguments = parser.parse_args()
    flat = flattened(arguments.page.read_text(encoding="utf-8"))
    missing = unknown(flat, RENAMES, Known())
    if missing:
        raise SystemExit(f"Not in the client's tables: {missing}")
    for name, table in (("flattened_files", flat), ("renamed_files", RENAMES)):
        (arguments.output / f"{name}.json").write_text(json.dumps(table, indent=1) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
