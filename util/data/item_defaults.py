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
"""Build the item registry and default data components from the spec data/item-defaults.

Usage: python3 util/data/item_defaults.py [--specs DIR] [--output JSON]

Writes {"common": {component: value}, "cooking_times": {key: [normal, fast]}, "values": [[component, value], ...], "items": [[item, prefix, [value, ...]], ...]}:
the items in registry id order without the minecraft namespace, prefix "b" or "i" of the item name's translation key, and the indices into
"values" of the components the item adds to or overwrites in the common map, in order. Values are in their data form (protocol/item-components):
fields at their default are left out, holder sets are "#tag", a bare id or a list of ids, floats are the shortest text of the single-precision value.
item_name and item_model follow from the item and are not written.
"""
import argparse
import json
import math
import re
import struct

import spec

SPEC = "data/item-defaults"
NAME = "item_defaults"
MINUS = "−"
COLORS = {"light-blue": "light_blue", "light-gray": "light_gray"}
TOOL_KINDS = ("pickaxe", "axe", "shovel", "hoe")
ARMOR_TYPES = {"helmet": ("head", 11), "chestplate": ("chest", 16), "leggings": ("legs", 15), "boots": ("feet", 13), "body": ("body", 16)}
DEFENSE = {"boots": 0, "leggings": 1, "chestplate": 2, "helmet": 3, "body": 4}
FLOAT_MAX = struct.unpack("<f", bytes.fromhex("ffff7f7f"))[0]
# The spec's table and test vector give this spear's attack speed as double(single(1.0 / 1.05)) - 4.0, not single(1.0 / single(1.05)): the table wins.
SPEED_DIFFERS = {"minecraft:diamond_spear"}
ROW = re.compile(r"^\| (\d+) \| `minecraft:([a-z0-9_/.]+)` \| ([bi]) \| (.+) \|$", re.MULTILINE)


def single(value):
    """The single-precision float nearest to a number."""
    value = float(value)
    if abs(value) > FLOAT_MAX:
        return math.copysign(FLOAT_MAX if abs(value) < FLOAT_MAX + 2.0 ** 103 else math.inf, value)
    return struct.unpack("<f", struct.pack("<f", value))[0]


def f32(value):
    """A single-precision value as the double of its shortest decimal text, which reads back as the same float."""
    value = single(value)
    for digits in range(1, 10):
        text = float(f"{value:.{digits}g}")
        if single(text) == value:
            return text
    raise ValueError(f"No text for {value}")


def number(cell):
    return float(cell.replace(MINUS, "-"))


def ident(name):
    return name if ":" in name else spec.NAMESPACE + name


def record(defaults, **fields):
    """A data form record: fields that are None or equal to their default are left out."""
    return {key: value for key, value in fields.items() if value is not None and (key not in defaults or defaults[key] != value)}


def table(behavior, heading, columns):
    found = spec.tables(spec.section(behavior, 3, heading))
    for header, rows in found:
        if header[:len(columns)] == columns:
            return rows
    raise ValueError(f"No table {columns} under {heading}")


