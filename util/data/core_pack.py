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
"""Build the built-in data pack tables of the synchronized registries from the specs data/core-pack-world, -items, -variants and -blocks.

Usage: python3 util/data/core_pack.py [--specs DIR] [--output DIR]

Writes one file per synchronized registry, core_pack/<registry path>.json, holding {entry path: entry}: every entry is in the minecraft
namespace and in the data form the network schema of its registry reads (data/synced-registries, section 5), the entries in ascending
code-unit order of their paths. known_packs.json holds the known packs the client trusts: {"core": [namespace, id, version], "features": [...]}.
Keyframe values come from rendering/sky and the default states of copied blocks from data/block-states.
"""
import argparse
import json
import pathlib
import re

import block_states
import spec

WORLD = "data/core-pack-world"
ITEMS = "data/core-pack-items"
VARIANTS = "data/core-pack-variants"
BLOCKS = "data/core-pack-blocks"
SKY = "rendering/sky"
SPECS = (WORLD, ITEMS, VARIANTS, BLOCKS, SKY, block_states.SPEC)
NAME = "core_pack"
PACKS = "known_packs"
MINUS = "−"
CODE = re.compile(r"`([^`]+)`")
NUMBER = re.compile(r"-?\d+(?:\.\d+)?(?:E-?\d+)?")
COUNT = re.compile(r"^\| `minecraft:([a-z_/]+)`(?: entries)? \| (\d+) \| entries \|", re.MULTILINE)
LABELLED = re.compile(r"^\| ([A-Za-z ]+) entries \| (\d+) \| entries \|", re.MULTILINE)
LABELS = {"Block sound set": "block_sound_set", "Block transformer": "block_transformer", "Block state provider": "worldgen/block_state_provider", "Dispense behavior": "dispense_behavior", "Dialog": "dialog"}
BEZIER = re.compile(r"cubic bezier \(([\d., ]+)\)")
SCRAPE, WAX_OFF = "scrape", "wax-off"
STAGES = ("", "exposed", "weathered", "oxidized")


def ident(name):
    return name if ":" in name else spec.NAMESPACE + name


def codes(text):
    return CODE.findall(text)


def scalar(text):
    """A number (a decimal point or exponent makes it a float), a boolean, or the only code span of a text."""
    text = text.strip().replace(MINUS, "-")
    if text in ("true", "false"):
        return text == "true"
    if NUMBER.fullmatch(text):
        return float(text) if "." in text or "E" in text else int(text)
    return spec.code(text)


def absent(cell):
    return cell in ("-", "")


def translate(key, color=None):
    return {"translate": key, **({"color": color} if color else {})}


def ordered(entries, what):
    """Entries in the order of their table, which must be ascending code-unit order of the paths."""
    paths = list(entries)
    if paths != sorted(paths, key=lambda path: path.encode("utf-16-be")) or len(set(paths)) != len(paths):
        raise ValueError(f"{what} is not in ascending order")
    return entries


def numbered(rows, what, column=0):
    """Checks that the # column of the rows counts from 0."""
    for index, row in enumerate(rows):
        if int(row[column]) != index:
            raise ValueError(f"{what}: row {index} is numbered {row[column]}")
    return rows


def table(text, columns):
    """The rows of the only table of a text whose header starts with the columns."""
    found = [rows for header, rows in spec.tables(text) if header[:len(columns)] == columns]
    if len(found) != 1:
        raise ValueError(f"{len(found)} tables start with {columns}")
    return found[0]


def statement(text, number):
    """A numbered statement of a section, without its number."""
    match = re.search(rf"^{number}\. (.+)$", text, re.MULTILINE)
    if not match:
        raise ValueError(f"No statement {number}")
    return match.group(1)


def bullet(text, start):
    match = re.search(rf"^- {re.escape(start)}(.+)$", text, re.MULTILINE)
    if not match:
        raise ValueError(f"No bullet {start!r}")
    return match.group(1)


def fields(text):
    """The `key` value pairs of a phrase, in order."""
    return {key: scalar(value) for key, value in re.findall(r"`([a-z_]+)` (`[^`]+`|[-\d.]+(?<!\.)|true|false)", text)}


# data/core-pack-world

def known_packs(text):
    rows = table(spec.section(spec.section(text, 2, "Behavior"), 3, "Known packs"), ["Namespace", "Id", "Version", "Role"])
    packs = [[spec.code(cell) for cell in row[:3]] for row in rows]
    core = [pack for pack, row in zip(packs, rows) if row[3].startswith("built-in pack")]
    if len(core) != 1 or len({tuple(pack) for pack in packs}) != len(packs):
        raise ValueError("Expected one built-in pack and distinct packs")
    return {"core": core[0], "features": [pack for pack in packs if pack != core[0]]}


def music(text):
    """`name` with `key` value, ... phrases separated by semicolons."""
    return {spec.code(part.split(" with ")[0]): fields(part.split(" with ")[1]) for part in text.split(". ")[0].split("; ")}


DIMENSION_INTS = ("min_y", "height", "logical_height", "monster_spawn_block_light_limit")


def dimension_types(data):
    section = spec.section(data, 3, "Dimension types")
    keys, attributes = spec.tables(section)
    names = [re.fullmatch(r"`([a-z_]+)` \(# (\d+)\)", cell).groups() for cell in keys[0][1:]]
    if [int(number) for _, number in names] != list(range(len(names))):
        raise ValueError("Dimension types are not numbered from 0")
    entries = {name: {} for name, _ in names}
    for row in keys[1]:
        key = spec.code(row[0])
        for (name, _), cell in zip(names, row[1:]):
            if absent(cell):
                continue
            uniform = re.fullmatch(r"uniform (\d+) to (\d+)", cell)
            if uniform:
                value = {"type": "minecraft:uniform", "min_inclusive": int(uniform.group(1)), "max_inclusive": int(uniform.group(2))}
            else:
                value = scalar(cell)
            if key in DIMENSION_INTS and not isinstance(value, int):
                raise ValueError(f"{key} of {name} is not an integer")
            entries[name][key] = value
    mood = {"mood": fields(bullet(section, "Mood A: `mood` with "))}
    tracks = {"`creative` and `default`, see below": music(bullet(section, "Overworld music: ")), "`default`, see below": music(bullet(section, "End music: "))}
    columns = [codes(cell) for cell in attributes[0][1:]]
    for name in entries:
        entries[name]["attributes"] = {}
    for row in attributes[1]:
        key = ident(spec.code(row[0]))
        for column, cell in zip(columns, row[1:]):
            if absent(cell):
                continue
            if cell == "mood A":
                value = mood
            elif cell in tracks:
                value = tracks[cell]
            elif cell.startswith("particle "):
                value = {"type": spec.code(cell)}
            elif cell.startswith("#"):
                value = cell
            else:
                value = scalar(cell)
            for name in column:
                entries[name]["attributes"][key] = value
    return ordered(entries, "Dimension types")


