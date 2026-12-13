# MAIN: orchestrator handoff (port/26.4)

State as of 2026-12-11 17:10. Tracked in git (along with `SCOPE.md`). Whoever picks this up: read this file, `SCOPE.md` (the user's own words; only the user's quotes go there), `doc/CleanRoom.md` and the user's global `~/.claude/CLAUDE.md` first. Update this file when anything below changes.

## 1. Project in one paragraph

LibreBlock (repo github.com/360900/LibreBlock, package `org.libreblock`) is a GPLv3 hard fork of Minosoft, a Kotlin Minecraft Java client. Goal: full vanilla parity, built clean-room. Branch `port/26.4` moves the client from 1.20.4 to Minecraft 26.4 (protocol 778) only. Singleplayer and tests use Pumpkin (Rust server, black box) through ViaVersion. The UI is Minecraft-like, not oneDesign.

## 2. My role (the main session)

- **Dirty-side orchestrator.** I may read the dirty room (decompiled 26.4). I write **no client implementation code**. I never read decompiled code in the main session and never copy dirty-room text anywhere clean.
- I write briefs, run the spec pipeline, launch clean implementation agents, review their results (diff, screenshots, report), merge, test, commit, and keep tooling, docs and memory current.
- The user decides everything (scope, approach, naming). I propose; I don't expand scope.
- **Models:** user, 2026-12-11: "Remove gemini and google related stuff from this project" and "antigravity etc I cancelled it all" (see `SCOPE.md`). Implemented as model `auto` in `dirtyroom.py`: `ROTATION` = `anthropic/claude-opus-5-5#high` (API key, per token) since 2026-12-13, when the Claude subscription ran low; before that it was `claude-agent/opus#high`. `LAST_RESORT` = `commandcode/gpt-6.2-sol#max` (user, 2026-12-13: "use commandoce gpt 6.2 sol max"), declared in `.opencode/opencode.json` because the opencode catalog lacks it. A "credit balance" error counts as a limit. Keep both lists identical in `dirtyroom.py` and the plugin below. `pick` sticks to the current model (`~/.local/state/libreblock/agent-model`) until a run hits its limit; the reset time goes to `limits.json` there, and the same task continues on the next model in the same process. With everything out the agent exits 75 (rounds.py waits 10 min; the fleet requeues impl jobs and holds 10 min). Clean opencode agents run in `bwrap` with the dirty room and `~/.claude/projects` empty, with `XDG_CONFIG_HOME=~/.local/state/libreblock/clean-opencode` (no user plugins or AGENTS.md, question tool denied). Resuming a worktree with changes adds a "continue" note. Orchestrator rotation: `.opencode/plugins/model-rotation` (also loaded by dirty agents via `DIRTY_OPENCODE`): its model-resolve hook sends requests for a limited model to the next one, its retry hook records limits from 429s in the same `limits.json` and vetoes retries when every model is out; an interactive root session then gets a "continue" prompt when the first model resets. Tests: `node --test .opencode/plugins/model-rotation`.
- **Agent count:** user, 2026-12-10: up to 100 agents at once, scale dynamically to resources, "you are in charge". The fleet scheduler (section 5) does this.

## 3. Hard rules (from the user, all still in force)

