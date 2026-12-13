#!/usr/bin/env python3
"""Copy complete translations from translate.py's output into the client's integrated defaults and list them in pack.mcmeta.
Fails when a value was translated from an older English text than the current one (recorded in DIR/<locale>.from.json).

Usage: python3 util/lang/bundle.py [DIR]  (default ~/.cache/libreblock/lang)
"""
import json
import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "src/main/resources/assets_defaults/minecraft"
LOCALES = json.loads((Path(__file__).parent / "locales.json").read_text())
RTL = {"ar_sa", "fa_ir", "he_il", "yi_de", "zlm_arab"}


def main():
    src = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(os.environ.get("XDG_CACHE_HOME", Path.home() / ".cache")) / "libreblock/lang"
    en = json.loads((OUT / "lang/en_us.json").read_text())
    languages = {"en_us": {"name": "English", "region": "United States", "bidirectional": False}}
    stale = False
    for locale, (_, name, region) in sorted(LOCALES.items()):
        path = src / f"{locale}.json"
        done = json.loads(path.read_text()) if path.exists() else {}
        sources = json.loads((src / f"{locale}.from.json").read_text()) if (src / f"{locale}.from.json").exists() else {}
        if outdated := sorted(k for k, text in sources.items() if k in en and en[k] != text):
            print(f"{locale}: skipped, translated from an older English text: {' '.join(outdated)}")
            stale = True
            continue
        if missing := len(en.keys() - done.keys()):
            print(f"{locale}: skipped, {missing} keys missing")
            continue
        (OUT / f"lang/{locale}.json").write_text(json.dumps({k: done[k] for k in en}, ensure_ascii=False, indent=2) + "\n")
        languages[locale] = {"name": name, "region": region, "bidirectional": locale in RTL}
    if stale:
        sys.exit("pack.mcmeta left unchanged: retranslate the outdated keys with translate.py --rephrase")
    (OUT / "pack.mcmeta").write_text(json.dumps({"language": languages}, ensure_ascii=False, indent=2) + "\n")
    print(f"{len(languages)} languages bundled")


if __name__ == "__main__":
    main()
