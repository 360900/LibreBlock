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
import unittest.mock

import block_states
import builtin_registries
import core_pack
import entity_types
import item_defaults
import packet_ids
import renamed_files
import sound_events
import sound_subtitles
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


SUBTITLES = """---
id: data/sound-subtitles
---

## Constants and formulas

| Name | Value | Unit | Notes |
|------|-------|------|-------|
| Events with a key | 18 | events | |
| Events without a key | 3 | events | |
| Distinct keys | 9 | keys | |

## Data and identifiers

### D1. Block actions (`subtitles.block.generic.*`)

| Action | Key | Events with this key |
|--------|-----|---------------------:|
| `break` | `subtitles.block.generic.break` | 1 |
| `fall` | `subtitles.block.generic.fall` | 0 |
| `hit` | `subtitles.block.generic.hit` | 0 |
| `place` | `subtitles.block.generic.place` | 0 |
| `step` | `subtitles.block.generic.footsteps` | 1 |

Exceptions (no key): `block.wood.fall`.

| Key | Events |
|-----|--------|
| `subtitles.block.generic.footsteps` | `entity.<m>.step` for m in `pig`, `cow` (2 events), and `entity.horse.step_wood` |

Totals per key over the whole registry: break 1, fall 0, hit 0, place 0, footsteps 4 (5 events).

### D2. Other keys

| Key | Events |
|-----|--------|
| `subtitles.block.door.toggle` | `block.<d>.{close, open}` for d in `iron_door`, `wooden_door` (4 events) |
| `subtitles.entity.<sc>.hurt` | `entity.<sc>.<v>.hurt` for v in `hot` |
| `subtitles.entity.goat.<x>` for x in `death`, `eat` | `entity.goat.<x>`, `entity.goat.screaming.<x>` |
| `subtitles.entity.cat.{ambient, hiss}` | = |
| `subtitles.item.goat_horn.play` | `item.goat_horn.sound.<n>` for n from 0 to 1 (2 events, no `item.*` event) |
"""
SUBTITLE_EVENTS = ["block.wood.break", "block.wood.step", "block.wood.fall", "entity.pig.step", "entity.cow.step", "entity.horse.step_wood", "block.iron_door.close", "block.iron_door.open",
                   "block.wooden_door.close", "block.wooden_door.open", "entity.sulfur_cube.death", "entity.sulfur_cube.hot.hurt", "entity.goat.death", "entity.goat.screaming.death",
                   "entity.goat.eat", "entity.goat.screaming.eat", "entity.cat.ambient", "entity.cat.hiss", "item.goat_horn.sound.0", "item.goat_horn.sound.1", "music.game"]


class SoundSubtitlesTest(unittest.TestCase):
    def test_table(self):
        keys = sound_subtitles.parse(SUBTITLES, SUBTITLE_EVENTS)
        self.assertEqual(keys["block.wood.break"], "subtitles.block.generic.break")
        self.assertEqual(keys["block.wood.step"], "subtitles.block.generic.footsteps")
        self.assertNotIn("block.wood.fall", keys)
        self.assertEqual([keys[event] for event in ("entity.pig.step", "entity.cow.step", "entity.horse.step_wood")], ["subtitles.block.generic.footsteps"] * 3)
        self.assertEqual({keys[f"block.{door}.{action}"] for door in ("iron_door", "wooden_door") for action in ("open", "close")}, {"subtitles.block.door.toggle"})
        self.assertEqual(keys["entity.sulfur_cube.hot.hurt"], "subtitles.entity.sulfur_cube.hurt")
        self.assertEqual(keys["entity.goat.screaming.eat"], "subtitles.entity.goat.eat")
        self.assertEqual(keys["entity.goat.screaming.death"], "subtitles.entity.goat.death")
        self.assertEqual(keys["entity.cat.hiss"], "subtitles.entity.cat.hiss")
        self.assertEqual(keys["item.goat_horn.sound.1"], "subtitles.item.goat_horn.play")
        self.assertNotIn("music.game", keys)
        self.assertEqual(list(keys), [event for event in SUBTITLE_EVENTS if event in keys])

    def test_counts_differ(self):
        with self.assertRaisesRegex(ValueError, "the spec says \\(18, 3, 10\\)"):
            sound_subtitles.parse(SUBTITLES.replace("| 9 |", "| 10 |"), SUBTITLE_EVENTS)

    def test_unknown_event(self):
        with self.assertRaisesRegex(ValueError, "entity.goat.eat is not a sound event"):
            sound_subtitles.parse(SUBTITLES, [event for event in SUBTITLE_EVENTS if event != "entity.goat.eat"])

    def test_two_keys(self):
        with self.assertRaisesRegex(ValueError, "block.iron_door.open has two keys"):
            sound_subtitles.parse(SUBTITLES.replace("`subtitles.entity.cat.{ambient, hiss}` | = |", "`subtitles.entity.cat.{ambient, hiss}` | = |\n| `subtitles.block.iron_door.open` | = |"), SUBTITLE_EVENTS)


