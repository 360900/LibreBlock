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

"""Drives dirty-room specs to promotion: a first draft, then review and revision until approved. See doc/CleanRoom.md."""

from __future__ import annotations

import argparse
import concurrent.futures
import datetime
import os
import re
import subprocess
import sys
import threading
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import dirtyroom  # noqa: E402

ASK = '\n\nEnd your final answer with "For you to decide:" and the questions only the orchestrator can answer, or "Nothing for you to decide."'
LIMIT_WAIT = 600  # seconds between retries once a usage limit is hit
lock = threading.Lock()
briefs = dirtyroom.DIRTY / "briefs"


def log(name: str, text: str):
    line = f"{datetime.datetime.now():%H:%M} {name}: {text}"
    with lock:
        print(line, flush=True)
        with open(briefs / f"rounds-{name}.out", "a") as out:
            out.write(line + "\n")


def run(name: str, *args: str, model: str | None = None, fallback: str | None = None) -> tuple[int, str]:
    """Runs a dirtyroom.py command, waiting out usage limits and retrying one other agent failure."""
    environment = os.environ | ({"LIBREBLOCK_DIRTY_MODEL": model} if model else {}) | ({"LIBREBLOCK_FALLBACK_MODEL": fallback} if fallback else {})
    retried = False
    while True:
        result = subprocess.run([sys.executable, str(HERE / "dirtyroom.py"), *args], cwd=dirtyroom.REPO, capture_output=True, text=True, env=environment)
        output = (result.stdout + result.stderr).strip()
        if result.returncode == dirtyroom.EX_TEMPFAIL:
            log(name, f"usage limit, retrying in {LIMIT_WAIT // 60} min")
            time.sleep(LIMIT_WAIT)
        elif result.returncode and args[0] == "agent" and not retried:
            log(name, f"{args[1]} failed ({output[-160:]}), retrying once")
            retried = True
            time.sleep(60)
        else:
            return result.returncode, output


def last_review(spec: str) -> Path:
    """A copy of the latest review this driver ran, outside reviews/: a review file that differs from it came from elsewhere."""
    return dirtyroom.DIRTY / "rounds" / f"{spec}.md"


def fix_brief(name: str, spec: str) -> Path:
    path = briefs / f"fix-{name}.md"
    path.write_text(f"""Revise the draft `{spec}` (`drafts/{spec}.md`). A reviewer rejected it; the findings are in `reviews/{spec}.md`, including earlier findings it marks as not fixed. Address every one of them against the code.

Change the draft with targeted edits; never rewrite it whole. Keep what the review does not mention unless the code contradicts it; list every such correction in your final answer. Before finishing, go through the review's numbered findings one by one and make sure each is addressed. Keep the draft's purpose and scope. Keep `status: draft` and `reviewer: ""`, and update the `.sources` file. If you disagree with a finding, explain why under Open questions instead of ignoring it.

The original brief follows.

""" + (briefs / f"dirty-{name}.md").read_text() + ASK)
    return path


def first_brief(name: str) -> Path:
    path = briefs / f"run-dirty-{name}.md"
    path.write_text((briefs / f"dirty-{name}.md").read_text() + ASK)
    return path


def review_brief(name: str) -> Path:
    path = briefs / f"run-review-{name}.md"
    path.write_text((briefs / f"review-{name}.md").read_text() + ASK)
    return path


def verdict(path: Path) -> str:
    """The verdict line (approved/rejected), else the first line: reviewers sometimes put a heading or a "Verdict:" label first."""
    lines = [line.strip(" *#\t") for line in path.read_text(errors="replace").splitlines() if line.strip()] if path.exists() else []
    verdicts = (re.sub(r"(?i)^verdict:[\s*]*", "", line) for line in lines)
    return next((line for line in verdicts if re.match(r"(?i)(approved|rejected)\b", line)), lines[0] if lines else "")


def questions(role: str, agent: str) -> str | None:
    """The agent's questions for the orchestrator, from its final answer."""
    text = re.sub(r"\x1b\[[0-9;]*m", "", (dirtyroom.DIRTY / "logs" / f"{role}-{agent}.log").read_text(errors="replace"))
    found = [*re.finditer(r"(?is)(nothing\s+)?(?:for you to decide|must decide|decide:)(.*)", text)]
    answer = found and not found[-1].group(1) and found[-1].group(2).strip(" *:.\n")
    return None if not answer or re.match(r"(?i)(nothing|none)\b", answer) else " ".join(answer.split())[:600]