def track(sound):
    return {"sound": sound, "min_delay": 12000, "max_delay": 24000}


def biome_music(code, path):
    if code == "W":
        return {"creative": track("minecraft:music.creative"), "default": track("minecraft:music.game"), "underwater": track("minecraft:music.under_water")}
    if code == "N":
        return {"default": track(f"minecraft:music.nether.{path}")}
    if code == "E":
        return {}
    if not re.fullmatch(r"[a-z_]+", code):
        raise ValueError(f"Unknown music code {code}")
    return {"default": track(f"minecraft:music.overworld.{code}")}


def nether_sounds(path):
    return {
        "loop": f"minecraft:ambient.{path}.loop",
        "additions": [{"sound": f"minecraft:ambient.{path}.additions", "tick_chance": 0.0111}],
        "mood": {"sound": f"minecraft:ambient.{path}.mood", "tick_delay": 6000, "block_search_extent": 8, "offset": 2.0},
    }


def color(cell):
    if not re.fullmatch(r"#[0-9a-f]{6}", cell):
        raise ValueError(f"Not a color: {cell!r}")
    return cell


def biomes(data):
    section = spec.section(data, 3, "Biomes")
    rows = numbered(table(section, ["#", "Entry", "P", "T", "D", "water", "foliage", "dry foliage", "grass", "sky", "fog", "water fog", "music", "other"]), "Biomes")
    entries = {}
    for row in rows:
        path = spec.code(row[1])
        effects = {key: color(cell) for key, cell in zip(("water_color", "foliage_color", "dry_foliage_color", "grass_color"), row[5:9]) if not absent(cell)}
        attributes = {f"minecraft:visual/{key}": color(cell) for key, cell in zip(("sky_color", "fog_color", "water_fog_color"), row[9:12]) if not absent(cell)}
        entry = {"has_precipitation": scalar(row[2]), "temperature": float(scalar(row[3])), "downfall": float(scalar(row[4]))}
        if not absent(row[12]):
            if row[12] == "N":
                attributes["minecraft:audio/ambient_sounds"] = nether_sounds(path)
            attributes["minecraft:audio/background_music"] = biome_music(row[12], path)
        for other in filter(None, row[13].split("; ")):
            if other.startswith("grass modifier "):
                effects["grass_color_modifier"] = spec.code(other)
            elif other.startswith("temperature modifier "):
                entry["temperature_modifier"] = spec.code(other)
            elif other.startswith("water fog end × "):
                attributes["minecraft:visual/water_fog_end_distance"] = {"modifier": "multiply", "argument": float(other.split("× ")[1])}
            elif other.startswith("particles "):
                particle = {"particle": {"type": spec.code(other)}, "probability": float(other.split(" ")[-1])}
                attributes["minecraft:visual/ambient_particles"] = {"modifier": "append", "argument": [particle]}
            elif other.startswith("`audio/"):
                attributes[ident(spec.code(other))] = float(other.split(" ")[-1])
            elif other != "no particles":
                raise ValueError(f"{path}: unknown note {other!r}")
        entries[path] = {**entry, "effects": effects, **({"attributes": attributes} if attributes else {})}
    return ordered(entries, "Biomes")


def camel(path):
    first, *rest = path.split("_")
    return first + "".join(word[:1].upper() + word[1:] for word in rest)


def damage_types(data):
    rows = numbered(table(spec.section(data, 3, "Damage types"), ["#", "Entry", "`message_id`", "`scaling`", "`exhaustion`", "`effects`", "`death_message_type`"]), "Damage types")
    entries, copies = {}, {}
    for row in rows:
        path = spec.code(row[1])
        if row[2] == "camel":
            message = camel(path)
        elif row[2].startswith("value of "):
            message = None
            copies[path] = spec.path(spec.code(row[2]))
        else:
            message = spec.code(row[2])
        entry = {"message_id": message, "scaling": "when_caused_by_living_non_player" if row[3] == "living" else row[3], "exhaustion": float(row[4])}
        if entry["scaling"] not in ("never", "when_caused_by_living_non_player", "always"):
            raise ValueError(f"{path}: unknown scaling {row[3]}")
        for key, cell in zip(("effects", "death_message_type"), row[5:7]):
            if not absent(cell):
                entry[key] = spec.code(cell)
        entries[path] = entry
    for path, source in copies.items():
        entries[path]["message_id"] = entries[source]["message_id"]
    return ordered(entries, "Damage types")


def chat_types(data):
    section = spec.section(data, 3, "Chat types")
    header = ["#", "Entry", "chat `translation_key`", "chat `parameters`", "chat `style`", "narration `translation_key`", "narration `parameters`"]
    styles = {"gray italic": fields(re.search(r'Style "gray italic" is the style compound with (.+)\.', section).group(1))}
    entries = {}
    for row in numbered(table(section, header), "Chat types"):
        chat = {"translation_key": spec.code(row[2]), "parameters": row[3].split(", ")}
        if not absent(row[4]):
            chat["style"] = styles[row[4]]
        entries[spec.code(row[1])] = {"chat": chat, "narration": {"translation_key": spec.code(row[5]), "parameters": row[6].split(", ")}}
    return ordered(entries, "Chat types")


def world_clocks(behavior):
    text = statement(spec.section(behavior, 3, "World clocks"), 23)
    found = re.findall(r"`([a-z_]+)` \(# (\d+)\)", text)
    if "each an empty compound" not in text or [int(number) for _, number in found] != list(range(len(found))):
        raise ValueError("Unexpected world clocks statement")
    return ordered({name: {} for name, _ in found}, "World clocks")


