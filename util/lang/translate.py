#!/usr/bin/env python3
"""Translate the integrated English text into other locales with opencode agents.

Usage: python3 util/lang/translate.py [--out DIR] [--models M1,M2] [--jobs N] [--chunk N] [--rephrase FILE] [LOCALE...]

Resumable: keys already in DIR/<locale>.json (default ~/.cache/libreblock/lang) are kept. Without locales it translates every locale in locales.json.
--rephrase takes {locale: [keys]} and retranslates those keys with independent wording, away from their current one.
DIR/<locale>.from.json records the English text each value was translated from; bundle.py refuses values translated from an older text.
"""
import argparse
import os
import json
import re
import subprocess
import tempfile
import threading
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
EN = ROOT / "src/main/resources/assets_defaults/minecraft/lang/en_us.json"
LOCALES = json.loads((Path(__file__).parent / "locales.json").read_text())
NAMES = ("block.", "item.", "entity.", "biome.", "effect.", "enchantment.", "attribute.name.", "painting.", "jukebox_song.", "trim_", "color.", "container.")
PLACEHOLDER = re.compile(r"%(?:\d+\$)?[sd]|%%")
FLIP = dict(zip("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.,!?'\"()[]{}<>&_;",
                "ɐqɔpǝɟᵷɥᴉɾʞꞁɯuodbɹsʇnʌʍxʎzⱯᗺƆᗡƎℲ⅁HIՐꞰꞀWNOԀῸᴚSⱵ∩ΛMX⅄Z0ƖᄅƐㄣϛ9ㄥ86˙'¡¿,„)(][}{><⅋‾;"))
lock = threading.Lock()


def placeholders(text):
    return sorted(PLACEHOLDER.findall(text))


def upside_down(text):
    tokens = re.split(f"({PLACEHOLDER.pattern}|\n)", text)
    return "".join(t if PLACEHOLDER.fullmatch(t) or t == "\n" else "".join(FLIP.get(c, c) for c in reversed(t)) for t in reversed(tokens))


def valid(english, translated):
    return isinstance(translated, str) and translated.strip() != "" and placeholders(english) == placeholders(translated) and english.count("\n") == translated.count("\n")


def glossary(chunk, done, en):
    words = " ".join(chunk.values()).lower()
    return {en[k]: done[k] for k in done if k.startswith(NAMES) and len(en[k]) > 2 and en[k].lower() in words}


def agent(model, description, chunk, terms, avoid=None):
    with tempfile.TemporaryDirectory(prefix="libreblock-lang-") as work:
        work = Path(work)
        (work / "chunk.json").write_text(json.dumps(chunk, ensure_ascii=False, indent=1))
        (work / "glossary.json").write_text(json.dumps(terms, ensure_ascii=False, indent=1))
        if avoid:
            (work / "avoid.json").write_text(json.dumps(avoid, ensure_ascii=False, indent=1))
        prompt = (
            f"Translate user-interface text of LibreBlock, a free open-source block-building sandbox game, into {description}.\n"
            "chunk.json in the current directory maps keys to English strings. glossary.json maps English game terms to the translations already chosen for them: use those consistently.\n"
            "Write out.json in the current directory: a JSON object with exactly the same keys, each value translated.\n"
            "Rules: keep placeholders (%s, %1$s, %2$s, %d, %%) exactly and keep every \\n line break; translate naturally and concisely, as an experienced native-speaking game localizer, so text fits buttons and tooltips; "
            "leave a word in English only where speakers of the language normally do; use the key names as context for what each string is.\n"
            + ("These strings need fresh, independent wording: phrase each one in your own words instead of reproducing a translation you may have seen before, keeping the meaning and tone.\n" if avoid is not None else "")
            + ("avoid.json holds wordings to move away from: use different sentence structure and word choices for those keys.\n" if avoid else "")
            + "Work only in this directory and read no other files. Stop only processes you started yourself."
        )
        try:
            subprocess.run(["opencode", "run", "-m", model, "--archived", "--auto"], input=prompt, text=True, cwd=work, capture_output=True, timeout=1800)
            return json.loads((work / "out.json").read_text())
        except (subprocess.TimeoutExpired, OSError, ValueError):
            return {}


def translate(locale, args, en):
    description, name, region = LOCALES[locale]
    path = args.out / f"{locale}.json"
    done = json.loads(path.read_text()) if path.exists() else {}
    sources = json.loads(source_path(path).read_text()) if source_path(path).exists() else {}
    if locale == "en_ud":
        done = {k: upside_down(v) for k, v in en.items()}
        sources = dict(en)
    redo = set(args.rephrase.get(locale, ()))
    old = {k: done.pop(k) for k in redo if k in done}
    for k in redo:
        sources.pop(k, None)
    keys = sorted((k for k in en if k not in done and not k.startswith("language.")), key=lambda k: not k.startswith(NAMES))
    models = args.models
    for attempt in range(4):
        chunks = [keys[i:i + args.chunk] for i in range(0, len(keys), args.chunk)]
        for i, chunk_keys in enumerate(chunks):
            chunk = {k: en[k] for k in chunk_keys}
            avoid = {k: old[k] for k in chunk_keys if k in old} if redo else None
            result = agent(models[(i + attempt) % len(models)], description, chunk, glossary(chunk, done, en), avoid)
            kept = {k: result[k] for k in chunk_keys if k in result and valid(en[k], result[k])}
            done.update(kept)
            sources.update({k: en[k] for k in kept})
            save(path, done, sources, en, locale, name, region)
        keys = [k for k in keys if k not in done]
        if not keys:
            break
    save(path, done, sources, en, locale, name, region)
    with lock:
        print(f"{locale}: {len(en) - len(keys)}/{len(en)}", flush=True)


def source_path(path):
    return path.with_name(f"{path.stem}.from.json")


def save(path, done, sources, en, locale, name, region):
    done.update({"language.code": locale, "language.name": name, "language.region": region})
    path.write_text(json.dumps({k: done[k] for k in en if k in done}, ensure_ascii=False, indent=2) + "\n")
    source_path(path).write_text(json.dumps({k: sources[k] for k in en if k in sources and k in done}, ensure_ascii=False, indent=2) + "\n")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("locales", nargs="*")
    parser.add_argument("--out", type=Path, default=Path(os.environ.get("XDG_CACHE_HOME", Path.home() / ".cache")) / "libreblock/lang")
    parser.add_argument("--models", default="commandcode/deepseek/deepseek-v4.1-flash,opencode-go/deepseek-v4.1-flash")
    parser.add_argument("--jobs", type=int, default=12)
    parser.add_argument("--chunk", type=int, default=600)
    parser.add_argument("--rephrase", type=Path)
    args = parser.parse_args()
    args.models = args.models.split(",")
    args.rephrase = json.loads(args.rephrase.read_text()) if args.rephrase else {}
    args.out.mkdir(parents=True, exist_ok=True)
    en = json.loads(EN.read_text())
    locales = args.locales or list(args.rephrase or LOCALES)
    with ThreadPoolExecutor(args.jobs) as pool:
        for future in [pool.submit(translate, locale, args, en) for locale in locales]:
            future.result()


if __name__ == "__main__":
    main()
