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
"""Build the block registry and state table from the spec data/block-states.

Usage: python3 util/data/block_states.py [--specs DIR] [--output JSON]

Writes {"domains": {tag: [value, ...]}, "schemas": {schema: {"properties": {name: tag}, "default": offset}}, "blocks": [[block, schema], ...]}:
values are in their declared order, the blocks in registry id order and written without the minecraft namespace. State ids follow from
these (the spec's rule: properties sorted by name, the last varies fastest, blocks in registry order); the script checks every state count,
base and default id of the spec against them.
"""
import argparse
import json
import math
import re

import spec

SPEC = "data/block-states"
NAME = "block_states"
BOOLEAN = "boolean"
BOOLEANS = re.compile(r"The (\d+) boolean property names used by blocks are: (.+?)\.$", re.MULTILINE)
RANGE = re.compile(r"`(\d+)` to `(\d+)` ascending$")
ALL = re.compile(r"all (\d+)(?: [a-z]+)? `([a-z0-9_]+)`$")


def constants(text):
    (header, rows), = spec.tables(spec.section(text, 2, "Constants and formulas"))
    if header[:2] != ["Name", "Value"]:
        raise ValueError(f"Unexpected constant columns: {header}")
    return {row[0]: int(row[1]) for row in rows}


def domains(data):
    """Domain tag -> (property name, values); the booleans are one domain."""
    match = BOOLEANS.search(data)
    names = re.findall(r"`([a-z0-9_]+)`", match.group(2))
    if len(names) != int(match.group(1)) or len(set(names)) != len(names):
        raise ValueError(f"Expected {match.group(1)} boolean names, got {len(names)}")
    result = {BOOLEAN: (None, ["true", "false"])}
    (header, rows), = spec.tables(spec.section(data, 3, "Property domains"))
    if header != ["Domain tag", "Property name", "Count", "Values in declared order (index 0 first)"]:
        raise ValueError(f"Unexpected domain columns: {header}")
    for row in rows:
        tags, properties = re.findall(r"`([^`]+)`", row[0]), re.findall(r"`([^`]+)`", row[1])
        span = RANGE.match(row[3])
        values = [str(value) for value in range(int(span.group(1)), int(span.group(2)) + 1)] if span else [value.strip() for value in spec.code(row[3]).split(",")]
        if len(values) != int(row[2]) or len(set(values)) != len(values) or len(values) < 2:
            raise ValueError(f"{row[0]}: {len(values)} values, expected {row[2]}")
        if len(tags) != len(properties):
            raise ValueError(f"{row[0]}: tags and names differ")
        for tag, name in zip(tags, properties):
            if tag in result:
                raise ValueError(f"Repeated domain {tag}")
            result[tag] = (name, values)
    for name in names + [name for name, _ in result.values() if name]:
        if not re.fullmatch(r"[a-z0-9_]+", name):
            raise ValueError(f"Invalid property name {name!r}")
    return result, set(names)


def offset(properties, values):
    """The local offset of the value indices: the last property varies fastest."""
    result = 0
    for (_, domain), value in zip(properties, values):
        result = result * len(domain) + value
    return result


def default(cell, properties):
    """The value indices of a Default state cell: explicit `name=value` pairs, then `all N ... value` for the remaining properties."""
    if cell == "(singleton)":
        return []
    assigned = {}
    for part in re.findall(r"`([a-z0-9_]+=[a-z0-9_]+(?:, [a-z0-9_]+=[a-z0-9_]+)*)`", cell):
        for pair in part.split(", "):
            name, value = pair.split("=")
            assigned[name] = value
    rest = ALL.search(cell)
    names = [name for name, _ in properties]
    if rest:
        remaining = [name for name in names if name not in assigned]
        if len(remaining) != int(rest.group(1)):
            raise ValueError(f"{cell}: {len(remaining)} remaining properties")
        assigned.update((name, rest.group(2)) for name in remaining)
    if sorted(assigned) != sorted(names):
        raise ValueError(f"{cell}: assigns {sorted(assigned)}, expected {names}")
    return [values.index(assigned[name]) for name, values in properties]