class Rules:
    """The profiles of the Behavior statements, read from their tables."""

    def __init__(self, text):
        behavior = spec.section(text, 2, "Behavior")
        self.tool_materials = {row[0]: {
            "incorrect": spec.code(row[1]), "durability": int(row[2]), "speed": number(row[3]), "bonus": number(row[4]), "enchantable": int(row[5]), "repair": spec.code(row[6]),
        } for row in table(behavior, "Tools, swords, and spears", ["Material", "Incorrect block tag"])}
        self.spears = {}
        for row in table(behavior, "Tools, swords, and spears", ["Item", "`attack_duration` (ticks)"]):
            duration, ticks = re.fullmatch(r"([\d.]+) \((\d+)\)", row[1]).groups()
            conditions = [re.fullmatch(r"(\d+), ([\d.]+)", cell).groups() for cell in row[5:8]]
            self.spears[spec.code(row[0])] = {
                "duration": float(duration), "ticks": int(ticks), "damage": number(row[2]), "speed": number(row[3]), "delay": int(row[4]),
                "conditions": [(int(tick), float(speed)) for tick, speed in conditions], "multiplier": float(row[8]),
            }
        self.armor_materials = {}
        for row in table(behavior, "Armor and equippable profiles", ["Material", "Mult"]):
            self.armor_materials[row[0]] = {
                "multiplier": int(row[1]), "defense": [int(it) for it in row[2].split("/")], "enchantable": int(row[3]), "sound": spec.code(row[4]),
                "toughness": number(row[5]), "knockback": number(row[6]), "repair": spec.code(row[7]), "asset": spec.code(row[8]),
            }
        self.foods = {}
        for row in table(behavior, "Food and consumables", ["Profile", "Nutrition"]):
            self.foods[spec.code(row[0])] = {"nutrition": int(row[1]), "modifier": float(row[2]), "saturation": float(row[3]), "always": row[4] == "true", "consumable": re.match(r"`([a-z-]+)`", row[5]).group(1)}
        self.consumables = {spec.code(row[0]): consumable(row) for row in table(behavior, "Food and consumables", ["Profile", "Seconds"])}
        fuels = spec.section(behavior, 3, "Cooking fuel")
        self.fuels = {}
        self.cooking_times = {}
        for row in table(behavior, "Cooking fuel", ["Code", "`burn_time` key (`minecraft:context_int_provider`)"]):
            key = spec.code(row[1])
            self.fuels[spec.code(row[0])] = key
            self.cooking_times[key] = [int(it) for it in row[2].split(" / ")]
        self.composts = dict(re.findall(r"^ +- `([a-z-]+)`: `(minecraft:compostable/[a-z_]+)`", fuels, re.MULTILINE))
        if len(self.composts) != 5:
            raise ValueError(f"Expected 5 compost codes, got {len(self.composts)}")


def sound(cell):
    return spec.code(cell)


def effects(cell):
    return [{"id": effect, "duration": int(duration), **({"amplifier": int(amplifier)} if int(amplifier) else {}), "show_icon": True}
            for effect, duration, amplifier in re.findall(r"(minecraft:[a-z_]+) \((\d+), (\d+)\)", cell)]


def consumable(row):
    effect = row[5]
    if effect == "none":
        result = []
    elif effect.startswith("apply"):
        probability = float(re.search(r"prob `([\d.]+)`", effect).group(1))
        result = [record({"probability": 1.0}, type="minecraft:apply_effects", effects=effects(effect), probability=f32(probability))]
    elif effect.startswith("teleport randomly"):
        diameter, particles = re.search(r"`diameter = ([\d.]+)`, `directional_particles = (true|false)`", effect).groups()
        result = [record({"diameter": 16.0, "directional_particles": True}, type="minecraft:teleport_randomly", diameter=f32(diameter), directional_particles=particles == "true")]
    elif effect == "clear all effects":
        result = [{"type": "minecraft:clear_all_effects"}]
    elif effect.startswith("remove effects"):
        result = [{"type": "minecraft:remove_effects", "effects": holder_set(re.search(r"direct `\[([^]]+)]`", effect).group(1).split(", "))}]
    elif effect.startswith("play sound"):
        result = [{"type": "minecraft:play_sound", "sound": spec.code(effect)}]
    else:
        raise ValueError(f"Unknown consume effect {effect!r}")
    return record({"consume_seconds": 1.6, "animation": "eat", "has_consume_particles": True, "on_consume_effects": []},
                  consume_seconds=f32(row[1]), animation=row[2], sound=sound(row[3]), has_consume_particles=row[4] == "true", on_consume_effects=result)


def holder_set(entries):
    """A direct holder set: one entry is its bare id."""
    return entries[0] if len(entries) == 1 else list(entries)


def modifier(attribute, identifier, amount, slot, operation="add_value", display=None):
    result = {"type": attribute, "id": identifier, "amount": amount, "operation": operation, "slot": slot}
    if display:
        result["display"] = {"type": display}
    return result