def sky_tracks(sky):
    """Row name -> (keyframes as (tick, value text), bezier or None) of the day timeline of rendering/sky."""
    section = spec.section(sky, 2, "Data and identifiers")
    start = section.index("Overworld day timeline keyframes:")
    rows = spec.tables(section[start:section.index("Moon timeline keyframes", start)])[0][1]
    result = {}
    for name, cell in rows:
        frames = [(int(tick), value) for tick, value in re.findall(r"(\d+): (#[0-9a-f]+|[\d.]+)", cell)]
        bezier = "bezier" in cell
        result[name] = (frames, bezier)
    curves = {match for match in BEZIER.findall(section[start:])}
    if len(curves) != 1:
        raise ValueError("Expected one cubic bezier")
    return result, [float(value) for value in curves.pop().split(", ")]


def keyframes(frames):
    return [{"ticks": tick, "value": value} for tick, value in frames]


def timelines(data, sky):
    section = spec.section(data, 3, "Timelines")
    day_rows, curve = sky_tracks(sky)
    bezier = [float(value) for value in re.search(r'"Bezier" is the `ease` compound with `cubic_bezier` ([\d., ]+)\.', section).group(1).split(", ")]
    if bezier != curve:
        raise ValueError("The cubic bezier differs from rendering/sky")
    day = {}
    for row in table(section, ["Attribute", "`modifier`", "`ease`", "Keyframes", "Values"]):
        entry = {}
        if not absent(row[1]):
            entry["modifier"] = spec.code(row[1])
        if row[2] == "Bezier":
            entry["ease"] = {"cubic_bezier": bezier}
        elif not absent(row[2]):
            raise ValueError(f"Unknown ease {row[2]}")
        cited = re.fullmatch(r"rendering/sky row (.+)", row[4])
        if cited:
            frames, eased = day_rows[cited.group(1)]
            if eased != ("ease" in entry):
                raise ValueError(f"{row[0]}: ease differs from rendering/sky")
            frames = [(tick, value if value.startswith("#") else float(value)) for tick, value in frames]
        else:
            frames = [(int(tick), value == "true") for tick, value in re.findall(r"(\d+) (true|false)", row[4])]
        if len(frames) != int(row[3]):
            raise ValueError(f"{row[0]}: {len(frames)} keyframes, the table says {row[3]}")
        entry["keyframes"] = keyframes(frames)
        day[ident(spec.code(row[0]))] = entry
    moon = re.search(r"^Track of `moon`: `([a-z_/]+)`, no `modifier`, no `ease`, (\d+) keyframes at ticks ([\d, ]+) with values (.+?) \(", section, re.MULTILINE)
    phases = list(zip((int(tick) for tick in moon.group(3).split(", ")), codes(moon.group(4))))
    if len(phases) != int(moon.group(2)):
        raise ValueError("Moon keyframe count differs")
    tracks = {"day": day, "moon": {ident(moon.group(1)): {"keyframes": keyframes(phases)}}}
    markers = {}
    for marker, ticks, shown in table(section, ["Marker id", "`ticks`", "`show_in_commands`"]):
        markers[spec.code(marker)] = {"ticks": int(ticks), "show_in_commands": True} if shown == "true" else int(ticks)
    entries = {}
    for row in numbered(table(section, ["#", "Entry", "`clock`", "`period_ticks`", "tracks kept on the wire", "`time_markers`"]), "Timelines"):
        path = spec.code(row[1])
        entry = {"clock": spec.code(row[2])}
        if not absent(row[3]):
            entry["period_ticks"] = int(row[3])
        kept = 0 if row[4] == "none" else int(row[4].split(":")[0].split(",")[0])
        if kept != len(tracks.get(path, {})):
            raise ValueError(f"{path}: {len(tracks.get(path, {}))} tracks, the table says {row[4]}")
        if kept:
            entry["tracks"] = tracks[path]
        if row[5] != "none":
            if int(row[5].split(",")[0]) != len(markers):
                raise ValueError(f"{path}: {len(markers)} time markers, the table says {row[5]}")
            entry["time_markers"] = markers
        entries[path] = entry
    return ordered(entries, "Timelines")


def world(text, sky):
    data = spec.section(text, 2, "Data and identifiers")
    return {
        "dimension_type": dimension_types(data),
        "worldgen/biome": biomes(data),
        "damage_type": damage_types(data),
        "chat_type": chat_types(data),
        "world_clock": world_clocks(spec.section(text, 2, "Behavior")),
        "timeline": timelines(data, sky),
    }


# data/core-pack-items

def paths(section):
    """The entry paths of a `Paths, # 0 to N: ...` line."""
    match = re.search(r"^Paths, `#` 0 to (\d+): (.+)\.$", section, re.MULTILINE)
    found = codes(match.group(2))
    if len(found) != int(match.group(1)) + 1:
        raise ValueError(f"{len(found)} paths, the line says 0 to {match.group(1)}")
    return found


