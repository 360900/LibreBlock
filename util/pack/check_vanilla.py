#!/usr/bin/env python3
#  LibreBlock
#  Copyright (C) 2020-2026 Moritz Zwerger
#
#  This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
#  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
#  You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
#  This software is not affiliated with Mojang AB, the original developer of Minecraft.
#
"""List default pack files for review against the game's assets.

Usage: python3 util/pack/check_vanilla.py CLIENT_JAR PACK_ZIP [--threshold 0.2] [--tolerance 0]

Prints `identical PACK_PATH GAME_PATH` for matching bytes or identical visible
PNG images at any path. `pixels PACK_PATH RATIO` reports same-path PNGs with at
least THRESHOLD matching visible pixels after scaling. `palette PACK_PATH`
flags otherwise unmatched same-path PNGs with a consistent recoloring for
review, not as proof of copying. Exits 1 on any finding.
"""
import argparse
import hashlib
import io
import sys
import zipfile

from PIL import Image


def files(archive):
    return {info.filename: archive.read(info) for info in archive.infolist() if not info.is_dir() and not info.filename.endswith(".class")}


def first_frame(image):
    if image.height > image.width and image.height % image.width == 0:
        return image.crop((0, 0, image.width, image.width))
    return image


def rgba(data):
    with Image.open(io.BytesIO(data)) as image:
        return image.convert("RGBA")


def _palette_swap(pack, game):
    """Check aligned RGBA bytes for a mapping from game RGB to pack RGB."""
    colors = {}
    visible = 0
    for index in range(0, len(game), 4):
        if game[index + 3] != pack[index + 3]:
            return False
        if not game[index + 3]:
            continue
        source, target = game[index:index + 3], pack[index:index + 3]
        if colors.setdefault(source, target) != target:
            return False
        visible += 1
    if not 1 < len(colors) < visible:
        return False
    first = next(iter(colors.values()))
    return any(color != first for color in colors.values())


def _compare_pngs(pack, game, tolerance, threshold=None):
    pack, game = rgba(pack), rgba(game)
    same_size = pack.size == game.size
    if not same_size:
        if pack.width * game.height != pack.height * game.width:
            pack, game = first_frame(pack), first_frame(game)
        pack = pack.resize(game.size, Image.Resampling.NEAREST)
    pack, game = pack.tobytes(), game.tobytes()
    visible = same = 0
    for index in range(0, len(game), 4):
        a, b = pack[index:index + 4], game[index:index + 4]
        if not a[3] and not b[3]:
            continue
        visible += 1
        if a[3] and b[3] and all(abs(x - y) <= tolerance for x, y in zip(a, b)):
            same += 1
    ratio = same / visible if visible else 0.0
    palette = same_size and threshold is not None and ratio < threshold and _palette_swap(pack, game)
    return ratio, palette


def overlap(pack, game, tolerance=0):
    return _compare_pngs(pack, game, tolerance)[0]


def fingerprints(name, data):
    yield hashlib.sha256(data).digest()
    if not name.endswith(".png"):
        return
    try:
        image = rgba(data)
    except (OSError, ValueError):
        return
    alpha = image.getchannel("A")
    if not alpha.getbbox():
        return
    image.paste((0, 0, 0, 0), mask=alpha.point(lambda a: 0 if a else 255))
    yield image.size, hashlib.sha256(image.tobytes()).digest()


def audit(game, pack, threshold=0.2, tolerance=0):
    hashes = {}
    for name, data in sorted(game.items()):
        for key in fingerprints(name, data):
            hashes.setdefault(key, name)
    identical, pixels, palettes = [], [], []
    for name, data in sorted(pack.items()):
        match = next((hashes[key] for key in fingerprints(name, data) if key in hashes), None)
        if match is not None:
            identical.append((name, match))
        elif name.endswith(".png") and name in game:
            try:
                ratio, palette = _compare_pngs(data, game[name], tolerance, threshold)
            except (OSError, ValueError):
                continue
            if ratio >= threshold:
                pixels.append((name, ratio))
            elif palette:
                palettes.append(name)
    return identical, pixels, palettes


def check(game, pack, threshold=0.2, tolerance=0):
    identical, pixels, _ = audit(game, pack, threshold, tolerance)
    return identical, pixels


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("client_jar")
    parser.add_argument("pack_zip")
    parser.add_argument("--threshold", type=float, default=0.2)
    parser.add_argument("--tolerance", type=int, default=0)
    args = parser.parse_args(argv)
    with zipfile.ZipFile(args.client_jar) as jar, zipfile.ZipFile(args.pack_zip) as zipped:
        identical, pixels, palettes = audit(files(jar), files(zipped), args.threshold, args.tolerance)
    for name, match in identical:
        print(f"identical {name} {match}")
    for name, ratio in pixels:
        print(f"pixels {name} {ratio:.3f}")
    for name in palettes:
        print(f"palette {name}")
    return 1 if identical or pixels or palettes else 0


if __name__ == "__main__":
    sys.exit(main())
