#!/usr/bin/env python3
"""Build the default sounds resource pack.

Usage: python3 util/sounds/generate_sounds.py [MINECLONIA VOXELIBRE] [--output ZIP]

Without paths the pinned repository commits are shallow-fetched into the cache.
"""
import argparse
import hashlib
import io
import json
import os
import pathlib
import re
import subprocess
import urllib.parse
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
MAPPING = pathlib.Path(__file__).resolve().parent / "mapping.json"
LICENSES = pathlib.Path(__file__).resolve().parent / "licenses"
CREDITS = ROOT / "SOUNDS.md"
TRACKS = ROOT / "src/main/resources/assets_defaults/libreblock/lang/en_us.json"
DEFAULT_OUTPUT = ROOT / "build" / "sounds" / "libreblock-sounds-1.zip"
CACHE = pathlib.Path(os.environ.get("XDG_CACHE_HOME", pathlib.Path.home() / ".cache")) / "libreblock" / "sounds"

REPOS = {
    "mineclonia": {
        "url": "https://codeberg.org/mineclonia/mineclonia",
        "raw": "https://codeberg.org/mineclonia/mineclonia/raw/commit/{commit}/{path}",
        "tree": "https://codeberg.org/mineclonia/mineclonia/src/commit/{commit}",
    },
    "VoxeLibre": {
        "url": "https://git.minetest.land/VoxeLibre/VoxeLibre",
        "raw": "https://git.minetest.land/VoxeLibre/VoxeLibre/raw/commit/{commit}/{path}",
        "tree": "https://git.minetest.land/VoxeLibre/VoxeLibre/src/commit/{commit}",
    },
}

LICENSE_PATTERN = re.compile(r"^(?:CC0|CC BY(?:-SA)?(?: \d\.\d)?|MIT|(?:LGPL|GPL)[- ]?\d(?:\.\d)?\+?|WTFPL)$")
LICENSE_URLS = {
    "CC0": "https://creativecommons.org/publicdomain/zero/1.0/",
    "CC BY": "https://creativecommons.org/licenses/by/4.0/",
    "CC BY 3.0": "https://creativecommons.org/licenses/by/3.0/",
    "CC BY 4.0": "https://creativecommons.org/licenses/by/4.0/",
    "CC BY-SA 3.0": "https://creativecommons.org/licenses/by-sa/3.0/",
    "CC BY-SA 4.0": "https://creativecommons.org/licenses/by-sa/4.0/",
    "MIT": "https://opensource.org/license/mit",
    "GPL-3.0": "https://www.gnu.org/licenses/gpl-3.0.html",
    "LGPL 3.0": "https://www.gnu.org/licenses/lgpl-3.0.html",
    "WTFPL": "http://www.wtfpl.net/",
}
LICENSE_FILES = {
    "CC0": "CC0-1.0.txt",
    "CC BY": "CC-BY-4.0.txt",
    "CC BY 3.0": "CC-BY-3.0.txt",
    "CC BY 4.0": "CC-BY-4.0.txt",
    "CC BY-SA 3.0": "CC-BY-SA-3.0.txt",
    "CC BY-SA 4.0": "CC-BY-SA-4.0.txt",
    "MIT": "MIT.txt",
    "GPL-3.0": "GPL-3.0.txt",
    "LGPL 3.0": "LGPL-3.0.txt",
    "WTFPL": "WTFPL.txt",
}

SMALL_WORDS = {"a", "and", "at", "from", "in", "of", "the", "to"}

ZIP_TIMESTAMP = (1980, 1, 1, 0, 0, 0)
ZIP_MODE = 0o100644


def compatible(license):
    return bool(LICENSE_PATTERN.match(license))


def load_mapping(path=MAPPING):
    return json.loads(path.read_text())


def read_file(root, path):
    return (pathlib.Path(root) / path).read_bytes()


def pinned_commits(mapping):
    commits = {}
    for entries in mapping.values():
        for entry in entries:
            commits.setdefault(entry["repo"], set()).add(entry["commit"])
    result = {}
    for repo, values in commits.items():
        if len(values) != 1:
            raise ValueError(f"{repo} has multiple pinned commits: {sorted(values)}")
        result[repo] = next(iter(values))
    return result


def git(*args, cwd):
    subprocess.run(["git", *args], cwd=cwd, check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE)


def fetch(repo, commit, cache=None):
    """Shallow-fetch a pinned commit and return the cached checkout."""
    target = pathlib.Path(CACHE if cache is None else cache) / repo
    target.mkdir(parents=True, exist_ok=True)
    if not (target / ".git").exists():
        git("init", cwd=target)
        git("remote", "add", "origin", REPOS[repo]["url"], cwd=target)
    else:
        actual = subprocess.run(["git", "rev-parse", "HEAD"], cwd=target, stdout=subprocess.PIPE).stdout.decode().strip()
        if actual == commit:
            git("reset", "--hard", "HEAD", cwd=target)
            git("clean", "-fdx", cwd=target)
            return target
    try:
        git("fetch", "--depth", "1", "origin", commit, cwd=target)
    except subprocess.CalledProcessError:
        git("fetch", "origin", commit, cwd=target)
    git("checkout", "--detach", "--force", "FETCH_HEAD", cwd=target)
    git("clean", "-fdx", cwd=target)
    actual = subprocess.run(["git", "rev-parse", "HEAD"], cwd=target, check=True, stdout=subprocess.PIPE).stdout.decode().strip()
    if actual != commit:
        raise ValueError(f"{repo}: expected {commit}, got {actual}")
    return target