def equippable(slot, equip_sound="minecraft:item.armor.equip_generic", asset_id=None, camera_overlay=None, allowed_entities=None, dispensable=True, swappable=True,
               damage_on_hurt=True, equip_on_interact=False, can_be_sheared=False, shearing_sound="minecraft:item.shears.snip"):
    """Statement 16: the defaults of every vanilla equippable."""
    return record({"dispensable": True, "swappable": True, "damage_on_hurt": True, "equip_on_interact": False, "can_be_sheared": False},
                  slot=slot, equip_sound=equip_sound, asset_id=asset_id, camera_overlay=camera_overlay, allowed_entities=allowed_entities, dispensable=dispensable,
                  swappable=swappable, damage_on_hurt=damage_on_hurt, equip_on_interact=equip_on_interact, can_be_sheared=can_be_sheared, shearing_sound=shearing_sound)


def tool(rules, damage_per_block=1, creative=True):
    return record({"default_mining_speed": 1.0, "damage_per_block": 1, "can_destroy_blocks_in_creative": True},
                  rules=rules, default_mining_speed=1.0, damage_per_block=damage_per_block, can_destroy_blocks_in_creative=creative)


def rule(blocks, speed=None, correct=None):
    return record({}, blocks=blocks, speed=None if speed is None else f32(speed), correct_for_drops=correct)


def weapon(damage, disable=0.0):
    return record({"item_damage_per_attack": 1, "disable_blocking_for_seconds": 0.0}, item_damage_per_attack=damage, disable_blocking_for_seconds=f32(disable))


def durability(value):
    """Statement 6."""
    return {"minecraft:max_damage": value, "minecraft:max_stack_size": 1, "minecraft:damage": 0}


def mainhand(damage, speed):
    return [modifier("minecraft:attack_damage", "minecraft:base_attack_damage", damage, "mainhand"), modifier("minecraft:attack_speed", "minecraft:base_attack_speed", speed, "mainhand")]


def template(item):
    return {"id": ident(item)}


def potion_effect(effect, duration, amplifier=0):
    return {"id": effect, "duration": duration, **({"amplifier": amplifier} if amplifier else {}), "show_icon": True}