- Pushing: user, 2026-12-11 on thinx: "You can push and merge on your own" (tested merges into `port/26.4` and its push). Anything else (force push, other branches, tags, releases) still needs their confirmation.
- Conventional Commits, split by topic. No co-author, "assisted by" or AI attribution anywhere.
- Never create CLAUDE.md or AGENTS.md. `MAIN.md` and `SCOPE.md` are tracked in git (not ignored). SCOPE.md holds only the user's quotes; subagents must never touch `SCOPE.md` or `MAIN.md`. Check them after agents finish.
- No em dashes in anything written to the user. Talk to the user tersely, end with what changed and what they must decide.
- Clean up what you create (worktrees, temp dirs, scopes, screenshots, daemons).
- Treat the user's personal info as private.
- Verify UI headless (Xvfb on displays 120-199, never the user's screen). Strip `DISPLAY` and `WAYLAND_DISPLAY` from every agent (an agent once popped a crash dialog on the user's screen).
- Docker is allowed for packaging tests; never touch the user's containers.
- Never weaken or skip tests to make things pass. Agents that regenerate expected values from their own code get sent back (see the movement case in section 8).
- Mojang-derived files stay in the dirty room, never in `/tmp`, the scratchpad or the repo. Never ship Mojang files.
- A second session the user supervises (assets, translations, default pack) commits on `port/26.4` in the same working tree and may edit SCOPE.md. **Never** `git add -A`, `git reset --hard`, `git stash`, `git clean` in the main tree. Stage only the files in the patch you apply. Don't touch that session's worktrees or uncommitted files.
- Process safety: never `pkill -f`/`killall`, never kill by pattern. Kill by saved PID or stop a known scope (`systemctl --user stop lb-NAME-*.scope`). Agents killed each other once via pgrep patterns.
- Memory safety: every heavy process (agents, gradle, test clients, Pumpkin, Xvfb) runs in a capped scope via `lb-run.sh` (section 4). oomd once killed the user's terminal tab.

## 4. Locations