def schemas(data, table, booleans):
    """Schema -> (properties as (name, tag) in name order, state count, default offset)."""
    (header, rows), = spec.tables(spec.section(data, 3, "State schemas"))
    if header != ["Schema", "Properties (slowest to fastest)", "States", "Default state", "Def"]:
        raise ValueError(f"Unexpected schema columns: {header}")
    result = {}
    for row in rows:
        name = spec.code(row[0])
        tags = [] if row[1] == "(none)" else [tag.strip() for tag in spec.code(row[1]).split(",")]
        properties = []
        for tag in tags:
            if tag in booleans:
                properties.append((tag, BOOLEAN))
            elif tag in table and tag != BOOLEAN:
                properties.append((table[tag][0], tag))
            else:
                raise ValueError(f"{name}: unknown property {tag}")
        names = [property for property, _ in properties]
        if names != sorted(names, key=lambda it: it.encode("ascii")) or len(set(names)) != len(names):
            raise ValueError(f"{name}: properties are not in ascending name order")
        domains = [(property, table[tag][1]) for property, tag in properties]
        count = math.prod(len(values) for _, values in domains)
        if count != int(row[2]):
            raise ValueError(f"{name}: {count} states, the table says {row[2]}")
        if offset(domains, default(row[3], domains)) != int(row[4]):
            raise ValueError(f"{name}: default state is not offset {row[4]}")
        if name in result:
            raise ValueError(f"Repeated schema {name}")
        result[name] = (properties, count, int(row[4]))
    return result


def blocks(data, table):
    (header, rows), = spec.tables(spec.section(data, 3, "Block registry"))
    if header != ["Reg", "Block", "Schema", "States", "Base", "Default"]:
        raise ValueError(f"Unexpected block columns: {header}")
    result = []
    base = 0
    for row in rows:
        block, schema = spec.path(spec.code(row[1])), spec.code(row[2])
        if int(row[0]) != len(result):
            raise ValueError(f"{block} is not block {len(result)}")
        if schema not in table:
            raise ValueError(f"{block}: unknown schema {schema}")
        _, count, offset = table[schema]
        if (int(row[3]), int(row[4]), int(row[5])) != (count, base, base + offset):
            raise ValueError(f"{block}: states, base or default differ from the schema")
        result.append([block, schema])
        base += count
    if len({block for block, _ in result}) != len(result):
        raise ValueError("Repeated block")
    return result, base


def parse(text):
    data = spec.section(text, 2, "Data and identifiers")
    table, booleans = domains(data)
    shapes = schemas(data, table, booleans)
    registry, states = blocks(data, shapes)
    values = constants(text)
    if values["Registered block count"] != len(registry) or values["Global block state count"] != states:
        raise ValueError(f"{len(registry)} blocks and {states} states, the constants say otherwise")
    if values["Direct block container bit width"] != (states - 1).bit_length():
        raise ValueError("Direct container bit width differs")
    used = {tag for properties, _, _ in shapes.values() for _, tag in properties}
    return {
        "domains": {tag: values for tag, (_, values) in table.items() if tag in used},
        "schemas": {name: {"properties": dict(properties), "default": default} for name, (properties, _, default) in shapes.items()},
        "blocks": registry,
    }


def dump(data):
    """One domain, schema and block per line."""
    def compact(value):
        return json.dumps(value, separators=(",", ":"))

    def lines(entries):
        return ",\n".join(entries)

    return "{\n" + ",\n".join([
        '"domains":{\n' + lines(f"{compact(tag)}:{compact(values)}" for tag, values in data["domains"].items()) + "\n}",
        '"schemas":{\n' + lines(f"{compact(name)}:{compact(schema)}" for name, schema in data["schemas"].items()) + "\n}",
        '"blocks":[\n' + lines(compact(block) for block in data["blocks"]) + "\n]",
    ]) + "\n}\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--specs", help="directory of the reviewed specs")
    parser.add_argument("--output", help="file to write instead of the integrated asset")
    arguments = parser.parse_args()
    data = parse(spec.read(SPEC, arguments.specs))
    file = spec.write(NAME, data, arguments.output, dump)
    print(f"{file}: {len(data['blocks'])} blocks, {len(data['schemas'])} schemas")


if __name__ == "__main__":
    main()