BLOCKS = """---
id: data/block-states
---

## Constants and formulas

| Name | Value | Unit | Notes |
|------|-------|------|-------|
| Registered block count | 3 | blocks | |
| Global block state count | 10 | states | |
| Direct block container bit width | 4 | bits | |

## Data and identifiers

### Property domains

The 2 boolean property names used by blocks are: `lit`, `waterlogged`.

| Domain tag | Property name | Count | Values in declared order (index 0 first) |
|------------|---------------|-------|------------------------------------------|
| `facing(h)` | `facing` | 4 | `north, south, west, east` |
| `age(0..1)` | `age` | 2 | `0` to `1` ascending |
| `east(w)`, `west(w)` | `east`, `west` | 3 | `none, low, tall` |

### State schemas

| Schema | Properties (slowest to fastest) | States | Default state | Def |
|--------|--------------------------------|--------|---------------|-----|
| `none` | (none) | 1 | (singleton) | 0 |
| `furnace` | `facing(h), lit` | 8 | `facing=north, lit=false` | 1 |
| `lit-false` | `lit` | 2 | `lit=false` | 1 |
| `wl` | `lit, waterlogged` | 4 | all 2 `false` | 3 |

### Block registry (all 3 blocks in exact registration order)

| Reg | Block | Schema | States | Base | Default |
|-----|-------|--------|--------|------|---------|
| 0 | `minecraft:air` | `none` | 1 | 0 | 0 |
| 1 | `minecraft:furnace` | `furnace` | 8 | 1 | 2 |
| 2 | `minecraft:lamp` | `none` | 1 | 9 | 9 |

## Edge cases
"""


