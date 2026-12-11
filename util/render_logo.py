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
"""Render doc/img/logo.svg reproducibly into LibreBlock's integrated GUI icon textures: a smooth icon and a pixel-art title icon."""

import argparse
import math
import pathlib
import xml.etree.ElementTree as ET

from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parent.parent
DEFAULT_INPUT = ROOT / "doc" / "img" / "logo.svg"
TITLE_TEXTURES = ROOT / "src" / "main" / "resources" / "assets" / "libreblock" / "textures" / "gui" / "title"
DEFAULT_OUTPUT = TITLE_TEXTURES / "icon.png"
DEFAULT_PIXEL_OUTPUT = TITLE_TEXTURES / "pixel_icon.png"
DEFAULT_SIZE = 256
DEFAULT_PIXEL_SIZE = 17
SUPERSAMPLE = 8


def parse_color(value: str) -> tuple[int, int, int, int]:
    hex_value = value.lstrip("#")
    return (int(hex_value[0:2], 16), int(hex_value[2:4], 16), int(hex_value[4:6], 16), 255)


def render_svg(svg_path: pathlib.Path, size: int = DEFAULT_SIZE, supersample: int = SUPERSAMPLE) -> Image.Image:
    root = ET.parse(svg_path).getroot()
    vb_x, vb_y, vb_w, vb_h = (float(v) for v in root.attrib["viewBox"].split())
    hi = size * supersample
    sx = hi / vb_w
    sy = hi / vb_h
    image = Image.new("RGBA", (hi, hi), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)

    def walk(elem: ET.Element, stroke: str | None = None, stroke_width: float = 0.0) -> None:
        stroke = elem.attrib.get("stroke", stroke)
        if "stroke-width" in elem.attrib:
            stroke_width = float(elem.attrib["stroke-width"])
        tag = elem.tag.split("}")[-1]
        if tag == "polygon":
            points = []
            for pair in elem.attrib["points"].split():
                x, y = (float(v) for v in pair.split(","))
                points.append(((x - vb_x) * sx, (y - vb_y) * sy))
            if "fill" in elem.attrib:
                draw.polygon(points, fill=parse_color(elem.attrib["fill"]))
            if stroke and stroke_width > 0.0:
                color = parse_color(stroke)
                radius = stroke_width * sx / 2.0
                count = len(points)
                for index in range(count):
                    p0 = points[index]
                    p1 = points[(index + 1) % count]
                    dx, dy = p1[0] - p0[0], p1[1] - p0[1]
                    length = math.hypot(dx, dy)
                    if length > 0.0:
                        nx, ny = -dy / length * radius, dx / length * radius
                        draw.polygon(
                            [
                                (p0[0] + nx, p0[1] + ny),
                                (p1[0] + nx, p1[1] + ny),
                                (p1[0] - nx, p1[1] - ny),
                                (p0[0] - nx, p0[1] - ny),
                            ],
                            fill=color,
                        )
                    draw.ellipse((p0[0] - radius, p0[1] - radius, p0[0] + radius, p0[1] + radius), fill=color)
        for child in elem:
            walk(child, stroke, stroke_width)

    walk(root)
    return image.resize((size, size), Image.LANCZOS)


def polygons(svg_path: pathlib.Path) -> list[tuple[list[tuple[float, float]], str | None, str | None]]:
    """Polygons in paint order as (points, fill, stroke)."""
    result = []

    def walk(elem: ET.Element, stroke: str | None = None) -> None:
        stroke = elem.attrib.get("stroke", stroke)
        if elem.tag.split("}")[-1] == "polygon":
            points = [tuple(float(v) for v in pair.split(",")) for pair in elem.attrib["points"].split()]
            result.append((points, elem.attrib.get("fill"), stroke))
        for child in elem:
            walk(child, stroke)

    walk(ET.parse(svg_path).getroot())
    return result


def inside(points: list[tuple[float, float]], x: float, y: float) -> bool:
    result = False
    for index, (x0, y0) in enumerate(points):
        x1, y1 = points[index - 1]
        if (y0 > y) != (y1 > y) and x < x0 + (y - y0) * (x1 - x0) / (y1 - y0):
            result = not result
    return result


def render_pixel_svg(svg_path: pathlib.Path, size: int = DEFAULT_PIXEL_SIZE) -> Image.Image:
    """Pixel art without anti-aliasing: the vertex bounding box maps onto pixel centres 0 to size - 1, faces take the colour of the
    topmost polygon holding the pixel centre and every edge is a 1-pixel line in its stroke colour. Ties round toward the image centre,
    so a mirror-symmetric logo stays symmetric; an isometric logo at size 8n + 1 gets exact 2:1 steps."""
    shapes = polygons(svg_path)
    xs = [x for points, _, _ in shapes for x, _ in points]
    ys = [y for points, _, _ in shapes for _, y in points]
    min_x, min_y = min(xs), min(ys)
    sx = (size - 1) / (max(xs) - min_x)
    sy = (size - 1) / (max(ys) - min_y)
    shapes = [([(round((x - min_x) * sx, 6), round((y - min_y) * sy, 6)) for x, y in points], fill, stroke) for points, fill, stroke in shapes]
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    pixels = image.load()
    for y in range(size):
        for x in range(size):
            for points, fill, _ in shapes:
                if fill and inside(points, x, y):
                    pixels[x, y] = parse_color(fill)
    center = (size - 1) / 2.0

    def snap(value: float) -> int:
        low = math.floor(value + 1.0e-6)
        if abs(value - low - 0.5) > 1.0e-6:
            return round(value)
        return low + 1 if low < center else low

    for points, _, stroke in shapes:
        if not stroke:
            continue
        color = parse_color(stroke)
        for index, (x0, y0) in enumerate(points):
            x1, y1 = points[index - 1]
            steps = round(max(abs(x1 - x0), abs(y1 - y0)))
            for step in range(steps + 1):
                t = step / steps if steps else 0.0
                pixels[snap(x0 + (x1 - x0) * t), snap(y0 + (y1 - y0) * t)] = color
    return image


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=pathlib.Path, default=DEFAULT_INPUT)
    parser.add_argument("--output", type=pathlib.Path)
    parser.add_argument("--size", type=int)
    parser.add_argument("--pixel", action="store_true", help="render the pixel-art title icon instead of the smooth icon")
    args = parser.parse_args()

    if args.pixel:
        image = render_pixel_svg(args.input, args.size or DEFAULT_PIXEL_SIZE)
        args.output = args.output or DEFAULT_PIXEL_OUTPUT
    else:
        image = render_svg(args.input, args.size or DEFAULT_SIZE)
        args.output = args.output or DEFAULT_OUTPUT
    args.output.parent.mkdir(parents=True, exist_ok=True)
    image.save(args.output, format="PNG", optimize=True)


if __name__ == "__main__":
    main()
