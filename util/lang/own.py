#!/usr/bin/env python3
# LibreBlock
# Copyright (C) 2026 LibreBlock contributors
#
# This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# This software is not affiliated with Mojang AB.
"""Check LibreBlock's own texts in one or more languages, without Gradle.

python3 util/lang/own.py CODE...            check; exits with 1 when something is wrong or missing
python3 util/lang/own.py --missing CODE     print what is left to translate, with the English text and where it shows
python3 util/lang/own.py --left [CODE...]   count what is left
python3 util/lang/own.py --upside-down      write en_ud from the English texts

A translation of CODE is made of these files below src/main/resources/assets/libreblock:
  language/CODE.lang            one `libreblock:KEY=TEXT` per line in any order; the `crash.` lines are there already and stay
  texts/splashes/CODE.txt       as many lines as texts/splashes/en_us.txt
  texts/end/CODE.txt            the lines and empty lines of texts/end.txt, PLAYERNAME once
  texts/postcredits/CODE.txt    the lines and empty lines of texts/postcredits.txt
and of src/test/resources/language/same/CODE.txt: one KEY per line whose word is rightly the same as in English.
Texts of the game whose meaning changed (src/test/resources/language/outdated.tsv) are replaced in src/main/resources/assets_defaults/minecraft/lang/CODE.json.

The checks are those of OwnLanguageFilesTest, which also runs this script on each kind of mistake.
"""
import argparse
import json
import re
import sys
from pathlib import Path

OWN = GAME = DATA = Path()
ENGLISH = {"en_us", "en_au", "en_ca", "en_gb", "en_nz"}
# as LanguageUtil and PlaceholderUtil read them
FORMAT = re.compile(r"%([0-9]+\$)?[0-9.]*[df]")
PLACE = re.compile(r"%(?:([0-9]+)\$)?([A-Za-z%]|$)")
PLAYER = "PLAYERNAME"
# what a reader does not see between words, at an end or as an empty line; OwnLanguageFilesTest has the same
SPACE = re.compile("[\t-\r\x1c-\x20\x85\xa0\u1680\u2000-\u200b\u2028\u2029\u202f\u205f\u3000\ufeff]+")
# file of a language, English file, what the lines are
CREATIVE = (
    ("texts/splashes/{}.txt", "texts/splashes/en_us.txt", "yellow lines next to the logo on the title screen, one of them at random; write jokes of your own where the English one does not work"),
    ("texts/end/{}.txt", "texts/end.txt", "poem after the end of the game, scrolls by; PLAYERNAME becomes the player's name"),
    ("texts/postcredits/{}.txt", "texts/postcredits.txt", "last lines after the credits"),
)
# where the game texts in outdated.tsv show
GAME_NOTES = {
    "gui.friends.my_profile_name.narration": "read aloud on the Player Options screen: a button that copies the name of another player, %1$s = the name",
}


def rows(path):
    """All lines of a file; only \\n, \\r and both together end one, as in the program."""
    found = path.read_bytes().decode("utf-8").replace("\r\n", "\n").replace("\r", "\n").split("\n")
    return found if found[-1] else found[:-1]


def lines(path):
    """The lines of a list, without comments."""
    return [line for line in rows(path) if line.strip() and not line.startswith("#")] if path.exists() else []


def split(line):
    key, _, text = line.partition("=")
    return key.removeprefix("libreblock:"), text


def own(code):
    return [split(line) for line in lines(OWN / f"language/{code}.lang") if not line.startswith("libreblock:crash.")]


def notes():
    """Where each English text shows: the heading and the line above it."""
    result, heading, note = {}, "", ""
    for line in rows(OWN / "language/en_us.lang"):
        if line.startswith("## "):
            heading = line[3:]
        elif line.startswith("# "):
            note = line[2:]
        elif "=" in line:
            result[split(line)[0]] = (heading, note)
            note = ""
    return result


def codes():
    return sorted(path.stem for path in GAME.glob("*.json") if path.stem not in ENGLISH)


def places(text):
    """The places of a text and its percent signs, None when the program can not fill them in and shows the bare text."""
    text = FORMAT.sub(lambda match: f"%{match[1] or ''}s", text)
    found, percents, unnumbered = [], 0, 0
    for match in PLACE.finditer(text):
        if match[2] == "%" and not match[1]:
            percents += 1
        elif match[2] == "s" and match[1] != "0":
            found.append(int(match[1]) if match[1] else (unnumbered := unnumbered + 1))
        else:
            return None
    return None if "%" in PLACE.sub("", text) else (sorted(found), percents)