WAYPOINT_HIDE = {"minecraft:attribute_modifiers": [modifier("minecraft:waypoint_transmit_range", "minecraft:waypoint_transmit_range_hide", -1.0, "head", "add_multiplied_total", "hidden")]}
EMPTY_SIGN = {"messages": ["", "", "", ""], "color": "black", "has_glowing_text": False}
EMPTY = {
    "minecraft:potion_contents": {}, "minecraft:writable_book_content": {}, "minecraft:stored_enchantments": {}, "minecraft:recipes": [], "minecraft:debug_stick_state": {},
    "minecraft:charged_projectiles": [], "minecraft:suspicious_stew_effects": [], "minecraft:bees": [],
}
STANDALONE = {
    "decorated pot": {"minecraft:pot_decorations": {side: template("brick") for side in ("back", "left", "right", "front")}, "minecraft:container": []},
    "shears": {**durability(238), "minecraft:dispense_behavior": "minecraft:shears", "minecraft:tool": tool([
        rule("minecraft:cobweb", 15.0, True), rule("#minecraft:shears_extreme_breaking_speed", 15.0), rule("#minecraft:shears_major_breaking_speed", 5.0), rule("#minecraft:shears_minor_breaking_speed", 2.0),
    ])},
    "mace": {"minecraft:rarity": "epic", **durability(500), "minecraft:tool": tool([], 2, False), "minecraft:repairable": {"items": "minecraft:breeze_rod"},
             "minecraft:attribute_modifiers": mainhand(5.0, single(-3.4)), "minecraft:enchantable": {"value": 15}, "minecraft:weapon": weapon(1)},
    "trident": {"minecraft:rarity": "rare", **durability(250), "minecraft:tool": tool([], 2, False), "minecraft:attribute_modifiers": mainhand(8.0, single(-2.9)),
                "minecraft:enchantable": {"value": 1}, "minecraft:weapon": weapon(1)},
    "shield": {**durability(336), "minecraft:banner_patterns": [], "minecraft:repairable": {"items": "#minecraft:wooden_tool_materials"},
               "minecraft:equippable": equippable("offhand", swappable=False), "minecraft:dispense_behavior": "minecraft:equipment", "minecraft:break_sound": "minecraft:item.shield.break",
               "minecraft:blocks_attacks": {"block_delay_seconds": f32(0.25), "item_damage": {"threshold": f32(3.0), "base": f32(1.0), "factor": f32(1.0)},
                                            "bypassed_by": "#minecraft:bypasses_shield", "block_sound": "minecraft:item.shield.block", "disabled_sound": "minecraft:item.shield.break"}},
    "totem": {"minecraft:max_stack_size": 1, "minecraft:rarity": "uncommon", "minecraft:death_protection": {"death_effects": [
        {"type": "minecraft:clear_all_effects"},
        {"type": "minecraft:apply_effects", "effects": [potion_effect("minecraft:regeneration", 900, 1), potion_effect("minecraft:absorption", 100, 1), potion_effect("minecraft:fire_resistance", 800)]},
    ]}},
    "firework rocket": {"minecraft:fireworks": {"flight_duration": 1}, "minecraft:dispense_behavior": "minecraft:firework_rocket"},
    "goat horn": {"minecraft:rarity": "uncommon", "minecraft:max_stack_size": 1, "minecraft:instrument": "minecraft:ponder_goat_horn"},
    "brewing fuel": {"minecraft:brewing_fuel": {"uses": "minecraft:brewing/uses_default", "speed_multiplier": "minecraft:brewing/speed_default"}},
    "waypoint hide": WAYPOINT_HIDE,
    "glider": {"minecraft:glider": {}},
    "glint": {"minecraft:enchantment_glint_override": True},
    "container": {"minecraft:container": []},
    "fire-resistant": {"minecraft:damage_resistant": {"types": "#minecraft:is_fire"}},
    "sign-text": {"minecraft:sign_text_front": EMPTY_SIGN, "minecraft:sign_text_back": EMPTY_SIGN},
    "shulker": {"minecraft:max_stack_size": 1, "minecraft:container": [], "minecraft:dispense_behavior": "minecraft:shulker_box"},
    "bundle": {"minecraft:max_stack_size": 1, "minecraft:bundle_contents": []},
    "map": {"minecraft:map_decorations": {}},
    "bucket-data": {"minecraft:bucket_entity_data": {}},
    "equippable carved pumpkin": {"minecraft:equippable": equippable("head", swappable=False, camera_overlay="minecraft:misc/pumpkinblur")},
    "equippable head unswappable": {"minecraft:equippable": equippable("head", swappable=False)},
    "equippable saddle": {"minecraft:equippable": equippable("saddle", "minecraft:entity.horse.saddle", "minecraft:saddle", allowed_entities="#minecraft:can_equip_saddle",
                                                             equip_on_interact=True, can_be_sheared=True, shearing_sound="minecraft:item.saddle.unequip")},
    "equippable elytra": {"minecraft:equippable": equippable("chest", "minecraft:item.armor.equip_elytra", "minecraft:elytra", damage_on_hurt=False)},
}


