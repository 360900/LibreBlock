"""Shared by the data generators: reads reviewed specs and writes the integrated data files."""
import json
import os
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
SPECS = pathlib.Path(os.environ.get("LIBREBLOCK_SPECS") or pathlib.Path(os.environ.get("XDG_DATA_HOME") or pathlib.Path.home() / ".local/share") / "libreblock-specs")
DATA = ROOT / "src/main/resources/assets/libreblock/data"
NAMESPACE = "minecraft:"


def read(spec, specs=None):
    """The text of the spec `area/id`."""
    return (pathlib.Path(specs or SPECS) / f"{spec}.md").read_text(encoding="utf-8")


def sections(text, level):
    """The sections of a heading level: heading text -> body, in document order."""
    parts = re.split(rf"^{'#' * level} +(.+)$", text, flags=re.MULTILINE)
    return dict(zip((heading.strip() for heading in parts[1::2]), parts[2::2]))


def section(text, level, start):
    """The body of the only section of a heading level whose heading starts with `start`."""
    found = [body for heading, body in sections(text, level).items() if heading.startswith(start)]
    if len(found) != 1:
        raise ValueError(f"{len(found)} sections start with {start!r}")
    return found[0]


def cells(line):
    return [cell.strip() for cell in line.strip().strip("|").split("|")]


def tables(text):
    """The Markdown tables of a text, each a (header, rows) pair of cell lists."""
    result = []
    lines = text.splitlines()
    index = 0
    while index < len(lines):
        if not lines[index].lstrip().startswith("|"):
            index += 1
            continue
        block = []
        while index < len(lines) and lines[index].lstrip().startswith("|"):
            block.append(cells(lines[index]))
            index += 1
        if len(block) < 2 or any(cell.strip("-: ") for cell in block[1]):
            raise ValueError(f"Not a table: {block[0]}")
        result.append((block[0], block[2:]))
    return result


def code(cell):
    """The only code span of a cell."""
    spans = re.findall(r"`([^`]+)`", cell)
    if len(spans) != 1:
        raise ValueError(f"Expected one code span: {cell!r}")
    return spans[0]


def path(identifier):
    """An identifier without its namespace, which must be `minecraft`."""
    if not identifier.startswith(NAMESPACE):
        raise ValueError(f"Not in the minecraft namespace: {identifier!r}")
    return identifier[len(NAMESPACE):]


def dump(data):
    """Compact JSON with one top-level entry per line."""
    return "{\n" + ",\n".join(f"{json.dumps(key)}:{json.dumps(value, separators=(',', ':'), ensure_ascii=False)}" for key, value in data.items()) + "\n}\n"


def write(name, data, output=None, format=dump):
    file = pathlib.Path(output) if output else DATA / f"{name}.json"
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(format(data), encoding="utf-8")
    return file
