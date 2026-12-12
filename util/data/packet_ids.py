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
"""Build the packet id table from the specs protocol/packet-changes, protocol/packets-login-configuration, protocol/packets-play-clientbound and protocol/packets-play-serverbound.

Usage: python3 util/data/packet_ids.py [--specs DIR] [--output JSON]

Writes {state: {direction: [packet, ...]}}: each list is in packet id order, every name is in the minecraft namespace and
written without it. packet-changes gives every state and direction; the per-state specs must agree with it.
"""
import argparse
import re

import spec

SPEC = "protocol/packet-changes"
CONFIGURATION = "protocol/packets-login-configuration"
PLAY_CLIENTBOUND = "protocol/packets-play-clientbound"
PLAY_SERVERBOUND = "protocol/packets-play-serverbound"
SPECS = (SPEC, CONFIGURATION, PLAY_CLIENTBOUND, PLAY_SERVERBOUND)
NAME = "packet_ids"
STATES = ("handshake", "status", "login", "configuration", "play")
DIRECTIONS = ("clientbound", "serverbound")
# A paragraph of the id tables: `Login, clientbound:`, `Play, serverbound.`, `Status:`.
LABEL = re.compile(r"^(Handshake|Status|Login|Configuration|Play)(?:,? (clientbound|serverbound))?[:.]", re.MULTILINE)
LISTED = re.compile(r"\b(\d+) (minecraft:[a-z0-9_/]+)")


def ordered(pairs, what):
    """Packet names in id order from (id, identifier) pairs, which must cover 0..n-1 once each."""
    ids = [int(id) for id, _ in pairs]
    if len(set(ids)) != len(ids):
        raise ValueError(f"{what}: repeated id")
    if sorted(ids) != list(range(len(ids))):
        raise ValueError(f"{what}: ids are not 0..{len(ids) - 1}")
    names = [spec.path(name) for _, name in sorted(pairs, key=lambda pair: int(pair[0]))]
    if len(set(names)) != len(names):
        raise ValueError(f"{what}: repeated packet")
    return names


def listed(text, what):
    """Packets listed in prose as `id minecraft:name`."""
    return ordered(LISTED.findall(text), what)


def table(text, what):
    """Packets of the only id table of a text."""
    (header, rows), = spec.tables(text)
    if header[:2] != ["id", "packet"]:
        raise ValueError(f"{what}: unexpected columns {header}")
    return ordered([(row[0], row[1].split()[0]) for row in rows], what)


def paragraphs(text):
    """The labelled paragraphs of an id table section that list packets: (state, direction or None) -> body."""
    parts = LABEL.split(text)
    result = {}
    for state, direction, body in zip(parts[1::3], parts[2::3], parts[3::3]):
        if not LISTED.search(body) and not spec.tables(body):
            continue  # the status legend
        key = (state.lower(), direction)
        if key in result:
            raise ValueError(f"Repeated paragraph {key}")
        result[key] = body
    return result


def changes(text):
    """Every state and direction from protocol/packet-changes."""
    found = paragraphs(spec.section(spec.section(text, 2, "Behavior"), 3, "Id tables"))
    status = found.pop(("status", None)).split(";")
    if len(status) != 2 or not status[0].strip().startswith("clientbound") or not status[1].strip().startswith("serverbound"):
        raise ValueError("Status: expected clientbound; serverbound")
    result = {"handshake": {"serverbound": listed(found.pop(("handshake", "serverbound")), "handshake serverbound")}, "status": dict(zip(DIRECTIONS, (listed(it, f"status {direction}") for it, direction in zip(status, DIRECTIONS))))}
    for state in STATES[2:]:
        result[state] = {}
        for direction in DIRECTIONS:
            body = found.pop((state, direction))
            what = f"{state} {direction}"
            result[state][direction] = table(body, what) if spec.tables(body) else listed(body, what)
    if found:
        raise ValueError(f"Unexpected paragraphs {list(found)}")
    return result


def configuration(text):
    found = paragraphs(spec.section(spec.section(text, 2, "Behavior"), 3, "Id tables"))
    return {direction: table(found[("configuration", direction)], f"configuration {direction}") for direction in DIRECTIONS}


def play_clientbound(text):
    return table(spec.section(spec.section(text, 2, "Behavior"), 3, "Id table"), "play clientbound")


def play_serverbound(text):
    return listed(spec.section(spec.section(text, 2, "Behavior"), 3, "Id list"), "play serverbound")


def agree(what, ours, theirs):
    if ours != theirs:
        first = next((index for index, (a, b) in enumerate(zip(ours, theirs)) if a != b), min(len(ours), len(theirs)))
        raise ValueError(f"{what}: packet-changes and the state's spec differ at id {first}")


def parse(changes_text, configuration_text, clientbound_text, serverbound_text):
    result = changes(changes_text)
    for direction, names in configuration(configuration_text).items():
        agree(f"configuration {direction}", result["configuration"][direction], names)
    agree("play clientbound", result["play"]["clientbound"], play_clientbound(clientbound_text))
    agree("play serverbound", result["play"]["serverbound"], play_serverbound(serverbound_text))
    return result


def load(specs=None):
    return parse(*(spec.read(it, specs) for it in SPECS))


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--specs", help="directory of the reviewed specs")
    parser.add_argument("--output", help="file to write instead of the integrated asset")
    arguments = parser.parse_args()
    data = load(arguments.specs)
    file = spec.write(NAME, data, arguments.output)
    print(f"{file}: " + ", ".join(f"{state} {direction} {len(names)}" for state, directions in data.items() for direction, names in directions.items()))


if __name__ == "__main__":
    main()