class Expression:
    """The effect notation of data/core-pack-items 9.2: JSON without quotes on keys and strings, with the shorthand of that section."""
    TOKEN = re.compile(r"[A-Za-z0-9_.:/#+-]+")

    def __init__(self, text, path=None, constants=None):
        self.text, self.position, self.path, self.constants = text, 0, path, constants or {}

    @classmethod
    def parse(cls, text, path=None, constants=None):
        parser = cls(text, path, constants)
        value = parser.value()
        parser.space()
        if parser.position != len(text):
            raise ValueError(f"Trailing text at {parser.position}: {text[parser.position:parser.position + 40]!r}")
        return value

    def space(self):
        while self.position < len(self.text) and self.text[self.position] == " ":
            self.position += 1

    def peek(self):
        self.space()
        return self.text[self.position] if self.position < len(self.text) else ""

    def expect(self, char):
        if self.peek() != char:
            raise ValueError(f"Expected {char!r} at {self.position}: {self.text[self.position:self.position + 40]!r}")
        self.position += 1

    def token(self):
        self.space()
        match = self.TOKEN.match(self.text, self.position)
        if not match:
            raise ValueError(f"Expected a token at {self.position}: {self.text[self.position:self.position + 40]!r}")
        self.position = match.end()
        return match.group()

    def sequence(self, close, item):
        """Comma separated items up to the closing character."""
        result = []
        if self.peek() == close:
            self.position += 1
            return result
        while True:
            result.append(item())
            if self.peek() == close:
                self.position += 1
                return result
            self.expect(",")

    def arguments(self, close=")"):
        self.position += 1
        return self.sequence(close, self.value)

    def entry(self):
        key = self.token()
        if not key.endswith(":"):
            raise ValueError(f"Expected a key, got {key!r}")
        return key[:-1], self.value()

    def tag(self):
        token = self.token()
        if token[0] not in "+-":
            raise ValueError(f"Expected +tag or -tag, got {token!r}")
        return {"id": f"#minecraft:{token[1:]}", "expected": token[0] == "+"}

    def value(self):
        char = self.peek()
        if char == "{":
            self.position += 1
            return dict(self.sequence("}", self.entry))
        if char == "[":
            return self.arguments("]")
        if char == '"':
            end = self.text.index('"', self.position + 1)
            text = self.text[self.position + 1:end]
            self.position = end + 1
            return text
        token = self.token()
        if NUMBER.fullmatch(token):
            return float(token) if "." in token or "E" in token else int(token)
        if token in ("true", "false"):
            return token == "true"
        if token in self.constants:
            return self.constants[token]
        if self.position < len(self.text) and self.text[self.position] in "([" and token.isupper():
            return self.macro(token)
        return token

    def macro(self, name):
        if name == "TAGS":
            self.position += 1
            return {"tags": self.sequence("]", self.tag)}
        if name in ("ALL", "ANY"):
            return {"type": "minecraft:all_of" if name == "ALL" else "minecraft:any_of", "terms": self.arguments("]")}
        arguments = self.arguments()
        if name == "L":
            return {"type": "minecraft:linear", "base": arguments[0], "per_level_above_first": arguments[1]}
        if name == "ADD":
            return {"type": "minecraft:add", "value": arguments[0]}
        if name == "ENT":
            return {"type": "minecraft:entity_properties", "entity": arguments[0], "predicate": arguments[1]}
        if name == "DMG":
            return {"type": "minecraft:damage_source_properties", "predicate": arguments[0]}
        if name == "NOT":
            return {"type": "minecraft:inverted", "term": arguments[0]}
        if name == "ATTR":
            return {"id": f"minecraft:enchantment.{self.path}", "attribute": ident(arguments[0]), "amount": arguments[1], "operation": arguments[2]}
        raise ValueError(f"Unknown shorthand {name}")


def enchantments(behavior):
    section = spec.section(behavior, 3, "9. ")
    definitions = spec.section(section, 4, "9.1")
    effects = spec.section(section, 4, "9.2")
    constants = {}
    for name in ("SOUL", "MOVING", "BOLT"):
        constants[name] = Expression.parse(re.search(rf"^- `{name}` is `(.+)`\.$", effects, re.MULTILINE).group(1), constants=constants)
    rows = dict(re.findall(r"^- `([a-z_]+)`: (.+)$", effects, re.MULTILINE))
    header = ["#", "Path", "`max_level`", "`weight`", "`anvil_cost`", "Min cost", "Max cost", "`slots`", "Supported", "Primary", "Exclusive"]
    entries = {}
    for row in numbered(table(definitions, header), "Enchantments"):
        path = spec.code(row[1])
        entry = {"description": translate(f"enchantment.minecraft.{path}"), "supported_items": f"#minecraft:enchantable/{spec.code(row[8])}"}
        if row[9] != "none":
            entry["primary_items"] = f"#minecraft:enchantable/{spec.code(row[9])}"
        entry.update(weight=int(row[3]), max_level=int(row[2]))
        for key, cell in zip(("min_cost", "max_cost"), row[5:7]):
            base, step = cell.split(", ")
            entry[key] = {"base": int(base), "per_level_above_first": int(step)}
        entry.update(anvil_cost=int(row[4]), slots=row[7].split(", "))
        if row[10] != "none":
            entry["exclusive_set"] = f"#minecraft:exclusive_set/{spec.code(row[10])}"
        effect = rows.pop(path)
        if effect != "the `effects` field is absent.":
            entry["effects"] = Expression.parse(spec.code(effect), path, constants)
        entries[path] = entry
    if rows:
        raise ValueError(f"Effects without a definition: {sorted(rows)}")
    return ordered(entries, "Enchantments")


def items(text):
    behavior = spec.section(text, 2, "Behavior")

    def section(start):
        return spec.section(behavior, 3, start)

    materials = numbered(table(section("3. "), ["#", "Path", "Color"]), "Trim materials")
    paintings = numbered(table(section("6. "), ["#", "Path", "Width", "Height", "Author"]), "Paintings")
    songs = numbered(table(section("7. "), ["#", "Path", "`comparator_output`", "`length_in_seconds`"]), "Jukebox songs")
    instrument = dict(re.findall(r"`(use_duration|range)` = ([\d.]+) ", section("8. ")))
    horns = numbered(table(section("8. "), ["#", "Path", "n"]), "Instruments")

    def painting(row):
        path = spec.code(row[1])
        author = {"yes": {"author": translate(f"painting.minecraft.{path}.author", "gray")}, "no": {}}[row[4]]
        return {"asset_id": ident(path), "width": int(row[2]), "height": int(row[3]), "title": translate(f"painting.minecraft.{path}.title", "yellow"), **author}

    return {
        "trim_pattern": ordered({path: {"asset_id": ident(path), "description": translate(f"trim_pattern.minecraft.{path}"), "decal": False} for path in paths(section("2. "))}, "Trim patterns"),
        "trim_material": ordered({spec.code(row[1]): {"palette_id": f"minecraft:trim/{spec.code(row[1])}", "description": translate(f"trim_material.minecraft.{spec.code(row[1])}", spec.code(row[2]))} for row in materials}, "Trim materials"),
        "banner_pattern": ordered({path: {"asset_id": ident(path), "translation_key": f"block.minecraft.banner.{path}"} for path in paths(section("4. "))}, "Banner patterns"),
        "decorated_pot_pattern": ordered({path: {"asset_id": f"minecraft:{path}_pottery_pattern"} for path in paths(section("5. "))}, "Pot patterns"),
        "painting_variant": ordered({spec.code(row[1]): painting(row) for row in paintings}, "Paintings"),
        "jukebox_song": ordered({spec.code(row[1]): {
            "sound_event": f"minecraft:music_disc.{spec.code(row[1])}", "description": translate(f"jukebox_song.minecraft.{spec.code(row[1])}"),
            "length_in_seconds": float(row[3]), "comparator_output": int(row[2]),
        } for row in songs}, "Jukebox songs"),
        "instrument": ordered({spec.code(row[1]): {
            "sound_event": f"minecraft:item.goat_horn.sound.{int(row[2])}", "use_duration": float(instrument["use_duration"]), "range": float(instrument["range"]),
            "description": translate(f"instrument.minecraft.{spec.code(row[1])}"),
        } for row in horns}, "Instruments"),
        "enchantment": enchantments(behavior),
    }


