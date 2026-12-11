#!/usr/bin/env python3
"""Build the sound event table from the spec data/sound-events.

Usage: python3 util/data/sound_events.py [--specs DIR] [--output JSON]

Writes {"sound_event": {"entries": [entry, ...]}}: the entries are in protocol id order, every name is in the minecraft
namespace and written without it.
"""
import argparse
import re

import spec

SPEC = "data/sound-events"
NAME = "sound_events"
REGISTRY = "sound_event"
# An entry the prose names with its id: `entry` (id), or `id` (`minecraft:entry`) unless the id ends a range.
CITED = re.compile(r"`(?:minecraft:)?([a-z0-9_]+(?:\.[a-z0-9_]+)+)` \(`?(\d+)`?\)|(?<!to )`(\d+)` \(`minecraft:([a-z0-9_.]+)`")


def constants(text):
    """Constants and formulas: name -> integer value."""
    (header, rows), = spec.tables(spec.section(text, 2, "Constants and formulas"))
    if header[:2] != ["Name", "Value"]:
        raise ValueError(f"Unexpected constant columns: {header}")
    return {row[0]: int(row[1]) for row in rows}


def entries(text):
    """The entries of the id table, in id order."""
    (header, rows), = spec.tables(spec.section(text, 2, "Data and identifiers"))
    if header != ["ID", "Identifier"]:
        raise ValueError(f"Unexpected id columns: {header}")
    result = [spec.path(spec.code(row[1])) for row in rows]
    if [int(row[0]) for row in rows] != list(range(len(rows))):
        raise ValueError(f"Ids are not 0..{len(rows) - 1}")
    if len(set(result)) != len(result):
        raise ValueError("Repeated entry")
    return result


def parse(text):
    table = entries(text)
    values = constants(text)
    if values["Built-in entry count"] != len(table) or values["Maximum reference wire value"] != len(table):
        raise ValueError(f"{len(table)} entries, the constants say otherwise")
    for match in CITED.finditer(text):
        entry, number = (match.group(1), match.group(2)) if match.group(1) else (match.group(4), match.group(3))
        if int(number) >= len(table) or table[int(number)] != entry:
            raise ValueError(f"{entry} is not entry {number}")
    return {REGISTRY: {"entries": table}}


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--specs", help="directory of the reviewed specs")
    parser.add_argument("--output", help="file to write instead of the integrated asset")
    arguments = parser.parse_args()
    data = parse(spec.read(SPEC, arguments.specs))
    file = spec.write(NAME, data, arguments.output)
    print(f"{file}: {len(data[REGISTRY]['entries'])} entries")


if __name__ == "__main__":
    main()