class BlockStatesTest(unittest.TestCase):
    def test_tables(self):
        self.assertEqual(block_states.parse(BLOCKS), {
            "domains": {"boolean": ["true", "false"], "facing(h)": ["north", "south", "west", "east"]},
            "schemas": {"none": {"properties": {}, "default": 0}, "furnace": {"properties": {"facing": "facing(h)", "lit": "boolean"}, "default": 1}, "lit-false": {"properties": {"lit": "boolean"}, "default": 1}, "wl": {"properties": {"lit": "boolean", "waterlogged": "boolean"}, "default": 3}},
            "blocks": [["air", "none"], ["furnace", "furnace"], ["lamp", "none"]],
        })

    def test_dump_reads_back(self):
        data = block_states.parse(BLOCKS)
        self.assertEqual(json.loads(block_states.dump(data)), data)

    def test_counts_differ_from_constants(self):
        with self.assertRaisesRegex(ValueError, "3 blocks and 10 states"):
            block_states.parse(BLOCKS.replace("| Global block state count | 10 |", "| Global block state count | 9 |"))
        with self.assertRaisesRegex(ValueError, "bit width differs"):
            block_states.parse(BLOCKS.replace("| 4 | bits |", "| 5 | bits |"))

    def test_ranges_and_shared_rows(self):
        table, booleans = block_states.domains(spec.section(BLOCKS, 2, "Data and identifiers"))
        self.assertEqual(table["age(0..1)"], ("age", ["0", "1"]))
        self.assertEqual(table["west(w)"], ("west", ["none", "low", "tall"]))
        self.assertEqual(booleans, {"lit", "waterlogged"})

    def test_offsets(self):
        properties = [("east", ["none", "low", "tall"]), ("power", [str(it) for it in range(16)]), ("west", ["none", "low", "tall"])]
        self.assertEqual(block_states.offset(properties, [1, 15, 2]), 1 * 48 + 15 * 3 + 2)
        self.assertEqual(block_states.default("`east=low`, all 2 `none`", [("east", ["none", "low"]), ("north", ["none", "low"]), ("west", ["none", "low"])]), [1, 0, 0])

    def test_state_count_differs(self):
        with self.assertRaisesRegex(ValueError, "furnace: 8 states, the table says 9"):
            block_states.parse(BLOCKS.replace("| `facing(h), lit` | 8 |", "| `facing(h), lit` | 9 |"))

    def test_default_offset_differs(self):
        with self.assertRaisesRegex(ValueError, "furnace: default state is not offset 0"):
            block_states.parse(BLOCKS.replace("`facing=north, lit=false` | 1 |", "`facing=north, lit=false` | 0 |"))

    def test_properties_out_of_order(self):
        with self.assertRaisesRegex(ValueError, "wl: properties are not in ascending name order"):
            block_states.parse(BLOCKS.replace("`lit, waterlogged`", "`waterlogged, lit`"))

    def test_unknown_property(self):
        with self.assertRaisesRegex(ValueError, "unknown property powered"):
            block_states.parse(BLOCKS.replace("`lit, waterlogged`", "`lit, powered`"))

    def test_base_differs(self):
        with self.assertRaisesRegex(ValueError, "lamp: states, base or default differ"):
            block_states.parse(BLOCKS.replace("| 2 | `minecraft:lamp` | `none` | 1 | 9 | 9 |", "| 2 | `minecraft:lamp` | `none` | 1 | 8 | 8 |"))

    def test_registry_ids_in_order(self):
        with self.assertRaisesRegex(ValueError, "lamp is not block 2"):
            block_states.parse(BLOCKS.replace("| 2 | `minecraft:lamp`", "| 3 | `minecraft:lamp`"))

    def test_value_count_differs(self):
        with self.assertRaisesRegex(ValueError, "4 values, expected 5"):
            block_states.parse(BLOCKS.replace("| `facing` | 4 |", "| `facing` | 5 |"))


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


class ItemDefaultsTest(unittest.TestCase):
    def test_single_precision_text(self):
        self.assertEqual(item_defaults.f32(3 * item_defaults.single(0.3) * 2.0), 1.8000001)
        self.assertEqual(item_defaults.f32(0.38), 0.38)
        self.assertEqual(item_defaults.f32(item_defaults.FLOAT_MAX), 3.4028235e38)
        self.assertEqual(item_defaults.single(-2.4), -2.4000000953674316)

    def test_split(self):
        self.assertEqual(item_defaults.split("sword wood (3.0, −2.4), fuel: wood-lg"), ["sword wood (3.0, −2.4)", "fuel: wood-lg"])
        self.assertEqual(item_defaults.split("mob-vis `[minecraft:piglin, minecraft:piglin_brute]`, rarity rare"), ["mob-vis `[minecraft:piglin, minecraft:piglin_brute]`", "rarity rare"])

    def test_record_leaves_defaults_out(self):
        self.assertEqual(item_defaults.equippable("head", swappable=False), {"slot": "head", "equip_sound": "minecraft:item.armor.equip_generic", "swappable": False, "shearing_sound": "minecraft:item.shears.snip"})
        self.assertEqual(item_defaults.weapon(1), {})
        self.assertEqual(item_defaults.holder_set(["minecraft:wolf"]), "minecraft:wolf")


