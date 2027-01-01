# OpenBlock scope

## Original request (2026-12-08)

> Purpose: Create a fork that is stable, performant, robust and more than par to Minecraft.

> Tasks: We'll make a proper launcher. We'll create proper installation methods for different platforms. We'll make the in-game UI authentic and beautiful (not oneDesign. It doesn't fit. Minecraft-like but not so much with our flavor is what we are looking for)

> Use an openly licensed texture pack from minecraft as our default. Stay True etc they look really good but idk if we can use them.

> Bundle a minecraft server for singleplayer (paper/spigot/etc) lightweight. Have all the features minecraft has. Versions, skins etc. There are a LOT, I mean A LOT of bugs right now. We'll constantly debug, fix, improve, add and keep building. See all the issues and pull requests, let's fix them and then start the actual work.

> We need to have our mod integration BUILT-IN TO THE GAME (like fabric but mods will be version-agnostic or at least will be very easy to port to newer versions).

> We'll support texture packs, data packs and shaders (iris-/optifine-like)

> FULL MINECRAFT PARITY. NOT JUST WHAT I SAID. FULL. ALL.

## Direction (2026-12-08, after the packaging work)

"To keep our workload at minimal, we'll keep (or install) older server versions for older worlds/saves and we'll always aim to keep the client up-to-date with the latest minecraft version. Since our client is viaversion-ed, we'll be able to play older worlds/saves and servers.
Your task will be to reverse engineer and cleanroom implement everything. Highest performance and quality is mandatory. Compatibility with mods (that don't break with updates) is mandatory. Compatibility with Neoforge and Fabric mods and modpacks is mandatory (seeing sinytra connector will help). We'll have our own mod loader but LibreBlock will also have fabric and neoforge support. We'll support texture packs and shaders like iris/optifine. Like Distant Horizons, we'll have LOD. Settings (including LOD) will be automatically adjusted at start to user hardware. We will, like Prism Launcher, download mods and modpacks and organize them, edit their configs, etc except ours will work in-game. If our client is modded and we are playing singleplayer, we'll host moddable servers (there was a high-performance server that worked with mods but I can't remember its name. LibreCraft will also have a feature to install, use and manage plugins for singleplayer servers unlike minecraft. We'll connect to spigot/bukkit/etc (it will be like our mod-downloader). The server I'm talking about could, as far as I remember, load both plugins and mods.
We'll have a realms alternative. We should use e4mc if possible (integrated into the game). It will be free, of course, but I can't figure out how the server will be up-to-date for anyone like realms to avoid desync without having a server that hosts the game.
We are aiming 1:1 minecraft parity with our own flavor, cleanroom and libre so this will involve a lot of reverse-engineering, research, implementation, debugging and fixing. Use subagents to accelerate this as much as possible and delegate their work continuously. opencode subagents will come in handy because deepseek v4.1 flash latest is extremely fast and you'll use the fast variant from command code for extra speed.
Nothing will be half-baked. Everything will be punctiliously and carefully thought-out and implemented. The user-experience and the user-interface will be carefully engineered and beautiful. This can take years, I don't care. You are doing a hard work here by making subagents do the hard work flawlessly for you to utilize."

## Decisions

Answers to questions asked during the session:

- Rebrand: "Full rename" (packages to `org.openblock`).
- Protocol: "Latest + ViaVersion" (implement the latest protocol natively, embed ViaVersion for older servers).
- Singleplayer backend: "Pumpkin (Rust)".
- Default assets: "Fully free by default" (no Mojang download needed).
- Tooling: "I'll install both" (Xvfb and JDK 21 installed system-wide).
- Test server: "Yes, accept EULA" (local Paper 1.20.4 on localhost for testing).
- kutil out-of-memory bug: "Vendor kutil until it's patched upstream".
- Feature order (asked which feature to start first): "any order works, really."
- Pushing to github.com/360900/OpenBlock: "yes"; repo setup: "Public standalone repo".
- Upstream PR #42 (options menu): "Merge and fix (Recommended)" (merge, then vanilla two-column layout, language names from language files, shared scroll list).
- Logo (asked whether to provide a new one): "Prototype some options and present what you come up with".
- Logo pick (shown concepts A cutaway, B open box, C window block): "A (teal) is absolutely beautiful."
- Pushing the options menu and fix branches: "Yes"; deleting the empty design artifact: "Yes".
- Pushing the logo commits: "yes". Logo at the top of the README: "with the beautifully colored text you designed in the artifact too".
- Merging into master (asked whether to merge or open a PR): "merge".
- App ID (asked which to use): "I got the libreblock.org domain". Asked whether to rename the project: "Rename to LibreBlock".
- Install formats now: "Flatpak (Recommended), AUR (Recommended), deb + rpm (Recommended)" (Windows + macOS not picked).
- "I renamed the repository so update git" (github.com/360900/LibreBlock).
- Docker for packaging tests: "you can. don't touch my containers." Maintainer contact for deb/rpm: "contact@libreblock.org is good". Store screenshots: "no need for screenshots for now. game will undergo drastic changes anyway". Pushing rename-libreblock and merging into master: "yes".
- Pushing the packaging commits: "yes". First release tag: "v0.1.0-alpha". AUR version bump and Flathub submission: "not yet. stability first. not everything we wanted (minecraft-parity) is built yet so this is just alpha." Filing the flatpak generator plugin bug upstream: "not yet." "Note: before pushing, make sure we also build an AppImage too." "When these are all done, we'll start the actual work."
- Release (asked about pre-release): "ok (not pre-release. just make it release)". Pushing the flatpak fix, test-running the release workflow and moving the tag: "ok". appimagetool in Docker: "ok, I allow appimagetool in Docker".
- Pushing the flatpak CI fix, test-running the release workflow, moving the tag: "ok to 1, 2, 3." Singleplayer servers (asked about the Pumpkin conflict): "Pumpkin for vanilla only plus a Java server for modded." Realms alternative: "whoever opens the world hosts it, and friends join through e4mc. Free, but the world is offline when the host is." Clean room: "set up that split before any reverse-engineering starts."
- Clean room (asked: black-box first, where specs live, Fabric/NeoForge approach, lawyer): "set up Contributing.md. Set up the spec template that will work with AI agents. Implement that check. Create a dirty-room workspace outside the repo. Set up that test harness. No black-box. Specs from tests are public. Specs that came from decompiling stay local. For mod support, our mod loader will have a compatibility layer that translate classes to ours. Sinytra connector is a resource to analyze, not to implement directly. I'll have my lawyer sister review, don't worry about that."
- Clean-room follow-up (asked: push, dirty room on 26.4 while the client is on 1.20.4, spec writer model): "yes"; "LibreBlock will be updated to 26.4."; "spec writers can use opus 5.5."
- Spec writer runtime (asked how to pay for Opus 5.5), first work item = client update to 26.4, pushing: "just claude code. my subscription is active."; "yes"; "yes". Later: "it would be nice if claude code in dirty-room would have my CLAUDE.md (adjusted if needed)"
- 26.4 data source (asked: (A) generate on the player's machine with Mojang's data generator, or (B) own data in the repo): "If it's gonna be clean when we implement it, we can go with A. This project being legal and not taken down is very important. After all, people will still use their Microsoft accounts to log in to play legitimately, just with a different implementation." Old native versions: "Drop the old native versions. The less to maintain, the better. The only reason I decided "latest + ViaVersion" was to minimize the workload." Java 25 and Gradle 9: "Yes, do those."
- 26.4 port plan (branch port/26.4; vanilla data from the player's own server jar and data generator; protocol from public docs; dirty-room specs for the rest; then remove old versions): "go"
- Block data the generator lacks (asked: (A) commit our own table written from reviewed dirty-room specs, or (B) take values from the wiki at build time): "A"
- Role split after every spec loop stayed rejected (asked why I can't read the dirty room; said reading it means I stop writing code): "You are an orchestrator. You are not implementing anything. You let agents do it in a cleanroom environment. You can read the dirty room and fix the pipeline. Also, don't let all the work they had done go to waste." Chose: "I go dirty".
- Spec agents' cost (after dirty-room agents ran out the subscription's limit): "They exhausted my limits very quickly. How much would making them all DeepSeek hurt the process? Maybe little to none?" Chose: "DeepSeek, Opus as gate".
- Usage limits: "whenever my subscription limits are exhausted (like it just did), use commandcode MOAT deepseek v4.1 flash latest until the limits reset. I bought MOAT and a lot of credits just for this project."
- Models: "don't use flash-fast anymore"; "to accelerate the workflow, you can also use opencode go deepseek flash v4.1 latest. note: we didn't need to configure moat. the normal commandcode automatically switches from GOAT to MOAT when the subscription is exhausted."
- Non-clean-room work while specs are written: "while they are working, you work on the launcher, assets, UI/UX etc. everything that doesn't require cleanroom"
- Launcher (asked: in-game menus, classic launcher window, or instance manager): "In-game menus" (the game starts at a Minecraft-like title screen drawn by the engine; JavaFX only for crash and error dialogs).
- Default assets (asked how to get to fully free): "Phase it. Sounds from Mineclonia/VoxeLibre. Own English text, own shaders and fonts at first. We'll replace models and blockstates by time."
- Singleplayer while Pumpkin targets 26.3 (asked: vanilla server meanwhile, wait for Pumpkin, or Pumpkin via ViaVersion): "Pumpkin via ViaVersion will allow us to identify translation quirks and fix them. If Pumpkin has missing features, we can add implement them and maybe create PRs upstream."
- Subagents: "you can use opencode commandcode deepseek v4.1 flash latest as subagents. they are less capable than you but they are significantly faster so you can get multiple things done at once and check their work to accelerate this workflow"
- Sound delivery (asked: GitHub release asset, bundle in the app, or throttled per-file download from Codeberg): chose "GitHub release asset".
- Default font (asked among free pixel fonts, rendered side by side): chose "Galmuri7".
- Vanilla sounds (asked: download them by default as fallback for events the free pack lacks, in the background, or not at all by default): chose "Skip by default".
- Audio (2026-12-11): "audio files are being generated by another agent and music is being done by a friend"
- Machine (2026-12-11): "transfer everything, including yourself and your agents, to tarik@thinx (ssh) [...] That computer has 64 GB of RAM and is also running the agent which generates the audio files with stable-audio-3-medium. We'll leave this machine and transfer our work there. Don't stop your subagents now so nothing is interrupted or lost." Then: "Don't delete anything here, I might switch back and forth in the future"
- Missing assets (after the list in doc/MissingAssets.md; asked about the default pack's vanilla copies, the missing textures, and the non-English languages): "we will override them with our own"; "another free pack if the looks match. if not, we'll look for a pack that looks similar to Minecraft but diverged like stay true and pixel perfect and has all textures we need."; "Plan our own translations. If deepseek's translation is good, we can just use it to do all the translations. Sure, not perfect at first, but a good enough start."
- Follow-up (asked: fill gaps from Pixel Perfection Fidelity, end.txt from Julian Gough's CC0 End Poem or our own, bundle GNU Unifont and which languages, load our replacements only with the default pack): "yes"; "use that"; "all of them. don't let deepseek subagents block your work."; "our default pack must be a merge of them. yes, fix that."
- Singleplayer on 26.4 (no Pumpkin release supports it yet; asked: build from Pumpkin PR #4872 ourselves or wait): "we will build Pumpkin from that PR branch ourselves and publish it as a runtime asset until upstream releases 26.4. We'll create a PR against upstream too"
- Next dirty-room specs (asked: block-entity models, block events, particles) and pushing port/26.4: "1. yes 2. yes".
- Memory and agent count (asked: is memory limiting the work; stop idle Gradle/opencode daemons and raise the agent cap): "I approve. Raise the cap from 3 to 10 agents but first, I'll reboot this machine."
- Next specs after the reboot (asked: entity models, movement and physics, HUD and screens, sky/fog/weather): all four picked.
- GPU: asked for dGPU, then: "Nevermind the dGPU, then. Running it on iGPU is not going to be a problem that we'll optimize the game anyway."
- Models: "Until I say otherwise, replace all models in the workflow with opus 5.5."
- Models, 2026-12-12: "I have a free fable reset. Switch all models to fable temporarily. (fable 5.2)"
- Models, 2026-12-12 15:15: "switch all models back to opus. leave no fable."
- Terrain, 2026-12-12 (asked whether to rewrite the terrain vertex path for quad deduplication: texel buffers, per-face records, a different light packing): "I want it."
- Coverage audit, 2026-12-12 (asked after a time estimate for the scope: a dirty-room map of every client feature area against the specs): "yes"
- Coverage audit scope calls, 2026-12-12 (asked: 1. world list and creation for the bundled singleplayer server, 2. narration, 3. in-world game rules and world options screens and quick play, 4. older-version file upgrades, regional notifications, crash report, texture dump and profiling formats): "1. They are wanted. 2. Yes. 3. Yes. 4. LibreBlock's own choice but I don't think we would need to change much"
- Singleplayer server control, 2026-12-12 (asked: A. the server management protocol with operator commands as fallback, B. operator commands only, C. an own LibreBlock channel): "A. I suspect Pumpkin won't be enough. What would be the best replacement for performance? Paper? Folia? Bukkit/Spigot or something else for modded+plugins?"
- Singleplayer backends, 2026-12-12 (asked: Fabric only, Fabric plus Paper, or a hybrid next to Pumpkin): "No hybrid. For manageability, let's just use NeoForge/Fabric + Lithium, FerriteCore etc." Then: "Should we aim for NeoForge or Fabric when we are building the translation layer?"
- Translation layer, 2026-12-12 (asked: 1. a feasibility study of popular mods first, 2. the legal question of re-creating the game's class and method names as an interface): "1. yes 2. it's ok"
- Translation layer design, 2026-12-12 (after the mod study; asked: design now or after client parity): "Start designing it now. Do you think we should implement Fabric or NeoForge?"
- Translation layer loader order, 2026-12-12 (recommended: Fabric first, then NeoForge on the same core): "Fabric first, then NeoForge it is."
- Dropping Pumpkin, 2026-12-12 (user: "Pumpkin didn't merge our PR and has this kind of problems so I'm leaning towards ditching it. What do you think?"; asked whether singleplayer may need a download of the publisher's server): "Singleplayer can require a download of Fabric server with Lithium and FerriteCore. For testing, the real 26.4 (or whatever version in the future)."
- Translation layer design questions, 2026-12-12 (doc/ModTranslationLayer.md, Q1 to Q9): "1. unchanged 2. is fabricMC a trademark? shop its public packages under the fabric-api id with our own implementation. 3. plain GPLv3 4. emulated inside the same runtime 5. what do you suggest? 6. modrinth+curseforge 7. what do you suggest? 8. no 9. yes. they are going to be built-in LibreBlock features. minimap is going to be opt-in and we'll have BSL Reimagined as the \"Vibrant Visuals\" replacement."
- Translation layer Q5, Q7 and BSL, 2026-12-12 (asked: game class list numbers in specs; SDL; how to get BSL Reimagined, which is likely all-rights-reserved): Q5 "Numbers only (Recommended)"; Q7 "Decide SDL separately"; BSL: "Then we'll find a GPL-compatible alternative to that. Btw, why would we ask users to accept Fabric's licence? If it has a non-free licence, we'll not use fabric."
- Shader default and order of work, 2026-12-12 (suggested Noble or Sundial Lite; asked whether to start M0 of the translation layer): "why not MakeUp - Ultra Fast | Shaders" and "Don't start M0 yet. First, we'll finish Vanilla parity. I'll test it end-to-end and give you feedback continuously."
- MakeUp's two files of unclear origin (FXAA, ambient occlusion), 2026-12-12: "write LibreBlock's own FXAA and ambient-occlusion code after parity is done"
- Who owns what, 2026-12-13 (asked whether to publish the default texture pack): "texture pack is your work, audio and music is mine."
- Translations, 2026-12-13 (asked: (a) LibreBlock's own translations or (b) replacing brand names in downloaded translations): "a". Then, on the 144 translated locales still naming Minecraft or Mojang: "We'll remove Mojang/Microsoft branding"
- Cloud agents, 2026-12-12 (asked whether they help or slow things down): "when they are done, don't give them new jobs."
- red, 2026-12-12 21:33: "don't give red any more jobs until I tell you to come back there. don't interrupt any work"
- red, 2026-12-12 23:15: "red is available"
- Data and sounds, 2026-12-12 (asked: subtitles in the default sound pack, known packs, the 881 missing sound warnings): "I'm still building the sound pack."; "Have the dirty room write the event-to-subtitle-key table as a spec."; "Spec the built-in data pack."
- Pushing (asked after the HUD and block-entity work): "push local commits". Parallelism: "increase subagents that you run in parallel".
- Agent count: "increase and decrease subagents dynamically, making sure you are not underutilizing the resources we have. launch as many subagents as possible so we can develop everything rapidly. The hard cap is 100 agents, anything below that is fine and you are in charge."
- Pushing local commits (2026-12-11): "2. Yes." RAM cap (`lb-share`): "3. However you think would be the best."
- Agent count (2026-12-11): "run as many subagents as possible to accelerate the development of LibreBlock. Hard subagent cap is 100. NEVER underutilize the resources you have."
- Worker machines (2026-12-14): "make sure you are not underutilizing other machines"
- Pushing (2026-12-11): "yes".
- Models (2026-12-11): "opencode has all agents. rotate between these for both the orchestrator and all agents, all opencode: Claude Agent Opus 5.5 high, Anthropic Opus 5.5 high, [...]". Asked how the orchestrator should rotate: "Small opencode plugin". Asked where Anthropic (API key, billed per token) goes: "Last resort only".
- Agents and merging (2026-12-11, after OOM kills and database locks stopped 28 agents): "no other apps are open anymore. restart the 28 agents. review and merge the 24 finished agents. build the plugin as designed. extra: continuously monitor everything and don't stop until they all do."
- Agent files (2026-12-11): "Files for agents like MAIN.md or SCOPE.md will no longer be in .gitignore. They will be tracked."
- Branding (2026-12-11, after the title screen showed the vanilla logo): "We must never have Minecraft asset and seeing such an obvious mistake is concerning. This is not Minecraft, this is LibreBlock. Not Java Edition. LIBREBLOCK." Asked about logo, splashes and panorama: logo "A" (cube icon plus "LibreBlock" in the UI font), splashes "Our own list", panorama "Own panorama. Also, what the fuck do you mean player's game jar? We don't and MUST NEVER ship Mojang assets."
- Modded label, 2026-12-18 (asked: "(Modded)" on the title screen, the window title, both, or neither): "neither"
- Microsoft account service, 2026-12-18 (asked: keep or drop the request to the account service for chat and online privileges): "people should be able to log-in with their Microsoft accounts if that's what you are asking."
- Missing sound log, 2026-12-18 (asked: one summary warning, one line per missing sound, or the summary plus the full list only with verbose logging): "middle"
- Follow-up (2026-12-11, after I explained the client downloads Mojang's client.jar at runtime as a data and asset fallback): panorama "I'll generate a panorama later."; "we must ditch client.jar as soon as we can (not yet if it's really needed)"
- client.jar data route (asked: (A) own committed tables from clean-room specs, or (B) server-sent data first): "Start the specs for A but get already open-source ones from projects like Pumpkin etc if they are suitable so we don't duplicate any work already done by others."
- Google (2026-12-11): "Remove gemini and google related stuff from this project"; "antigravity etc I cancelled it all".
- Paid fallback (2026-12-11, asked whether agents use the paid Anthropic API or pause when Claude Agent Opus hits its limit): "Agents should use paid Anthropic API (opencode), I'll probably buy another Claude subscription soon since a project this big obviously needs it."
- Fallback after Anthropic runs out (2026-12-13): "use commandcode gpt 6.2 sol max".
- Agents (2026-12-14): "switch agents to GPT-6.3 astra max from openai provider. my credits ran out in commandcode"
- Models, 2026-12-15: "Forget about chatgpt and openai usage limits and switch all agents to deepseek v4.1 flash 1214 from opencode."
- DeepSeek takeover, 2026-12-15, after a review of its commits that day: "Fix/rewrite its code and take over. Stop its all agents and the orchestrator itself."
- Orchestrator prompts: "DON'T INJECT PROMPTS AS THE USER"
- Cloud agent (2026-12-11): "I have access to another claude agent on the claude with $500 weekly credits for a while. Give me instructions to hand over to it so it can accelerate our work. It has a separate cloud machine that it works in." Asked how the specs reach it: "Private GitHub repo". Asked whether to push port/26.4 after each tested merge: "Yes, push after merges".
- Pushing on thinx (2026-12-11, asked whether to push port/26.4 after each tested merge): "You can do that, yes. [...] You can push and merge on your own."
- Chat restrictions (2026-12-17, asked whether the restrictions screen's Microsoft privacy link should point elsewhere, be dropped or stay): "we don't support chat restrictions. if Microsoft can read a chat, our client will not use it."
- Quick play singleplayer (2026-12-17, asked: (a) start the local server for a world in LibreBlock's store and connect, (b) also accept a vanilla saves folder, (c) not supported): "a"
- Signed chat (2026-12-18, after explaining that LibreBlock could sign chat only when a server requires it): "Our client behave like "No Chat Reports" mod. Off by default, prompted when the server requires it and a setting."
- Built-in mod features (2026-12-17): "It will be as if these mods were installed in Minecraft: AppleSkin, Better Snow Coverage, Capes, Chat Heads, Clumps, Controlify (gamepad support), Detail Armor Bar Reconstructed, EnchantmentDescriptions, EMF/ETF, Held Item Info, Iris, Sodium (Iris part for shader support and sodium part for extreme optimization for the highest FPS possible), LambDynamicLights, Mouse Tweaks, Music Notification (opt-out), Resourcify (obviously. like in-game mod installer), Zoomify". When (asked: after parity or alongside it): "after vanilla parity"
- Zoom key vs C plus a number (2026-12-21): "stay as it is. it mustn't be hardcoded, though. it should be in keybinds just as all other keys do"
- Open questions, 2026-12-19 (asked: debug features behind the always-on debug flag; the 145 language files; replacing the upstream test skin; the LAN host screen's Restrictions button, which opens the chat restrictions screen; a self-hosted world crash): "1. always be available. 2. it's from another agent. you can use them. 3. sure ... 5. return to menu"; Restrictions button: "leave it out"
- Brand (2026-12-19, asked: report "libreblock" or "vanilla" to servers by default, after explaining servers almost never reject unknown brands): "keep it"
- Default pack colours, 2026-12-23: "if we match the brightness/contrast/hue with the original textures with a script, I think our pack would be better". Asked how strongly, with a small table of colour numbers in the public repo: "Full". Publishing the pack (push and release `pack-1`), after the before and after pictures: "yes".
- Pack shaders, proxy and domain (2026-12-25; asked when packs that replace the text or core shaders should work, whether the client may differ from vanilla so that switching servers with different packs behind Velocity works, and whether libreblock.org is the user's): chose "Now, as parity", "Yes, make it work" and "It's mine".
- Libraries shaderc and spvc (2026-12-26; asked whether to include them in the downloads, so that shaders of resource packs work): "are they GPLv3 compatible? If yes, ship them."
- JavaFX (asked: replace JavaFX, which only draws the crash and error windows and brings Microsoft files that are not free software, with simple windows of our own; include the Japanese Unifont font if its licence and size are fine): "1. yes 2. yes"
- Crash window and options (2026-12-31; asked in dialogs, each with the options): "A window explains it", "Plain sentences", "With Restart", "Report button", "Hide the home path", "Remove it" (the unused error window), "Dark and plain"; Accessibility Guide button without a guide: "Leave it out"; Online options screen with only the server listing switch left: "Put the switch in Options"; macOS menu bar and Windows DXGI options: "Hide both"; old resource pack file names taken from the Minecraft Wiki: "Rebuild them"; Mojang's public key: "Keep it"; contact address of the packages: "I set up the mail".
- Open questions 1 to 31 (2026-12-31, "ask 1 to 31"; asked in dialogs, each with the options). Chosen as recommended, except: language of the crash window: "The game's language"; names of files in resource packs of 1.12 and older: "Keep trying" (to find a complete list with a fitting licence); ragged biome borders on servers before 26.4: "Yes."; the crash report's line "Technoblade never dies": "Keep it"; gaps of 1.75 blocks on 1.8.9 and 1.12.2, although jumps under a two-block ceiling then rise slightly higher: "Let the player through".
- Gaps settled by agents (2027-01-01, asked: 1. friends list: connect to Microsoft's service, build our own or remove the button; 2. reporting players and chat, 3. telemetry, 4. demo mode: leave out; 5. the F4 debug combinations: keep; 6. translate LibreBlock's own texts or keep them English): "yes to 2-5 and 1. remove it. 6. translate them"
- Special crafting recipes missing on servers up to 1.11.2 (2027-01-01): "see SCOPE.md"
- Open questions 7 to 13 (2027-01-01, "Ask your questions"; asked in dialogs, each with the options): terrain settings of an own world lost: "Keep it" (title "Terrain settings are missing or damaged", text "New areas may not match the old ones.", buttons "Back up and open" and "Cancel"); a good backup of them exists: "Say it's restored" ("They will be restored from a backup."); operator rights that can not be removed after locking the difficulty: "Show a message" ("The world was closed because your operator rights couldn't be removed."); greyed-out Telemetry Data button: "Remove it"; own files can not be read: "Its own message" ("LibreBlock can't read from its folder."); a resource pack's title logo and panorama: "The pack's"; while an own world's server starts: "Loading screen at once".

## Order of work

1. Fix upstream issues and PRs (GitHub Bixilon/Minosoft, GitLab bixilon/minosoft).
2. Then the feature work above.