def show(found):
    return "places that do not work" if found is None else " ".join([f"%{index}$s" for index in found[0]] + ["%%"] * found[1]) or "no places"


def escapes(text):
    """Backslashes that stay in the text: \\n alone is an escape."""
    return text.replace("\\n", "").count("\\")


def read(name):
    return rows(OWN / name)


def plain(text):
    """A text to compare with another one: without spaces and line breaks, each place as %1$s."""
    text = text.replace("\\n", "\n")
    if places(text) is not None:
        count = iter(range(1, len(text)))
        text = PLACE.sub(lambda match: "%" if match[2] == "%" else f"%{int(match[1]) if match[1] else next(count)}$s", FORMAT.sub(lambda match: f"%{match[1] or ''}s", text))
    return SPACE.sub("", text)


def padded(text):
    """Empty, or with a space or line break at an end."""
    text = text.replace("\\n", "\n")
    return not plain(text) or bool(SPACE.match(text) or SPACE.match(text[-1]))


def copied(found, english):
    """Whether half of the lines or more are the English ones."""
    texts, copies = [plain(line) for line in found if plain(line)], set(map(plain, english))
    return 2 * sum(line in copies for line in texts) >= max(len(texts), 1)


def outdated(code):
    """The game texts whose English meaning changed and that are still translated with the old one."""
    old = [line.split("\t") for line in lines(DATA / "outdated.tsv")]
    old = [(key, text) for key, language, text in old if language == code]
    if not old:
        return []
    texts = game(code)
    return [key for key, text in old if key not in texts or plain(texts[key]) == plain(text)]


def game(code="en_us"):
    return json.loads((GAME / f"{code}.json").read_text(encoding="utf-8"))


def flip(text):
    from translate import upside_down
    return PLAYER.join(upside_down(part) for part in reversed(text.split(PLAYER)))


def turned(text):
    return "\\n".join(flip(line) for line in reversed(text.split("\\n")))


def upside_down():
    path = OWN / "language/en_ud.lang"
    crash = [line for line in lines(path) if line.startswith("libreblock:crash.")]
    texts = [f"libreblock:{key}=" + turned(text) for key, text in own("en_us") if key not in everywhere()]
    path.write_text("\n".join(texts + [""] + crash) + "\n", encoding="utf-8")
    for target, english, _ in CREATIVE:
        target = OWN / target.format("en_ud")
        target.parent.mkdir(exist_ok=True)
        target.write_text("\n".join(flip(line) for line in read(english)) + "\n", encoding="utf-8")


def everywhere():
    return set(lines(DATA / "same/all.txt"))