# data/core-pack-variants

MODELS = {"pig_variant": ("normal", "cold"), "cow_variant": ("normal", "cold", "warm"), "chicken_variant": ("normal", "cold"), "zombie_nautilus_variant": ("normal", "warm")}


def model(registry, row, baby=True):
    if spec.code(row[2]) not in MODELS[registry]:
        raise ValueError(f"{registry}: unknown model {row[2]}")
    asset = spec.code(row[3])
    return {"model": spec.code(row[2]), "asset_id": asset, **({"baby_asset_id": f"{asset}_baby"} if baby else {})}


def sound_fields(text, prefix):
    """The fields a statement gives the id `minecraft:entity.<prefix>.<action>`: `X_sound` has action X."""
    return {field: f"minecraft:entity.{prefix}.{field[:-len('_sound')]}" for field in dict.fromkeys(re.findall(r"`([a-z_]+_sound)`", text))}


def sound_variants(section, number):
    """Registry path -> entries of one statement of section 3."""
    text = section[section.index(f"\n{number}. "):]
    text = text[:text.index(f"\n{number + 1}. ")] if f"\n{number + 1}. " in text else text
    registry = spec.path(codes(text)[0])
    lead = text.split("\n\n")[0]
    rows = numbered(table(text, ["#", "Entry", "Prefix P"]), registry)
    shared = re.search(r"and `step_sound` is `minecraft:entity\.([a-z_]+)\.step` in all \d+ entries", lead)
    baby = re.search(r"`minecraft:entity\.(baby_[a-z]+)\.X`", lead)
    adult_text = lead.split("`baby_sounds`")[0].split(", and `step_sound` is")[0] if shared else lead.split("`baby_sounds`")[0]
    entries = {}
    for row in rows:
        adult = sound_fields(adult_text, spec.code(row[2]))
        if shared:
            adult["step_sound"] = f"minecraft:entity.{shared.group(1)}.step"
        entries[spec.path(spec.code(row[1]))] = {"adult_sounds": adult, "baby_sounds": {field: f"minecraft:entity.{baby.group(1)}.{field[:-len('_sound')]}" for field in adult}} if baby else adult
    return registry, ordered(entries, registry)


OPERATIONS = ("add_value", "add_multiplied_base", "add_multiplied_total")


def archetypes(section):
    records = [re.fullmatch(r"attribute `(minecraft:[a-z_]+)`, id `minecraft:N(_[a-z]+_)[a-z_]+`, operation `([a-z_]+)`\.", line).groups() for line in re.findall(r"^   \d\. (.+)$", section, re.MULTILINE)]
    amounts = numbered(table(section, ["#", "Entry", "1 knockback"]), "Archetype amounts")
    others = numbered(table(section, ["#", "Entry", "`buoyant`", "`horizontal_power`", "`vertical_power`", "`push_sound_impulse_threshold`", "`push_sound_cooldown`"]), "Archetypes")
    sound = re.search(r"where `H` is `N` except for `minecraft:([a-z_]+)`, whose `H` is `([a-z_]+)`", statement(section, 3)).groups()
    extra = {
        "explosion": (5, lambda text: fields(text)),
        "contact_damage": (6, lambda text: {"damage_type": spec.code(text.split("(a reference")[0].split(": `damage_type`")[1]), "amount": float(re.search(r"the constant ([\d.]+)", text).group(1)), "attribute_to_source": fields(text)["attribute_to_source"]}),
        "location_based_effects": (7, lambda text: json.loads(re.search(r"given here in full: `(.+?)`\. `radius`", text).group(1))),
    }
    special = {}
    for key, (number, read) in extra.items():
        text = statement(section, number)
        special[spec.path(codes(text)[0])] = (key, read(text))
    entries = {}
    for amount, other in zip(amounts, others):
        path = spec.path(spec.code(other[1]))
        if amount[1] != other[1] or len(amount) != 2 + len(records):
            raise ValueError(f"{path}: the archetype tables differ")
        modifiers = []
        for (attribute, infix, operation), value in zip(records, amount[2:]):
            if operation not in OPERATIONS:
                raise ValueError(f"Unknown operation {operation}")
            modifiers.append({"attribute": attribute, "id": f"minecraft:{path}{infix}{spec.path(attribute)}", "amount": float(value), "operation": operation})
        base = sound[1] if path == sound[0] else path
        entry = {"items": f"#minecraft:sulfur_cube_archetype/{path}", "attribute_modifiers": modifiers, "buoyant": scalar(other[2])}
        if path in special:
            entry[special[path][0]] = special[path][1]
        entry["knockback_modifiers"] = {"horizontal_power": float(other[3]), "vertical_power": float(other[4])}
        entry["sound_settings"] = {
            "hit_sound": f"minecraft:entity.sulfur_cube.{base}.hit", "push_sound": f"minecraft:entity.sulfur_cube.{base}.push",
            "push_sound_impulse_threshold": float(other[5]), "push_sound_cooldown": float(other[6]),
        }
        entries[path] = entry
    if sorted(special) != sorted(path for path in special if path in entries):
        raise ValueError("A special archetype is not in the table")
    return ordered(entries, "Archetypes")


def test_entry(text):
    """The fields a statement of section 5 lists for its entry, up to the defaults."""
    path = spec.path(re.match(r"`minecraft:[a-z_]+` entry `(minecraft:[a-z_]+)`: ", text).group(1))
    listed = text.split(": ", 1)[1].split(". The omitted fields")[0]
    entry = {}
    for key, value in re.findall(r"`([a-z_]+)` (?:the reference )?(`[^`]+`|an empty list|\d+|true|false)", listed):
        entry[key] = [] if value == "an empty list" else scalar(value)
    return {path: entry}


