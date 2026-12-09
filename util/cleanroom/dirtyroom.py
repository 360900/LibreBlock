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

"""Clean-room workspace outside the repository. See doc/CleanRoom.md."""

from __future__ import annotations

import argparse
import datetime
import hashlib
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent.parent
DATA = Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local/share")
DIRTY = Path(os.environ.get("LIBREBLOCK_DIRTYROOM") or DATA / "libreblock-dirtyroom")
SPECS = Path(os.environ.get("LIBREBLOCK_SPECS") or DATA / "libreblock-specs")
# the user's own instructions for dirty-room agents, which load no CLAUDE.md
INSTRUCTIONS = Path(os.environ.get("XDG_CONFIG_HOME") or Path.home() / ".config") / "libreblock/dirtyroom.md"
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
VINEFLOWER = ("https://github.com/Vineflower/vineflower/releases/download/1.12.0/vineflower-1.12.0.jar",
              "1dfcfe974395734fa467ce620661c7623d05ba83670de0529b1fbd63ff548b9d")
EX_TEMPFAIL = 75  # usage limit reached
DEEPSEEK = "commandcode/deepseek/deepseek-v4.1-flash-fast"
# DeepSeek writes, revises and pre-reviews; Opus alone approves, since spec accuracy bounds everything built on it
MODELS = {"dirty": DEEPSEEK, "prereview": DEEPSEEK, "review": "claude-opus-5-5"}
APPROVAL = {"review": 'If approved, set `status: approved` and `reviewer: "{MODEL}, session <your session id>"` in the draft\'s front matter, and change nothing else.',
            "prereview": "If approved, change nothing in the draft: a final review decides."}
# dirty-room roles run on Claude Code: no user memory or instructions, file tools and the spec check only, confined and offline
CLAUDE_SETTINGS = {
    "permissions": {"blockReadsOutsideWorkingDirectories": True, "blockWritesOutsideWorkingDirectories": True},
    "sandbox": {"enabled": True, "failIfUnavailable": True, "allowUnsandboxedCommands": False,
                "filesystem": {"denyRead": ["~/"], "allowRead": [str(DIRTY)]}, "network": {"allowedDomains": []}},
}
# dirty-room agents stay inside it and offline; clean agents are kept out by the repository's .opencode config
DIRTY_OPENCODE = {"$schema": "https://opencode.ai/config.json", "permissions": [  # last match wins: deny all, then allow file tools and the spec check
    {"action": "*", "resource": "*", "effect": "deny"},
    *({"action": action, "resource": "*", "effect": "allow"} for action in ("read", "edit", "glob", "grep")),
    {"action": "shell", "resource": "python3 tools/check_spec.py *", "effect": "allow"},
    {"action": "external_directory", "resource": "*", "effect": "deny"},
    *({"action": "edit", "resource": path, "effect": "deny"} for path in ("*.opencode*", "*AGENTS.md", "*.claude*")),
], "policies": [{"action": "tool.use", "resource": "opencode_*", "effect": "deny"},
                *({"action": action, "resource": "*", "effect": "deny"} for action in ("mcp.use", "skill.use", "websearch.use"))]}
DECLARATION = re.compile(r"\b(?:class|interface|enum|record)\s+(\w+)|(\w+)\s*\(|(\w+)\s*(?:=|;)")
IDENTIFIER = re.compile(r"[a-z]+[A-Z]\w*|[A-Z][a-z0-9]+[A-Z]\w*|[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+|[a-z]+(?:_[a-z0-9]+)+")


def fetch(url: str, target: Path, digest: str, algorithm: str):
    if target.exists() and hashlib.new(algorithm, target.read_bytes()).hexdigest() == digest:
        return
    target.parent.mkdir(parents=True, exist_ok=True)
    data = urllib.request.urlopen(url).read()
    if hashlib.new(algorithm, data).hexdigest() != digest:
        sys.exit(f"checksum mismatch: {url}")
    target.write_bytes(data)


def symbols(source: Path) -> list[str]:
    names = set()
    for file in source.rglob("*.java"):
        for match in DECLARATION.finditer(file.read_text(errors="ignore")):
            name = next(group for group in match.groups() if group)
            if IDENTIFIER.fullmatch(name):
                names.add(name)
    return sorted(names)


