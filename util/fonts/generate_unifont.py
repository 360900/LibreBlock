#!/usr/bin/env python3
"""Generate LibreBlock's integrated GNU Unifont fallback.

Unifont ships the BMP and upper planes as precompiled unihex files, the native
1 bpp 16px strike the client's unihex provider reads. Both are packed into one
deterministic zip, and what the Japanese version draws differently into another.
"""

import argparse
import hashlib
import io
import json
import re
import tarfile
import tempfile
import urllib.request
import zipfile
from pathlib import Path

VERSION = "18.0.02"
ARCHIVE = f"unifont-{VERSION}.tar.gz"
URL = f"https://ftp.gnu.org/gnu/unifont/unifont-{VERSION}/{ARCHIVE}"
SHA256 = "a36f000d6f465880a285c0b9aa45bcbed66fb9a217e9d593efc81e8b7066f8c7"

HEX_FILES = {
    "unifont.hex": f"unifont-{VERSION}/font/precompiled/unifont-{VERSION}.hex",
    "unifont_upper.hex": f"unifont-{VERSION}/font/precompiled/unifont_upper-{VERSION}.hex",
}
JAPANESE = f"unifont-{VERSION}/font/precompiled/unifont_jp-{VERSION}.hex"
LICENSE = f"unifont-{VERSION}/OFL-1.1.txt"

LINE = re.compile(r"^([0-9A-Fa-f]{4,6}):((?:[0-9A-Fa-f]{2}){16,32})$")
ZIP_TIMESTAMP = (1980, 1, 1, 0, 0, 0)
ZIP_MODE = 0o100644

ROOT = Path(__file__).resolve().parents[2]
FONT_OUTPUT = ROOT / "src/main/resources/assets_defaults/minecraft/font"
INCLUDE_OUTPUT = FONT_OUTPUT / "include"


def validate(name: str, data: bytes) -> None:
    lines = data.decode("ascii").splitlines()
    assert lines, name
    seen: set[int] = set()
    for line in lines:
        match = LINE.match(line)
        assert match, (name, line)
        code = int(match.group(1), 16)
        # The upper planes file opens with a duplicate (blank) U+0020.
        assert code <= 0xFFFF if name == "unifont.hex" else code > 0xFFFF or code == 0x20, (name, hex(code))
        assert code not in seen, (name, hex(code))
        seen.add(code)


def fetch(cache: Path) -> Path:
    if cache.exists():
        if hashlib.sha256(cache.read_bytes()).hexdigest() == SHA256:
            return cache
        cache.unlink()
    cache.parent.mkdir(parents=True, exist_ok=True)
    with urllib.request.urlopen(URL) as response, cache.open("wb") as target:
        target.write(response.read())
    digest = hashlib.sha256(cache.read_bytes()).hexdigest()
    assert digest == SHA256, f"sha256 mismatch: {digest}"
    return cache


def extract(archive: Path) -> tuple[dict[str, bytes], bytes, bytes]:
    with tarfile.open(archive, "r:gz") as source:
        files = {name: source.extractfile(path).read() for name, path in HEX_FILES.items()}
        japanese = source.extractfile(JAPANESE).read()
        license_text = source.extractfile(LICENSE).read()
    return files, japanese, license_text


def variants(japanese: bytes, files: dict[str, bytes]) -> bytes:
    """The glyphs of the Japanese version that are not in the other files"""
    known = {line for data in files.values() for line in data.splitlines()}
    lines = [line for line in japanese.splitlines(keepends=True) if line.rstrip() not in known]
    assert lines and all(LINE.match(line.decode("ascii").rstrip()) for line in lines)
    return b"".join(lines)


def build_zip(files: dict[str, bytes]) -> bytes:
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as archive:
        for name in sorted(files):
            info = zipfile.ZipInfo(name, date_time=ZIP_TIMESTAMP)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.create_system = 3
            info.external_attr = ZIP_MODE << 16
            archive.writestr(info, files[name])
    return buffer.getvalue()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--archive", type=Path, help="use an already downloaded release archive")
    parser.add_argument("--cache", type=Path, default=Path(tempfile.gettempdir()) / "libreblock-fonts")
    args = parser.parse_args()

    archive = args.archive or fetch(args.cache / ARCHIVE)
    if args.archive:
        digest = hashlib.sha256(archive.read_bytes()).hexdigest()
        assert digest == SHA256, f"sha256 mismatch: {digest}"

    files, japanese, license_text = extract(archive)
    for name, data in files.items():
        validate(name, data)

    FONT_OUTPUT.mkdir(parents=True, exist_ok=True)
    INCLUDE_OUTPUT.mkdir(parents=True, exist_ok=True)
    (FONT_OUTPUT / "unifont.zip").write_bytes(build_zip(files))
    (FONT_OUTPUT / "unifont_jp.zip").write_bytes(build_zip({"unifont_jp.hex": variants(japanese, files)}))
    (FONT_OUTPUT / "Unifont-LICENSE.txt").unlink(missing_ok=True)
    (FONT_OUTPUT / "unifont-license.txt").write_bytes(license_text)

    # UnihexFontType measures the ink of every glyph, so no size_override is needed.
    provider = {"providers": [
        {"type": "unihex", "hex_file": "minecraft:font/unifont_jp.zip", "filter": {"jp": True}},
        {"type": "unihex", "hex_file": "minecraft:font/unifont.zip"},
    ]}
    (INCLUDE_OUTPUT / "unifont.json").write_text(json.dumps(provider, ensure_ascii=True, indent=2) + "\n")

    glyphs = sum(len(data.splitlines()) for data in files.values())
    print(f"{glyphs} glyphs packed into {FONT_OUTPUT / 'unifont.zip'}")


if __name__ == "__main__":
    main()