def variants(text):
    behavior = spec.section(text, 2, "Behavior")
    animals = spec.section(behavior, 3, "2. ")
    result = {}
    wolves = {}
    for row in numbered(table(animals, ["#", "Entry", "Stem S"]), "Wolf variants"):
        asset = f"minecraft:entity/wolf/{spec.code(row[2])}"
        assets = {"wild": asset, "tame": f"{asset}_tame", "angry": f"{asset}_angry"}
        wolves[spec.path(spec.code(row[1]))] = {"assets": assets, "baby_assets": {key: f"{value}_baby" for key, value in assets.items()}}
    result["wolf_variant"] = ordered(wolves, "Wolf variants")
    for row in table(animals, ["Registry", "#", "Entry", "`model`", "`asset_id`"]):
        registry = spec.path(spec.code(row[0]))
        entries = result.setdefault(registry, {})
        if int(row[1]) != len(entries):
            raise ValueError(f"{registry}: row {len(entries)} is numbered {row[1]}")
        entries[spec.path(spec.code(row[2]))] = model(registry, row[1:])
    for registry in ("pig_variant", "cow_variant", "chicken_variant"):
        ordered(result[registry], registry)
    frogs, nautilus = (numbered(table(animals, header), "Variants") for header in (["#", "Entry", "`asset_id`"], ["#", "Entry", "`model`", "`asset_id`"]))
    result["frog_variant"] = ordered({spec.path(spec.code(row[1])): {"asset_id": spec.code(row[2])} for row in frogs}, "Frog variants")
    cats = re.search(r"^4\. `minecraft:cat_variant`, (\d+) entries\..+ Entries in order from 0: (.+)\.$", animals, re.MULTILINE)
    names = [spec.path(name) for name in codes(cats.group(2))]
    if len(names) != int(cats.group(1)):
        raise ValueError(f"{len(names)} cat variants, the statement says {cats.group(1)}")
    result["cat_variant"] = ordered({name: {"asset_id": f"minecraft:entity/cat/cat_{name}", "baby_asset_id": f"minecraft:entity/cat/cat_{name}_baby"} for name in names}, "Cat variants")
    result["zombie_nautilus_variant"] = ordered({spec.path(spec.code(row[1])): model("zombie_nautilus_variant", row, baby=False) for row in nautilus}, "Zombie nautilus variants")
    sounds = "\n" + spec.section(behavior, 3, "3. ")
    for number in range(1, 6):
        registry, entries = sound_variants(sounds, number)
        result[registry] = entries
    result["sulfur_cube_archetype"] = archetypes(spec.section(behavior, 3, "4. "))
    tests = spec.section(behavior, 3, "5. ")
    result["test_environment"] = test_entry(statement(tests, 2))
    result["test_instance"] = test_entry(statement(tests, 3))
    return result


# data/core-pack-blocks

ACTIONS = ("break", "step", "place", "hit", "fall")


def sound_sets(data):
    ids = []
    for span, cell in table(spec.section(data, 3, "Block sound set ids"), ["#", "Paths"]):
        first, last = (int(number) for number in span.split(" to "))
        found = codes(cell)
        if first != len(ids) or last != first + len(found) - 1:
            raise ValueError(f"Block sound sets {span}: {len(found)} paths from {len(ids)}")
        ids += found
    entries = {path: {f"{action}_sound": f"minecraft:block.{path}.{action}" for action in ACTIONS} for path in ids}
    for row in table(spec.section(data, 3, "Block sound set exceptions"), ["Entry", "Break", "Step", "Place", "Hit", "Fall", "Other"]):
        entry = entries[spec.code(row[0])]
        for action, cell in zip(ACTIONS, row[1:6]):
            key = f"{action}_sound"
            if cell == "absent":
                del entry[key]
            elif cell.startswith("inline, sound id "):
                if "no fixed range" not in cell:
                    raise ValueError(f"Unexpected inline sound: {cell}")
                entry[key] = {"sound_id": spec.code(cell)}
            elif cell != "own":
                entry[key] = spec.code(cell)
        for key, value in re.findall(r"(volume|pitch) ([\d.]+)", row[6]):
            entries[spec.code(row[0])] = entry = {key: float(value), **entry}
    return ordered(entries, "Block sound sets")


class States:
    """Default states of data/block-states in the full form of its statement 6.6."""

    def __init__(self, text):
        data = block_states.parse(text)
        self.domains, self.schemas, self.blocks = data["domains"], data["schemas"], dict(data["blocks"])

    def default(self, block):
        schema = self.schemas[self.blocks[block]]
        offset, values = schema["default"], {}
        for name, domain in reversed(schema["properties"].items()):
            offset, index = divmod(offset, len(self.domains[domain]))
            values[name] = self.domains[domain][index]
        return self.state(block, dict(reversed(values.items())))

    def state(self, block, properties):
        schema = self.schemas[self.blocks[block]]["properties"]
        for name, value in properties.items():
            if value not in self.domains[schema[name]]:
                raise ValueError(f"{block} has no {name}={value}")
        return {"id": ident(block), **({"properties": properties} if properties else {})}


def stage(family, number):
    if family == "block":
        return "copper_block" if number == 0 else f"{STAGES[number]}_copper"
    return family if number == 0 else f"{STAGES[number]}_{family}"


def family_rules(kind, family):
    """The (clicked block, result block) pairs of a rule group of statement 17."""
    if kind == SCRAPE:
        return [(stage(family, number), stage(family, number - 1)) for number in (1, 2, 3)]
    if kind == WAX_OFF:
        return [(f"waxed_{stage(family, number)}", stage(family, number)) for number in range(4)]
    return [(stage(family, number), f"waxed_{stage(family, number)}") for number in range(4)]


def tag_predicate(tag, offset=None):
    return {"type": "minecraft:matching_block_tag", **({"offset": offset} if offset else {}), "tag": tag}


def block_predicate(text, air):
    """A predicate phrase of the record and provider tables."""
    everything = re.fullmatch(r"all of \[(.+), air above\]", text)
    if everything:
        return {"type": "minecraft:all_of", "predicates": [block_predicate(everything.group(1), air), air]}
    if text.startswith("`minecraft:not` of "):
        return {"type": "minecraft:not", "predicate": block_predicate(text[len("`minecraft:not` of "):], air)}
    if text.startswith("block tag "):
        return tag_predicate(spec.code(text))
    if text.startswith("block is "):
        return {"type": "minecraft:matching_blocks", "blocks": spec.code(text)}
    raise ValueError(f"Unknown predicate {text!r}")


def result_state(text, states):
    """`block` or `block` with `property` value, ... as a block state in full form."""
    block, *properties = text.split(" with ", 1)
    values = {key: str(value).lower() for key, value in fields(properties[0]).items()} if properties else {}
    return states.state(spec.path(spec.code(block)), values)


def fixed_rules(text, states, air):
    rules = []
    for rule in re.split(r"\. Then ", text):
        condition, result = re.fullmatch(r"fixed rule: (.+) gives (.+)", rule).groups()
        rules.append({"if_true": block_predicate(condition.split(" (no offset)")[0], air), "then": result_state(result, states)})
    return rules