CHANGES = """---
id: protocol/packet-changes
---

## Behavior

### Id tables

Status: unchanged (same name and format as the 26.3 digest), new, renamed (name only), changed (26.4 format below).

Handshake, serverbound: 0 minecraft:intention, changed.

Status: clientbound 0 minecraft:status_response, 1 minecraft:pong_response; serverbound 0 minecraft:status_request, 1 minecraft:ping_request. All unchanged.

Login, clientbound:

| id | packet | status |
|---|---|---|
| 0 | minecraft:login_disconnect | unchanged |
| 1 | minecraft:key | renamed from minecraft:hello, changed |

Login, serverbound:

| id | packet | status |
|---|---|---|
| 0 | minecraft:hello | unchanged |

Configuration, clientbound: 0 minecraft:cookie_request, 2 minecraft:disconnect, all unchanged. 1 minecraft:commands, new in this state, same format as play clientbound 17.

Configuration, serverbound: 0 minecraft:client_information, 1 minecraft:custom_payload (changed); all others unchanged.

Play, clientbound. Only id 2 is new.

| id | packet | status |
|---|---|---|
| 0 | minecraft:bundle_delimiter | unchanged |
| 1 | minecraft:debug/event | renamed from minecraft:debug_event |

Play, serverbound. Changed: 1 (format).

0 minecraft:accept_teleportation, 1 minecraft:change_difficulty (changed).

### Login sequence

1. Client sends 0 minecraft:hello.
"""

CONFIGURATION = """---
id: protocol/packets-login-configuration
---

## Behavior

### Id tables

Status per packet: unchanged.

Configuration clientbound:

| id | packet | status |
|---|---|---|
| 0 | minecraft:cookie_request | unchanged |
| 1 | minecraft:commands | new in this state |
| 2 | minecraft:disconnect | unchanged |

Configuration serverbound:

| id | packet | status |
|---|---|---|
| 0 | minecraft:client_information | unchanged |
| 1 | minecraft:custom_payload | unchanged |

### Formats
"""

CLIENTBOUND = """---
id: protocol/packets-play-clientbound
---

## Behavior

### Id table

| id | packet | status |
|---|---|---|
| 0 | minecraft:bundle_delimiter | unchanged, framing rules below |
| 1 | minecraft:debug/event | renamed |

### Bundles
"""

SERVERBOUND = """---
id: protocol/packets-play-serverbound
---

## Behavior

### Id list

0 minecraft:accept_teleportation, 1 minecraft:change_difficulty (format change).

### Format changes in 26.4
"""


def packets(changes=CHANGES, configuration=CONFIGURATION, clientbound=CLIENTBOUND, serverbound=SERVERBOUND):
    return packet_ids.parse(changes, configuration, clientbound, serverbound)


