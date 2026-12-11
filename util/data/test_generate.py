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
"""Run with: python3 util/data/test_generate.py"""
import json
import unittest

import builtin_registries
import sound_events
import spec

SPEC = """---
id: data/builtin-registries
---

## Behavior

### 1. Rules

| Not | This |
|---|---|
| a | b |

### 2. Registries

| Registry | Count | Default | Wire lookup form(s) | Wire appearances | Table |
|---|---|---|---|---|---|
| `minecraft:fluid` | 3 | `minecraft:empty` (0) | tag list | `minecraft:update_tags` | Data 1 |
| `minecraft:menu` | 5 | none | value | `minecraft:open_screen` | Data 2 |
| `minecraft:entity_type` | 163 | `minecraft:pig` | value | `minecraft:add_entity` | Cited: `entity/types` |
| `minecraft:sound_event` | separate spec | none | holder | `minecraft:sound` | Deferred |

## Data and identifiers

All entries are in the `minecraft` namespace.

### 1. `minecraft:fluid` (3 entries, ids 0..2; default `minecraft:empty` = 0)

| id | entry |
|---|---|
| 0 | `minecraft:empty` |
| 1 | `minecraft:water` |
| 2 | `minecraft:lava` |

### 2. `minecraft:menu` (5 entries, ids 0..4)

Layouts: `inventory/containers`.

| id | entry | id | entry |
|---|---|---|
| 0 | `minecraft:generic_9x1` | 3 | `minecraft:anvil` |
| 1 | `minecraft:crafter_3x3` | 4 | `minecraft:villager/trade` |
| 2 | `minecraft:jukebox` | | |

## Edge cases
"""


def parse(text=SPEC):
    return builtin_registries.parse(text, 4, 2)


class BuiltinRegistriesTest(unittest.TestCase):
    def test_tables(self):
        self.assertEqual(parse(), {
            "fluid": {"default": "empty", "entries": ["empty", "water", "lava"]},
            "menu": {"entries": ["generic_9x1", "crafter_3x3", "jukebox", "anvil", "villager/trade"]},
            "entity_type": {"default": "pig"},
        })

    def test_registry_order_is_the_overviews(self):
        self.assertEqual(list(parse()), ["fluid", "menu", "entity_type"])

    def test_missing_id(self):
        with self.assertRaisesRegex(ValueError, "Ids are not 0..4"):
            parse(SPEC.replace("| 2 | `minecraft:jukebox` | | |\n", ""))

    def test_repeated_id(self):
        with self.assertRaisesRegex(ValueError, "Repeated id 1"):
            parse(SPEC.replace("| 2 | `minecraft:lava` |", "| 1 | `minecraft:lava` |"))

    def test_repeated_entry(self):
        with self.assertRaisesRegex(ValueError, "Repeated entry"):
            parse(SPEC.replace("`minecraft:lava`", "`minecraft:water`"))

    def test_count_differs_from_overview(self):
        with self.assertRaisesRegex(ValueError, "heading and overview differ"):
            parse(SPEC.replace("| `minecraft:menu` | 5 |", "| `minecraft:menu` | 6 |"))

    def test_default_differs_from_overview(self):
        with self.assertRaisesRegex(ValueError, "heading and overview differ"):
            parse(SPEC.replace("`minecraft:empty` (0) | tag list", "`minecraft:water` (1) | tag list"))

    def test_default_is_not_the_entry(self):
        with self.assertRaisesRegex(ValueError, "default minecraft:empty is not entry 1"):
            parse(SPEC.replace("`minecraft:empty` (0)", "`minecraft:empty` (1)").replace("`minecraft:empty` = 0", "`minecraft:empty` = 1"))

    def test_other_namespace(self):
        with self.assertRaisesRegex(ValueError, "Not in the minecraft namespace"):
            parse(SPEC.replace("`minecraft:anvil`", "`brigadier:anvil`"))

    def test_registry_and_table_counts(self):
        with self.assertRaisesRegex(ValueError, "Expected 30 registries, got 4"):
            builtin_registries.parse(SPEC)
        with self.assertRaisesRegex(ValueError, "Expected 26 tables, got 2"):
            builtin_registries.parse(SPEC, 4)

    def test_missing_table(self):
        with self.assertRaisesRegex(ValueError, "Expected 2 tables, got 1"):
            parse(SPEC[:SPEC.index("### 2. `minecraft:menu`")] + "## Edge cases\n")


