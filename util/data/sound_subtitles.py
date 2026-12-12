#!/usr/bin/env python3
"""Build the subtitle key table from the spec data/sound-subtitles.

Usage: python3 util/data/sound_subtitles.py [--specs DIR] [--output JSON]

Writes {event: key}: every built-in sound event with a subtitle key, in protocol id order, written without the minecraft
namespace. The event list comes from the integrated sound event table (util/data/sound_events.py).
"""
import argparse
import itertools
import json
import re

import spec

SPEC = "data/sound-subtitles"
NAME = "sound_subtitles"
ACTIONS = {"break": "break", "fall": "fall", "hit": "hit", "place": "place", "step": "footsteps"}
SPAN = re.compile(r"`([^`]+)`")
PLACEHOLDER = re.compile(r"<([a-z]+)>")
# The registry entry whose second path segment `<sc>` stands for.
SC = "entity.sulfur_cube.death"


def braces(pattern):
    """`a.{x, y}` expanded to `a.x` and `a.y`."""
    match = re.search(r"\{([^{}]*)}", pattern)
    if not match:
        return [pattern]
    return [expanded for value in match.group(1).split(",") for expanded in braces(pattern[:match.start()] + value.strip() + pattern[match.end():])]


def substitute(pattern, values):
    """Expands the placeholders of a pattern over the bound values, every combination."""
    names = sorted(set(PLACEHOLDER.findall(pattern)))
    missing = [name for name in names if name not in values]
    if missing:
        raise ValueError(f"Unbound {missing} in {pattern!r}")
    result = []
    for combination in itertools.product(*(values[name] for name in names)):
        bound = dict(zip(names, combination))
        result.extend(braces(PLACEHOLDER.sub(lambda match: bound[match.group(1)], pattern)))
    return result


def items(cell, bindings):
    """The patterns of a cell, each with the values of the variable its `for` clause binds: [(pattern, {var: values})]."""
    cell = re.sub(r"\([^()]*\)", "", cell)
    tokens = re.split(r"(`[^`]+`)", cell)
    result = []
    index = 0
    while index < len(tokens):
        token = tokens[index]
        index += 1
        if not token.startswith("`"):
            continue
        pattern = token.strip("`")
        local = {}
        text = tokens[index] if index < len(tokens) else ""
        same = re.match(r"\s*for the same (?:\w+ )?([a-z]+)\s*$", text)
        span = re.match(r"\s*for ([a-z]+) from (\d+) to (\d+)", text)
        listed = re.match(r"\s*for ([a-z]+) in\s*$", text)
        if same:
            local[same.group(1)] = bindings[same.group(1)]
        elif span:
            local[span.group(1)] = [str(value) for value in range(int(span.group(2)), int(span.group(3)) + 1)]
        elif listed:
            values = []
            index += 1
            while index < len(tokens) and tokens[index].startswith("`") and not re.search(r"[.<{=]", tokens[index]):
                values.append(tokens[index].strip("`"))
                index += 2
            index -= 1
            if not values:
                raise ValueError(f"Empty list in {cell!r}")
            local[listed.group(1)] = values
        bindings.update(local)
        result.append((pattern, local))
    return result


def pairs(rows, bindings, sc):
    """The (event, key) pairs of a Key | Events table."""
    result = []
    for key_cell, events_cell in rows:
        (key, local), = items(key_cell, bindings)
        values = dict(local, sc=[sc])
        for combination in itertools.product(*local.values()):
            bound = dict(values, **{name: [value] for name, value in zip(local, combination)})
            keys = substitute(key, bound)
            if events_cell.startswith("="):
                result.extend((expanded.removeprefix("subtitles."), expanded) for expanded in keys)
                continue
            if len(keys) != 1:
                raise ValueError(f"{key_cell!r} names several keys for a list of events")
            for pattern, own in items(events_cell, bindings):
                result.extend((event, keys[0]) for event in substitute(pattern, dict(bound, **own)))
    return result


def key_tables(text):
    """The rows of every Key | Events table under Data and identifiers."""
    rows = []
    for header, body in spec.tables(spec.section(text, 2, "Data and identifiers")):
        if header == ["Key", "Events"]:
            rows.extend(body)
    return rows


def parse(text, registry):
    data = spec.section(text, 2, "Data and identifiers")
    blocks = spec.section(data, 3, "D1.")
    (header, rows), *_ = spec.tables(blocks)
    if header[:2] != ["Action", "Key"]:
        raise ValueError(f"Unexpected action columns: {header}")
    actions = {spec.code(row[0]): spec.code(row[1]) for row in rows}
    if {action: key.rsplit(".", 1)[1] for action, key in actions.items()} != ACTIONS:
        raise ValueError(f"Unexpected actions: {actions}")
    exceptions = set(SPAN.findall(re.search(r"^Exceptions \(no key\):(.*)$", blocks, re.MULTILINE).group(1)))
    known = set(registry)
    sc = SC.split(".")[1]
    if SC not in known:
        raise ValueError(f"{SC} is not a sound event")
    keys = {}
    for event in registry:
        parts = event.split(".")
        if parts[0] == "block" and len(parts) >= 3 and parts[-1] in actions and event not in exceptions:
            keys[event] = actions[parts[-1]]
    for event, key in pairs(key_tables(text), {}, sc):
        if event not in known:
            raise ValueError(f"{event} is not a sound event")
        if event in keys:
            raise ValueError(f"{event} has two keys: {keys[event]}, {key}")
        keys[event] = key
    constants = {row[0]: row[1] for row in spec.tables(spec.section(text, 2, "Constants and formulas"))[0][1]}
    counts = (len(keys), len(registry) - len(keys), len(set(keys.values())))
    expected = tuple(int(constants[name]) for name in ("Events with a key", "Events without a key", "Distinct keys"))
    if counts != expected:
        raise ValueError(f"{counts} events with a key, without one and distinct keys, the spec says {expected}")
    totals = dict(re.findall(r"(\w+) (\d+)", re.search(r"^Totals per key over the whole registry:(.*)$", blocks, re.MULTILINE).group(1)))
    for action, key in actions.items():
        found = sum(1 for value in keys.values() if value == key)
        if found != int(totals[key.rsplit(".", 1)[1]]):
            raise ValueError(f"{found} events with {key}")
    return {event: keys[event] for event in registry if event in keys}


def load(specs=None):
    registry = json.loads((spec.DATA / "sound_events.json").read_text(encoding="utf-8"))["sound_event"]["entries"]
    return parse(spec.read(SPEC, specs), registry)


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--specs", help="directory of the reviewed specs")
    parser.add_argument("--output", help="file to write instead of the integrated asset")
    arguments = parser.parse_args()
    data = load(arguments.specs)
    file = spec.write(NAME, data, arguments.output)
    print(f"{file}: {len(data)} events")


if __name__ == "__main__":
    main()