class PacketIdsTest(unittest.TestCase):
    def test_tables(self):
        self.assertEqual(packets(), {
            "handshake": {"serverbound": ["intention"]},
            "status": {"clientbound": ["status_response", "pong_response"], "serverbound": ["status_request", "ping_request"]},
            "login": {"clientbound": ["login_disconnect", "key"], "serverbound": ["hello"]},
            "configuration": {"clientbound": ["cookie_request", "commands", "disconnect"], "serverbound": ["client_information", "custom_payload"]},
            "play": {"clientbound": ["bundle_delimiter", "debug/event"], "serverbound": ["accept_teleportation", "change_difficulty"]},
        })

    def test_missing_id(self):
        with self.assertRaisesRegex(ValueError, "configuration clientbound: ids are not 0..1"):
            packets(CHANGES.replace("0 minecraft:cookie_request, ", ""))
        with self.assertRaisesRegex(ValueError, "login clientbound: ids are not 0..0"):
            packets(CHANGES.replace("| 0 | minecraft:login_disconnect | unchanged |\n", ""))

    def test_repeated_id(self):
        with self.assertRaisesRegex(ValueError, "play serverbound: repeated id"):
            packets(CHANGES.replace("1 minecraft:change_difficulty (changed)", "0 minecraft:change_difficulty (changed)"))

    def test_repeated_packet(self):
        with self.assertRaisesRegex(ValueError, "play clientbound: repeated packet"):
            packets(CHANGES.replace("| 1 | minecraft:debug/event |", "| 1 | minecraft:bundle_delimiter |"))

    def test_other_namespace(self):
        with self.assertRaisesRegex(ValueError, "Not in the minecraft namespace"):
            packets(CHANGES.replace("| 0 | minecraft:hello |", "| 0 | custom:hello |"))

    def test_state_specs_must_agree(self):
        with self.assertRaisesRegex(ValueError, "configuration serverbound: packet-changes and the state's spec differ at id 1"):
            packets(configuration=CONFIGURATION.replace("| 1 | minecraft:custom_payload |", "| 1 | minecraft:pong |"))
        with self.assertRaisesRegex(ValueError, "play clientbound: packet-changes and the state's spec differ at id 2"):
            packets(clientbound=CLIENTBOUND.replace("| 1 | minecraft:debug/event | renamed |", "| 1 | minecraft:debug/event | renamed |\n| 2 | minecraft:animate | new |"))
        with self.assertRaisesRegex(ValueError, "play serverbound: packet-changes and the state's spec differ at id 0"):
            packets(serverbound=SERVERBOUND.replace("0 minecraft:accept_teleportation", "0 minecraft:attack"))

    def test_missing_paragraph(self):
        with self.assertRaises(KeyError):
            packets(CHANGES.replace("Handshake, serverbound: 0 minecraft:intention, changed.\n", ""))


TYPES = """---
id: entity/types
---

## Summary

## Behavior

### Registry

- There are 4 entity types. Each type's numeric id is its position in the registry.

## Data and identifiers

### Type table

| Type | # | Category | Size |
|---|---|---|---|
| `minecraft:allay` | 0 | creature | 0.35 × 0.6 |
| `minecraft:pig` | 2 | creature | 0.9 × 0.9 |
| `minecraft:bat` | 1 | ambient | 0.5 × 0.9 |
| `minecraft:player` | 3 | misc | 0.6 × 1.8 |

### Attribute defaults and ranges

## Test vectors

| Case | Expected |
|---|---|
| registry index of `minecraft:allay` / `minecraft:bat` | 0 / 1 |
| index of `minecraft:pig`, `minecraft:player` | 2, 3 |
| category of `minecraft:bat` | ambient |

## Open questions
"""


def types(text=TYPES, registries=SPEC):
    return entity_types.parse(text, registries.replace("| `minecraft:entity_type` | 163 |", "| `minecraft:entity_type` | 4 |"), 4)


class EntityTypesTest(unittest.TestCase):
    def test_table(self):
        self.assertEqual(types(), {"entity_type": {"entries": ["allay", "bat", "pig", "player"]}})

    def test_missing_id(self):
        with self.assertRaisesRegex(ValueError, "Ids are not 0..3"):
            types(TYPES.replace("| `minecraft:bat` | 1 |", "| `minecraft:bat` | 4 |"))

    def test_repeated_id(self):
        with self.assertRaisesRegex(ValueError, "Repeated id 1"):
            types(TYPES.replace("| `minecraft:pig` | 2 |", "| `minecraft:pig` | 1 |"))

    def test_repeated_entry(self):
        with self.assertRaisesRegex(ValueError, "Repeated entry"):
            types(TYPES.replace("`minecraft:player` | 3", "`minecraft:allay` | 3"))

    def test_other_namespace(self):
        with self.assertRaisesRegex(ValueError, "Not in the minecraft namespace"):
            types(TYPES.replace("| `minecraft:bat` | 1 |", "| `custom:bat` | 1 |"))

    def test_count_differs_from_registry_section(self):
        with self.assertRaisesRegex(ValueError, "4 entries, the registry section says"):
            types(TYPES.replace("There are 4 entity types", "There are 5 entity types"))

    def test_index_vector_differs_from_table(self):
        with self.assertRaisesRegex(ValueError, "bat is not entry 2"):
            types(TYPES.replace("| 0 / 1 |", "| 0 / 2 |"))
        with self.assertRaisesRegex(ValueError, "Unpaired index vector"):
            types(TYPES.replace("| 2, 3 |", "| 2 |"))

    def test_count_differs_from_builtin_registries(self):
        with self.assertRaisesRegex(ValueError, "4 entries, data/builtin-registries says 163"):
            entity_types.parse(TYPES, SPEC, 4)

    def test_default_is_not_an_entry(self):
        with self.assertRaisesRegex(ValueError, "Default minecraft:pig is not an entry"):
            types(TYPES.replace("`minecraft:pig` | 2", "`minecraft:cow` | 2").replace("`minecraft:pig`, ", "`minecraft:cow`, "))