SOUNDS = """---
id: data/sound-events
---

## Behavior

1. `entity.pig.saddle` (1), then baby pig (2 to 3), then `pig` (2 to 3).

## Constants and formulas

| Name | Value | Unit | Notes |
|------|-------|------|-------|
| Built-in entry count | 4 | entries | numeric ids `0` to `3` |
| Inline wire discriminator | 0 | varint | |
| Maximum reference wire value | 4 | varint | maps to numeric id `3` |

Formulas:
- `v = id + 1`.

## Data and identifiers

- Registry identifier: `minecraft:sound_event`.

| ID | Identifier |
|---:|------------|
| 0 | `minecraft:ambient.cave` |
| 1 | `minecraft:entity.pig.saddle` |
| 2 | `minecraft:block.wood.break` |
| 3 | `minecraft:block.wood.step` |

## Edge cases

- `minecraft:ambient.cave` (`0`) precedes `minecraft:block.wood.*` (`2` to `3`).

## Test vectors

| Given | When | Then |
|-------|------|------|
| Built-in id `3` (`minecraft:block.wood.step`) | encode | varint `4` (`04`) |
| Wire varints `3` to `4` | decode | ids `2` to `3` (`minecraft:block.wood.break`, `.step`) |
"""


class SoundEventsTest(unittest.TestCase):
    def test_table(self):
        self.assertEqual(sound_events.parse(SOUNDS), {"sound_event": {"entries": ["ambient.cave", "entity.pig.saddle", "block.wood.break", "block.wood.step"]}})

    def test_missing_id(self):
        with self.assertRaisesRegex(ValueError, "Ids are not 0..2"):
            sound_events.parse(SOUNDS.replace("| 2 | `minecraft:block.wood.break` |\n", ""))

    def test_repeated_entry(self):
        with self.assertRaisesRegex(ValueError, "Repeated entry"):
            sound_events.parse(SOUNDS.replace("| 3 | `minecraft:block.wood.step` |", "| 3 | `minecraft:ambient.cave` |"))

    def test_other_namespace(self):
        with self.assertRaisesRegex(ValueError, "Not in the minecraft namespace"):
            sound_events.parse(SOUNDS.replace("| 0 | `minecraft:ambient.cave` |", "| 0 | `custom:ambient.cave` |"))

    def test_count_differs_from_constants(self):
        with self.assertRaisesRegex(ValueError, "4 entries, the constants say otherwise"):
            sound_events.parse(SOUNDS.replace("| Built-in entry count | 4 |", "| Built-in entry count | 5 |"))
        with self.assertRaisesRegex(ValueError, "4 entries, the constants say otherwise"):
            sound_events.parse(SOUNDS.replace("| Maximum reference wire value | 4 |", "| Maximum reference wire value | 3 |"))

    def test_cited_entry_differs_from_table(self):
        with self.assertRaisesRegex(ValueError, "entity.pig.saddle is not entry 2"):
            sound_events.parse(SOUNDS.replace("`entity.pig.saddle` (1)", "`entity.pig.saddle` (2)"))
        with self.assertRaisesRegex(ValueError, "ambient.cave is not entry 1"):
            sound_events.parse(SOUNDS.replace("`minecraft:ambient.cave` (`0`)", "`minecraft:ambient.cave` (`1`)"))
        with self.assertRaisesRegex(ValueError, "block.wood.step is not entry 4"):
            sound_events.parse(SOUNDS.replace("Built-in id `3`", "Built-in id `4`"))


class SpecTest(unittest.TestCase):
    def test_sections(self):
        behavior = spec.section(SPEC, 2, "Behavior")
        self.assertEqual(list(spec.sections(behavior, 3)), ["1. Rules", "2. Registries"])
        self.assertNotIn("Data and identifiers", behavior)
        with self.assertRaisesRegex(ValueError, "0 sections"):
            spec.section(SPEC, 2, "Test vectors")

    def test_tables(self):
        (header, rows), = spec.tables(spec.section(spec.section(SPEC, 2, "Behavior"), 3, "1. "))
        self.assertEqual((header, rows), (["Not", "This"], [["a", "b"]]))

    def test_dump(self):
        text = spec.dump({"a": {"entries": ["x", "y/z"]}, "b": {"default": "x"}})
        self.assertEqual(text, '{\n"a":{"entries":["x","y/z"]},\n"b":{"default":"x"}\n}\n')
        self.assertEqual(list(json.loads(text)), ["a", "b"])


@unittest.skipUnless(all((spec.SPECS / f"{generator.SPEC}.md").exists() for generator in (builtin_registries, sound_events)), "needs the reviewed specs")
class IntegratedTest(unittest.TestCase):
    def test_integrated_files_are_current(self):
        for generator in (builtin_registries, sound_events):
            data = generator.parse(spec.read(generator.SPEC))
            self.assertEqual((spec.DATA / f"{generator.NAME}.json").read_text(encoding="utf-8"), spec.dump(data), generator.NAME)


if __name__ == "__main__":
    unittest.main()
