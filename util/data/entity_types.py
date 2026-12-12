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
"""Build the entity type id table from the spec entity/types, checked against data/builtin-registries.

Usage: python3 util/data/entity_types.py [--specs DIR] [--output JSON]

Writes {"entity_type": {"entries": [entry, ...]}}: the entries are in protocol id order (the type table's # column),
every name is in the minecraft namespace and written without it.
"""
import argparse
import re

import builtin_registries
import spec

SPEC = "entity/types"
SPECS = (SPEC, builtin_registries.SPEC)
NAME = "entity_types"
REGISTRY = "entity_type"
COUNT = re.compile(r"There are (\d+) entity types\.")
INDEX = re.compile(r"(?:registry )?index of ")


def entries(text):
    """The type table's entries, in id order."""
    (header, rows), = spec.tables(spec.section(spec.section(text, 2, "Data and identifiers"), 3, "Type table"))
    if header[:2] != ["Type", "#"]:
        raise ValueError(f"Unexpected type columns: {header}")
    found = {}
    for row in rows:
        number = int(row[1])
        if number in found:
            raise ValueError(f"Repeated id {number}")
        found[number] = spec.path(spec.code(row[0]))
    if sorted(found) != list(range(len(found))):
        raise ValueError(f"Ids are not 0..{len(found) - 1}")
    result = [found[number] for number in range(len(found))]
    if len(set(result)) != len(result):
        raise ValueError("Repeated entry")
    return result


def vectors(text):
    """The test vectors that give registry indices: entry -> id."""
    result = {}
    for header, rows in spec.tables(spec.section(text, 2, "Test vectors")):
        for row in rows:
            if not INDEX.match(row[0]):
                continue
            names = [spec.path(name) for name in re.findall(r"`([^`]+)`", row[0])]
            ids = [int(number) for number in re.findall(r"\d+", row[1])]
            if len(names) != len(ids):
                raise ValueError(f"Unpaired index vector: {row}")
            result.update(zip(names, ids))
    return result


def parse(text, registries, registry_count=builtin_registries.REGISTRIES):
    table = entries(text)
    counts = COUNT.findall(spec.section(spec.section(text, 2, "Behavior"), 3, "Registry"))
    if counts != [str(len(table))]:
        raise ValueError(f"{len(table)} entries, the registry section says {counts}")
    for name, number in vectors(text).items():
        if number >= len(table) or table[number] != name:
            raise ValueError(f"{name} is not entry {number}")
    count, default, _, _ = builtin_registries.overview(registries, registry_count)[spec.NAMESPACE + REGISTRY]
    if count != len(table):
        raise ValueError(f"{len(table)} entries, {builtin_registries.SPEC} says {count}")
    if default is None or spec.path(default) not in table:
        raise ValueError(f"Default {default} is not an entry")
    return {REGISTRY: {"entries": table}}


def load(specs=None):
    return parse(*(spec.read(it, specs) for it in SPECS))


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--specs", help="directory of the reviewed specs")
    parser.add_argument("--output", help="file to write instead of the integrated asset")
    arguments = parser.parse_args()
    data = load(arguments.specs)
    file = spec.write(NAME, data, arguments.output)
    print(f"{file}: {len(data[REGISTRY]['entries'])} entries")


if __name__ == "__main__":
    main()