class CorePackTest(unittest.TestCase):
    def test_camel_rule(self):
        vectors = {"bad_respawn_point": "badRespawnPoint", "out_of_world": "outOfWorld", "sulfur_cube_hot": "sulfurCubeHot", "wither": "wither", "in_fire": "inFire"}
        self.assertEqual({path: core_pack.camel(path) for path in vectors}, vectors)

    def test_copper_names(self):
        self.assertEqual(core_pack.stage("copper_bulb", 2), "weathered_copper_bulb")
        self.assertEqual([core_pack.stage("block", number) for number in range(4)], ["copper_block", "exposed_copper", "weathered_copper", "oxidized_copper"])
        self.assertEqual(core_pack.family_rules(core_pack.SCRAPE, "copper_chest"), [("exposed_copper_chest", "copper_chest"), ("weathered_copper_chest", "exposed_copper_chest"), ("oxidized_copper_chest", "weathered_copper_chest")])
        self.assertEqual(core_pack.family_rules(core_pack.WAX_OFF, "block")[0], ("waxed_copper_block", "copper_block"))
        self.assertEqual(core_pack.family_rules("wax-on", "block")[3], ("oxidized_copper", "waxed_oxidized_copper"))
        self.assertEqual(core_pack.family_rules("wax-on", "copper_bulb")[2], ("weathered_copper_bulb", "waxed_weathered_copper_bulb"))

    def test_order(self):
        for paths in (["11", "13", "5", "blocks"], ["aztec", "aztec2"], ["creator", "creator_music_box"], ["mud", "mud_bricks", "muddy_mangrove_roots"], ["nether_wood_hanging_sign", "netherite_block", "netherrack"], ["triangle_top", "triangles_top"]):
            self.assertEqual(list(core_pack.ordered(dict.fromkeys(paths), "paths")), paths)
        for paths in (["5", "13"], ["aztec2", "aztec"], ["triangles_top", "triangle_top"]):
            with self.assertRaisesRegex(ValueError, "not in ascending order"):
                core_pack.ordered(dict.fromkeys(paths), "paths")
        with self.assertRaisesRegex(ValueError, "row 1 is numbered 2"):
            core_pack.numbered([["0"], ["2"]], "Rows")

    def test_scalars(self):
        self.assertEqual([core_pack.scalar(text) for text in ("−64", "1.0", "true", "`minecraft:a`", "9.999999747378752E-6")], [-64, 1.0, True, "minecraft:a", 9.999999747378752e-06])
        self.assertIsInstance(core_pack.scalar("384"), int)
        self.assertIsInstance(core_pack.scalar("8.0"), float)
        self.assertEqual(core_pack.fields("`sound` `minecraft:ambient.cave`, `tick_delay` 6000, `offset` 2.0. No `loop`"), {"sound": "minecraft:ambient.cave", "tick_delay": 6000, "offset": 2.0})

    def test_effect_notation(self):
        parse = core_pack.Expression.parse
        self.assertEqual(parse("{minecraft:knockback: [{effect: ADD(L(1.0, 1.0))}]}"), {"minecraft:knockback": [{"effect": {"type": "minecraft:add", "value": {"type": "minecraft:linear", "base": 1.0, "per_level_above_first": 1.0}}}]})
        self.assertEqual(parse("DMG(TAGS[+is_fire, -bypasses_invulnerability])"), {"type": "minecraft:damage_source_properties", "predicate": {"tags": [{"id": "#minecraft:is_fire", "expected": True}, {"id": "#minecraft:bypasses_invulnerability", "expected": False}]}})
        self.assertEqual(parse("ALL[NOT(ENT(this, {minecraft:vehicle: {}})), ANY[]]"), {"type": "minecraft:all_of", "terms": [{"type": "minecraft:inverted", "term": {"type": "minecraft:entity_properties", "entity": "this", "predicate": {"minecraft:vehicle": {}}}}, {"type": "minecraft:any_of", "terms": []}]})
        self.assertEqual(parse("ATTR(oxygen_bonus, L(1.0, 1.0), add_value)", "respiration")["id"], "minecraft:enchantment.respiration")
        self.assertEqual(parse('{age: "0", offset: [0, -1, 0], min: -0.15, items: #minecraft:enchantable/armor, a: SOUL}', constants={"SOUL": {"b": 1}}), {"age": "0", "offset": [0, -1, 0], "min": -0.15, "items": "#minecraft:enchantable/armor", "a": {"b": 1}})
        for text in ("{a: 1} b", "{a 1}", "UNKNOWN(1)", "TAGS[is_fire]"):
            with self.assertRaises(ValueError):
                parse(text)

    def test_float_providers(self):
        self.assertEqual(core_pack.float_provider("1.2"), 1.2)
        self.assertEqual(core_pack.float_provider("`minecraft:trapezoid` with min 0.8, max 1.2, plateau 0.0"), {"type": "minecraft:trapezoid", "min": 0.8, "max": 1.2, "plateau": 0.0})
        self.assertEqual(core_pack.float_provider("`minecraft:uniform` with `min_inclusive` 0.33333334, `max_exclusive` 0.5"), {"type": "minecraft:uniform", "min_inclusive": 0.33333334, "max_exclusive": 0.5})

    def test_files(self):
        files = core_pack.files({"worldgen/biome": {"plains": {"downfall": 0.4}}, "world_clock": {"overworld": {}}}, {"core": ["minecraft", "core", "26.4"], "features": []})
        self.assertEqual(list(files), ["known_packs", "core_pack/worldgen/biome", "core_pack/world_clock"])
        self.assertEqual(files["core_pack/worldgen/biome"], '{\n"plains":{"downfall":0.4}\n}\n')


