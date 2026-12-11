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
import tempfile
import threading
import time
import urllib.request
import zoneinfo
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parent.parent
DATA = Path(os.environ.get("XDG_DATA_HOME") or Path.home() / ".local/share")
DIRTY = Path(os.environ.get("LIBREBLOCK_DIRTYROOM") or DATA / "libreblock-dirtyroom")
SPECS = Path(os.environ.get("LIBREBLOCK_SPECS") or DATA / "libreblock-specs")
CONFIG = Path(os.environ.get("XDG_CONFIG_HOME") or Path.home() / ".config")
INSTRUCTIONS = CONFIG / "libreblock/dirtyroom.md"  # the user's own instructions for dirty-room agents, which load no CLAUDE.md
LIMITS = Path(os.environ.get("XDG_STATE_HOME") or Path.home() / ".local/state") / "libreblock/limits.json"  # usage limit resets, per model
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
VINEFLOWER = ("https://github.com/Vineflower/vineflower/releases/download/1.12.0/vineflower-1.12.0.jar",
              "1dfcfe974395734fa467ce620661c7623d05ba83670de0529b1fbd63ff548b9d")
EX_TEMPFAIL = 75  # usage limit reached
DEEPSEEK = "commandcode/deepseek/deepseek-v4.1-flash"
AUTO = "auto"  # the first ROTATION model with quota left, sticking to the current one
AUTOS = (AUTO, "agy:auto")  # agy:auto: drivers started before opencode joined the rotation
ROTATION = ("claude-agent/opus#high", "google-ai-plan/gemini-4-neon#high", "agy:claude-opus-5-5-high", "agy:gemini-4-neon-high")
LAST_RESORT = ("anthropic/claude-opus-5-5#high",)  # billed per token: only while every ROTATION model is out of quota
AGY_BUCKETS = {"claude-opus-5-5-high": "3p", "gemini-4-neon-high": "gemini"}  # agy model: its quota bucket prefix
GATES = ("claude-agent/opus", "claude-opus-5-5", "gemini-4-neon")  # reviewers whose approval promotes under AUTO
FLOOR = 0.02  # quota fraction below which a model counts as exhausted
USAGE, CURRENT = LIMITS.parent / "agy-usage.json", LIMITS.parent / "agent-model"
IDLE = 5400  # seconds without an opencode event after which a run counts as hung
TRANSIENT = re.compile(r"database is locked|Failed to execute statement|no events for \d+ min")  # failures worth rerunning as is
RETRIES = 5
LIMIT = re.compile(r"(?i)[^\n]*(?:(?:hit|reached) your [^\n]*(?:limit|allowance)|usage limit|rate.?limit|quota|resource_exhausted|\b429\b)[^\n]*")
CLEAN_CONFIG = LIMITS.parent / "clean-opencode"  # XDG_CONFIG_HOME of clean opencode agents: no user plugins or instructions
# hidden from clean opencode agents: the room and agent transcripts that may quote it
HIDDEN = (DIRTY, Path.home() / ".gemini/antigravity-cli", Path.home() / ".claude/projects")
AGY_HOME = Path.home() / ".gemini/antigravity-cli"
AGY_HIDDEN = (DIRTY, Path.home() / ".claude/projects", Path.home() / ".gemini/AGENTS.md", *(AGY_HOME / name for name in (  # agy's transcripts, dirty runs' included; its login stays
    "brain", "conversations", "log", "implicit", "annotations", "crashes", "presence", "persistent_terminals",
    "conversation_summaries.db", "jetbox_summaries_proto.pb", "history.jsonl")))
MODELS = {"dirty": AUTO, "prereview": AUTO, "review": AUTO, "clean": AUTO}
APPROVAL = {"review": 'If approved, set `status: approved` and `reviewer: "{MODEL}, session <your session id>"` in the draft\'s front matter, and change nothing else.',
            "prereview": "If approved, change nothing in the draft: a final review decides."}
