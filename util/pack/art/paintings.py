#!/usr/bin/env python3
"""Scale public domain paintings to the game's painting sizes.

The scans come from the open access collections of the Metropolitan Museum of
Art and the Cleveland Museum of Art, which release them under CC0. Every work,
its page and its license are written to util/pack/origins.json.
"""
import hashlib
import io
import json
import os
import pathlib
import urllib.request

from PIL import Image, ImageEnhance, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parents[3]
PAINTINGS = ROOT / "pack" / "assets" / "minecraft" / "textures" / "painting"
ORIGINS = ROOT / "util" / "pack" / "origins.json"
CACHE = pathlib.Path(os.environ.get("XDG_CACHE_HOME", pathlib.Path.home() / ".cache")) / "libreblock" / "pack" / "paintings"
BLOCK = 16
COLORS = 64
FRAME = ((74, 54, 40), (86, 63, 46), (66, 48, 37))
PAGES = {
    "met": "https://www.metmuseum.org/art/collection/search/{}",
    "cma": "https://clevelandart.org/art/{}",
}

# crop is the center and width, as shares of the scan; the height follows from the size in blocks.
WORKS = json.loads((pathlib.Path(__file__).resolve().parent / "paintings.json").read_text())


def fetch(work):
    CACHE.mkdir(parents=True, exist_ok=True)
    path = CACHE / f"{work['sha256'][:16]}.jpg"
    if not path.is_file():
        request = urllib.request.Request(work["image"], headers={"User-Agent": "resource-pack-build"})
        with urllib.request.urlopen(request) as response:
            path.write_bytes(response.read())
    data = path.read_bytes()
    if hashlib.sha256(data).hexdigest() != work["sha256"]:
        path.unlink()
        raise ValueError(f"changed scan: {work['image']}")
    return Image.open(io.BytesIO(data)).convert("RGB")


def frame(image):
    width, height = image.size
    for y in range(height):
        for x in range(width):
            if x in (0, width - 1) or y in (0, height - 1):
                image.putpixel((x, y), FRAME[(x // 3 + y // 3 * 2) % len(FRAME)])


def scale(scan, work):
    width, height = work["blocks"][0] * BLOCK, work["blocks"][1] * BLOCK
    center_x, center_y, share = work["crop"]
    crop_width = scan.width * share
    crop_height = crop_width * (height - 2) / (width - 2)
    left, top = scan.width * center_x - crop_width / 2, scan.height * center_y - crop_height / 2
    box = tuple(round(value) for value in (left, top, left + crop_width, top + crop_height))
    if box[0] < 0 or box[1] < 0 or box[2] > scan.width or box[3] > scan.height:
        raise ValueError(f"crop outside the scan: {box} of {scan.size}")
    art = scan.crop(box).resize((width - 2, height - 2), Image.Resampling.BOX)
    art = art.filter(ImageFilter.UnsharpMask(radius=1, percent=60, threshold=0))
    art = ImageEnhance.Brightness(art).enhance(work.get("brightness", 1))
    art = ImageEnhance.Color(art).enhance(1.1)
    art = art.quantize(COLORS, Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE).convert("RGB")
    result = Image.new("RGB", (width, height))
    result.paste(art, (1, 1))
    frame(result)
    return result


def main():
    origins = json.loads(ORIGINS.read_text()) if ORIGINS.is_file() else {}
    PAINTINGS.mkdir(parents=True, exist_ok=True)
    for name, work in WORKS.items():
        scale(fetch(work), work).save(PAINTINGS / f"{name}.png", optimize=True)
        origins[f"textures/painting/{name}.png"] = {
            "source": work["museum"],
            "title": work["title"],
            "artist": work["artist"],
            "year": work["year"],
            "url": PAGES[work["museum"]].format(work["page"]),
        }
    ORIGINS.write_text(json.dumps(origins, indent=2, sort_keys=True, ensure_ascii=False) + "\n")


if __name__ == "__main__":
    main()