def transformers(behavior, data, states):
    rules_text = spec.section(behavior, 3, "C. ")
    air = re.search(r'"Air above" is `(minecraft:[a-z_]+)` with `offset` \((-?\d+), (-?\d+), (-?\d+)\) and `tag` `(minecraft:[a-z_]+)`', rules_text).groups()
    air = {"type": air[0], "offset": [int(value) for value in air[1:4]], "tag": air[4]}
    orders = {}
    for name, count, listed in re.findall(r"^    - (Scrape|Wax) order \((\d+)\): (.+)\.$", rules_text, re.MULTILINE):
        orders[name.lower()] = ["block" if family == "block" else spec.code(family) for family in listed.split(", ")]
        if len(orders[name.lower()]) != int(count):
            raise ValueError(f"{name} order has {len(orders[name.lower()])} families")
    damage = int(re.search(r"Every record has `item_damage_per_use` (\d+)\.", rules_text).group(1))
    section = spec.section(data, 3, "Block transformer records")
    strip = re.search(r'^Strip list of `axe` record 1, in rule order; each rule is the copy rule "B → `stripped_` \+ B": (.+)\.$', section, re.MULTILINE)
    strip = [(block, f"stripped_{block}") for block in codes(strip.group(1))]

    def copy(pairs):
        return [{"if_true": {"type": "minecraft:matching_blocks", "blocks": ident(source)}, "then": {"type": "minecraft:copy_properties", "source": states.default(target)}} for source, target in pairs]

    entries = {}
    for row in table(section, ["Entry", "Record", "Rules, in order", "Sound", "Particle", "Other non-default fields"]):
        records = entries.setdefault(spec.code(row[0]), [])
        if int(row[1]) != len(records) + 1:
            raise ValueError(f"{row[0]}: record {len(records) + 1} is numbered {row[1]}")
        group = re.fullmatch(r"(scrape|wax-off|wax-on) rules of (?:the (\d+) families in (scrape|wax) order|`([a-z_]+)`) \((\d+)\)", row[2])
        strips = re.fullmatch(r"(\d+) copy rules, strip list below", row[2])
        if group:
            families = orders[group.group(3)] if group.group(3) else [group.group(4)]
            rules = copy([pair for family in families for pair in family_rules(group.group(1), family)])
            count = int(group.group(5))
        elif strips:
            rules, count = copy(strip), int(strips.group(1))
        else:
            rules = fixed_rules(row[2], states, air)
            count = len(rules)
        if len(rules) != count:
            raise ValueError(f"{row[0]} record {row[1]}: {len(rules)} rules, the table says {count}")
        record = {"block_state_provider": {"type": "minecraft:rule_based", "rules": rules}, "sound": spec.code(row[3])}
        if row[4] != "none":
            record["particle"] = spec.code(row[4])
        for other in filter(None, row[5].split(", ")):
            if other == "consume on use false":
                record["consume_on_use"] = False
            elif other == "update from neighbours false":
                record["update_from_neighbors"] = False
            elif other.startswith("transform type "):
                record["transform_type"] = spec.code(other)
            elif other.startswith("disallowed faces ["):
                record["disallowed_faces"] = other[len("disallowed faces ["):-1].split(", ")
            elif other.startswith("loot "):
                record["loot"] = spec.code(other)
            elif other.startswith("drop strategy "):
                record["drop_strategy"] = spec.code(other)
            else:
                raise ValueError(f"{row[0]} record {row[1]}: unknown field {other!r}")
        record["item_damage_per_use"] = damage
        records.append(record)
    return ordered(entries, "Block transformers")


def state_list(text, states):
    """The default states of a list of block paths, in the compact form."""
    return [states.default(block)["id"] for block in codes(text)]


def weighted(text, states):
    entries = []
    for entry in re.split(r", then ", text):
        default, block, properties, weight = re.fullmatch(r"(default )?(`[a-z_:]+`)(?: with (.+?))? weight (\d+)", entry).groups()
        block = spec.path(spec.code(block))
        if default:
            state = states.default(block)["id"]
        else:
            state = states.state(block, {key: str(value).lower() for key, value in re.findall(r"`([a-z_]+)` (\w+)", properties)})
        entries.append({"data": state, "weight": int(weight)})
    return {"type": "minecraft:weighted", "entries": entries}


def noise(text, key=""):
    amplitude, octave = re.search(rf"{key}noise settings base amplitude ([\d.]+) and base octave ({MINUS}?\d+)", text).groups()
    return {"base_amplitude": float(amplitude), "base_octave": int(octave.replace(MINUS, "-"))}


def number(text, key):
    return scalar(re.search(rf"`{key}` ({MINUS}?\d+(?:\.\d+)?)", text).group(1))


def uniform(text):
    low, high = re.search(r"`values` uniform (\d+) to (\d+) inclusive", text).groups()
    return {"type": "minecraft:uniform", "min_inclusive": int(low), "max_inclusive": int(high)}


def providers(data, states, air):
    entries = {}
    for row in numbered(table(spec.section(data, 3, "Block state provider entries"), ["#", "Entry", "Decoded value"]), "Block state providers"):
        kind, text = re.fullmatch(r"`(minecraft:[a-z_]+)`[.,] (.+)", row[2]).groups()
        entry = {"type": kind}
        if kind == "minecraft:weighted":
            entry = weighted(text.split("Entries in order: ")[1], states)
        elif kind == "minecraft:randomized_int":
            source = re.search(r"`source` (?:an inline `minecraft:weighted` provider with entries in order: (.+)|the block state (.+))$", text)
            entry.update(property=re.search(r"`property` `([a-z_]+)`", text).group(1), values=uniform(text))
            entry["source"] = weighted(source.group(1), states) if source.group(1) else result_state(source.group(2).replace(",", ""), states)
        elif kind == "minecraft:rule_based":
            if "no fallback" not in text:
                raise ValueError(f"{row[1]}: unexpected fallback")
            entry["rules"] = fixed_rules(text.split("one ")[1], states, air)
        else:
            entry.update(seed=number(text, "seed"), noise=noise(text, r"(?<!slow )"), scale=float(number(text, "scale")))
            if kind == "minecraft:dual_noise":
                low, high = re.search(r"`variety` (\d+) to (\d+)", text).groups()
                entry.update(variety=[int(low), int(high)], slow_noise=noise(text, "slow "), slow_scale=float(number(text, "slow_scale")))
            if kind == "minecraft:noise_threshold":
                entry.update(threshold=float(number(text, "threshold")), high_chance=float(number(text, "high_chance")), default_state=states.default(re.search(r"`default_state` `([a-z_]+)`", text).group(1))["id"])
                for key in ("low_states", "high_states"):
                    listed, count = re.search(rf"`{key}` in order: (.+?)(?:, `high_states`| \(default states\))", text).group(1), 4
                    entry[key] = state_list(listed, states)
                    if len(entry[key]) != count:
                        raise ValueError(f"{row[1]}: {len(entry[key])} {key}")
            else:
                listed, count = re.search(r"`states` in order: (.+) \((\d+), default states\)", text).groups()
                entry["states"] = state_list(listed, states)
                if len(entry["states"]) != int(count):
                    raise ValueError(f"{row[1]}: {len(entry['states'])} states, the row says {count}")
        entries[spec.code(row[1])] = entry
    return ordered(entries, "Block state providers")


