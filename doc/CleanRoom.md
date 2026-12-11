# Clean room

LibreBlock reimplements the behavior of Minecraft: Java Edition without containing any of its code. Whoever writes LibreBlock's code never sees the game's code. Behavior reaches them only as specs.

## Roles

| Role | May read | Writes | Where |
|------|----------|--------|-------|
| Spec writer (dirty room) | the game's decompiled code | spec drafts | dirty room only |
| Spec reviewer (dirty room) | drafts and the decompiled code | a verdict | dirty room only |
| Implementer (clean room) | specs, this repository, public documentation, parity test results | code, tests, public specs | this repository |

Nobody holds both a dirty-room and a clean-room role for the same area. A person or agent session that has read the game's code never commits code to this repository.

## Specs

Every spec uses [doc/specs/TEMPLATE.md](specs/TEMPLATE.md) and must pass `util/cleanroom/check_spec.py`. The check rejects code, code-like syntax and names taken from the game's code.

- From decompiled code (`source: decompiled`): written and reviewed in the dirty room, then promoted to the local spec directory. These never enter this repository.
- From tests (`source: test`): behavior observed by the [parity tests](contributing/ParityTests.md) against a vanilla server. These are public, in `doc/specs/`.

## Workspace

`util/cleanroom/dirtyroom.py` manages two directories outside the repository (override with `LIBREBLOCK_DIRTYROOM` and `LIBREBLOCK_SPECS`):

- `~/.local/share/libreblock-dirtyroom`: game jars, decompiled code, drafts, reviews, logs and the audit log. Implementers never open it.
- `~/.local/share/libreblock-specs`: reviewed specs from the dirty room, readable by implementers.

```sh
python3 util/cleanroom/dirtyroom.py init [version]       # fetch and decompile a version (default: latest release)
python3 util/cleanroom/dirtyroom.py agent dirty NAME BRIEF.md
python3 util/cleanroom/dirtyroom.py agent prereview NAME BRIEF.md --spec area/name  # reverts only that draft if the pre-review edits it
python3 util/cleanroom/dirtyroom.py agent review NAME BRIEF.md
python3 util/cleanroom/dirtyroom.py promote area/name    # check a reviewed draft, copy it to the local specs, log it
python3 util/cleanroom/dirtyroom.py agent clean NAME BRIEF.md
```

`agent` gives an agent the role's rules from `util/cleanroom/roles/`. By default all roles run `auto`: a rotation of Claude Opus 5.5 through [opencode](https://opencode.ai)'s Claude Agent provider, Gemini 4 Neon through its Google AI Ultra plan provider, then Claude Opus 5.5 and Gemini 4 Neon through [Antigravity CLI](https://antigravity.google/docs/cli/reference) (`agy`), all at high effort. It sticks to the current model until a run hits that model's usage limit, records the reset time, and continues the same task on the next model; Opus 5.5 through the Anthropic API (billed per token) runs only while all four are out, and it exits 75 while every model is. `LIBREBLOCK_<ROLE>_MODEL` or `LIBREBLOCK_AGENT_MODEL` overrides any role with an `agy` model (`gemini-*` or `agy:<slug>`), an opencode `provider/model#variant`, or a [Claude Code](https://code.claude.com) model. `prereview` reviews like `review` but cannot approve. Dirty-room runs are confined to the room, offline, restricted to file tools and `check_spec.py`, and their sessions are deleted afterwards; only the ids of changed drafts come out. Your own instructions for them go in `~/.config/libreblock/dirtyroom.md`. The opencode plugin in `.opencode/plugins/model-rotation` does the same inside every opencode session of the repository and the dirty room: a request to a model at its usage limit goes to the next one, a session where every model is out fails so the runner can switch to `agy`, and an interactive session continues by itself once one resets (`node --test .opencode/plugins/model-rotation`). Clean-room agents run in a worktree under `~/.local/share/libreblock-worktrees` with the dirty room denied; they run in a mount namespace (`bwrap`) where the dirty room and agent transcripts are empty, without your instructions: opencode ones without your opencode config and plugins, `agy` ones without its conversation history (its login stays) and with its own sandbox off, so in-game checks can open ports and displays.

### Rounds

`util/cleanroom/rounds.py` drives specs to promotion. For each `NAME=AREA/ID` it reads `dirty-NAME.md` (the writing brief) and `review-NAME.md` (the review brief) from `--briefs` (default: the room's `briefs/`), then:

1. writes a first draft with an opencode model from `--draft-models`, if there is none;
2. has the review role review it; on a rejection, `--model` (default the review model) revises it against the findings;
3. repeats until a review approves and `promote` succeeds, or `--reviews` reviews or `--steps` steps are spent.

```sh
python3 util/cleanroom/rounds.py --briefs ~/.local/share/libreblock-dirtyroom/briefs hud=ui/hud sky=rendering/sky
```

It resumes from the files: a stopped run continues where it left off, and waits for agents an earlier run left running. Each agent is asked to end with the questions only you can answer; they are logged, and you answer them by adding a ruling to the briefs. It logs each step to stdout and to `rounds-NAME.out` in the briefs folder, reverts a revision that drops a fifth of the draft, and waits out usage limits.

## Audit

Each promotion appends the spec id, draft hash, author, reviewer and game version to the dirty room's `log.jsonl`. Each draft's `.sources` file lists the decompiled files it was written from. `history/` keeps every version of a draft that a revision replaced. Implementations name their spec ids in commit messages and in the spec's `implemented-in`.
