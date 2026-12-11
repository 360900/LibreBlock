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


@unittest.skipUnless((spec.SPECS / f"{builtin_registries.SPEC}.md").exists(), "needs the reviewed specs")
class IntegratedTest(unittest.TestCase):
    def test_integrated_file_is_current(self):
        data = builtin_registries.parse(spec.read(builtin_registries.SPEC))
        self.assertEqual((spec.DATA / f"{builtin_registries.NAME}.json").read_text(encoding="utf-8"), spec.dump(data))


if __name__ == "__main__":
    unittest.main()