class Builder:
    def __init__(self, rules):
        self.rules = rules

    def color(self, name):
        return COLORS.get(name, name)

    def harvest(self, kind, material, damage, speed):
        """Statement 9."""
        m = self.rules.tool_materials[material]
        return {
            **durability(m["durability"]), "minecraft:repairable": {"items": m["repair"]}, "minecraft:enchantable": {"value": m["enchantable"]},
            "minecraft:tool": tool([rule(m["incorrect"], correct=False), rule(f"#minecraft:mineable/{kind}", m["speed"], True)]),
            "minecraft:attribute_modifiers": mainhand(single(single(damage) + single(m["bonus"])), single(speed)),
            "minecraft:weapon": weapon(2, 5.0 if kind == "axe" else 0.0),
            **({"minecraft:block_transformer": f"minecraft:{kind}"} if kind != "pickaxe" else {}),
        }

    def sword(self, material, damage, speed):
        """Statement 10."""
        m = self.rules.tool_materials[material]
        return {
            **durability(m["durability"]), "minecraft:repairable": {"items": m["repair"]}, "minecraft:enchantable": {"value": m["enchantable"]},
            "minecraft:tool": tool([rule("minecraft:cobweb", 15.0, True), rule("#minecraft:sword_instantly_mines", FLOAT_MAX), rule("#minecraft:sword_efficient", 1.5)], 2, False),
            "minecraft:attribute_modifiers": mainhand(single(single(damage) + single(m["bonus"])), single(speed)),
            "minecraft:weapon": weapon(1),
        }

    def spear(self, item, material):
        """Statement 11, checked against its table."""
        m = self.rules.tool_materials[material]
        s = self.rules.spears[item]
        wood = "spear_wood" if material == "wood" else "spear"
        ticks = int(single(single(s["duration"]) * 20.0))
        speed = single(1.0 / single(s["duration"])) - 4.0
        if ticks != s["ticks"] or (speed != s["speed"] and item not in SPEED_DIFFERS) or m["bonus"] != s["damage"]:
            raise ValueError(f"{item}: the spear table and the formulas differ")
        (dismount, dismount_speed), (knockback, knockback_speed), (damage, damage_speed) = s["conditions"]
        return {
            **durability(m["durability"]), "minecraft:repairable": {"items": m["repair"]}, "minecraft:enchantable": {"value": m["enchantable"]},
            "minecraft:damage_type": "minecraft:spear",
            "minecraft:kinetic_weapon": {
                "delay_ticks": s["delay"],
                "dismount_conditions": {"max_duration_ticks": dismount, "min_speed": f32(dismount_speed)},
                "knockback_conditions": {"max_duration_ticks": knockback, "min_speed": f32(knockback_speed)},
                "damage_conditions": {"max_duration_ticks": damage, "min_relative_speed": f32(damage_speed)},
                "forward_movement": f32(0.38), "damage_multiplier": f32(s["multiplier"]), "sound": f"minecraft:item.{wood}.use", "hit_sound": f"minecraft:item.{wood}.hit",
            },
            "minecraft:piercing_weapon": {"sound": f"minecraft:item.{wood}.attack", "hit_sound": f"minecraft:item.{wood}.hit"},
            "minecraft:attack_range": {"min_reach": 2.0, "max_reach": 4.5, "min_creative_reach": 2.0, "max_creative_reach": 6.5, "hitbox_margin": 0.125, "mob_factor": 0.5},
            "minecraft:minimum_attack_charge": 1.0,
            "minecraft:attack_animation": {"type": "stab", "duration": ticks},
            "minecraft:attribute_modifiers": mainhand(float(m["bonus"]), s["speed"]),
            "minecraft:use_effects": {"can_sprint": True, "interact_vibrations": False, "speed_multiplier": 1.0},
            "minecraft:weapon": weapon(1),
        }

    def armor_modifiers(self, material, kind):
        """Statement 14."""
        m = self.rules.armor_materials[material]
        slot = ARMOR_TYPES[kind][0]
        identifier = f"minecraft:armor.{kind}"
        result = [modifier("minecraft:armor", identifier, float(m["defense"][DEFENSE[kind]]), slot), modifier("minecraft:armor_toughness", identifier, float(m["toughness"]), slot)]
        if m["knockback"] > 0.0:
            result.append(modifier("minecraft:knockback_resistance", identifier, single(m["knockback"]), slot))
        return result

    def humanoid(self, material, kind):
        m = self.rules.armor_materials[material]
        slot, unit = ARMOR_TYPES[kind]
        return {
            **durability(unit * m["multiplier"]), "minecraft:attribute_modifiers": self.armor_modifiers(material, kind), "minecraft:enchantable": {"value": m["enchantable"]},
            "minecraft:equippable": equippable(slot, m["sound"], m["asset"]), "minecraft:dispense_behavior": "minecraft:equipment", "minecraft:repairable": {"items": m["repair"]},
        }

    def wolf(self):
        m = self.rules.armor_materials["armadillo"]
        return {
            **durability(ARMOR_TYPES["body"][1] * m["multiplier"]), "minecraft:attribute_modifiers": self.armor_modifiers("armadillo", "body"), "minecraft:repairable": {"items": m["repair"]},
            "minecraft:equippable": equippable("body", m["sound"], m["asset"], allowed_entities="minecraft:wolf", can_be_sheared=True, shearing_sound="minecraft:item.armor.unequip_wolf"),
            "minecraft:dispense_behavior": "minecraft:equipment", "minecraft:break_sound": "minecraft:item.wolf_armor.break",
        }

    def mount(self, material, nautilus):
        m = self.rules.armor_materials[material]
        kind = "nautilus" if nautilus else "horse"
        return {
            "minecraft:max_stack_size": 1, "minecraft:attribute_modifiers": self.armor_modifiers(material, "body"),
            "minecraft:equippable": equippable("body", "minecraft:item.armor.equip_nautilus" if nautilus else "minecraft:entity.horse.armor", m["asset"],
                                               allowed_entities=f"#minecraft:can_wear_{kind}_armor", damage_on_hurt=False, equip_on_interact=nautilus, can_be_sheared=True,
                                               shearing_sound="minecraft:item.armor.unequip_nautilus" if nautilus else "minecraft:item.horse_armor.unequip"),
            "minecraft:dispense_behavior": "minecraft:equipment",
        }

    def food(self, profile, consumable=True):
        """Statement 18, checked against the saturation column."""
        f = self.rules.foods[profile]
        saturation = single(single(single(f["nutrition"]) * single(f["modifier"])) * 2.0)
        if saturation != single(f["saturation"]):
            raise ValueError(f"{profile}: saturation {saturation}, the table says {f['saturation']}")
        result = {"minecraft:food": record({"can_always_eat": False}, nutrition=f["nutrition"], saturation=f32(saturation), can_always_eat=f["always"])}
        if consumable:
            result["minecraft:consumable"] = self.rules.consumables[f["consumable"]]
        return result

    def token(self, token, item=None):
        """The components of one entry of a defaults cell of [item]."""
        if token in STANDALONE:
            return STANDALONE[token]
        bare = re.sub(r" \(statement \d+\)$", "", token)
        if bare in STANDALONE:
            return STANDALONE[bare]
        words = token.split(" ")
        head, rest = words[0], " ".join(words[1:])
        if head in ("fuel:", "compost:"):
            if head == "fuel:":
                return {"minecraft:cooking_fuel": {"burn_time": self.rules.fuels[rest], "speed_multiplier": "minecraft:cooking/speed_default"}}
            return {"minecraft:compostable": {"layers": self.rules.composts[rest]}}
        if head == "rarity":
            return {"minecraft:rarity": rest}
        if head == "stack":
            return {"minecraft:max_stack_size": int(rest)}
        if head == "durability":
            return durability(int(rest))
        if head == "enchantable":
            return {"minecraft:enchantable": {"value": int(rest)}}
        if head == "villager":
            return {"minecraft:villager_food": {"nutrition": int(rest)}}
        if head == "cooldown":
            return {"minecraft:use_cooldown": {"seconds": f32(rest)}}
        if head == "dispense":
            return {"minecraft:dispense_behavior": spec.code(rest)}
        if head == "remainder":
            return {"minecraft:use_remainder": template(spec.code(rest))}
        if head == "trim":
            return {"minecraft:provides_trim_material": spec.code(rest)}
        if head == "sherd":
            return {"minecraft:rarity": "uncommon", "minecraft:provides_pottery_pattern": spec.code(rest)}
        if head == "disc":
            song, rarity = re.fullmatch(r"`([^`]+)` (\w+)", rest).groups()
            return {"minecraft:max_stack_size": 1, "minecraft:rarity": rarity, "minecraft:jukebox_playable": song}
        if head == "banner-pattern":
            return {"minecraft:max_stack_size": 1, "minecraft:provides_banner_patterns": spec.code(rest)}
        if head == "banner":
            return {**self.token("fuel: wood-blocks"), "minecraft:max_stack_size": 16, "minecraft:banner_patterns": []}
        if head == "minecart":
            return {"minecraft:max_stack_size": 1, "minecraft:entity_data": {"id": spec.code(rest)}, "minecraft:dispense_behavior": "minecraft:minecart"}
        if head == "boat":
            return {**self.token("fuel: boats"), "minecraft:max_stack_size": 1, "minecraft:entity_data": {"id": spec.code(rest)}, "minecraft:dispense_behavior": "minecraft:boat"}
        if head == "spawn-egg":
            return {"minecraft:entity_data": {"id": spec.code(rest)}, "minecraft:dispense_behavior": "minecraft:spawn_egg"}
        if head == "mob-vis":
            return {"minecraft:mob_visibility": {"targeting_entity_types": holder_set(spec.code(rest).strip("[]").split(", ")), "visibility": 0.5}}
        if head == "carpet":
            color = self.color(rest)
            return {"minecraft:equippable": equippable("body", "minecraft:entity.llama.swag", f"minecraft:{color}_carpet", allowed_entities=["minecraft:llama", "minecraft:trader_llama"],
                                                       can_be_sheared=True, shearing_sound="minecraft:item.llama_carpet.unequip"),
                    "minecraft:dispense_behavior": "minecraft:equipment", **self.token("fuel: wool-carpets")}
        if head == "harness":
            color = self.color(rest)
            return {"minecraft:max_stack_size": 1, "minecraft:equippable": equippable("body", "minecraft:entity.happy_ghast.equip", f"minecraft:{color}_harness",
                                                                                      allowed_entities="#minecraft:can_equip_harness", equip_on_interact=True, can_be_sheared=True,
                                                                                      shearing_sound="minecraft:entity.happy_ghast.unequip"),
                    "minecraft:dispense_behavior": "minecraft:equipment"}
        if head == "cushion":
            return {"minecraft:max_stack_size": 16, "minecraft:cushion/color": self.color(rest), **self.token("fuel: wool-slabs")}
        if head == "dye":
            return {"minecraft:dye": self.color(rest)}
        if head == "block":
            return {"minecraft:block_state": dict(re.findall(r'(\w+): "([^"]*)"', spec.code(rest)))}
        if head == "food":
            match = re.fullmatch(r"([a-z-]+)( \(no consumable\))?", rest)
            return self.food(match.group(1), not match.group(2))
        if head == "consumable":
            return {"minecraft:consumable": self.rules.consumables[rest]}
        if head == "repairable":
            return {"minecraft:repairable": {"items": holder_set(re.fullmatch(r"direct `\[([^]]+)]`", rest).group(1).split(", "))}}
        if head == "humanoid":
            _, material, kind = rest.split(" ")
            return self.humanoid(material, kind)
        if head in ("horse", "nautilus"):
            return self.mount(rest.split(" ")[1], head == "nautilus")
        if token == "wolf armor (statement 15)":
            return self.wolf()
        if head in TOOL_KINDS or head == "sword":
            material, damage, speed = re.fullmatch(r"(\w+) \(([^,]+), ([^)]+)\)", rest).groups()
            return self.sword(material, number(damage), number(speed)) if head == "sword" else self.harvest(head, material, number(damage), number(speed))
        if head == "spear":
            return self.spear(item, re.fullmatch(r"(\w+) \(statement 11\)", rest).group(1))
        if head.startswith("`minecraft:"):
            component = spec.code(head)
            if rest == "empty":
                return {component: EMPTY[component]}
            if component == "minecraft:chicken/variant":
                return {component: spec.code(rest)}
            if component == "minecraft:damage_resistant":
                return {component: {"types": re.fullmatch(r"`\{ types: (#[a-z_:/]+) }`", rest).group(1)}}
            if component == "minecraft:potion_duration_scale":
                return {component: f32(rest)}
            if component == "minecraft:ominous_bottle_amplifier":
                return {component: int(rest)}
        raise ValueError(f"Unknown default {token!r}")


