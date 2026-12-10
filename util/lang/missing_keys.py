#!/usr/bin/env python3
"""Compare the integrated English language file with a vanilla en_us.json."""

import json
import sys
from pathlib import Path

OURS = Path(__file__).resolve().parents[2] / "src/main/resources/assets_defaults/minecraft/lang/en_us.json"


def keys(path):
    return set(json.loads(Path(path).read_text(encoding="utf-8")))


def main():
    if len(sys.argv) != 2:
        print(f"usage: {sys.argv[0]} <vanilla en_us.json>", file=sys.stderr)
        return 2

    ours = keys(OURS)
    vanilla = keys(sys.argv[1])

    print("missing from ours:")
    print("\n".join(sorted(vanilla - ours)))
    print("no longer in vanilla:")
    print("\n".join(sorted(ours - vanilla)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
