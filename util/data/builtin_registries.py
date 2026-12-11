#!/usr/bin/env python3
"""Build the built-in registry tables from the spec data/builtin-registries.

Usage: python3 util/data/builtin_registries.py [--specs DIR] [--output JSON]

Writes registry -> {"default": entry, "entries": [entry, ...]}: the entries are in protocol id order, every name is in
the minecraft namespace and written without it. A registry without "entries" is tabulated by another spec.
"""
import argparse
import re

import spec

SPEC = "data/builtin-registries"
NAME = "builtin_registries"
REGISTRIES = 30
TABLES = 26
HEADING = re.compile(r"(\d+)\. `([^`]+)` \((\d+) entries, ids 0\.\.(\d+)(?:; default `([^`]+)` = (\d+))?\)$")
DEFAULT = re.compile(r"`([^`]+)`(?: \((\d+)\))?$")


def overview(text, count=REGISTRIES):
    """Behavior section 2: registry -> (count, default entry, default id, table number); None where the spec gives none."""
    (header, rows), = spec.tables(spec.section(spec.section(text, 2, "Behavior"), 3, "2. "))
    if header[:3] != ["Registry", "Count", "Default"] or header[5] != "Table":
        raise ValueError(f"Unexpected overview columns: {header}")
    result = {}
    for row in rows:
        default = None if row[2] == "none" else DEFAULT.match(row[2])
        table = re.match(r"Data (\d+)$", row[5])
        result[spec.code(row[0])] = (
            int(row[1]) if row[1].isdigit() else None,
            default and default.group(1),
            default and default.group(2) and int(default.group(2)),
            table and int(table.group(1)),
        )
    if len(result) != count:
        raise ValueError(f"Expected {count} registries, got {len(result)}")
    return result


def entries(body, count):
    """The entries of an id table, which repeats its `id | entry` columns, in id order."""
    (header, rows), = spec.tables(body)
    columns = [index for index, cell in enumerate(header[:-1]) if cell == "id" and header[index + 1] == "entry"]
    if not columns:
        raise ValueError(f"No id columns: {header}")
    found = {}
    for row in rows:
        for column in columns:
            if not row[column]:
                continue
            number = int(row[column])
            if number in found:
                raise ValueError(f"Repeated id {number}")
            found[number] = spec.code(row[column + 1])
    if sorted(found) != list(range(count)):
        raise ValueError(f"Ids are not 0..{count - 1}")
    result = [found[number] for number in range(count)]
    if len(set(result)) != count:
        raise ValueError("Repeated entry")
    return result


def parse(text, registry_count=REGISTRIES, table_count=TABLES):
    registries = overview(text, registry_count)
    tables = {}
    for heading, body in spec.sections(spec.section(text, 2, "Data and identifiers"), 3).items():
        match = HEADING.match(heading)
        if not match:
            raise ValueError(f"Unexpected table heading: {heading}")
        number, name, count, last, default, default_id = match.groups()
        count = int(count)
        if int(last) != count - 1:
            raise ValueError(f"{name}: ids 0..{last} are not {count} entries")
        if registries.get(name) != (count, default, default and int(default_id), int(number)):
            raise ValueError(f"{name}: heading and overview differ")
        tables[name] = entries(body, count)
        if default and tables[name][int(default_id)] != default:
            raise ValueError(f"{name}: default {default} is not entry {default_id}")
    if len(tables) != table_count:
        raise ValueError(f"Expected {table_count} tables, got {len(tables)}")

    result = {}
    for name, (count, default, default_id, table) in registries.items():
        if (table is not None) != (name in tables):
            raise ValueError(f"{name}: table missing")
        registry = {}
        if default:
            registry["default"] = spec.path(default)
        if name in tables:
            registry["entries"] = [spec.path(entry) for entry in tables[name]]
        if registry:
            result[spec.path(name)] = registry
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--specs", help="directory of the reviewed specs")
    parser.add_argument("--output", help="file to write instead of the integrated asset")
    arguments = parser.parse_args()
    data = parse(spec.read(SPEC, arguments.specs))
    file = spec.write(NAME, data, arguments.output)
    print(f"{file}: {len(data)} registries, {sum(len(registry.get('entries', ())) for registry in data.values())} entries")


if __name__ == "__main__":
    main()