def split(cell):
    """The entries of a defaults cell: commas inside code spans and brackets do not separate."""
    result, depth, code, current = [], 0, False, ""
    for char in cell:
        if char == "`":
            code = not code
        elif not code and char in "([{":
            depth += 1
        elif not code and char in ")]}":
            depth -= 1
        if char == "," and not depth and not code:
            result.append(current.strip())
            current = ""
        else:
            current += char
    result.append(current.strip())
    return result


def common(text):
    """Statement 3: the common map, checked against the spec's list."""
    listed = re.findall(r"^ +- `(minecraft:[a-z_]+)`: ", spec.section(spec.section(text, 2, "Behavior"), 3, "Common base map"), re.MULTILINE)
    result = {
        "minecraft:max_stack_size": 64, "minecraft:lore": [], "minecraft:enchantments": {}, "minecraft:repair_cost": 0, "minecraft:use_effects": {}, "minecraft:attribute_modifiers": [],
        "minecraft:rarity": "common", "minecraft:break_sound": "minecraft:entity.item.break", "minecraft:tooltip_display": {}, "minecraft:attack_animation": {},
        "minecraft:interact_animation": {}, "minecraft:dispense_behavior": "minecraft:default",
    }
    if listed[:12] != list(result):
        raise ValueError(f"The common map differs: {listed}")
    return result


