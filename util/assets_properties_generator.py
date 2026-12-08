#  LibreBlock
#  Copyright (C) 2020-2023 Moritz Zwerger
#
#  This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
#  This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
#  You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
#  This software is not affiliated with Mojang AB, the original developer of Minecraft.
#
"""Adds a release to assets_properties.json: assets_properties_generator.py VERSION"""
import json
import pathlib
import subprocess
import sys
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
PROPERTIES = ROOT / "src/main/resources/assets/libreblock/mapping/assets_properties.json"
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"


def get(url):
    with urllib.request.urlopen(url) as response:
        return json.load(response)


def main(name):
    version = get(next(v["url"] for v in get(MANIFEST)["versions"] if v["id"] == name))
    client = version["downloads"]["client"]["sha1"]
    out = subprocess.run(["./gradlew", "-q", "assetsProperties", f"--args={client}"], cwd=ROOT, capture_output=True, text=True, check=True).stdout
    jar_hash, tar_bytes = out.strip().rsplit("\n", 1)[-1].split(":")
    properties = json.loads(PROPERTIES.read_text())
    properties[name] = {
        "index_version": version["assetIndex"]["id"],
        "index_hash": version["assetIndex"]["sha1"],
        "client_jar_hash": client,
        "jar_assets_hash": jar_hash,
        "jar_assets_tar_bytes": int(tar_bytes),
    }
    PROPERTIES.write_text(json.dumps(properties, separators=(",", ":")))


if __name__ == "__main__":
    main(sys.argv[1])