GENERATORS = (builtin_registries, sound_events, sound_subtitles, block_states, item_defaults, packet_ids, entity_types)


def specs(generator):
    return getattr(generator, "SPECS", (generator.SPEC,))


class RenamedFilesTest(unittest.TestCase):
    PAGE = """An introduction.
== Models ==
=== Block model files ===
{|
!Old
!New
|-
|acacia_wall_gate_open||acacia_fence_gate_open_wall
|-
|unpowered||―
|-
|stone||stone
|}
=== Item model files ===
{|
|-
|web||cobweb
|}
== Textures ==
=== Blocks ===
{|
|-
|web
|cobweb
|}
=== Items ===
{|
|-
|apple_golden||golden_apple
|}
"""

    def test_page(self):
        corrections = {"models/block": {("acacia_wall_gate_open", "acacia_fence_gate_open_wall"): ("acacia_wall_gate_open", "acacia_fence_gate_wall_open")}}
        with unittest.mock.patch.object(renamed_files, "CORRECTIONS", corrections):
            self.assertEqual(renamed_files.flattened(self.PAGE), {
                "models/block": {"acacia_wall_gate_open": "acacia_fence_gate_wall_open"},
                "models/item": {"web": "cobweb"},
                "textures/block": {"web": "cobweb"},
                "textures/item": {"apple_golden": "golden_apple"},
            })

    def test_a_correction_the_page_no_longer_needs(self):
        with self.assertRaisesRegex(ValueError, "the page does not have"):
            renamed_files.flattened(self.PAGE)

    def test_unknown_names(self):
        known = renamed_files.Known()
        self.assertEqual(renamed_files.unknown({"models/block": {"a": "acacia_fence_gate_open_wall", "b": "grass"}}, renamed_files.RENAMES, known), [("models/block", "a", "acacia_fence_gate_open_wall")])
        self.assertEqual(renamed_files.unknown({"models/block": {"b": "grass"}}, {}, known), [("models/block", "b", "grass")])

    def test_integrated_files(self):
        flat, renames = (json.loads((renamed_files.OUTPUT / f"{name}.json").read_text(encoding="utf-8")) for name in ("flattened_files", "renamed_files"))
        self.assertEqual(renames, renamed_files.RENAMES)
        self.assertEqual(renamed_files.unknown(flat, renames, renamed_files.Known()), [])