def init(version: str | None):
    for directory in (DIRTY / "drafts", DIRTY / "reviews", DIRTY / "tools", DIRTY / ".opencode", SPECS):
        directory.mkdir(parents=True, exist_ok=True)
    (DIRTY / ".opencode/opencode.json").write_text(json.dumps(DIRTY_OPENCODE, indent=2) + "\n")
    for tool in (HERE / "check_spec.py", REPO / "doc/specs/TEMPLATE.md"):  # dirty-room agents can't reach the repository
        shutil.copyfile(tool, DIRTY / "tools" / tool.name)
    vineflower = DIRTY / "tools/vineflower.jar"
    fetch(VINEFLOWER[0], vineflower, VINEFLOWER[1], "sha256")

    manifest = json.load(urllib.request.urlopen(MANIFEST))
    version = version or manifest["latest"]["release"]
    entry = next((v for v in manifest["versions"] if v["id"] == version), None) or sys.exit(f"unknown version {version}")
    client = json.load(urllib.request.urlopen(entry["url"]))["downloads"]["client"]
    root = DIRTY / "versions" / version
    fetch(client["url"], root / "client.jar", client["sha1"], "sha1")

    source = root / "src"
    if not (root / ".decompiled").exists():
        shutil.rmtree(source, ignore_errors=True)
        (DIRTY / "logs").mkdir(exist_ok=True)
        with open(DIRTY / "logs" / f"decompile-{version}.log", "w") as log:  # warnings name the game's classes
            subprocess.run([shutil.which("java") or "java", "-jar", str(vineflower), "--log-level=warn", str(root / "client.jar"), str(source)],
                           check=True, stdout=log, stderr=subprocess.STDOUT)
        (root / ".decompiled").touch()
    (root / "symbols.txt").write_text("\n".join(symbols(source)) + "\n")
    print(f"{version}: {DIRTY}")


def promote(spec: str):
    draft = (DIRTY / "drafts" / f"{spec}.md").resolve()
    if DIRTY / "drafts" not in draft.parents or not draft.exists():
        sys.exit(f"no draft {spec}")
    text = draft.read_text()
    field = lambda key: (re.search(rf"^{key}:\s*\"?([^\"\n]*)", text, re.M) or [None, ""])[1].strip()
    gate = os.environ.get("LIBREBLOCK_REVIEW_MODEL") or MODELS["review"]
    if field("source") != "decompiled" or field("status") != "approved" or gate not in field("reviewer"):
        sys.exit(f"only reviewed drafts (source: decompiled, status: approved, reviewer {gate}) can be promoted")
    check = [sys.executable, str(HERE / "check_spec.py")]
    for index in sorted((DIRTY / "versions").glob("*/symbols.txt")):
        check += ["--symbols", str(index)]
    if subprocess.run(check + [str(draft)], capture_output=True).returncode:  # findings may quote the draft: they stay in the dirty room
        sys.exit("fix the check findings first")
    target = SPECS / f"{field('id')}.md"
    target.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(draft, target)
    with open(DIRTY / "log.jsonl", "a") as log:
        log.write(json.dumps({"time": datetime.datetime.now(datetime.timezone.utc).isoformat(timespec="seconds"), "id": field("id"),
                              "draft": str(draft.relative_to(DIRTY)), "sha256": hashlib.sha256(text.encode()).hexdigest(),
                              "author": field("author"), "reviewer": field("reviewer"), "game-version": field("game-version")}) + "\n")
    print(target)