# dirty-room roles run on Claude Code: no user memory or instructions, file tools and the spec check only, confined and offline
CLAUDE_SETTINGS = {
    "permissions": {"blockReadsOutsideWorkingDirectories": True, "blockWritesOutsideWorkingDirectories": True},
    "sandbox": {"enabled": True, "failIfUnavailable": True, "allowUnsandboxedCommands": False, "autoAllowBashIfSandboxed": False,
                "filesystem": {"denyRead": ["~/"], "allowRead": [str(DIRTY)]}, "network": {"allowedDomains": []}},
}
# clean agents on Claude Code: like the repository's .opencode config, kept out of the dirty room
CLEAN_CLAUDE_SETTINGS = {"permissions": {"deny": [f"{tool}(/{DIRTY}/**)" for tool in ("Read", "Edit")] + ["Bash(*libreblock-dirtyroom*)"]}}  # Read and Edit rules cover every file tool
WORKTREES = DATA / "libreblock-worktrees"  # clean agents on Claude Code each work in one
# dirty-room agents stay inside it and offline; clean agents are kept out by the repository's .opencode config
DIRTY_OPENCODE = {"$schema": "https://opencode.ai/config.json", "permissions": [  # last match wins: deny all, then allow file tools and the spec check
    {"action": "*", "resource": "*", "effect": "deny"},
    *({"action": action, "resource": "*", "effect": "allow"} for action in ("read", "edit", "glob", "grep")),
    {"action": "shell", "resource": "python3 tools/check_spec.py *", "effect": "allow"},
    {"action": "external_directory", "resource": "*", "effect": "deny"},
    *({"action": "edit", "resource": path, "effect": "deny"} for path in ("*.opencode*", "*AGENTS.md", "*.claude*")),
], "plugins": [str(REPO / ".opencode/plugins/model-rotation")],  # moves off a model at its usage limit
    "policies": [{"action": "tool.use", "resource": "opencode_*", "effect": "deny"},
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
    gates = GATES if gate in AUTOS else (agy_slug(gate),)
    if field("source") != "decompiled" or field("status") != "approved" or not any(g in field("reviewer") for g in gates):
        sys.exit(f"only reviewed drafts (source: decompiled, status: approved, reviewer {' or '.join(gates)}) can be promoted")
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


def is_agy(model: str) -> bool:
    return model.startswith(("agy:", "gemini-"))


def agy_slug(model: str) -> str:
    return model.removeprefix("agy:")


def agy_quota(fresh: bool = False) -> dict[str, list[float]]:
    """Remaining fraction and reset time per agy quota bucket, cached for a minute across agents."""
    cached = json.loads(USAGE.read_text()) if USAGE.exists() else {}
    if fresh or time.time() - cached.get("at", 0) > 60:
        try:
            data = json.loads(subprocess.run(["agy", "usage", "--output-format", "json"], capture_output=True, text=True, timeout=60).stdout)
            buckets = {b["id"]: [b["remaining_fraction"], datetime.datetime.fromisoformat(b["reset_time"].replace("Z", "+00:00")).timestamp()]
                       for g in data["command"]["data"]["groups"] for b in g["buckets"]}
            cached = {"at": time.time(), "buckets": buckets}
            USAGE.parent.mkdir(parents=True, exist_ok=True)
            temp = USAGE.with_suffix(f".{os.getpid()}")
            temp.write_text(json.dumps(cached))
            temp.replace(USAGE)
        except (OSError, ValueError, KeyError, subprocess.SubprocessError):
            pass  # keep the stale numbers
    return cached.get("buckets", {})


def agy_left(model: str, buckets: dict[str, list[float]]) -> tuple[float, float]:
    """A model's remaining quota (the tighter of its 5-hour and weekly buckets) and, when exhausted, when it resets."""
    prefix = AGY_BUCKETS.get(agy_slug(model)) or ("gemini" if agy_slug(model).startswith("gemini") else "3p")
    windows = [buckets[f"{prefix}-{w}"] for w in ("5h", "weekly") if f"{prefix}-{w}" in buckets]
    left = min((f for f, _ in windows), default=1.0)
    return left, max((r for f, r in windows if f <= FLOOR), default=0.0)


def limits() -> dict[str, float]:
    return json.loads(LIMITS.read_text()) if LIMITS.exists() else {}


def mark_limited(model: str, reset: float):
    LIMITS.parent.mkdir(parents=True, exist_ok=True)
    temp = LIMITS.with_suffix(f".{os.getpid()}")
    temp.write_text(json.dumps({m: r for m, r in limits().items() if r > time.time()} | {model: reset}))
    temp.replace(LIMITS)


def pick(fresh: bool = False) -> tuple[str | None, float]:
    """The rotation model to run: the current one while it has quota, else the next one with quota; else none and the earliest reset."""
    order, until = list(ROTATION), limits()
    current = CURRENT.read_text().strip() if CURRENT.exists() else order[0]
    if current in order:
        order = order[order.index(current):] + order[:order.index(current)]
    resets = []
    for model in order + list(LAST_RESORT):
        reset = until.get(model, 0.0)
        if reset <= time.time() and is_agy(model):
            left, reset = agy_left(model, agy_quota(fresh))
            reset = 0.0 if left > FLOOR else reset
        if reset <= time.time():
            if model != current and model in ROTATION:
                CURRENT.parent.mkdir(parents=True, exist_ok=True)
                CURRENT.write_text(model)
            return model, 0.0
        resets.append(reset)
    return None, min(resets)


def agy_dirty_settings() -> str:
    allowed = sorted({str(p) for p in (DIRTY, DIRTY.resolve())})
    blocked = sorted({str(p) for base in (REPO, SPECS, WORKTREES) for p in (base, base.resolve())})
    allow = [f"{act}({p})" for p in allowed for act in ("read_file", "write_file")]
    deny = ["read_url(*)", "execute_url(*)", "mcp(*)"] + [f"{act}({p})" for p in blocked for act in ("read_file", "write_file")]
    return json.dumps({"agentMode": "accept-edits", "enableTerminalSandbox": True, "toolPermission": "proceed-in-sandbox",
                       "permissions": {"allow": allow, "deny": deny}})


def run_agy(model: str, message: str, cwd: Path, env: dict[str, str], flags: list[str], clean_conv: bool, prefix: list[str] = []) -> tuple[int, str, str]:
    """Runs headless agy over stream-json, after PREFIX (a confinement); returns (exit_code, response_text, diagnostics)."""
    command = [*prefix, "agy", "--input-format", "stream-json", "--output-format", "stream-json", "--model", agy_slug(model),
               "--disable-slash-commands", *flags]
    payload = json.dumps({"event": "user", "message": {"content": message}}) + "\n"
    proc = subprocess.Popen(command, cwd=cwd, env=env, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    def feed():
        try:
            proc.stdin.write(payload)
            proc.stdin.flush()
        except OSError:
            pass
    feeder = threading.Thread(target=feed, daemon=True)
    feeder.start()
    cid, response, error, status, denied = None, "", "", None, []
    try:
        for line in proc.stdout:
            line = line.strip()
            if not line.startswith("{"):
                continue
            try:
                event = json.loads(line)
            except ValueError:
                continue
            cid = event.get("conversation_id") or cid
            if event.get("event") == "result":
                res = event.get("result") or {}
                cid = res.get("conversation_id") or cid
                status, response, error = res.get("status"), res.get("response") or "", res.get("error") or ""
                denied = res.get("denied_actions") or []
                try:
                    proc.stdin.close()
                except OSError:
                    pass
                break
        stderr = proc.stderr.read()
        proc.wait()
        feeder.join(timeout=5)
    finally:
        try:
            proc.stdin.close()
        except OSError:
            pass
        if clean_conv and cid:
            subprocess.run(["agy", "conversations", "clean", "--yes", cid], capture_output=True)
    if denied and not response:
        error = "\n".join(part for part in (error, f"denied_actions: {json.dumps(denied)}") if part)
    code = proc.returncode or (1 if (status and status != "SUCCESS") or (denied and not response) else 0)
    return code, response, "\n".join(part for part in (error, stderr.strip()) if part)


def run_opencode(command: list[str], message: str, cwd: Path, env: dict[str, str]) -> tuple[int, str, str]:
    """Runs headless opencode with --format json; returns (exit_code, final step's text, errors)."""
    proc = subprocess.Popen(command + ["--format", "json", "--log-level", "error"], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                            text=True, cwd=cwd, env=env, start_new_session=True)  # own group: a hung run's server goes with it
    last, stderr = [time.monotonic(), False], []

    def feed():
        try:
            proc.stdin.write(message)
            proc.stdin.close()
        except OSError:
            pass

    def watch():
        while proc.poll() is None:
            if time.monotonic() - last[0] > IDLE:
                last[1] = True
                os.killpg(proc.pid, 9)
            time.sleep(min(30, IDLE))
    threads = [threading.Thread(target=target, daemon=True) for target in (feed, watch, lambda: stderr.append(proc.stderr.read()))]
    for thread in threads:
        thread.start()
    steps, errors = [[]], []
    for line in proc.stdout:
        last[0] = time.monotonic()
        try:
            event = json.loads(line)
        except ValueError:
            errors += [line.strip()] if line.strip() else []
            continue
        if event.get("type") == "step_start":
            steps.append([])
        elif event.get("type") == "text":
            steps[-1].append(event["part"].get("text", ""))
        elif event.get("type") == "error":
            errors.append((event.get("error") or {}).get("message") or json.dumps(event))
    proc.wait()
    threads[2].join(5)
    errors += [f"no events for {IDLE // 60} min: stopped"] if last[1] else []
    response = next(("".join(step) for step in reversed(steps) if "".join(step).strip()), "")
    return proc.returncode, response, "\n".join(errors + [s.strip() for s in stderr]).strip()


def outcome(model: str, code: int, diag: str) -> tuple[int, float | None, bool]:
    """The exit code, when a usage limit hit resets, and whether the failure is worth a rerun."""
    return code, limited(model, code, diag), bool(code and TRANSIENT.search(diag))


def limited(model: str, code: int, diag: str) -> float | None:
    """When a failed run hit the model's usage limit, the time it resets."""
    if not code:
        return None
    if is_agy(model):
        left, reset = agy_left(model, agy_quota(fresh=True))
        if left <= FLOOR:
            return reset or time.time() + 600
    limit = LIMIT.search(diag)
    return limit and reset_time(limit.group(0))


def bwrap(hidden, empty: Path | None = None) -> list[str]:
    """A mount namespace that shows each existing HIDDEN path empty: directories as tmpfs, files bound to a blank file in EMPTY."""
    args = ["bwrap", "--die-with-parent", "--dev-bind", "/", "/"]
    for path in sorted({p for base in hidden if base.exists() for p in (base, base.resolve())}):
        if path.is_dir():
            args += ["--tmpfs", str(path)]
        else:
            (blank := empty / path.name).touch()
            args += ["--bind", str(blank), str(path)]
    return args + ["--"]


def clean_opencode(model: str, name: str, tree: Path, env: dict[str, str]) -> tuple[list[str], dict[str, str]]:
    """A clean opencode agent's command, inside a mount namespace without HIDDEN, and its environment."""
    config, text = CLEAN_CONFIG / "opencode/opencode.json", json.dumps({"$schema": "https://opencode.ai/config.json", "permissions": [
        {"action": "question", "resource": "*", "effect": "deny"}]})  # nobody answers
    if not config.exists() or config.read_text() != text:
        config.parent.mkdir(parents=True, exist_ok=True)
        (temp := config.with_suffix(f".{os.getpid()}")).write_text(text)
        temp.replace(config)
    command = [*bwrap(HIDDEN), "opencode", "run", "--standalone", "-m", model, "--archived", "--auto", "--title", f"clean: {name}"]
    return command, env | {"XDG_CONFIG_HOME": str(CLEAN_CONFIG), "OPENCODE_DISABLE_CLAUDE_CODE": "1", "OPENCODE_DISABLE_AUTOUPDATE": "1"}


def agent(role: str, name: str, brief: Path, spec: str | None = None):
    requested = os.environ.get(f"LIBREBLOCK_{role.upper()}_MODEL") or os.environ.get("LIBREBLOCK_AGENT_MODEL") or MODELS.get(role) \
        or sys.exit(f"set LIBREBLOCK_{role.upper()}_MODEL or LIBREBLOCK_AGENT_MODEL to auto, an agy, opencode or Claude model")
    fallback = os.environ.get("LIBREBLOCK_FALLBACK_MODEL")  # used while the requested model's usage limit lasts
    before = {} if role == "clean" else {path: (path.read_text(), path.stat()) for path in (DIRTY / "drafts").rglob("*.md")}
    retries = 0
    while True:  # on a usage limit, the next model goes on where the last one stopped
        model = requested
        if model in AUTOS:
            model, reset = pick()
            if not model:
                print(f"every model's quota is exhausted until {datetime.datetime.fromtimestamp(reset):%H:%M}", file=sys.stderr)
                sys.exit(EX_TEMPFAIL)
        elif fallback and limits().get(model, 0) > time.time():
            model = fallback
        code, reset, transient = (run_clean if role == "clean" else run_agent)(role, name, model, brief)
        if transient and not reset and retries < RETRIES:
            retries += 1
            print(f"{model}: transient failure, rerun {retries} of {RETRIES}", file=sys.stderr)
            time.sleep(60 * retries)
            continue
        if not reset:
            break
        reset = max(reset, time.time() + 60)
        mark_limited(model, reset)
        print(f"{model}: usage limit until {datetime.datetime.fromtimestamp(reset):%H:%M}", file=sys.stderr)
        if requested not in AUTOS and (not fallback or model == fallback):
            sys.exit(EX_TEMPFAIL)
    if role == "clean":
        sys.exit(code)
    for path in sorted((DIRTY / "drafts").rglob("*.md")):
        text, stat = before.get(path, (None, None))
        if text == path.read_text():
            continue
        draft = path.relative_to(DIRTY / "drafts").with_suffix("")
        if role == "prereview" and stat and spec in (None, draft.as_posix()):  # other drafts may be another agent's revision
            # only the final review may touch a draft; keeping its time keeps it older than the review
            path.write_text(text)
            os.utime(path, ns=(stat.st_atime_ns, stat.st_mtime_ns))
            print(f"reverted the pre-review's edit of {draft}", file=sys.stderr)
            continue
        if stat:  # revisions can drop reviewed text: keep what they replaced
            old = DIRTY / "history" / draft / f"{datetime.datetime.fromtimestamp(stat.st_mtime):%Y%m%d-%H%M%S}.md"
            old.parent.mkdir(parents=True, exist_ok=True)
            old.write_text(text)
        print(draft)
    sys.exit(code)


RESUME = "An earlier run of this task stopped midway and left uncommitted changes in this worktree. Inspect them with git status and git diff first, keep what is right, fix what is incomplete or broken, and finish the task.\n\n"


def prompt(role: str, model: str, brief: Path) -> str:
    return (HERE / "roles" / f"{'review' if role == 'prereview' else role}.md").read_text().replace("{APPROVAL}", APPROVAL.get(role, "")).replace("{MODEL}", model) \
        .replace("{DIRTY}", str(DIRTY)).replace("{SPECS}", str(SPECS)).replace("{TEMPLATE}", (REPO / "doc/specs/TEMPLATE.md").read_text()) + "\n\n# Task\n\n" + brief.read_text()


def run_clean(role: str, name: str, model: str, brief: Path) -> tuple[int, float | None, bool]:
    """Runs a clean agent in its worktree; returns outcome()."""
    headless = {key: value for key, value in os.environ.items() if key not in ("DISPLAY", "WAYLAND_DISPLAY")}  # windows go to their own Xvfb, never the user's screen
    tree = WORKTREES / name
    if not tree.exists():
        subprocess.run(["git", "worktree", "add", "--quiet", "--detach", str(tree)], cwd=REPO, check=True)
    # prompts go through stdin: a command line is visible to every process
    message = prompt(role, agy_slug(model), brief)
    if subprocess.run(["git", "status", "--porcelain"], cwd=tree, capture_output=True, text=True).stdout.strip():  # a stopped run's work
        message = message.replace("# Task\n\n", "# Task\n\n" + RESUME, 1)
    if is_agy(model):
        with tempfile.TemporaryDirectory() as empty:  # agy's own sandbox refuses what in-game checks need (ports, displays): bwrap confines it instead
            code, response, diag = run_agy(model, message, tree, headless, ["--dangerously-skip-permissions"], False, bwrap(AGY_HIDDEN, Path(empty)))
    elif "/" in model:
        command, env = clean_opencode(model, name, tree, headless)
        code, response, diag = run_opencode(command, message, tree, env)
    else:
        return subprocess.run(["claude", "-p", "--safe-mode", "--no-session-persistence", "--model", model, "--permission-mode", "dontAsk",
                               "--permission-prompts", "none", "--allowedTools", "Read,Grep,Glob,Edit,Write,Bash", "--add-dir", str(SPECS),
                               "--settings", json.dumps(CLEAN_CLAUDE_SETTINGS)], input=message, text=True, cwd=tree,
                              env=headless | {"CLAUDE_CODE_DISABLE_CLAUDE_MDS": "1", "CLAUDE_CODE_DISABLE_AUTO_MEMORY": "1"}).returncode, None, False
    if response:
        sys.stdout.write(response if response.endswith("\n") else response + "\n")
        sys.stdout.flush()
    if code and diag:
        print(diag, file=sys.stderr)
    return outcome(model, code, diag)


def run_agent(role: str, name: str, model: str, brief: Path) -> tuple[int, float | None, bool]:
    """Runs a dirty-room agent; returns outcome()."""
    environment = os.environ | {"CLAUDE_CODE_DISABLE_CLAUDE_MDS": "1", "CLAUDE_CODE_DISABLE_AUTO_MEMORY": "1"}
    instructions = INSTRUCTIONS.read_text() if INSTRUCTIONS.exists() else ""
    message = (instructions + "\n\n" if instructions else "") + prompt(role, agy_slug(model), brief)
    (DIRTY / "logs").mkdir(exist_ok=True)
    log = DIRTY / "logs" / f"{role}-{name}.log"  # transcripts name the game's code: logged inside, only changed draft ids come out
    if is_agy(model):
        code, response, diag = run_agy(model, message, DIRTY, environment, ["--sandbox", "--settings", agy_dirty_settings()], clean_conv=True)
    elif "/" in model:  # opencode: a private server without the user's config but their providers, confined by the room's; its session is deleted afterwards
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
        if providers := user_providers():  # through the environment: agents can read the room's files
            environment["OPENCODE_CONFIG_CONTENT"] = json.dumps({"provider": providers})
        try:
            code, response, diag = run_opencode(["opencode", "run", "--standalone", "-m", model, "--session", session, "--archived", "--auto",
                                                 "--title", f"{role}: {name}"], message, DIRTY, environment)
        finally:
            subprocess.run(["opencode", "session", "delete", session], cwd=DIRTY, capture_output=True)
            shutil.rmtree(home, ignore_errors=True)
    else:
        command = ["claude", "-p", "--safe-mode", "--no-session-persistence", "--model", model, "--permission-mode", "dontAsk", "--permission-prompts", "none",
                   "--tools", "Read,Grep,Glob,Edit,Write,Bash", "--allowedTools", "Read,Grep,Glob,Edit,Write,Bash(python3 tools/check_spec.py *)",
                   "--strict-mcp-config", "--mcp-config", '{"mcpServers":{}}', "--settings", json.dumps(CLAUDE_SETTINGS)]
        command += ["--append-system-prompt", instructions] if instructions else []
        with open(log, "w") as output:
            code = subprocess.run(command, cwd=DIRTY, env=environment, input=prompt(role, model, brief), text=True, stdout=output, stderr=subprocess.STDOUT).returncode
        return outcome(model, code, log.read_text(errors="replace"))
    log.write_text("\n".join(part for part in (response, diag if code else "") if part) + "\n")
    return outcome(model, code, diag)


def reset_time(message: str) -> float:
    if at := re.search(r"resets at (\d{4}-\d\d-\d\dT[\d:.]+Z)", message):  # opencode providers
        return datetime.datetime.fromisoformat(at[1].replace("Z", "+00:00")).timestamp()
    if at := re.search(r"resets (\d{1,2})(?::(\d\d))?\s*([ap]m)\s*\(([^)]+)\)", message, re.I):  # Claude Code
        now = datetime.datetime.now(zoneinfo.ZoneInfo(at[4]))
        time_of_day = now.replace(hour=int(at[1]) % 12 + 12 * (at[3].lower() == "pm"), minute=int(at[2] or 0), second=0, microsecond=0)
        return (time_of_day if time_of_day > now else time_of_day + datetime.timedelta(days=1)).timestamp()
    if (at := re.search(r"resets in (?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?", message, re.I)) and any(at.groups()):
        return time.time() + 3600 * int(at[1] or 0) + 60 * int(at[2] or 0) + int(at[3] or 0)
    if re.search(r"monthly", message, re.I):  # Google AI plans: no reset time given
        now = datetime.datetime.now()
        return now.replace(year=now.year + now.month // 12, month=now.month % 12 + 1, day=1, hour=0, minute=0, second=0, microsecond=0).timestamp()
    return time.time() + 1800


def user_providers() -> dict:
    for name in ("opencode.json", "opencode.jsonc"):
        path = CONFIG / "opencode" / name
        try:
            return json.loads(re.sub(r"(?m)^\s*//.*$", "", path.read_text())).get("provider") or {}
        except (OSError, ValueError):
            continue
    return {}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("init", help="create the workspace, fetch and decompile a version (default: latest release)").add_argument("version", nargs="?")
    commands.add_parser("promote", help="check a reviewed draft and copy it to the local specs").add_argument("spec", help="spec id, e.g. physics/jump")
    run = commands.add_parser("agent", help="run an opencode agent in a role")
    run.add_argument("role", choices=["dirty", "prereview", "review", "clean"])
    run.add_argument("name")
    run.add_argument("brief", type=Path)
    run.add_argument("--spec", help="the spec a pre-review checks: only its draft is reverted, so concurrent revisions of others survive")
    commands.add_parser("paths", help="print the workspace and local specs directories")
    args = parser.parse_args()
    if args.command == "init":
        init(args.version)
    elif args.command == "promote":
        promote(args.spec)
    elif args.command == "agent":
        agent(args.role, args.name, args.brief, args.spec)
    else:
        print(f"dirty room: {DIRTY}\nlocal specs: {SPECS}")


if __name__ == "__main__":
    main()