def constants(text):
    (header, rows), = spec.tables(spec.section(text, 2, "Constants and formulas"))
    return {row[0]: row[1] for row in rows}


def parse(text):
    builder = Builder(Rules(text))
    rows = ROW.findall(spec.section(text, 2, "Data and identifiers"))
    if [int(row[0]) for row in rows] != list(range(len(rows))):
        raise ValueError(f"Ids are not 0..{len(rows) - 1}")
    count = int(constants(text)["Item registry size"])
    if len(rows) != count:
        raise ValueError(f"{len(rows)} items, the constants say {count}")
    values, indices, items = [], {}, []
    for _, item, prefix, cell in rows:
        components = {}
        for token in ([] if cell == "-" else split(cell)):
            components.update(builder.token(token, f"minecraft:{item}"))
        entry = [item, prefix]
        if components:
            entry.append([])
            for component, value in components.items():
                key = json.dumps([component, value], sort_keys=True)
                if key not in indices:
                    indices[key] = len(values)
                    values.append([component, value])
                entry[2].append(indices[key])
        items.append(entry)
    if len({item for item, *_ in items}) != len(items):
        raise ValueError("Repeated item")
    return {"common": common(text), "cooking_times": builder.rules.cooking_times, "values": values, "items": items}


def dump(data):
    """One value and one item per line."""
    def line(value):
        return json.dumps(value, separators=(",", ":"), ensure_ascii=False)
    lines = [f'"common":{line(data["common"])}', f'"cooking_times":{line(data["cooking_times"])}']
    lines.append('"values":[\n' + ",\n".join(line(value) for value in data["values"]) + "\n]")
    lines.append('"items":[\n' + ",\n".join(line(item) for item in data["items"]) + "\n]")
    return "{\n" + ",\n".join(lines) + "\n}\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--specs", help="directory of the reviewed specs")
    parser.add_argument("--output", help="file to write instead of the integrated asset")
    arguments = parser.parse_args()
    data = parse(spec.read(SPEC, arguments.specs))
    file = spec.write(NAME, data, arguments.output, dump)
    print(f"{file}: {len(data['items'])} items, {len(data['values'])} distinct values")


if __name__ == "__main__":
    main()
