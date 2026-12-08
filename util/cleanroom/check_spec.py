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

import argparse
import re
import sys
from pathlib import Path
from typing import Dict, List, Optional, Sequence, Set, Tuple

AREAS = {
    "protocol", "physics", "world", "worldgen", "block", "item", "entity",
    "ai", "combat", "inventory", "crafting", "redstone", "fluid", "light",
    "sound", "rendering", "ui", "data", "command", "other",
}
SOURCES = ("test", "decompiled")
STATUSES = ("draft", "approved", "implemented")
KEYS = (
    "id", "title", "area", "source", "game-version", "status", "author",
    "reviewer", "evidence", "implemented-in",
)
HEADINGS = (
    "## Summary", "## Behavior", "## Constants and formulas",
    "## Data and identifiers", "## Edge cases", "## Test vectors",
    "## Open questions",
)

Finding = Tuple[int, str, str]

ID_RE = re.compile(r"^[a-z0-9-]+/[a-z0-9-]+$")
EVIDENCE_RE = re.compile(r"^[A-Z][A-Za-z0-9]*#[a-z][A-Za-z0-9]*$")
HEX_RE = re.compile(r"^[0-9a-fA-F]{7,40}$")
SEPARATOR_RE = re.compile(r"\|?\s*:?-{3,}:?\s*(?:\|\s*:?-{3,}:?\s*)*\|?")
URL_RE = re.compile(r"https?://\S+")
NS_RE = re.compile(r"[a-z0-9_.-]+:[a-z0-9_./-]+")
CODE_PATTERNS = (
    re.compile(r"\w+\.\w+\("),
    re.compile(r"\b(?:return|if|while|for|switch)\s*\("),
    re.compile(r"\bnew\s+[A-Z]\w*"),
    re.compile(r"==|!=|&&|\|\||->|=>|\+\+|\+=|-=|\*=|/="),
)
JAVA_PATTERNS = (
    re.compile(r"\b\w+\.(?:java|kt|class)\b"),
    re.compile(r"\bnet\.minecraft\b"),
    re.compile(r"\bcom\.mojang\b"),
)
ID_PATTERNS = (
    (re.compile(r"\b[a-z]+[A-Z][A-Za-z0-9]*\b"), "camel"),
    (re.compile(r"\b[A-Z][a-z0-9]+[A-Z][A-Za-z0-9]*\b"), "pascal"),
    (re.compile(r"\b[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+\b"), "upper"),
    (re.compile(r"\b[a-z]+(?:_[a-z0-9]+)+\b"), "snake"),
)


def unquote(value: str) -> str:
    if len(value) >= 2 and value[0] == value[-1] and value[0] in "'\"":
        return value[1:-1]
    return value


def blank(match: re.Match) -> str:
    return " " * len(match.group(0))


def strip_html_comments(text: str) -> str:
    out: List[str] = []
    pos = 0
    while True:
        start = text.find("<!--", pos)
        if start < 0:
            out.append(text[pos:])
            break
        out.append(text[pos:start])
        end = text.find("-->", start + 4)
        if end < 0:
            out.append(re.sub(r"[^\n]", " ", text[start:]))
            break
        out.append(re.sub(r"[^\n]", " ", text[start:end + 3]))
        pos = end + 3
    return "".join(out)


def sanitize(line: str) -> str:
    return NS_RE.sub(blank, URL_RE.sub(blank, line))


def parse_front_matter(lines: Sequence[str]) -> Tuple[Dict[str, Tuple[object, int]], List[Finding]]:
    fields: Dict[str, Tuple[object, int]] = {}
    findings: List[Finding] = []
    pending: Optional[str] = None
    for line, source in enumerate(lines, start=2):
        text = source.strip()
        if not text or text.startswith("#"):
            continue
        if text.startswith("- "):
            if pending is None:
                findings.append((line, "error", "list item without a key"))
                continue
            value = fields[pending][0]
            if not isinstance(value, list):
                value = []
                fields[pending] = (value, fields[pending][1])
            value.append(unquote(text[2:].strip()))
            continue
        match = re.match(r"^\s*([A-Za-z0-9_-]+):\s*(.*?)\s*$", source)
        if not match:
            findings.append((line, "error", "invalid front matter line"))
            continue
        key, raw = match.group(1), match.group(2)
        if key in fields:
            findings.append((line, "error", "duplicate key: " + key))
        if not raw:
            fields[key] = ([], line)
            pending = key
        elif raw.startswith("["):
            pending = None
            if not raw.endswith("]"):
                findings.append((line, "error", "unterminated list: " + key))
                raw += "]"
            items = [unquote(item.strip()) for item in raw[1:-1].split(",") if item.strip()]
            fields[key] = (items, line)
        else:
            pending = None
            fields[key] = (unquote(raw), line)
    return fields, findings


