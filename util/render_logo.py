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
"""Render doc/img/logo.svg reproducibly into LibreBlock's integrated GUI icon texture."""

import argparse
import math
import pathlib
import xml.etree.ElementTree as ET

from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parent.parent
DEFAULT_INPUT = ROOT / "doc" / "img" / "logo.svg"
DEFAULT_OUTPUT = ROOT / "src" / "main" / "resources" / "assets" / "libreblock" / "textures" / "gui" / "title" / "icon.png"
DEFAULT_SIZE = 256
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


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=pathlib.Path, default=DEFAULT_INPUT)
    parser.add_argument("--output", type=pathlib.Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--size", type=int, default=DEFAULT_SIZE)
    args = parser.parse_args()

    image = render_svg(args.input, args.size)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    image.save(args.output, format="PNG", optimize=True)


if __name__ == "__main__":
    main()