def check(code, english):
    """What is wrong, and the keys and files that are missing."""
    texts = own(code)
    brands = re.compile("|".join(lines(DATA / "brands.txt")), re.IGNORECASE)
    same = lines(DATA / f"same/{code}.txt")
    every = [split(line)[0] for line in lines(OWN / f"language/{code}.lang")]
    wrong = [f"{key}: the key is in the file twice" for key in sorted({key for key in every if every.count(key) > 1})]
    for line in lines(OWN / f"language/{code}.lang"):
        if not line.startswith("libreblock:") or "=" not in line:
            wrong.append(f"not a text: {line}")
    for key, text in texts:
        if key not in english:
            wrong.append(f"{key}: LibreBlock has no such text")
            continue
        if padded(text):
            wrong.append(f"{key}: empty, or a space at an end")
        if places(text) != places(english[key]):
            wrong.append(f"{key}: has {show(places(text))}, English has {show(places(english[key]))}")
        if escapes(text) != escapes(english[key]):
            wrong.append(f"{key}: has a backslash that the game shows; a line break is \\n")
        if text.count("\\n") != english[key].count("\\n"):
            wrong.append(f"{key}: has {text.count(chr(92) + 'n')} line breaks, English has {english[key].count(chr(92) + 'n')}")
        if plain(text) == plain(english[key]) and key not in same and key not in everywhere():
            wrong.append(f"{key}: the English text; if that is right, add the key to src/test/resources/language/same/{code}.txt")
        if brands.search(text):
            wrong.append(f"{key}: names a brand")
    texts = dict(texts)
    if code == "en_ud" and any(text != turned(english[key]) for key, text in texts.items() if key in english):
        wrong.append("older than the English texts: run util/lang/own.py --upside-down")
    for key in same:
        if key not in english or key not in texts or plain(texts[key]) != plain(english[key]):
            wrong.append(f"{key}: is in same/{code}.txt, but differs from English or is missing")
    files = []
    for target, source, _ in CREATIVE:
        target = target.format(code)
        if not (OWN / target).exists():
            files.append(target)
            continue
        found, expected = read(target), read(source)
        if target.startswith("texts/splashes"):
            if len(found) != len(expected) or not all(map(plain, found)):
                wrong.append(f"{target}: needs {len(expected)} lines and no empty one")
        elif [not plain(line) for line in found] != [not plain(line) for line in expected]:
            wrong.append(f"{target}: needs the lines and empty lines of {source}")
        if copied(found, expected):
            wrong.append(f"{target}: is English")
        if "\n".join(found).count(PLAYER) != "\n".join(expected).count(PLAYER):
            wrong.append(f"{target}: {PLAYER} must be there as often as in English")
        if brands.search("\n".join(found)):
            wrong.append(f"{target}: names a brand")
    changed = [line.split("\t") for line in lines(DATA / "outdated.tsv")]
    if code in [language for _, language, _ in changed]:
        for key in sorted({key for key, language, _ in changed if language == code} - set(outdated(code))):
            text, source = game(code)[key], game()[key]
            if places(text) != places(source) or not plain(text) or plain(text) == plain(source) or brands.search(text):
                wrong.append(f"{key}: the game text must be translated, with {show(places(source))}")
    missing = [key for key in english if key not in texts and key not in everywhere()]
    return wrong, missing, files


def words(text):
    return len(PLACE.sub(" ", text.replace("\\n", " ")).split())


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("codes", nargs="*", metavar="CODE")
    parser.add_argument("--missing", action="store_true")
    parser.add_argument("--left", action="store_true")
    parser.add_argument("--upside-down", action="store_true")
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2], help=argparse.SUPPRESS)
    args = parser.parse_args()
    global OWN, GAME, DATA
    OWN = args.root / "src/main/resources/assets/libreblock"
    GAME = args.root / "src/main/resources/assets_defaults/minecraft/lang"
    DATA = args.root / "src/test/resources/language"
    known = codes()
    for code in args.codes:
        if code not in known:
            parser.error(f"{code} is not a language that needs its own texts")
    if args.upside_down:
        upside_down()
    elif not args.codes and not args.left:
        parser.error("name a language")
    english, shown = dict(own("en_us")), notes()
    failed = False
    for code in args.codes or (known if args.left else []):
        wrong, missing, files = check(code, english)
        old = outdated(code)
        if args.left:
            creative = [line for target, source, _ in CREATIVE if target.format(code) in files for line in read(source)]
            print(f"{code}\t{len(missing) + len(old)} keys\t{sum(words(english[key]) for key in missing) + sum(words(game()[key]) for key in old)} words\t{len(files)} files\t{sum(map(words, creative))} words")
            continue
        if args.missing:
            heading = None
            for key in missing:
                if shown[key][0] != heading:
                    heading = shown[key][0]
                    print(f"\n## {heading}")
                print(f"# {shown[key][1]}\nlibreblock:{key}={english[key]}")
            if old:
                print(f"\n## {(GAME / code).relative_to(args.root)}.json, a text of the game: replace the translation, the English text has a new meaning")
            for key in old:
                print(f"# {GAME_NOTES[key]}\n\"{key}\": \"{game()[key]}\"")
            for target, source, note in CREATIVE:
                if target.format(code) in files:
                    print(f"\n## {target.format(code)}: {note}\n" + "\n".join(read(source)))
            continue
        for message in wrong:
            print(f"{code}: {message}")
        for key in old:
            print(f"{code}: {key}: the game text still has its old meaning, now it is \"{game()[key]}\"")
        if missing or files:
            print(f"{code}: missing {len(missing)} keys and {len(files)} files: {' '.join(missing + files)}")
        if not wrong and not missing and not files and not old:
            print(f"{code}: complete")
        failed = failed or bool(wrong or missing or files or old)
    sys.exit(failed)


if __name__ == "__main__":
    main()