def float_provider(text):
    typed = re.fullmatch(r"`(minecraft:[a-z_]+)` with (.+)", text)
    if not typed:
        return float(text)
    return {"type": typed.group(1), **{key: float(value) for key, value in re.findall(r"`?([a-z_]+)`? ([\d.]+)", typed.group(2))}}


def dispensers(data):
    section = spec.section(data, 3, "Dispense behavior entries")
    projectiles = {}
    for row in table(section, ["Projectile", "`offset`", "`scale` (double)", "`uncertainty` (float)", "`power` (float)", "`sound`"]):
        behavior = {"type": "minecraft:shoot_projectile", "offset": [float(value) for value in row[1].strip("()").split(", ")], "scale": float(row[2]), "uncertainty": float(row[3]), "power": float(row[4])}
        if row[5] != "none":
            sound, volume, pitch = re.fullmatch(r"(`[a-z_.:]+`), volume ([\d.]+), pitch (.+)", row[5]).groups()
            behavior["sound"] = {"sound": spec.code(sound), "volume": float(volume), "pitch": float_provider(pitch)}
        projectiles[row[0]] = behavior
    entries = {}
    for row in numbered(table(section, ["#", "Entry", "Behaviors"]), "Dispense behaviors"):
        behaviors = []
        for behavior in row[2].split(", "):
            transform = re.fullmatch(r"`transform_block` with `transformer` `(minecraft:[a-z_]+)`", behavior)
            if behavior in projectiles:
                behaviors.append(projectiles[behavior])
            elif behavior == "drop":
                behaviors.append({"type": "minecraft:drop_item"})
            elif transform:
                behaviors.append({"type": "minecraft:transform_block", "transformer": transform.group(1)})
            else:
                behaviors.append({"type": ident(spec.code(behavior))})
        entries[spec.code(row[1])] = behaviors
    return ordered(entries, "Dispense behaviors")


def dialogs(data):
    header = ["#", "Entry", "`type`", "`title` key", "`external_title` key", "`dialogs`", "`button_width`", "`columns`", "`exit_action`"]
    entries = {}
    for row in numbered(table(spec.section(data, 3, "Dialog entries"), header), "Dialogs"):
        label, width = re.fullmatch(r"label key `([a-z_.]+)`, width (\d+), no action, no tooltip", row[8]).groups()
        entry = {"type": spec.code(row[2]), "title": translate(spec.code(row[3])), "external_title": translate(spec.code(row[4]))}
        if row[5].startswith("tag "):
            entry["dialogs"] = spec.code(row[5])
        elif row[5] != "not a field of this type":
            raise ValueError(f"Unknown dialogs cell {row[5]!r}")
        entry.update(button_width=int(row[6]), columns=int(row[7]), exit_action={"label": translate(label), "width": int(width)})
        entries[spec.code(row[1])] = entry
    return ordered(entries, "Dialogs")


def blocks(text, state_text):
    behavior, data = spec.section(text, 2, "Behavior"), spec.section(text, 2, "Data and identifiers")
    states = States(state_text)
    result = {"block_sound_set": sound_sets(data), "block_transformer": transformers(behavior, data, states)}
    air = result["block_transformer"]["shovel"][0]["block_state_provider"]["rules"][0]["if_true"]["predicates"][1]
    result["worldgen/block_state_provider"] = providers(data, states, air)
    result["dispense_behavior"] = dispensers(data)
    result["dialog"] = dialogs(data)
    return result


def counts(text):
    """Registry path -> the entry count the Constants and formulas table states."""
    constants = spec.section(text, 2, "Constants and formulas")
    labelled = {LABELS[label]: int(count) for label, count in LABELLED.findall(constants)}
    return {**{registry: int(count) for registry, count in COUNT.findall(constants)}, **labelled}


def parse(world_text, items_text, variants_text, blocks_text, sky, state_text):
    """Registry path -> {entry path: entry} of the 34 synchronized registries, and the known packs."""
    registries = {}
    for text, found in ((world_text, world(world_text, sky)), (items_text, items(items_text)), (variants_text, variants(variants_text)), (blocks_text, blocks(blocks_text, state_text))):
        stated = counts(text)
        if sorted(stated) != sorted(found):
            raise ValueError(f"Counts for {sorted(stated)}, tables for {sorted(found)}")
        for registry, entries in found.items():
            if len(entries) != stated[registry]:
                raise ValueError(f"{registry}: {len(entries)} entries, the constants say {stated[registry]}")
            if registry in registries:
                raise ValueError(f"Repeated registry {registry}")
            registries[registry] = entries
    return registries, known_packs(world_text)


def load(specs=None):
    return parse(*(spec.read(it, specs) for it in SPECS))


def files(registries, packs):
    """File name without extension -> text of every integrated file."""
    return {PACKS: spec.dump(packs), **{f"{NAME}/{registry}": spec.dump(entries) for registry, entries in registries.items()}}


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--specs", help="directory of the reviewed specs")
    parser.add_argument("--output", help="directory to write instead of the integrated assets")
    arguments = parser.parse_args()
    registries, packs = load(arguments.specs)
    root = pathlib.Path(arguments.output) if arguments.output else spec.DATA
    for name, text in files(registries, packs).items():
        file = root / f"{name}.json"
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text, encoding="utf-8")
    print(f"{root / NAME}: {len(registries)} registries, {sum(len(entries) for entries in registries.values())} entries")


if __name__ == "__main__":
    main()