def agent(role: str, name: str, brief: Path):
    model = os.environ.get(f"LIBREBLOCK_{role.upper()}_MODEL") or MODELS.get(role) or os.environ.get("LIBREBLOCK_AGENT_MODEL") \
        or sys.exit(f"set LIBREBLOCK_{role.upper()}_MODEL or LIBREBLOCK_AGENT_MODEL to an opencode provider/model")
    prompt = (HERE / "roles" / f"{'review' if role == 'prereview' else role}.md").read_text().replace("{APPROVAL}", APPROVAL.get(role, "")).replace("{MODEL}", model).replace("{DIRTY}", str(DIRTY)).replace("{SPECS}", str(SPECS)).replace("{TEMPLATE}", (REPO / "doc/specs/TEMPLATE.md").read_text()) + "\n\n# Task\n\n" + brief.read_text()
    if role == "clean":
        sys.exit(subprocess.run(["opencode", "run", "-m", model, "--archived", "--auto", "--title", f"clean: {name}", "-w", name, prompt], cwd=REPO).returncode)
    environment = os.environ | {"CLAUDE_CODE_DISABLE_CLAUDE_MDS": "1", "CLAUDE_CODE_DISABLE_AUTO_MEMORY": "1"}
    if "/" in model:  # opencode provider/model: a private server without the user's config, confined by the room's; its session is deleted afterwards
        session = f"ses_dirty_{secrets.token_hex(8)}"
        (DIRTY / ".opencode").mkdir(exist_ok=True)
        for stale in [*(DIRTY / ".opencode").iterdir(), DIRTY / "AGENTS.md"]:  # nothing an agent left may load
            if stale.name != "opencode.json" and stale.suffix != ".tmp":  # .tmp: another run's config being written
                shutil.rmtree(stale, ignore_errors=True) if stale.is_dir() else stale.unlink(missing_ok=True)
        config = DIRTY / f".opencode/{session}.tmp"
        config.write_text(json.dumps(DIRTY_OPENCODE, indent=2) + "\n")
        config.replace(DIRTY / ".opencode/opencode.json")
        home = DIRTY / ".opencode-home" / session
        home.mkdir(parents=True)
        environment |= {"XDG_CONFIG_HOME": str(home), "OPENCODE_DISABLE_CLAUDE_CODE": "1", "OPENCODE_DISABLE_AUTOUPDATE": "1"}
        instructions = INSTRUCTIONS.read_text() + "\n\n" if INSTRUCTIONS.exists() else ""
        command = ["opencode", "run", "--standalone", "-m", model, "--session", session, "--archived", "--auto", "--log-level", "error",
                   "--title", f"{role}: {name}", instructions + prompt]
        try:
            return finish(role, name, command, environment)
        finally:
            subprocess.run(["opencode", "session", "delete", session], cwd=DIRTY, capture_output=True)
            shutil.rmtree(home, ignore_errors=True)
    command = ["claude", "-p", "--safe-mode", "--no-session-persistence", "--model", model, "--permission-mode", "dontAsk", "--permission-prompts", "none",
               "--tools", "Read,Grep,Glob,Edit,Write,Bash", "--allowedTools", "Read,Grep,Glob,Edit,Write,Bash(python3 tools/check_spec.py *)",
               "--strict-mcp-config", "--mcp-config", '{"mcpServers":{}}', "--settings", json.dumps(CLAUDE_SETTINGS)]
    if INSTRUCTIONS.exists():
        command += ["--append-system-prompt", INSTRUCTIONS.read_text()]
    command.append(prompt)
    finish(role, name, command, environment)


def finish(role: str, name: str, command: list, environment: dict):
    # transcripts name the game's code: logged inside, only changed draft ids come out
    before = {path: (path.read_text(), path.stat()) for path in (DIRTY / "drafts").rglob("*.md")}
    (DIRTY / "logs").mkdir(exist_ok=True)
    log = DIRTY / "logs" / f"{role}-{name}.log"
    with open(log, "w") as output:
        code = subprocess.run(command, cwd=DIRTY, env=environment, stdin=subprocess.DEVNULL, stdout=output, stderr=subprocess.STDOUT).returncode
    if limit := re.search(r"(?:hit|reached) your [^\n]*limit[^\n]*", log.read_text(errors="replace")):  # nothing was done: callers wait and retry
        print(limit.group(0), file=sys.stderr)
        sys.exit(EX_TEMPFAIL)
    for path in sorted((DIRTY / "drafts").rglob("*.md")):
        text, stat = before.get(path, (None, None))
        if text == path.read_text():
            continue
        if role == "prereview" and stat:  # only the final review may touch a draft; keeping its time keeps it older than the review
            path.write_text(text)
            os.utime(path, ns=(stat.st_atime_ns, stat.st_mtime_ns))
            print(f"reverted the pre-review's edit of {path.relative_to(DIRTY / 'drafts')}", file=sys.stderr)
            continue
        print(path.relative_to(DIRTY / "drafts").with_suffix(""))
    sys.exit(code)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("init", help="create the workspace, fetch and decompile a version (default: latest release)").add_argument("version", nargs="?")
    commands.add_parser("promote", help="check a reviewed draft and copy it to the local specs").add_argument("spec", help="spec id, e.g. physics/jump")
    run = commands.add_parser("agent", help="run an opencode agent in a role")
    run.add_argument("role", choices=["dirty", "prereview", "review", "clean"])
    run.add_argument("name")
    run.add_argument("brief", type=Path)
    commands.add_parser("paths", help="print the workspace and local specs directories")
    args = parser.parse_args()
    if args.command == "init":
        init(args.version)
    elif args.command == "promote":
        promote(args.spec)
    elif args.command == "agent":
        agent(args.role, args.name, args.brief)
    else:
        print(f"dirty room: {DIRTY}\nlocal specs: {SPECS}")


if __name__ == "__main__":
    main()