def roots(mapping, mineclonia=None, voxelibre=None, cache=None):
    if bool(mineclonia) != bool(voxelibre):
        raise ValueError("Pass both clones or neither")
    if mineclonia:
        return {"mineclonia": pathlib.Path(mineclonia), "VoxeLibre": pathlib.Path(voxelibre)}
    commits = pinned_commits(mapping)
    return {repo: fetch(repo, commits[repo], cache) for repo in REPOS}


def build(mapping, roots):
    files = {}
    events = {}
    for event, entries in sorted(mapping.items()):
        sounds = []
        for entry in entries:
            repo, path, commit = entry["repo"], entry["path"], entry["commit"]
            license = entry["license"]
            if not compatible(license):
                raise ValueError(f"incompatible license for {repo}:{path}: {license}")
            if license not in LICENSE_URLS:
                raise ValueError(f"no license URL for {license}")
            if license not in LICENSE_FILES:
                raise ValueError(f"no license text for {license}")
            data = read_file(roots[repo], path)
            sha = hashlib.sha256(data).hexdigest()
            files[sha] = {
                "author": entry["author"],
                "commit": commit,
                "license": license,
                "path": path,
                "repo": repo,
                "sha256": sha,
                "size": len(data),
                "url": REPOS[repo]["raw"].format(commit=commit, path=urllib.parse.quote(path)),
            }
            sounds.append(sha)
        events[event] = sounds
    return files, events


def overlay(events):
    return {
        event: {
            "replace": True,
            "sounds": [
                {
                    "name": f"libreblock:sounds/{sha}.ogg",
                    "stream": event.startswith("music.") or event.startswith("music_disc."),
                }
                for sha in sounds
            ],
        }
        for event, sounds in events.items()
    }


def track_name(file):
    """`Author - Title` of a music file named `Author-title_words.ogg`."""
    words = file["path"].rsplit("/", 1)[-1].removesuffix(".ogg").split("-", 1)[-1].replace("_", " ").split()
    title = " ".join(word if index and word.lower() in SMALL_WORDS else word[:1].upper() + word[1:] for index, word in enumerate(words))
    return f"{file['author']} - {title}"


def track_names(files, events):
    """The now-playing names of the music files, by their language key `libreblock.<sha256>` (spec sound/music-jukebox rule 13)."""
    return {f"libreblock.{sha}": track_name(files[sha]) for event, sounds in events.items() if event.startswith("music.") for sha in sounds}


def credits(files):
    rows = sorted(files.values(), key=lambda file: (file["repo"], file["path"]))
    licenses = sorted({file["license"] for file in files.values()})
    lines = [
        "# Sounds",
        "",
        "The default sounds replace vanilla sound events with free assets from",
        "[Mineclonia](https://codeberg.org/mineclonia/mineclonia) and",
        "[VoxeLibre](https://git.minetest.land/VoxeLibre/VoxeLibre).",
        "Events without a free replacement keep the vanilla sound.",
        "Generated by `util/sounds/generate_sounds.py`; do not edit manually.",
        "",
        f"{len(rows)} files:",
        "",
        "| File | Author | License | Source |",
        "| --- | --- | --- | --- |",
    ]
    for file in rows:
        repo = REPOS[file["repo"]]
        license = f"[{file['license']}]({LICENSE_URLS[file['license']]})"
        source = f"[{file['repo']}]({repo['tree'].format(commit=file['commit'])}) `{file['commit'][:7]}`"
        lines.append(f"| `{file['path']}` | {file['author']} | {license} | {source} |")
    lines += ["", "## Licenses", "", "Full license texts are in `licenses/`:", ""]
    for license in licenses:
        lines.append(f"- [{license}]({LICENSE_URLS[license]}) (`licenses/{LICENSE_FILES[license]}`)")
    return "\n".join(lines) + "\n"


def dump(data):
    return json.dumps(data, indent=2, sort_keys=True, ensure_ascii=False) + "\n"


def archive_entries(files, events, roots, credits_text=None):
    entries = {
        "assets/minecraft/sounds.json": dump(overlay(events)).encode(),
        "SOUNDS.md": (credits_text or credits(files)).encode(),
    }
    for file in files.values():
        entries[f"assets/libreblock/sounds/{file['sha256']}.ogg"] = read_file(roots[file["repo"]], file["path"])
    for license in sorted({file["license"] for file in files.values()}):
        name = LICENSE_FILES[license]
        entries[f"licenses/{name}"] = (LICENSES / name).read_bytes()
    return entries


def build_zip(files, events, roots, credits_text=None):
    entries = archive_entries(files, events, roots, credits_text)
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as archive:
        for name in sorted(entries):
            info = zipfile.ZipInfo(name, date_time=ZIP_TIMESTAMP)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.create_system = 3
            info.external_attr = ZIP_MODE << 16
            archive.writestr(info, entries[name])
    return buffer.getvalue()


def write(files, events, roots, output=DEFAULT_OUTPUT, credits_path=CREDITS, tracks_path=TRACKS):
    text = credits(files)
    credits_path.write_text(text)
    tracks_path.write_text(dump(track_names(files, events)))
    data = build_zip(files, events, roots, text)
    output = pathlib.Path(output)
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_bytes(data)
    return len(data), hashlib.sha256(data).hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("mineclonia", nargs="?")
    parser.add_argument("voxelibre", nargs="?")
    parser.add_argument("--output", type=pathlib.Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--credits", type=pathlib.Path, default=CREDITS)
    parser.add_argument("--tracks", type=pathlib.Path, default=TRACKS)
    args = parser.parse_args()
    mapping = load_mapping()
    checkout = roots(mapping, args.mineclonia, args.voxelibre)
    files, events = build(mapping, checkout)
    size, sha = write(files, events, checkout, args.output, args.credits, args.tracks)
    print(f"{args.output}: {size} bytes sha256={sha}")


if __name__ == "__main__":
    main()