def has_text(lines: Sequence[str]) -> bool:
    def separator(text: str) -> bool:
        return "|" in text and bool(SEPARATOR_RE.fullmatch(text))

    for index, line in enumerate(lines):
        text = line.strip()
        if not text or separator(text):
            continue
        if "|" in text:
            following = next((item.strip() for item in lines[index + 1:] if item.strip()), "")
            if following and separator(following):
                continue
        return True
    return False


def check_front_matter(lines: Sequence[str], public: bool) -> Tuple[List[Finding], Optional[int], str]:
    if not lines or lines[0].strip() != "---":
        return [(1, "error", "file must start with --- front matter")], None, ""
    end = next((index for index in range(1, len(lines)) if lines[index].strip() == "---"), None)
    if end is None:
        return [(1, "error", "front matter must end with ---")], None, ""

    fields, findings = parse_front_matter(lines[1:end])
    for key, (_, line) in fields.items():
        if key not in KEYS:
            findings.append((line, "error", "unknown key: " + key))
    for key in KEYS:
        if key not in fields:
            findings.append((1, "error", "missing key: " + key))

    def line_of(key: str) -> int:
        return fields[key][1] if key in fields else 1

    def scalar(key: str) -> str:
        if key not in fields:
            return ""
        value, line = fields[key]
        if isinstance(value, list):
            findings.append((line, "error", key + " must be a scalar"))
            return ""
        return value

    def items(key: str) -> List[str]:
        if key not in fields:
            return []
        value, _ = fields[key]
        if isinstance(value, list):
            return [item for item in value if item.strip()]
        return [value] if value.strip() else []

    area = scalar("area") if "area" in fields else ""
    if "area" in fields and area not in AREAS:
        findings.append((line_of("area"), "error", "invalid area: " + (area or "(empty)")))

    if "id" in fields:
        spec_id = scalar("id")
        if not ID_RE.fullmatch(spec_id):
            findings.append((line_of("id"), "error", "id must look like area/short-name"))
        elif spec_id.split("/")[0] != area:
            findings.append((line_of("id"), "error", "id prefix must match area"))

    source = scalar("source") if "source" in fields else ""
    if "source" in fields and source not in SOURCES:
        findings.append((line_of("source"), "error", "source must be test or decompiled"))

    status = scalar("status") if "status" in fields else ""
    if "status" in fields and status not in STATUSES:
        findings.append((line_of("status"), "error", "status must be draft, approved or implemented"))

    for key in ("title", "author", "game-version"):
        if key in fields and not scalar(key).strip():
            findings.append((line_of(key), "error", key + " is required"))

    if status in ("approved", "implemented"):
        reviewer = scalar("reviewer") if "reviewer" in fields else ""
        if not reviewer.strip():
            findings.append((line_of("reviewer"), "error", "reviewer is required for approved and implemented specs"))

    if status == "implemented" and "implemented-in" in fields:
        commits = items("implemented-in")
        if not commits:
            findings.append((line_of("implemented-in"), "error", "implemented-in is required for implemented specs"))
        for commit in commits:
            if not HEX_RE.fullmatch(commit):
                findings.append((line_of("implemented-in"), "error", "implemented-in needs hex commits of 7-40 chars: " + commit))

    evidence = items("evidence")
    if source == "test" and "evidence" in fields:
        if not evidence:
            findings.append((line_of("evidence"), "error", "evidence is required for test specs"))
        for item in evidence:
            if not EVIDENCE_RE.fullmatch(item):
                findings.append((line_of("evidence"), "error", "evidence must be ClassName#method: " + item))
        parity = Path("src/parity-test")
        if parity.is_dir():
            names = {path.name for path in parity.rglob("*.kt")}
            for item in evidence:
                if EVIDENCE_RE.fullmatch(item):
                    name = item.split("#")[0] + ".kt"
                    if name not in names:
                        findings.append((line_of("evidence"), "error", "evidence class not found under src/parity-test: " + item.split("#")[0]))
    elif source == "decompiled" and evidence:
        findings.append((line_of("evidence"), "error", "decompiled specs must not have evidence"))

    if public and "source" in fields and source != "test":
        findings.append((line_of("source"), "error", "public specs must use source: test"))
    return findings, end, status