| What | Where |
|---|---|
| Machine | `thinx` since 2026-12-11 (moved from `red`: user, "That computer has 64 GB of RAM and is also running the agent which generates the audio files"). The user may switch back and forth ("Don't delete anything here"): move with `orchestrator/migrate.sh HOST` (copies only), resume from `orchestrator/handoff.md` (copied to the repo root). Pause the fleet with `orchestrator/fleet/pause` (starts nothing new; running agents go on) |
| Repo / main tree | repo root (branch `port/26.4`) |
| Clean-room tooling (in repo) | `util/cleanroom/dirtyroom.py` (agent launcher, roles), `rounds.py` (spec driver), `check_spec.py` (spec format checker, valid `AREAS`), `roles/` (role prompts), tests `test_*.py`; docs `doc/CleanRoom.md` |
| Dirty room (decompiled 26.4, never readable by clean agents) | `~/.local/share/libreblock-dirtyroom/` : `versions/26.4/src` decompiled, `drafts/<area>/<id>.md` spec drafts, `reviews/`, `rounds/<spec>.md` last review copy, `public/26.3/` public protocol wiki, `scratch/`, `tools/` (vineflower, check_spec copy, TEMPLATE.md), `log.jsonl`, `SCOPE.md` (dirty-side copy) |
| Spec-writer instructions | `~/.config/libreblock/dirtyroom.md` (adjusted copy of the user's CLAUDE.md) |
| Orchestrator (mine, inside the dirty room) | `~/.local/share/libreblock-dirtyroom/orchestrator/`: `briefs/` (dirty-NAME.md, review-NAME.md, clean-NAME.md, their `.out` logs, `rounds.out`), `fleet.py` + `fleet/` (queue, events, state.json, pid, fleet.out), `briefgen.py` + `specs-2.json`, `clean-template.md`, `future-specs.md` (follow-up backlog), misc helper scripts |
| Promoted specs (clean agents read these) | `~/.local/share/libreblock-specs/<area>/<id>.md` (front matter `status`, `implemented-in: ["hash", ...]`) |
| Agent-facing tools (clean agents may use; never name dirty paths in briefs) | `~/.local/share/libreblock-tools/`: `lb-run.sh`, `lb-share` (percent of RAM for lb.slice, per machine; 72 on thinx, lower it if the audio model needs the RAM), `pumpkin-local.sh PORT DIR` (local 26.4 Pumpkin, offline, op level 4), `lb-xvfb.sh DIR` (Xvfb on a free display 120-199; agents used to share displays and type into each other's clients), `agent-inputs/` (patches handed to agents), `reports/`, `water-ref/` |
| Clean agent worktrees | `~/.local/share/libreblock-worktrees/impl-NAME` (detached at the HEAD they started from) |
| Memory notes | `~/.claude/projects/<repo-slug>/memory/` (index MEMORY.md) |
| Scratchpad | session scratchpad under `/tmp` (tmpfs, lost on reboot; clean agents can read it, so no Mojang data there) |

### lb-run.sh and lb.slice

`lb-run.sh NAME MEMMAX CMD...` runs CMD in `lb-NAME-<epoch>.scope` inside `lb.slice`. The slice caps all agents together: MemoryHigh = (share-8)% and MemoryMax = share% of RAM (share from `lb-share`), MemorySwapMax 6G, ManagedOOMMemoryPressure=auto (no pressure kills). Implementation agents get 10G, spec runners 3G, my test runs 6G.

## 5. The pipeline

### 5a. Specs (dirty side)

1. I write `briefs/dirty-NAME.md` (what the spec must cover, `id area/id`, cite promoted specs) and `briefs/review-NAME.md` (what the reviewer checks, rejection rule, rulings). Generate them with `python3 orchestrator/briefgen.py some.json` where each entry is `"name": ["area/id", "covers...", "checks..."]`. Areas must be in `check_spec.py` AREAS (rendering, ui, inventory, physics, world, entity, protocol, data, command, sound, light, combat, ...).
2. `rounds.py` drives a spec: `auto` first draft, then review and revise until a review approves; then it promotes into `~/.local/share/libreblock-specs`. Log lines go to `briefs/rounds.out` ("promoted", "questions from dirty/review", "stuck").
3. **Questions from agents:** answer by appending `Ruling (do not reopen): ...` to both `dirty-NAME.md` and `review-NAME.md`; the driver rereads briefs each step. Delete stale rulings that cause loops.
4. Manual run: `cd repo; setsid nohup ~/.local/share/libreblock-tools/lb-run.sh roundsN 8G python3 util/cleanroom/rounds.py --briefs ~/.local/share/libreblock-dirtyroom/orchestrator/briefs --workers N --parallel N --model auto --draft-models auto name=area/id ... >> briefs/rounds.out 2>&1 < /dev/null &`.

### 5b. Implementation (clean side)

- Launch: `env -u DISPLAY -u WAYLAND_DISPLAY LIBREBLOCK_CLEAN_MODEL=auto setsid nohup ~/.local/share/libreblock-tools/lb-run.sh NAME 10G python3 util/cleanroom/dirtyroom.py agent clean impl-NAME briefs/clean-NAME.md > briefs/clean-NAME.out 2>&1 < /dev/null &` from the repo. `dirtyroom.py` makes the worktree, runs the picked model headless with the dirty room hidden (opencode: `bwrap`).
- `dirtyroom.py` streams events and writes the final response to stdout when the agent finishes; `.out` stays empty until then. Liveness = PID alive.
- Brief template: `orchestrator/clean-template.md` (SPEC placeholder). Every brief says: stay in the worktree, don't touch SCOPE.md or MAIN.md, don't commit, apply only named patches, stop only own PIDs, one gradle build at a time, Pumpkin via `pumpkin-local.sh` on ports 25700-25799, Xvfb displays 120-199, run `./gradlew test integrationTest`, report differences, tests, in-game check, unclear spec points.
- Briefs never contain dirty-room text or paths.

### 5c. Fleet scheduler (dynamic agent count)

- `orchestrator/fleet.py`, running as PID in `orchestrator/fleet/pid` (started with `cd repo; setsid nohup python3 .../fleet.py >> fleet/fleet.out 2>&1 < /dev/null & echo $! > fleet/pid`). Start only one instance.
- Queue: append `spec NAME` or `impl NAME` lines to `fleet/add` (`!impl NAME` puts it first); the fleet moves them into `fleet/queue`, which only it writes (writing the queue directly lost lines in a race). Needs `briefs/dirty-NAME.md` or `briefs/clean-NAME.md`; a pre-written clean brief means the fleet won't auto-queue the impl on promotion, so add it by hand.
- Every 2 s it starts queued jobs while lb.slice has room: headroom = min(90% of slice MemoryHigh minus non-cache usage, MemAvailable minus 3G) minus 3G for each implementation agent younger than 5 min. A spec job needs 350M, an impl job 4G and cpu.pressure avg60 < 75. Max 100 `dirtyroom.py agent` processes; up to 4 spec starts per pass, 20 s between impl starts. Exit 75 (quotas exhausted) requeues the job and holds all starts 10 min.
- When a spec of a `dirty-NAME.md` brief is promoted and has no `clean-NAME.md`, it writes one from the template and queues `impl NAME`.
- When a job exits it stops the job's scope (kills leftover Gradle/Kotlin daemons) and logs `finished`.
- Events: `fleet/events`. Running jobs: `fleet/state.json`. A restart forgets running jobs (their scopes then aren't auto-stopped; stop them after merging).

### 5d. Merging a finished implementation agent (me, manual)

1. Read `briefs/clean-NAME.out` (the report). Look at its screenshots. Check which existing tests it changed (`git -C W diff HEAD --stat | grep -E "Test|IT"`); expected values changed without a spec reason = send back.
2. `W=~/.local/share/libreblock-worktrees/impl-NAME; git -C $W add -N .; git -C $W diff HEAD --binary > patch`
3. In the main tree: `git status` (other session's files may be there), `git apply --3way --binary patch`, `git reset -q`.
4. `timeout 1500 ~/.local/share/libreblock-tools/lb-run.sh test 6G ./gradlew -q test integrationTest`.
5. Stage only the patch's files (`grep '^diff --git' patch | awk '{print substr($3,3); print substr($4,3)}' | sort -u | xargs git add -A --`), commit `feat(area): ...` with body `Spec: area/id`.
6. Set `implemented-in: ["hash"]` (and `status: implemented` when complete) in the promoted spec.
7. `git worktree remove --force W`, stop its scope, delete its `/tmp` dirs, log its out-of-scope findings in `future-specs.md`.
8. If the apply conflicts: restore only the patch's files one by one (`git checkout HEAD -- f`, or rm if new), save the patch to `~/.local/share/libreblock-tools/agent-inputs/`, and launch a port agent that applies it on the new HEAD (as done for block events).
9. zsh doesn't word-split `$var`; use while-read loops or `${=var}`.

### 5e. Watching

I keep Monitors on: `fleet/events` (finished / queued impl / errors), `briefs/rounds.out` (promoted / questions / stuck / exit != 0), manual agent PIDs, and the journal for OOM kills (`journalctl --user -f | grep -iE "oom-kill|oomd killed|Out of memory"`). Monitors expire after 30 min; re-arm them.


### 5e. Cloud implementer

A cloud Claude agent (user's, separate machine) takes jobs too. It gets specs and briefs from the private repo `360900/libreblock-cloud` (local copy: `orchestrator/cloud/bundle`, instructions `HANDOFF.md`). To give it more jobs: copy briefs (with `~/` paths) and new specs into the bundle, add names to `briefs/ORDER`, commit and push there, and drop them locally (`-impl NAME` into `fleet/add`).
- It pushes `cloud/NAME` with the code plus `.cloud/NAME/` (report, screenshots, optional `parent` for stacked data jobs).
- `merge/cloud.sh NAME` turns that branch into worktree `impl-NAME` and the report into `briefs/clean-NAME.out`; then review and `merge.sh` as usual.
- Push `port/26.4` after every tested merge (user, 2026-12-11), so its jobs start from current code. The user approved only this exact command string, so run it verbatim as its own call: `cd /srv/vault/Projects/OpenBlock; git push -q origin port/26.4 && git log --oneline origin/port/26.4 -1`.
- Its first 11 jobs: the five data jobs (stacked in order), player-slots, mob-client-ticks, effects, entity-interpolation, command-arguments, advancements-stats.
## 6. Status (2026-12-11 03:30)

### Commits

- Pushed to origin up to `bd96b2397` (user approved 2026-12-11).
- **Local, not pushed (needs the user's OK):** everything after `bd96b2397` (`git log origin/port/26.4..HEAD`).

### Promoted specs and implementation state

| Spec | State |
|---|---|
| protocol/* (chunk-format, entity-metadata, item-components, login-flow, packet-changes, packets-*), block/*, entity/types, world/level-events | promoted earlier; implemented in earlier commits |
| world/block-events | implemented, 579d086b5 |
| physics/movement | implemented, de4a335d4 (riptide, vehicles, passengers, horse jump left for physics/vehicles) |
| ui/hud | implemented bb9ebf80b + 2f18b45a1 (gaps: attack strength, portal/nausea overlays, totem animation, durability bar formula, scoreboard formats) |
| rendering/block-entity-models | implemented 56346198b + a05d2a1ee (gaps: dragon head) |
| rendering/sky | implemented, bd96b2397 |
| rendering/particles | paused worktree preserved; `impl-particles` queued in fleet to continue |
| inventory/containers | paused worktree preserved; `impl-containers` queued in fleet to continue |
| rendering/entity-models | paused worktree preserved; `impl-entity-models` queued in fleet to continue |
| rendering/maps | promoted 2026-12-10 23:18; auto-queued by fleet (`impl-maps`) |

### Bug-fix agents

- `impl-fixes-1`: merged and pushed as `977108c83`.
- `impl-fixes-2`: merged and pushed as `4b62a2bb3`.
- `impl-fixes-3` (running in fleet): dragon head offsets, first-person held items, 3D campfire/shelf items, command parser `.`/spaces, armor.chest slot mapping.

### Specs in the dirty-room pipeline (`auto` via fleet)

- Batch 1+2 (25 specs) + Batch 3 (25 specs in `specs-3.json`: item/client-behavior, ui/social-accessibility, ui/advancements-stats, ui/debug-overlay, ui/multiplayer-realms, ui/options-video, ui/book-sign-edit, ui/title-loading, rendering/skins-capes, rendering/shaders-core, rendering/block-breaking-outline, rendering/item-glint-dye, world/time-weather-sync, world/waypoints, world/biome-blending, entity/interpolation-tracking, entity/combat-visuals, fluid/client-rendering, block/client-prediction, data/translations-fonts, data/nbt-text-components, protocol/cookies-transfers-links, ui/dialogs, sound/music-jukebox, other/client-lifecycle-telemetry).
- Plus 7 implementation jobs queued (`fixes-2`, `sky-port`, `maps`, `particles`, `containers`, `entity-models`, `fixes-3`); each promoted spec auto-queues its implementation agent.

## 7. What I will do next (and you should)

1. Keep the monitors armed (section 5e). On each `finished` event or manual-agent exit: merge per 5d, or send back with a focused follow-up brief.
2. Answer spec-agent questions with rulings (5a.3). Watch for "stuck".
3. Keep the queue fed so resources stay used: when the spec queue runs low, write more briefs (briefgen.py) for uncovered areas. Not yet covered: item/client behavior details, ui/social and accessibility (narrator), rendering/shaders beyond post effects, player skins/capes if not in entity-models, world/time sync, waypoints, and Pumpkin-side gaps (user: "If Pumkin has missing features, we can add implement them and maybe create PRs upstream"; propose before starting).
4. Work the backlog in `orchestrator/future-specs.md` (fixes found by agents: first-person held items missing, flat 3D items stub, dragon head, particles citing rendering/sky, etc.). Queue bug-fix agents for them via `clean-fixes-N.md` + `impl fixes-N`.
5. Ask the user before each push. Report merges tersely.
6. When the user reopens their apps, set `~/.local/share/libreblock-tools/lb-share` back to 58.
7. Keep memory notes current (section 4 path), keep `SCOPE.md` to the user's quotes, keep this file current.

## 7b. Goal: drop client.jar

User, 2026-12-11: "we must ditch client.jar as soon as we can (not yet if it's really needed)". It feeds (1) `VanillaData`: data-generator reports (block states, registry and packet ids, item default components, built-in data pack) and (2) the asset fallbacks `JarAssetsManager` and `IndexAssetsManager` for everything the default pack lacks (`doc/MissingAssets.md`). Removing (2) needs full default-pack coverage (assets session); removing (1) needs own data. Route A chosen (own tables from clean-room specs). Checked prior art 2026-12-11: Pumpkin's `assets/NOTICE.md` marks its blocks/items/entities/fluids/properties data as Mojang's under the EULA, not GPL; ArticData, mcmeta and PrismarineJS minecraft-data are likewise extracted from the game. None is clean, so none is reused. Specs queued (`specs-5.json`): data/builtin-registries, data/sound-events, data/block-states, data/item-defaults, with targeted clean briefs; `impl jar-packets` builds packet ids from the promoted protocol specs. Entity ids come from entity/types. After all merge: remove the generator path, then the asset fallback once the default pack covers everything.

## 8. Lessons that cost time

- Agents regenerated ~37 physics test expectations from their own code; caught at review, sent to a verify agent that justified each value by spec rule and fixed 3 code bugs. Always check changed expected values.
- Agents shared state across threads (entity push on the ticker thread). Ask where new code runs.
- Leaked Gradle/Kotlin daemons stay in a finished agent's scope (up to 5 GB); stop the scope after merging (the fleet does it for its own jobs).
- `memory.current` of the slice includes page cache; the fleet subtracts `file` from memory.stat.
- Writing `pgrep` output to a pid file can capture extra PIDs; use `$!`.
- An older conflict: a patch made on an old commit failed to apply after renderers were rewritten; a port agent fixed it in one pass.
- The ui/screens agent drew vanilla's title logo, "Java Edition" and splashes (loaded through the client.jar fallback) because specs aim at parity and no rule named the brand. The roles now forbid Minecraft/Mojang branding, and `impl branding` replaces it and blocks branding assets in the vanilla fallbacks.
- Agents hit their own 10G cap: the test client's JVM defaults to a quarter of RAM (~7.7G) next to the idle 3G Kotlin daemon. Briefs now start it with `JAVA_OPTS=-Xmx2G`.
- `/tmp` is RAM (tmpfs) and the Claude Agent provider keeps each agent's scratchpad there (~250M each, screenshots and client data); 34 merged agents' scratchpads held 4.3G. `merge.sh` now deletes the agent's scratchpad with its worktree.
- Three agents were killed at their 10G cap on 2026-12-11 (light-engine, title-loading, translations-fonts). The kernel report showed the test suite running with the agent's client and server still up: Kotlin daemon 3.3G, Gradle 1G, test JVM 2.5G, client 2.1G, Pumpkin 0.4G. The per-agent cap is now 12G (`fleet.py`, briefs); the fleet still starts one only with 8G free.
- A merged agent's shader used fog symbols that an earlier merge had removed; tests passed, but joining showed a black screen (pushed 2026-12-11, fixed in a9d98989d). `GLSLShaderCompileTest` now compiles every shader with shaderc in `./gradlew test`, so merges catch this.
- Merges on 2026-12-11 left the client joining to a black window (texture unit overflow after the textures merge, fixed in d245bb734), then rendering every block as the missing texture (atlases built from the wrong assets). Agents check the game on their own older base, and the merge tests start no client. After a merge that touches rendering, join the server on the merged head yourself, or have the next agent do it first.
- Test server (user, 2026-12-12: Pumpkin dropped): `server-local.sh PORT DIR` downloads and runs the publisher's own server (`LB_SERVER_VERSION`, default 26.4; newest JDK in /usr/lib/jvm or `LB_SERVER_JAVA`), offline, allow list off, ops every joining player via `DIR/console`. `pumpkin-local.sh` now just calls it. Clean agents run it as a black box and never open the jar. Singleplayer moves to a downloaded Fabric server with Lithium and FerriteCore (job singleplayer-fabric).

## 9. Quota outage (2026-12-11 03:18)

- Snapshot of every worktree with uncommitted work: `orchestrator/backups/2026-12-11-0330/` (`impl-*.patch` + `BASES`, the commit each applies to).
- The repo's `.opencode/opencode.json` denies `*libreblock-dirtyroom*` to opencode sessions in the repo (keeps clean agents out). An opencode orchestrator session needs the user's OK to work around it.

## 10. Restart and merge round (2026-12-11 15:30 onward)

- `lb-share` 80 (user: no other apps open; 85 caused 7 global OOM kills). My test runs use 8G (6G got oomd-killed) and `--no-daemon` (a shared Gradle daemon dies with the agent scope that started it).
- `dirtyroom.py`: opencode runs that fail on `database is locked` / `Failed to execute statement` (many standalone servers share one opencode DB) or stay silent for 90 min (`IDLE`, killed with their process group) rerun up to 5 times in the same worktree. Fleet requeues jobs killed by a signal (OOM) twice (`KILLS`). oomd kills the scope with the most reclaim when the whole user@ service passes 80% memory pressure, so the fleet now needs 8G free per impl start (RAMP 5G); on restart it adopts the jobs in `state.json` (exit code unknown, logged as `exit ?`, never requeued: check `clean-NAME.out` and the journal).
- Merging: helper scripts in `orchestrator/merge/` (work files under `/tmp/opencode/merge/`) (`merge.sh NAME "subject"`: patch, `git apply --3way`, tests, commit with `Spec:`, `implemented-in`, remove worktree; `queue.sh FILE`; `watch.sh` waits for fleet/rounds events). Merged: fixes-3 `58a952b48` (no Spec line, multi-spec), waypoints, controls, sound-engine. 20 finished agents conflicted with HEAD: their `clean-NAME.md` is now a port brief (rebase onto port/26.4, resolve, retest; originals in `briefs/orig/`), queued at the front. Merge each when it finishes; conflicts again = port again.
- Merge review rule used: changed existing test expectations must cite a spec rule (checked: interaction, block-prediction fatigue 0.3^(a+1), riding tests, fluid, sound).
- 16:58: a Claude Code session took over the orchestrator from opencode (notes in the untracked `handoff.md`). Merged recipe-book and debug-overlay; maps, ambient and post-effects conflicted again and went back as ports. Queued `fixes-4` first (EntityPushPhysics `ConcurrentModificationException` crash, lost join message) and specs `entity/mob-client-ticks` and `inventory/player-slots` (`specs-4.json`). Merged agents' gaps are in `future-specs.md`.

## 11. thinx (2026-12-11 23:15 onward)

- Fleet limits here: per-agent cap 16G (14G got entity-models-2 killed once it hosted the Kotlin daemon) (one was killed at 12G: test worker 3.8G, Kotlin daemon 3.3G, client 2.1G), CPU threshold 60 (`CPU` in `fleet.py`). 12 agents put the load average at 97 on 20 cores and timing tests failed (`PixLyzerLoadingTest` "blocks integrated", 15 s): rerun those with `RETEST=1 merge.sh NAME "subject"`.
- `LB_CPUWEIGHT=N lb-run.sh ...` sets the scope's CPU weight; `merge.sh` runs its tests with 2000, ahead of the agents.
- `orchestrator/joincheck.sh DIR` builds the main tree, joins the local test server on a private display and writes `DIR/join.png`; the client keeps running (display in `DIR/display`) until `systemctl --user stop 'lb-joincheck-*.scope'`. It copies the user's asset cache; `NOPACK=1` leaves the default pack out, which is what agents see while the `pack-1` download fails. Check both.
- `rv.sh` flags added `DepthFunctions.LESS*` and negative polygon offsets: depth is reversed since dbd77327e.
- Agents that finish on an old base (the fleet resumed their original brief) conflict: dry-run with `git apply --cached --3way` on a temporary index (`GIT_INDEX_FILE`), then `port.sh NAME`.
- When the quota runs out mid-port, a worktree can be left inside a rebase with conflict markers; the port brief's step 1 would commit them. Before requeueing, check `rebase-merge` in its git dir and `git rebase --abort`.
- `Model unavailable: anthropic/claude-opus-5-5`: the paid fallback does not work on thinx, so agents stop when Claude Agent hits its limit (resets are in `limits.json`); requeue them after the reset.
- The Kotlin daemon ran out of its 3G heap in agents and in a merge test run; `gradle.properties` now gives it 4G.
- 2026-12-12 01:45 to 02:33 nothing finished: lb.slice sat at its `memory.high` (39G), where the kernel throttles every process in it (`memory.pressure` some 98%). Causes: eight agents grown to 4-10G each, my test run, and a 5G Kotlin compile daemon. The fleet now counts every running implementation agent as at least 5G (`PEAK`) and keeps 9G for merge tests (`TESTS`; their scope is capped at 12G since the in-process compile got one killed at 8G); the fleet monitor reports slice `memory.pressure` avg60 of 30 or more. When it does: stop leftover `lb-test-*` scopes first (a timed-out `merge.sh` leaves its Gradle and test JVMs running).
- The Kotlin compile daemon is shared by every Gradle build of the user and reused whenever its heap is big enough (kotlinlang.org/docs/gradle-compilation-and-caches.html), so all agents and merge tests compiled in one 4G JVM: compile OOMs and 400% CPU. Agents (role `clean.md`), `merge.sh` and `joincheck.sh` now pass `-Pkotlin.compiler.execution.strategy=in-process -Dorg.gradle.jvmargs=-Xmx5G`.
- `mj.sh NAME "subject"` is the whole merge step: `merge.sh`, one retest when tests (not the compiler) failed, then `joincheck.sh` (set `JOINDIR` to a scratch prefix). A first failure keeps its log (`NAME.test.1`) and failing result files (`NAME.fail1/`) in `/tmp/opencode/merge`: read them, a flaky test may be a real race.
- `orchestrator/gpucheck.sh DIR` joins the local server with the installed build on the real GPU: a private headless `kwin_wayland --virtual --xwayland` with its own runtime dir and D-Bus session, so nothing of the desktop session is touched. It writes `DIR/gl.txt` (renderer), `DIR/client.log` and `DIR/gpu.png`. `mj.sh` runs it after the join check when `kwin_wayland` exists (`NOGPU=1` skips it) and stops its scope. Agents and `joincheck.sh` only ever render with llvmpipe, so this is the only check of vendor-specific shader paths.
- `server-local.sh PORT DIR` always gives the test server a command console (`echo "cmd" > DIR/console`). The GPU check uses it: `GPUHOOK=script` runs as `sh script DIR` before the screenshot, and `mj.sh` defaults to `orchestrator/gpuhook-mobs.sh` (pig, cow and zombie in front of the player), because xdotool keys unfocus the client inside the headless kwin.
- Second worker on `red` (user, 2026-12-12): its own scheduler in `~/.local/share/libreblock-red` there (a copy of `fleet.py`: one agent at a time, 13 GB cap, CPU weight 20, because red is also a desktop). Queue a job by copying `briefs/clean-NAME.md` to red's `libreblock-red/briefs/` and appending `impl NAME` to its `fleet/add`; its events are in `fleet/events` there. When it finishes, `merge/red.sh NAME` brings red's uncommitted worktree into `impl-NAME` here with the report, then review and `mj.sh` as usual. Before queuing on red, run `orchestrator/red/sync.sh` (fast-forwards red's repo and copies the current specs there; red's first job of a new spec failed for lack of it). Two more implementers on other machines (agents B and C) work like the cloud agent (5e), each from its own lane file `briefs/LANE-b` / `LANE-c` in the bundle.
- Third worker `tarik@server` (user, 2026-12-12; 8 cores, 14 GB, AMD iGPU): same layout as red (`~/.local/share/libreblock-red/` with its own fleet.py: MAX=1, impl cap 8G, lb-share 60: at 90 the kernel killed the desktop session there). Queue: `red/sync.sh tarik@server`, copy the brief with "capped at 11 GB" to its `briefs/`, `impl NAME` to its `fleet/add`. Import: `H=tarik@server merge/red.sh NAME`. Red is on hold (user, 21:33) until the user says to go back.
- Messages with the bundle implementers (user, 2026-12-12: "no need to communicate regularly"): `messages/` in the bundle repo, protocol in `messages/README.md` (`to-all/`, `to-<agent>/` written by me, `from-<agent>/` written by them; one file per message, never edited). `merge/msgs.sh` pulls the bundle and prints messages not seen yet; run it when importing a `cloud/*` branch or when a lane has gone quiet.
- `unmerge.sh NAME` takes a merge commit that failed its join check out again (HEAD only, refuses a pushed head) and puts the work back into a fresh `impl-NAME` worktree, since `merge.sh` drops the worktree on success; then `followup.sh NAME < problem.md`.
- More merge helpers: `followup.sh NAME < problem.md` sends a finished agent back with a review follow-up (report kept as `.out.runN`); `undo.sh NAME` takes an applied patch out of the main tree after TESTS FAILED (merge.sh leaves it applied for `RETEST=1`).
- A monitor on `tail -F fleet/events` missed an event once; the current one polls the line count every 15 s.