@unittest.skipUnless(all((spec.SPECS / f"{name}.md").exists() for generator in GENERATORS for name in specs(generator)), "needs the reviewed specs")
class IntegratedTest(unittest.TestCase):
    def test_integrated_files_are_current(self):
        for generator in GENERATORS:
            data = generator.load() if hasattr(generator, "load") else generator.parse(spec.read(generator.SPEC))
            self.assertEqual((spec.DATA / f"{generator.NAME}.json").read_text(encoding="utf-8"), getattr(generator, "dump", spec.dump)(data), generator.NAME)


@unittest.skipUnless(all((spec.SPECS / f"{name}.md").exists() for name in core_pack.SPECS), "needs the reviewed specs")
class IntegratedCorePackTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.registries, cls.packs = core_pack.load()

    def test_integrated_files_are_current(self):
        files = core_pack.files(self.registries, self.packs)
        for name, text in files.items():
            self.assertEqual((spec.DATA / f"{name}.json").read_text(encoding="utf-8"), text, name)
        integrated = {file.relative_to(spec.DATA).with_suffix("").as_posix() for file in (spec.DATA / core_pack.NAME).rglob("*.json")}
        self.assertEqual(integrated, set(files) - {core_pack.PACKS})

    def test_counts(self):
        self.assertEqual(len(self.registries), 34)
        self.assertEqual(sum(len(entries) for entries in self.registries.values()), 601)
        self.assertEqual(self.packs, {"core": ["minecraft", "core", "26.4"], "features": [["minecraft", name, "26.4"] for name in ("minecart_improvements", "redstone_experiments", "trade_rebalance")]})

    def test_totals(self):
        biomes = self.registries["worldgen/biome"].values()
        self.assertEqual(sum(not biome["has_precipitation"] for biome in biomes), 18)
        self.assertEqual([sum(key in biome["effects"] for biome in biomes) for key in ("foliage_color", "dry_foliage_color", "grass_color")], [8, 5, 7])
        damage = self.registries["damage_type"]
        self.assertEqual(sum(entry["message_id"] == core_pack.camel(path) for path, entry in damage.items()), 37)
        self.assertEqual(sum(entry["scaling"] == "always" for entry in damage.values()), 4)
        enchantments = self.registries["enchantment"].values()
        self.assertEqual([sum(key in entry for entry in enchantments) for key in ("effects", "exclusive_set", "primary_items")], [42, 18, 5])
        rules = {path: [len(record["block_state_provider"]["rules"]) for record in records] for path, records in self.registries["block_transformer"].items()}
        self.assertEqual(rules, {"axe": [25, 39, 3, 3, 52, 4, 4], "hoe": [2, 1], "honeycomb": [52, 4, 4], "shovel": [1]})
        regular = sum(entry == {f"{action}_sound": f"minecraft:block.{path}.{action}" for action in core_pack.ACTIONS} for path, entry in self.registries["block_sound_set"].items())
        self.assertEqual(regular, 119)


if __name__ == "__main__":
    unittest.main()