def check_body(lines: Sequence[str], end: int, status: str, symbols: Set[str]) -> List[Finding]:
    findings: List[Finding] = []
    visible = strip_html_comments("\n".join(lines)).split("\n")
    clean = [sanitize(line) for line in visible]

    heads: List[Tuple[int, str]] = []
    for index in range(end + 1, len(visible)):
        text = visible[index].strip()
        if text.startswith("##") and not text.startswith("###"):
            heads.append((index + 1, text))
    for index in range(max(len(heads), len(HEADINGS))):
        if index >= len(heads):
            findings.append((end + 2, "error", "missing heading: " + HEADINGS[index]))
        elif index >= len(HEADINGS):
            findings.append((heads[index][0], "error", "unexpected heading: " + heads[index][1]))
        elif heads[index][1] != HEADINGS[index]:
            findings.append((heads[index][0], "error", 'expected heading "' + HEADINGS[index] + '", found "' + heads[index][1] + '"'))

    if status != "draft":
        for index, (line, name) in enumerate(heads):
            if name not in ("## Summary", "## Behavior", "## Test vectors"):
                continue
            stop = len(visible)
            if index + 1 < len(heads):
                stop = heads[index + 1][0] - 1
            if not has_text(visible[line:stop]):
                findings.append((line, "error", name[3:] + " must contain text"))

    for index in range(end + 1, len(clean)):
        line = index + 1
        text = clean[index].rstrip()
        if "```" in text or "~~~" in text:
            findings.append((line, "error", "fenced code blocks are not allowed; use prose"))
        code = [match.group(0) for pattern in CODE_PATTERNS for match in pattern.finditer(text)]
        if text.strip() in ("{", "}") or text.endswith(";"):
            code.append(text.strip()[-1])
        if code:
            findings.append((line, "error", f"code-like syntax {', '.join(code)}; use words or math symbols such as ≠, →, ×"))
        for match in (match for pattern in JAVA_PATTERNS for match in pattern.finditer(text)):
            findings.append((line, "error", f"{match.group(0)} references the game's code; describe behavior instead"))
        seen: Set[str] = set()
        for pattern, kind in ID_PATTERNS:
            for token in (match.group(0) for match in pattern.finditer(text)):
                if token in seen:
                    continue
                seen.add(token)
                if token in symbols:
                    findings.append((line, "error", f"{token} is a name from the game's code"))
                elif kind != "snake":
                    findings.append((line, "warning", f"{token} looks like a code identifier; describe it in words unless it is a data or wire format key"))
    return findings


def check_file(path: Path, public: bool, symbols: Set[str]) -> List[Finding]:
    try:
        lines = path.read_text(encoding="utf-8").splitlines()
    except OSError:
        return [(1, "error", "cannot read file")]
    findings, end, status = check_front_matter(lines, public)
    if end is not None:
        findings.extend(check_body(lines, end, status, symbols))
    return findings


def collect_markdown(paths: Sequence[str]) -> List[Path]:
    files: List[Path] = []
    for raw in paths:
        path = Path(raw)
        if path.is_dir():
            found = (item for item in path.rglob("*.md") if item.name != "TEMPLATE.md")
            files.extend(sorted(found, key=lambda item: str(item)))
        elif path.name != "TEMPLATE.md":
            files.append(path)
    return files


def load_symbols(files: Sequence[str]) -> Set[str]:
    names: Set[str] = set()
    for raw in files:
        try:
            text = Path(raw).read_text(encoding="utf-8")
        except OSError:
            sys.stderr.write("cannot read symbols file: " + raw + "\n")
            continue
        for line in text.splitlines():
            item = line.strip()
            if item and not item.startswith("#"):
                names.add(item)
    return names


def main(argv: Optional[Sequence[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Check LibreBlock clean-room specs.")
    parser.add_argument("--public", action="store_true", help="reject decompiled specs")
    parser.add_argument("--strict", action="store_true", help="treat warnings as errors")
    parser.add_argument("--symbols", action="append", default=[], metavar="FILE", help="names from the game's code")
    parser.add_argument("paths", nargs="+", metavar="PATH")
    args = parser.parse_args(argv)

    symbols = load_symbols(args.symbols)
    errors = warnings = 0
    for path in collect_markdown(args.paths):
        for line, level, message in check_file(path, args.public, symbols):
            print(f"{path}:{line}: {level}: {message}")
            if level == "error":
                errors += 1
            else:
                warnings += 1
    return 1 if errors or (args.strict and warnings) else 0


if __name__ == "__main__":
    sys.exit(main())