def next_role(spec: str) -> str:
    """review, dirty (revise) or stuck (approved but not promotable)."""
    draft, review = dirtyroom.DIRTY / "drafts" / f"{spec}.md", dirtyroom.DIRTY / "reviews" / f"{spec}.md"
    ours = review.exists() and last_review(spec).exists() and review.read_text() == last_review(spec).read_text()
    if not ours or draft.stat().st_mtime > review.stat().st_mtime:
        return "review"
    return "stuck" if verdict(review).lower().startswith("approved") else "dirty"


def busy(name: str) -> bool:
    """An agent of this spec from an earlier driver is still running."""
    return subprocess.run(["pgrep", "-f", rf"dirtyroom\.py agent \S+ (review-)?{re.escape(name)}-s[0-9]"], capture_output=True).returncode == 0


def drive(name: str, spec: str, args: argparse.Namespace, slots: threading.Semaphore, drafter: str):
    draft, review = dirtyroom.DIRTY / "drafts" / f"{spec}.md", dirtyroom.DIRTY / "reviews" / f"{spec}.md"
    if not draft.exists():
        fallback = next((model for model in args.draft_models if model != drafter), None)
        code, out = run(name, "agent", "dirty", f"{name}-s0", str(first_brief(name)), model=drafter, fallback=fallback)
        log(name, f"first draft: {'written' if draft.exists() else 'missing'} (exit {code})")
        if not draft.exists():
            return log(name, f"stopped: no first draft ({out[-200:]})")
    reviews, retried = args.reviews, False
    for step in range(1, args.steps + 1):
        while busy(name):
            time.sleep(30)
        code, out = run(name, "promote", spec)
        if code == 0:
            return log(name, f"promoted: {out}")
        role = next_role(spec)
        if role == "stuck":
            return log(name, f"stopped: approved but not promotable: {out}")
        if role == "review" and (reviews := reviews - 1) < 0:
            return log(name, "stopped: out of reviews")
        before, stat = draft.read_text(), draft.stat()
        agent = f"{name}-s{step}" if role == "dirty" else f"review-{name}-s{step}"
        with slots:
            if role == "dirty":
                code, out = run(name, "agent", "dirty", agent, str(fix_brief(name, spec)), model=args.model)
            else:
                code, out = run(name, "agent", "review", agent, str(review_brief(name)), "--spec", spec)
        if role == "review" and review.exists():
            last_review(spec).parent.mkdir(parents=True, exist_ok=True)
            last_review(spec).write_text(review.read_text())
        if asked := questions(role, agent):
            log(name, f"questions from {role}: {asked}")
        changed = draft.read_text() != before
        log(name, f"step {step} {role}: {('revised' if changed else 'unchanged') if role == 'dirty' else verdict(review) or 'no review'} (exit {code})")
        if code:
            return log(name, f"stopped: agent failed ({out[-200:]})")
        if role == "dirty" and not changed:
            if retried:
                return log(name, "stopped: revision left the draft unchanged")
            retried = True
            continue
        retried = False
        if role == "dirty" and len(draft.read_text()) < 0.8 * len(before):  # a rewrite that dropped reviewed content
            log(name, f"reverted step {step}: the revision dropped {100 - 100 * len(draft.read_text()) // len(before)}% of the draft")
            draft.write_text(before)
            os.utime(draft, ns=(stat.st_atime_ns, stat.st_mtime_ns))
    log(name, f"not promoted after {args.steps} steps")


def main():
    global briefs
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--briefs", type=Path, default=briefs, help="folder of dirty-NAME.md and review-NAME.md briefs, inside the dirty room")
    parser.add_argument("--workers", type=int, default=8, help="specs driven at once")
    parser.add_argument("--parallel", type=int, default=4, help="reviews and revisions running at once")
    parser.add_argument("--steps", type=int, default=16)
    parser.add_argument("--reviews", type=int, default=6, help="reviews per spec")
    parser.add_argument("--model", default=dirtyroom.MODELS["review"], help="the model that revises; reviews use the review role's model")
    parser.add_argument("--draft-models", type=lambda value: value.split(","), default=[dirtyroom.MODELS["dirty"]],
                        help="comma-separated opencode models for first drafts, used in turn; each falls back to the next on a usage limit")
    parser.add_argument("specs", nargs="+", metavar="NAME=AREA/ID")
    args = parser.parse_args()
    briefs, slots = args.briefs, threading.Semaphore(args.parallel)
    with concurrent.futures.ThreadPoolExecutor(args.workers) as pool:
        futures = {pool.submit(drive, *item.split("=", 1), args, slots, args.draft_models[i % len(args.draft_models)]): item
                   for i, item in enumerate(args.specs)}
        for future in concurrent.futures.as_completed(futures):
            if future.exception():
                log(futures[future].split("=")[0], f"crashed: {future.exception()!r}")


if __name__ == "__main__":
    main()
