# Mod translation layer (design)

Status: design, 2026-12-12, for `port/26.4`. The owner decided questions Q1–Q10 on 2026-12-12; each decision is recorded in the section it affects and marked "(Qn)". Nothing here is implemented yet.

This document covers running Fabric mods (first) and NeoForge mods (second) on LibreBlock, and how that fits LibreBlock's own mod loader ([Modding2.md](Modding2.md)).

Inputs:

* The mod feasibility study (`~/.local/share/libreblock-tools/reports/mod-study`, "the study"): 2 × 25 top Modrinth mods for 26.4/26.3 analysed from their own bytecode.
* [Architecture.md](Architecture.md), [Singleplayer.md](Singleplayer.md) (still describes Pumpkin, which Q10 drops), [CleanRoom.md](CleanRoom.md), `SCOPE.md`.
* Public sources, numbered [n] and listed in [Sources](#sources).

In this document, "the game" means the original client that the mods were built for. "The publisher's server" means the game's dedicated server jar as its publisher distributes it. "The surface" means LibreBlock's re-creation of the game's class and member names as JVM classes. "The inventory" means the clean-side list of those names, built only from public mods' bytecode (1.8, 2.1).

## Summary

| # | Topic | Design | Status |
|---|---|---|---|
| 1 | Loader for Fabric mods | **Fabric Loader** unchanged (Apache-2.0) with a LibreBlock `GameProvider`; when foreign mods are installed, Fabric Loader starts LibreBlock | decided (Q1) |
| 2 | Fabric API | Fabric API's public **`api` packages** unchanged under mod ID `fabric-api`, with LibreBlock's own `impl` on the bridge and none of Fabric API's 509 game mixins (the Forgified Fabric API model [12]). Mod list name: "Fabric API (LibreBlock implementation)" | decided (Q2) |
| 3 | Licence | Plain **GPLv3** for all LibreBlock code, including the surface and both front-ends. No linking exception, no LGPL split | decided (Q3) |
| 4 | Transformation | **Mixin** (Fabric fork, MIT) and **MixinExtras** (MIT) unchanged, applied to the surface classes | proposed |
| 5 | Game classes | Generated **surface jar** of real JVM classes with the game's names, written in Java. Bodies delegate to LibreBlock through generated bridge interfaces; Kotlin bridge implementations live in LibreBlock | proposed |
| 6 | Names in specs | Dirty-room specs never contain the game's names; they cite inventory entries by stable number (`inv:<n>`) | decided (Q5) |
| 7 | Object identity | One **twin** per LibreBlock object, kept in a slot field on the LibreBlock object. Value types (positions, vectors, identifiers) are copied | proposed |
| 8 | Engine to mod calls | **Call-in points** guarded by constant-folded gates, on only when a loaded mixin or mod override targets the method. Zero cost with no mods | proposed |
| 9 | Call-site injections | **Shaped bodies** only for methods the corpus targets structurally; compat-DB patches where a shape can't be met. LibreBlock's window layer stays; mods hooking the game's SDL calls are patched | proposed; window layer decided (Q7) |
| 10 | Mods whose mixins can't apply (incl. C) | **Prepare**, statically check and dry-apply each jar at install, cached per jar hash and surface version. Failing mods are disabled with a reason. "Not needed" mods are never loaded, with no force option | proposed; no forcing decided (Q8) |
| 11 | Built-in replacements | Shader packs (Iris/OptiFine pack format; default pack MakeUp - Ultra Fast), entity texture and model features (ETF/EMF kind), dynamic lights and an opt-in minimap are LibreBlock features; mods of that kind are "not needed" | decided (Q9) |
| 12 | Versions | One surface per client game version (the latest only). Older mods get best-effort rename shims at install. LibreBlock's own API never exposes game names | proposed |
| 13 | NeoForge | Second front-end in the **same runtime**: FML and NeoForge-API emulation next to Fabric Loader (the Kilt model [14]), sharing the surface, the bridge and the compat DB | decided (Q4) |
| 14 | Process split | Client halves run in the client, on the surface. Common and server halves run unchanged in the singleplayer server: a **Fabric dedicated server** on the publisher's server jar with Lithium and FerriteCore, downloaded on first use. Pumpkin is dropped. The client always behaves as if connected to a dedicated server | decided (Q10) |
| 15 | Mod sources | **Modrinth and CurseForge** | decided (Q6) |

## 1. Architecture

### 1.1 Layers

```
 mods (Fabric jars)          mods (NeoForge jars)         LibreBlock native mods
        |                           |                       |            |
 [Fabric front-end]          [NeoForge front-end]     stable API    unsafe tier (mixins)
  Fabric Loader + GameProvider  FML/NeoForge emulation        |            |
  Fabric API api pkgs + LB impl  NeoForge API + LB impl        |            |
        \___________________________|_______________________|____________/
                                    |
                     [loader-neutral core]
                      transformation runtime: Knot class loader, Mixin, MixinExtras,
                        class tweakers / access wideners / access transformers
                      jar preparation + compat DB + preflight
                      surface jar (game names, generated)  ->  bridge interfaces
                                    |
                      bridge implementations (Kotlin, in LibreBlock)
                                    |
                      LibreBlock core + rendering (unchanged engine)
```

### 1.2 Components

| Component | Part | Reuse or own | Licence | Notes |
|---|---|---|---|---|
| Class loading and transformation (Knot) | core | reuse, part of Fabric Loader [1] | Apache-2.0 | One transforming loader for all foreign mods and the surface |
| Mixin | core | reuse, Fabric fork [8] | MIT | Fabric Loader builds on this fork |
| MixinExtras | core | reuse [10] | MIT | 18 of 25 Fabric and 16 of 25 NeoForge mods use it (study) |
| ASM, SAT4J, class-tweaker, mapping-io, tiny-remapper | core | reuse, Fabric Loader's own dependencies [1] | BSD-3, EPL-1.0/LGPL-2.1, Apache-2.0, Apache-2.0, LGPL-3.0 | tiny-remapper is not needed at runtime for 26.x (no remapping [4][5]) |
| Surface jar | core | own, generated | GPLv3 | Section 2 |
| Bridge interfaces and implementations | core | own | GPLv3 | Kotlin implementations in `org.libreblock.modlayer` |
| Jar preparation, preflight, compat DB client | core | own | GPLv3 | Section 3 |
| Library set the game ships (DFU, Brigadier, fastutil, Gson, Guava, JOML, SLF4J and Log4j API, Netty, LWJGL) | core | reuse the real libraries | MIT, Apache-2.0, BSD | Versions from the public launcher metadata. Mods call these directly. authlib is not open source, so its names become part of the surface |
| Fabric Loader | Fabric FE | reuse unchanged + `GameProvider` (Q1) | Apache-2.0 | 1.3 |
| Fabric API `api` packages | Fabric FE | reuse unchanged (Q2) | Apache-2.0 | 1.3 |
| Fabric API `impl` | Fabric FE | own, reusing impl classes that never touch the game (event factory, payload type registry, resource-pack logic) | GPLv3 + Apache-2.0 parts | 1.3 |
| Fabric Language Kotlin | Fabric FE | reuse as a built-in mod, aligned with LibreBlock's Kotlin version | Apache-2.0 | Veinminer and Zoomify need it |
| FML and NeoForge API emulation | NeoForge FE | own. Reuse NeoForge's plain event and data classes and the `bus` library where they don't depend on patched game code | GPLv3 + LGPL-2.1 parts | 1.4 |
| LibreBlock native loader (`org.libreblock.modding.loader`) | native | keep | GPLv3 | Stable-API mods keep their per-mod `JarClassLoader`. Native mods that use mixins go through the core runtime |
| Singleplayer server: the publisher's server jar, Fabric Loader [1], Fabric API (upstream jar, with its mixins) [7], Lithium [32], FerriteCore [33] | server | downloaded on first use, never shipped (Q10) | proprietary (server jar), Apache-2.0, Apache-2.0, LGPL-3.0, MIT | 1.6. Same game version as the client. Mods' server halves go into its `mods/` |

Licensing (Q3):

* All LibreBlock code is plain GPLv3: the surface, the bridge, both front-ends and the `impl` packages. No GPLv3 section 7 linking exception, no LGPL-3.0 split.
* Reused parts keep their licences; all are GPLv3-compatible [26]: Apache-2.0, MIT, BSD, LGPL-2.1 (NeoForge parts; SAT4J under its LGPL option) and LGPL-3.0 (tiny-remapper).
* LibreBlock never redistributes mods (3.1). The player installs them, whatever their licence.

### 1.3 Fabric: reuse or reimplement

Decided (Q1): option A. When foreign mods are installed, Fabric Loader (Knot) starts LibreBlock (1.5).

| Option | For | Against |
|---|---|---|
| **A. Fabric Loader unchanged + LibreBlock `GameProvider` (chosen)** | Fabric Loader is built for other games: its documentation names Slay the Spire and StarMade [3], and Babric, Legacy Fabric and Ornithe reuse it on other game versions [18][19][20]. Metadata, version ranges, jar-in-jar, SAT dependency solving, entrypoints, language adapters, `@Environment` stripping, class tweakers and the Mixin bootstrap (`MixinServiceKnot`) all come for free, and mods see the real `FabricLoader` API | `GameProvider` and `FabricLauncher` sit in `impl` packages [2], so we must pin a loader version and re-test on every update. Knot wants to own `main`, so LibreBlock is started *by* Knot on the modded path (1.5). Fabric Loader's game-specific code (entrypoint patching, game hooks) has to be replaced by calls from LibreBlock |
| B. Fork Fabric Loader | Can change internals (entrypoint timing, which loader loads which class) | Keeping the fork merged; mods that check the loader version |
| C. Reimplement the Fabric Loader API | Full control, GPLv3 | Large (metadata v0/v1, nested jars, solver, adapters, Mixin service). Quilt shows that a reimplementation drifts from upstream behaviour [21]. It gains nothing over A |

Fabric API (decided, Q2): of its 2,098 classes, 509 are mixin classes patching 603 game methods, 458 of them with structural points (study, `loader_self_patching.csv`). Running it unchanged on the surface would require shaped bodies for all of those. So:

* The public `api` packages (interfaces, `Event`, callback types, registries of handlers) ship unchanged. Mods link against them, so the binaries stay compatible.
* Each module gets a LibreBlock `impl` that fires its events from bridge call-in points instead of mixins (for example, `ClientTickEvents.END_CLIENT_TICK` fires at the end of the bridge's client-tick call-in). This is the Forgified Fabric API approach: NeoForge's events are used "as much as possible" and the game's code is modified as little as possible [12].
* Modules are built in the order the corpus needs them. The 14 Fabric A+B mods use 47 packages, 153 classes, 261 members and 42 of 239 events (study).
* The provided mod IDs are `fabric-api` and every module ID, at the upstream version the `api` packages came from. The mod list shows "Fabric API (LibreBlock implementation)". No Fabric trademark policy was found, so FabricMC was not asked.
* The singleplayer server runs the real upstream Fabric API jar (1.2). The client `impl` must speak its networking and registry-sync protocol (9.1).

### 1.4 NeoForge: reuse or reimplement

* NeoForge's own jar references 1,437 game classes and 4,458 members, and injects 841 extension methods into game classes (study). Its behaviour lives in source patches applied to the game's code. Those patches are not usable: they would need the original bodies, and reading them breaks the clean room (1.7).
* Decided (Q4): an FML and NeoForge API emulation that runs **inside the same Knot/Mixin runtime as Fabric Loader**, as a built-in front-end. It handles `neoforge.mods.toml`, `@Mod` construction with `IEventBus`, `ModContainer` and `Dist`, the mod and game event buses, `DeferredRegister`, `ModConfigSpec`, payload registration, and the extension interfaces that the corpus uses. Kilt does the same thing on Fabric [14]. This allows mixed Fabric and NeoForge packs, and gives one compat DB and one test harness.
* Reuse NeoForge's plain event classes and the event bus library (LGPL-2.1 [22]) where they don't call patched game members. Everything else is written against the surface.
* Not supported: FML early services, coremods and mod-defined module layers. Mods that need them get status "unsupported".
* The singleplayer server is Fabric only (Q10), so NeoForge mods with a server half have nowhere to run it yet (open question N2).
* Rejected: running real FML/FancyModLoader. It assumes the NeoForge-patched game. Sinytra Connector's design rests on the same assumption, the other way round, which is why the study found it can't be stacked on top [11].

### 1.5 Launch paths

| Installed mods | Path | Cost |
|---|---|---|
| None | `org.libreblock.LibreBlock` main as today. No Knot, no Mixin, surface not on the classpath | None |
| Only stable-API native mods | Today's native loader | As today |
| Any Fabric/NeoForge mod or mixin-using native mod (Q1) | LibreBlock relaunches itself with `KnotClient` as main. LibreBlock's `GameProvider` locates LibreBlock, the surface and the library set, then `launch()` calls LibreBlock's main inside Knot. LibreBlock calls entrypoints (`preLaunch`, `main`, `client`) itself at fixed boot points (1.6) | Start-time cost measured in M0 (section 6) |

The `GameProvider` reports game ID `minecraft` and version `26.4`, because mods declare `"minecraft": ">=26.4"`, and adds built-in mods `java`, `libreblock` and `fabricloader`. `minecraft` is a dependency key in mod metadata only. The UI shows it as "Game API 26.4 (LibreBlock)", never as the program's name.

### 1.6 Entrypoint timing and process split

| Fabric entrypoint / NeoForge phase | When LibreBlock runs it |
|---|---|
| `preLaunch` | Inside Knot, before LibreBlock's boot task tree starts |
| `main` / `@Mod` constructor and common setup | After default registries, assets and language files are loaded (boot tasks `DEFAULT_REGISTRIES`, `ASSETS_OVERRIDE`, `LANGUAGE_FILES`), before `CLIENT` |
| `client` / client setup | After the render window exists and before the first title-screen frame |
| server entrypoints and server lifecycle events | Never in the client. In singleplayer they run in the Fabric dedicated server process, which loads the same jar |

The client never hosts an integrated server: `getSingleplayerServer()` returns null and server-side mixins are inert, but they must still apply (2.9). Mods already handle the remote-server case, and singleplayer is a remote server running the same mods.

Singleplayer server (Q10):

| Item | Decision |
|---|---|
| Server | The publisher's server jar + Fabric Loader, in its own JVM, same game version as the client. Pumpkin and ViaProxy are dropped (versions always match) |
| Always installed | Lithium, FerriteCore |
| Also installed | Fabric API (upstream) when a mod needs it; the server halves of installed mods (5) |
| Download | On first singleplayer use, each from its upstream (the server jar through the public launcher metadata, Fabric Loader through Fabric's meta service, Lithium and FerriteCore through Modrinth), verified by hash, cached in the data directory, never shipped with LibreBlock |
| Test server | The publisher's own server: the parity tests and `modTest` (7.1) run it the same way |

### 1.7 Clean-room rules for this layer

| Source | May implementers read it? | Why |
|---|---|---|
| Mod jars' bytecode: constant pools, descriptors, annotations, mixin configs, access wideners | yes | The task and the study allow names learned from mods |
| Fabric Loader, Fabric API, Mixin, MixinExtras, Kilt, Connector, FFAPI source | yes | Public open-source mods and tools, not the game's code |
| Fabric API javadoc, Fabric docs, NeoForge docs and javadoc, porting primers | yes | Public documentation of when events fire |
| NeoForge `patches/` and any diff with game context lines | **no** | Context lines are decompiled game code |
| Game jars, decompiled code, the dirty room | **no** | CleanRoom.md |

Behaviour comes from dirty-room specs and parity tests, as for the rest of LibreBlock. Specs connect to surface names only through inventory numbers (1.8).

### 1.8 Inventory numbers in specs (Q5)

Dirty-room specs never contain the game's names. They may cite entries of the clean-side inventory by stable number. The inventory is built only from public mods' bytecode (2.1), never from game jars, docs or specs.

Files, committed under `modlayer/inventory/`:

| File | Row | Rules |
|---|---|---|
| `ids.tsv` | number, kind (`class`, `field`, `method`), key, first game version, last game version (empty while current), successor numbers | Append-only. Rows are never deleted or renumbered; only "last version" and "successors" may be filled in later |
| `names/<version>.tsv` | number, the name in that game version | One file per game version. Generated |

Keys:

* Class: its internal name in the first version that had it.
* Field or method: owner class **number**, name, descriptor with every game class replaced by its number (JDK and library classes stay by name). A class rename therefore leaves its members' keys unchanged.

Stable across rebuilds:

* `util/modlayer/inventory.py` looks every scanned name up by key. Known keys keep their number.
* New keys get numbers from the current maximum + 1, in sorted key order, classes before members. The same corpus and the same `ids.tsv` give the same numbers on every machine.
* Numbers are allocated only by the inventory commit on the main branch. CI rejects any change to an existing row other than the two late fields.

Stable across game versions:

| Change in the new version | Effect |
|---|---|
| Class or member renamed (rename tables, section 4) | Same number; new row in `names/<new>.tsv` |
| Descriptor changes only because a class was renamed | Same number (keys hold class numbers) |
| Real signature change (parameter added, type changed) | New number; old row gets "last version" and the new number as successor |
| Removed | Old row gets "last version"; the number is never reused |
| Split or merged | New numbers; old rows list them as successors |

Citing an entry:

* Form `inv:<n>` (for example `inv:1042`). It already passes `check_spec.py`'s namespaced-id rule.
* Listed in the spec's "Data and identifiers" table as `| inv:1042 | method | role in words |`. Prose may then use the reference.
* The spec's `game-version` selects the names file. With `--inventory DIR`, `check_spec.py` checks that each cited number exists, is current in that version, and has the stated kind (tool change, not yet made).
* The dirty room gets read-only copies of `ids.tsv` and `names/` per game version through `dirtyroom.py init`, so spec writers can find the number for a name. It never allocates numbers: a name missing from the inventory is described in words and raised under "Open questions".
* On the clean side, the manifest's `specs` field and an index generated from the specs connect each surface member to the specs citing it.

## 2. The game class surface

### 2.1 Where the names come from

| List | Source | Tool / file |
|---|---|---|
| Classes, fields, methods with descriptors | Constant pools and descriptors of public corpus mod jars, including nested jars, Fabric API modules and NeoForge's universal jar (themselves mods) | `util/modlayer/inventory.py` (from the study's `classfile.py`/`analyse.py`) → `modlayer/inventory/` (1.8) and `modlayer/surface/26.4/manifest/*.json` |
| Mixin target classes and methods, `@At` targets, ordinals, `@Shadow`/`@Accessor`/`@Invoker` names | Mixin annotations in corpus mod jars | same |
| Access level and finality | Access wideners, class tweakers and access transformers in corpus jars (an `accessible` entry means the member is private) | same |
| Superclasses and interfaces | (1) mod classes that extend or implement game types; (2) mixin classes that declare the target's superclass in order to call `super`; (3) assignability inferred from call sites (a value passed where a parameter of type Y is expected) and stack-map frames; (4) public docs, only between names already in the inventory | same; gaps listed as "hierarchy unknown" |
| Methods the engine must call on mod subclasses (`init`, `tick`, input) | `invokespecial` super calls in mod subclasses, plus Fabric/NeoForge javadoc | same |
| Library versions | Public launcher version metadata | `modlayer/surface/26.4/libraries.json` |
| Behaviour of each method | Dirty-room specs citing inventory numbers (1.8), and parity tests | spec ids in the manifest's `specs` field |

Each inventory and manifest entry records which mods it came from (`sources`). A name with no source in a public mod's bytecode is not added. The study gives the size: the A+B mods need about 928–1,031 classes and 2,900–3,300 members, and all 50 mods together need 1,781 classes and 6,137 members.

### 2.2 Generation pipeline

1. **Inventory**: scan the corpus, number new names (1.8) and merge the results into the manifest. Both are committed and their diffs are reviewed.
2. **Generator** (`util/modlayer/gen`, Kotlin, runs in Gradle): writes Java sources for each manifest class, with fields, constructors, methods and the correct static flags. Each method body is one of:
   * `bridge`: delegates to a generated bridge interface method (`MinecraftBridge.tick(self)`);
   * `shaped`: a hand-written Java body from `modlayer/surface/26.4/bodies/<class>.java` (2.8);
   * `value`: a real implementation for value classes (2.4);
   * `missing`: calls `Surface.missing(id)`. In strict mode (tests) this throws; in play mode it logs once and returns a default value.
3. **Bridge interfaces**: one per surface class, generated into `modlayer/bridge-api`. LibreBlock implements them in Kotlin, so engine refactors break compilation instead of failing at runtime.
4. **Output**: `libreblock-surface-26.4.jar` (Gradle module `modlayer:surface`), built with javac. Mixin is tested against javac output, and Java avoids Kotlin's metadata and null-check intrinsics.

Why Java stubs rather than LibreBlock classes carrying the game's names:

| Option | Verdict | Reason |
|---|---|---|
| **Surface classes that delegate to LibreBlock (recommended)** | yes | Leaves the engine free ([Architecture.md](Architecture.md): "design decisions far away from vanilla"). The surface can be regenerated per game version. Mixin sees ordinary classes |
| LibreBlock classes renamed to the game's names | no | Ties the engine to the game's structure and to every game version. Kotlin properties don't produce the fields mods use. The clean room is harder to audit |
| LibreBlock objects extending surface classes | no | One superclass only. The surface hierarchy (for example entity → living → player → client player → local player) would dictate LibreBlock's hierarchy |

### 2.3 Object identity

| Kind | Examples (names from the study) | Policy |
|---|---|---|
| Engine objects | `Entity` subtypes, `ClientLevel`, `Minecraft`, `Gui`/`Hud`, `Options`, screens LibreBlock owns | One twin per LibreBlock object, created on first access. A `@JvmField var surface: Any?` slot on the LibreBlock object gives O(1) lookup, no map, and stable `==` and hash keys. Twins hold their LibreBlock object strongly; the LibreBlock object holds the twin, so both are freed together |
| Registry flyweights | `Block`, `Item`, `BlockState`, `EntityType`, `SoundEvent` | Twins are created eagerly when a registry is bound (per session for synced registries), so `Items.X` static fields are filled before the `main` entrypoints run |
| Value types | `BlockPos`, `Vec3`, `Identifier`, `Direction` (enum), `ChunkPos` | Real surface implementations with real fields, converted at the bridge. Mods construct them with `new` |
| Mixed values | `ItemStack`, `Component` | Surface object with a lazily created LibreBlock counterpart. Converted once and cached on the object |
| Collections returned to mods | entity lists, player lists | Read-only views that map elements to twins lazily. Identity holds because twins are cached |
| Objects mods create and hand to the engine | `Screen` and widget subclasses, `KeyMapping`, render layers, toasts, tooltip components | Hosted: LibreBlock wraps them in a host element that calls their methods (2.9) |

### 2.4 Fields versus properties

Mods read fields directly (for example the client object's `player`, `level`, `screen` and `options`), and mixins `@Shadow` them, so every manifest field is a real JVM field.

| Policy (per field, in the manifest) | Mechanism | Use for |
|---|---|---|
| `mirrored` (default) | LibreBlock pushes changes into the field. The bridge subscribes to the LibreBlock `observed` property, so updates happen on change and cost nothing per frame | References that change rarely: player, level, screen, options, camera |
| `synced` | Copied at fixed points: end of tick for entity position, rotation and old-position fields, start of frame for partial-tick values. Only twins that exist are synced | Per-tick state |
| `pulled` | During jar preparation, `GETFIELD`/`PUTFIELD` on that field in mod classes and mixin classes is rewritten to bridge calls. The field stays for `@Shadow` | Derived state that must never be stale |
| Writes by mods | `PUTFIELD` on `mirrored`/`synced` fields in mod code is rewritten during preparation to store and then notify the bridge | e.g. a mod setting the client's screen field |

Reflection on surface fields sees the backing field, so it is correct for `mirrored` and `synced` fields and stale for `pulled` ones. That is a known limit.

### 2.5 Statics, singletons, threads

* The client object's `getInstance()` returns one surface singleton, created when LibreBlock's rendering client starts and bound to the session being shown. Session-scoped fields are null until a session is joined, as in the game between worlds.
* Static registries and holders (`Items`, `Blocks`, `SoundEvents`) are filled when the registry is bound. For a session-synced registry, it is re-bound when the session changes.
* Threads: LibreBlock ticks and parses packets on pools; mods expect one client thread. Rule: **every call-in runs on the render thread**. The game's task executor (`execute`/`submit` on the client object, `BlockableEventLoop` in the study's hooks) maps onto the render loop's task queue. Network-thread changes reach twins through the `mirrored`/`synced` paths, which run on the render thread.

### 2.6 Call-out, call-in and gates

| Direction | Meaning | Example |
|---|---|---|
| Call-out | A mod calls a surface method; the body asks LibreBlock | `Entity.getX()` reads the LibreBlock entity's position |
| Call-in | LibreBlock calls the surface method at the moment the game would; the body performs LibreBlock's own step | The client tick, HUD food extraction, options save, sound play, screen `init` |

How a mixin into a surface class reaches LibreBlock behaviour:

1. Mixin merges the mod's handler into the surface class. The surface body still calls the bridge.
2. At startup, preparation (section 3) knows every targeted surface method: mixin targets plus methods overridden by mod subclasses. The gate holder class is initialised after that set is fixed, so each gate is a `static final boolean` that the JIT folds to a constant.
3. In the engine, each call-in point is `if (Gate.X) surfaceTwin.method(args) else nativeStep(args)`. The surface body calls the same `nativeStep`, so behaviour is identical with the gate on or off.
4. An injection at HEAD runs before LibreBlock's step and an injection at RETURN/TAIL after it. A cancel at HEAD skips LibreBlock's step. `@Overwrite` replaces it. `@WrapMethod` wraps it.

The call-in points are listed in the manifest: `callIn: {spec, phase, thread}`. Every call-in has to be placed in the engine by hand. That placement is the real per-method cost.

### 2.7 When start/end injections fire

A boundary injection is only correct if the call-in happens at the same moment and with the same state as in the game. The rules:

* **Tick and frame contracts.** The order of steps within the client tick and the frame is taken from the approved spec `other/client-lifecycle-telemetry` (main loop, 20 TPS accumulator, frame limiter, focus). The bridge exposes one call-in per step, in spec order. Fabric API's tick, frame and HUD events fire from the same call-ins.
* **State before and after.** Each call-in documents in the manifest which mirrored fields are up to date at HEAD and at RETURN. For example, at the HEAD of the client tick the player twin holds last tick's position; at RETURN it holds the new one.
* **Coverage in tests.** In test mode, the preparation step wraps every merged handler in a counter. A scenario fails if a handler it declares as expected never fires (7.3). This catches the silent failure that static analysis can't: a boundary hook that applies but is never called.

### 2.8 Structural injections: shaped bodies

`INVOKE`, `FIELD`, `NEW`, `CONSTANT`, `@ModifyArg`, `@Redirect`, `@WrapOperation`, `@ModifyExpressionValue`, MixinExtras expressions and `@Local` capture all match instructions inside the target body. Mixin's injectors "fail soft" by default [9], but in the study's 25 Fabric jars, **45 of 46 mixin configs set `injectors.defaultRequire: 1`, and 44 of 46 are `required: true`**. The exceptions are AppleSkin's optional JEI config and one FancyMenu config. A missing call site therefore crashes the game in stock Fabric.

* The **shape requirement** for each targeted method is generated from the corpus: the list of `(@At kind, target owner.name+descriptor, ordinal, shift, captured local types)`.
* A shaped body performs the method's spec'd behaviour **through** those surface calls, in an order consistent with the ordinals. For example, a turn-player body reads the sensitivity option through the option object's getter and applies the turn through the player's turn method, instead of LibreBlock's internal input path. The body is written from the spec and the mods' call sites, never from game code.
* `util/modlayer/shapecheck` runs Mixin's own injection-point matching against the built surface classes for every corpus injector, and reports the requirements it can't meet. This runs in CI.
* **Unsatisfiable shapes** (examples from M1 mods):

| Mod | Target | Why it can't be shaped | Handling |
|---|---|---|---|
| Dynamic FPS | event-pump method, `INVOKE` of LWJGL's SDL event poll | LibreBlock keeps its own window layer (Q7), which never calls that SDL function | Compat-DB patch: drop the injector and connect Dynamic FPS's "window hidden" state to LibreBlock's own window events |
| Mod Menu | title screen `init`, `@ModifyArg` on an `INVOKE` of the Realms notification screen's `init` | LibreBlock has no Realms | Shaped body calls an inert surface Realms-notification class (no-op), so the injector applies harmlessly |

* Window layer (Q7): LibreBlock keeps its own. Every mod that hooks the game's SDL calls gets a compat-DB patch like Dynamic FPS's. Moving to LWJGL SDL is a separate, later decision.
* LVT-based local capture (`locals = CAPTURE_FAILHARD`) needs matching local variable tables. It is supported only where the shape lists the locals; otherwise a compat patch rewrites the capture to MixinExtras `@Local` by type.

### 2.9 Hosted and inert classes

| Kind | Examples | Mechanism |
|---|---|---|
| Hosted | mod `Screen` subclasses, widgets, layouts, HUD elements registered through Fabric API, tooltip components, toasts | A LibreBlock GUI element calls the surface methods (`init`, extract/render, `tick`, input, `removed`). The mod draws through the surface `GuiGraphicsExtractor`, which maps onto LibreBlock's GUI mesh builder (text, fill, sprite, item) |
| Hosted, engine-owned when targeted | title screen, pause screen | Native LibreBlock screens normally. When a gate is on, the screen is built by the surface's shaped `init`, using surface widgets bridged to LibreBlock widgets. LibreBlock's own branding stays |
| Inert | server-side classes (`ServerPlayer`, `PlayerList`), Realms classes | Exist so that mixins apply and links resolve. Never called on the client |
| Render backend | `com/mojang/blaze3d/**`, `RenderType`, `BufferBuilder`, `VertexConsumer`, `PoseStack`, `ModelPart` | A vertex-sink bridge into LibreBlock's mesh and renderer. Needed from M2 (skin layers, animations). The largest single risk (section 9) |

### 2.10 Keeping the surface in step with LibreBlock

| Check (CI) | Fails when |
|---|---|
| `bridge-api` compiles against LibreBlock | An engine refactor breaks a bridge |
| `shapecheck` | A shaped body no longer satisfies a corpus injector |
| Link check: every member referenced by a mod marked "works" resolves to a non-`missing` body | A working mod would hit `missing` |
| Manifest diff review | An inventory run adds or removes names (new corpus mods, new game version) |
| Twin and field-sync unit tests | Identity or field mirroring regresses |

## 3. C mods and mixins that can't apply

### 3.1 Pipeline

| Stage | When | What |
|---|---|---|
| 1. Identify | install, or first start after adding a jar | sha1 → compat DB record (3.3); Modrinth or CurseForge IDs if known |
| 2. Prepare | install, cached in `modlayer/prepared/<sha1>-<surface>-<layer>.jar` | Apply compat-DB patches (drop or relax injectors, retarget `@At`, add dependency overrides), version rename shims (section 4), and field-access rewriting (2.4). Like Connector's jar transformation cache [11]. LibreBlock never redistributes mod jars; prepared jars are local caches |
| 3. Static check | install | Link check against the surface manifest; tier classification (the study's A/B/C rules); shape requirements met? |
| 4. Dry apply | install, in a throwaway Knot instance | Apply every mixin config with the mod's own config plugin to all its targets (Mixin audit mode). Record each failure: missing class, missing method, missing call site, shadow mismatch |
| 5. Runtime guard | every start | Mods whose required mixins failed in stage 4 are not loaded, and neither are their dependents. An unexpected `InvalidInjectionException` or `MixinApplyError` at runtime is caught by LibreBlock's Mixin error handler: that mod is disabled for the next start and the player is told |

### 3.2 Statuses shown to the player

| Status | Meaning | Message (example) |
|---|---|---|
| Works | DB: tested, or all checks passed | — |
| Works with limits | Optional injectors dropped, or a feature mapped to LibreBlock | "Dynamic FPS: idle frame limiting works; the 'pause when hidden' detail uses LibreBlock's window events." |
| Not needed | Replaced by the LibreBlock engine or a built-in feature (3.4). Never loaded; players cannot force-load it (Q8) | "Sodium is not needed: LibreBlock has its own renderer. Skipped." |
| Server only | Belongs in the singleplayer server | "Lithium is already part of your singleplayer server." |
| Unsupported | C tier or failed dry apply | "MoreCulling changes 32 internal renderer methods that LibreBlock does not have." |
| Failed | Crashed at runtime | "Disabled after a crash. [Report]" (opens the report flow with the mod, version, prepared-jar hash and log) |

These appear in the mod screen, in the modpack import summary and as a toast at start. Dependencies on "not needed" mods are satisfied by a stub provide when the DB says that is safe (for example optional `sodium:config_api_user` entrypoints). Otherwise the dependent mod gets the same status, with the reason shown.

### 3.3 Compat DB

A separate public repository (`libreblock-mod-compat`) holds JSON files. A snapshot is bundled with each release, and fetched updates are verified by hash.

| Field | Content |
|---|---|
| key | loader, sha1, and the source IDs: Modrinth project and version ID, CurseForge project and file ID and fingerprint (Q6) |
| status | 3.2 |
| `patches` | drop or relax injector (mixin class, method, annotation index), retarget `@At`, disable mixin class |
| `dependencyOverrides` | Same semantics as Fabric Loader's dependency overrides [6] |
| `replacedBy` | LibreBlock feature or option ID |
| `tested` | layer version, surface version, scenario ID, result, date |
| `notes` | Player-facing text (LibreBlock's own words) |

Initial entries:

| Status | Mods |
|---|---|
| Not needed, engine | Sodium, Sodium Extra, Reese's Sodium Options, ImmediatelyFast, MoreCulling; Entity Culling only if tests show LibreBlock's culling covers it |
| Not needed, built-in feature (3.4, Q9) | Iris, Entity Texture Features, Entity Model Features, LambDynamicLights, minimap mods |
| Server only (Q10) | Lithium and FerriteCore: always in the singleplayer server, "not needed" in the client |

### 3.4 Built-in replacements (Q9)

These are LibreBlock features, not compatibility targets. Each mod of the kind gets "not needed" once its feature ships; until then "unsupported", naming the planned feature.

| Feature | Replaces | Default | Notes |
|---|---|---|---|
| Shader packs in the Iris/OptiFine pack format | Iris, OptiFine shaders | MakeUp - Ultra Fast bundled; on or off by default: N4 | Behaviour from the formats' public documentation and Iris's source (LGPL-3.0) [28]; players can add packs |
| Entity texture and model features (the ETF/EMF kind: random and emissive entity textures, custom entity models from resource packs) | ETF, EMF | on | Formats from public documentation and the mods' sources |
| Dynamic lights | LambDynamicLights and similar | on | |
| Minimap | minimap mods | **off, opt-in** | World-map mods: open question N5 |

Default visual upgrade pack (Q9, owner's pick): **MakeUp - Ultra Fast** [29] (Modrinth `makeup-ultra-fast-shaders`). It must be under a GPL-compatible licence.

Background: the earlier candidates Noble (GPLv3, commit `354da6b`) and Sundial Lite (GPLv3, commit `a639459`) [30] are dropped; both had GPLv3 code of their own plus snippets with unclear or GPL-incompatible licences (Noble: 6 ACES files under the A.M.P.A.S. licence, 3 Shadertoy references; Sundial Lite: one CC BY 3.0 function, 2 Shadertoy references).

MakeUp, checked 2026-12-12 at commit `dba8392` (2026-11-26):

| Item | Found |
|---|---|
| Modrinth listing | LGPL-3.0-or-later |
| Licence file | `LICENSE`: unmodified LGPLv3 text. The GPLv3 text it supplements is not in the repository |
| Source file notices | 229 of 318 shader files: "Javier Garduño - GNU Lesser General Public License v3.0", with no "or later", i.e. LGPL-3.0-only. The listing contradicts this, so the notices are what counts. The other 89 have no notice; most are short `#include` wrappers |
| `Credits` file | Lists ideas the pack is "inspired by"; says entries whose code is gone were replaced by the author's own |
| Shipping with LibreBlock | Allowed: LGPLv3 section 2 lets a modified copy be conveyed under GPLv3 [26] |

Third-party code in MakeUp:

| Where | Origin | Licence | Verdict |
|---|---|---|---|
| `lib/cas.glsl` | AMD FidelityFX CAS | MIT, notice kept | compatible |
| `lib/dither.glsl`, `hash13` | Matches David Hoskins's "Hash without Sine" `hash13`; not credited | MIT | compatible; add the MIT notice to LibreBlock's copy |
| `lib/end_portal.glsl` | "adapted from" E-LITE shaders 5, itself a MakeUp edit | LGPL-3.0-or-later (Modrinth) | compatible |
| `lib/fxaa.glsl` | "FXAA 3.11 from Simon Rodriguez" (blog post), after NVIDIA's FXAA 3.11 (Timothy Lottes) | none in the file or the post | **unclear** |
| `lib/ao.glsl` | "Based on old Capt Tatsu's ambient occlusion functions" (BSL); no MakeUp notice | BSL: all rights reserved (Modrinth) | **unclear**: copy or reimplementation |
| `lib/dither.glsl`, `dither13` and `dither17` | `Credits`: atyuwen, Shadertoy `wl3cWX` | none stated (Shadertoy's default is CC BY-NC-SA 3.0, not GPL-compatible) | one-line `fract(dot(p, k))` formulas; probably not copyrightable |
| `src/shadow_src_vertex.glsl`, shadow bias | `Credits`: concept by Emin and gri573 (Complementary) | Complementary License (not free) | one expression, concept only |
| TAA, interleaved noise, R dither, phi noise | `Credits`: Erkaman's gist, a published talk, a public blog, Shadertoy | — | ideas; `lib/fast_taa.glsl` carries MakeUp's own notice, and no copied notice was found |
| `lib/color_blindness.glsl` | Daltonize algorithm | — | published matrices |

Two files remain unclear (N4). The rest can ship once LibreBlock's copy carries the LGPL and MIT notices.

## 4. Version handling

| Case | Handling |
|---|---|
| Mod built for the client's version (26.4) | Normal path |
| Mod built for an older 26.x version (in the study: AppleSkin, Mod Menu, JEI, Continuity and FerriteCore are 26.3 builds) | Load if its `minecraft` range admits 26.4. Otherwise a dependency override from the compat DB, or a player-confirmed override. Run the preparation step's rename shims for known renames, then static check and dry apply. A mod that passes is "works with limits" until tested |
| Mod for 1.21.11 or older (obfuscated, intermediary) | Unsupported. Fabric itself says they need at least a recompile [5]. Would need intermediary remapping plus a second surface |
| Mod for a newer game version than the client | Unsupported until the client updates |
| New game release | Regenerate the inventory from the new corpus, diff the manifest, update bridges and shaped bodies, then re-run the corpus. Only the latest surface is maintained, as SCOPE has the client track the latest version |

Rename shims: tables of `old owner.name+descriptor → new`, per version pair. Sources: public porting primers and Fabric's porting docs, and pairs of the same mod built for both versions (matched by bytecode structure). Never from game jars. The tables are applied as bytecode remapping in preparation.

Fit with LibreBlock's own API ([Modding2.md](Modding2.md)):

* The native API exposes LibreBlock concepts (sessions, observables, stateless events), never game names. It is version-agnostic because it never changes with the surface.
* Bridge call-ins and LibreBlock API events are the same engine points. A Fabric API event, a NeoForge event and a native event fire from one call-in. The native API grows from the points that foreign mods prove necessary.
* The native unsafe tier (mixins into LibreBlock's own classes) uses the core runtime. It carries no stability promise, as Modding2 says.

## 5. Mod management, where it touches the layer

* **Sources (Q6): Modrinth and CurseForge.**

| | Modrinth | CurseForge |
|---|---|---|
| API | v2: search, versions, sha1, dependencies, `client_side`/`server_side` | REST API [31]: search, files, fingerprints, dependencies. Needs an API key (N6) |
| Download | direct | direct only when the author allows third-party distribution; otherwise LibreBlock opens the file's page and picks up the player's download by fingerprint |
| Side information | from the API | none in the API: from `fabric.mod.json` `environment`, NeoForge `side` fields and the compat DB |
| Modpacks | `.mrpack` [27] | CurseForge modpack zip (`manifest.json`, `overrides/`) |

* **Modpacks.** Files are split between the client instance and the singleplayer server's `mods/`: by `env.client` and `env.server` in `.mrpack` files, by the side information above for CurseForge packs. `client-overrides/` and `server-overrides/` go to the matching side, CurseForge `overrides/` to both. Every file passes 3.1 before the pack is reported as playable, and the summary table lists the 3.2 statuses.
* **Singleplayer server mods.** Server halves of installed mods go into the singleplayer server's `mods/` next to Lithium and FerriteCore (1.6). A pack's own Lithium or FerriteCore replaces the default copy only if the version is newer.
* **Restart.** Foreign mods can't be unloaded, so changing them restarts LibreBlock. Native stable-API mods keep their phases (pre-boot, boot, post-boot).
* **Configs.** Instance `config/` is shared with the mods' own config code. The in-game editor uses NeoForge `ModConfigSpec` schemas when present, and otherwise treats files as plain TOML/JSON/properties. Mods' own config screens (Mod Menu entrypoint `modmenu`, NeoForge config screen extension) open as hosted screens.
* **Multiplayer.** The layer must answer the server's mod handshakes: Fabric API networking channel registration and registry sync, and NeoForge's network negotiation. Mods missing on the client are reported by name before joining.

## 6. Performance targets

Reference: the project's iGPU machine. Each value is the change relative to the same LibreBlock build with no mods.

| Metric | No foreign mods | M1 set | M2 set | How measured |
|---|---|---|---|---|
| Start to interactive title screen (warm) | 0 (±2 %) | ≤ +2 s | ≤ +6 s | Boot-task timestamps already in the log, median of 5 runs, `benchmark` suite |
| First start after install (preparation + dry apply) | — | ≤ +10 s, with progress shown | ≤ +40 s | Same, cold cache |
| Heap after joining a world (layer only, without the mods' own data) | 0 | ≤ +48 MB | ≤ +160 MB | JFR heap summary; twins counted by class |
| Metaspace | 0 | ≤ +40 MB | ≤ +120 MB | `-Xlog:class+load`, NMT |
| Frame time, p50 / p99 | 0 / 0 | ≤ +0.2 / +0.5 ms | ≤ +1.0 / +2.0 ms | JFR plus LibreBlock's frame timer over a scripted 60 s flight |
| Client tick | 0 | ≤ +0.3 ms | ≤ +1.5 ms | Bridge tick call-in timers |
| Gate cost with no subscriber | 0 (folded constant) | — | — | JMH in `src/benchmark`; JIT assembly check |

M0 must measure the cost of running LibreBlock's own classes under Knot (class loading through the transforming loader, lost AppCDS). If it is above 1 s, the `GameProvider` keeps `org.libreblock.**` outside the transformable set except packages explicitly opened to the unsafe tier.

## 7. Testing

### 7.1 Harness

* Gradle suite `modTest` (not part of `check`, like `parityTest`). It downloads the pinned corpus by sha1 from Modrinth or CurseForge into `${XDG_CACHE_HOME}/libreblock/modtest/`. Mod jars are never committed.
* It runs LibreBlock with the layer under Xvfb with software GL and connects to a local test server: the publisher's own server with Fabric Loader, Lithium, FerriteCore and the mods' server halves, set up as the singleplayer server is (1.6, Q10). This reuses the parity harness's server management.
* Scenarios are Kotlin scripts driving LibreBlock's input layer and reading LibreBlock's GUI tree and state, not pixels.

### 7.2 Checks per mod

| Level | Check | Automated |
|---|---|---|
| L0 | Metadata and dependency resolution | yes |
| L1 | Link check against the surface (no `missing` members reachable from entrypoints) | yes |
| L2 | Shape check and dry apply: every required injector applies | yes |
| L3 | Entrypoints run without exceptions; no `Surface.missing` in strict mode during boot and world join | yes |
| L4 | Scenario: the mod's feature is observable, and every handler the scenario expects fired (2.7) | yes, scenario written per mod |
| L5 | Soak: 10 min session, no exceptions, frame and tick budgets from section 6 | yes |

M1 scenarios:

* **Dynamic FPS**: unfocus the window, then frame rate ≤ the configured idle limit within 2 s. Refocus, and the limit is restored. The HUD crosshair hook fired. Options save/load round trip.
* **AppleSkin**: hold food, then the HUD saturation and exhaustion overlay elements are present in the GUI tree. The food tooltip has an AppleSkin component. Against the Fabric server with AppleSkin, the sync payload is received.
* **Mod Menu**: the title screen has a mods button, and the pause menu has an entry. Opening it lists exactly the loaded mods, including built-ins. Each mod's config screen opens and closes.

### 7.3 Corpus

* **Fixed regression set**: the study's 50 jars and their dependencies.
* **Rolling set**: the top 100 client-relevant mods per loader for the client's version from Modrinth, plus CurseForge-only mods whose authors allow third-party distribution, refreshed weekly by the study's `select_mods.py`, run at L0–L3. Results become compat DB `tested` entries.
* **Unit tests** in `src/test` for twins, field policies, gates, preparation patches and the shape checker, with tiny synthetic mods in `src/integration-test/resources/mods/` (the repo already has `dummy`, `broken` and `nocode` here).

## 8. Milestones

Sizes are in agent-days of implementation work (one agent session-day). They exclude dirty-room spec time.

| M | Content | Must exist first | Size |
|---|---|---|---|
| M0 | Spikes: (a) LibreBlock launched by Knot through a `GameProvider`, start time measured; (b) Mixin and MixinExtras applied to a generated surface class that calls a Kotlin bridge, including HEAD cancel, `@WrapOperation` on a shaped body and a gate; (c) `inventory` tool producing manifest v0 from the study jars; (d) twin and field-sync microbenchmarks; (e) inventory numbering (1.8) and `check_spec.py --inventory` | — (Q1–Q3, Q5 decided) | 9 |
| SP | Singleplayer on the Fabric dedicated server (1.6): download and verify the publisher's server jar, Fabric Loader, Fabric API, Lithium and FerriteCore; launch and stop it; remove Pumpkin and ViaProxy; rewrite Singleplayer.md | N1 answered (server EULA). Separate from the layer | 10 |
| M1 | **Dynamic FPS, AppleSkin, Mod Menu** (Fabric, all B in the study; the only Fabric A mod, Reese's Sodium Options, requires Sodium) end to end at L0–L5. Covers 152 game classes, 305 members, 18 mixin target classes and 11 Fabric Loader/API packages (study `raw/mods.json`) | M0; SP for the AppleSkin sync scenario. Specs present: `other/client-lifecycle-telemetry`, `ui/hud`, `ui/screens`, `ui/widgets`, `ui/title-loading`, `ui/debug-overlay`. Spec requests: tooltip composition order, toast slot rules, sound play and delayed-play timing, options file load/save timing. LibreBlock parts present: HUD food, health and crosshair, title and pause screens, tooltips, toasts, frame limiter, window focus events | 68 |
| M1 detail | Fabric Loader + `GameProvider` + boot points 5; generator + manifest + strict/missing 8; bridge core (twins, field policies, gates, render-thread executor) 7; M1 bridges and shaped bodies (client object, options, HUD, sound engine, toasts, debug FPS line, event loop, title and pause screens) 14; GUI host + `GuiGraphicsExtractor` bridge + `Component` bridge 10; Fabric API modules (base, lifecycle, client lifecycle, screen, key mapping, resource loader v0/v1, networking) 9; mod resources (lang, textures, sprites) in the assets manager 3; custom-payload bridge (`StreamCodec`, `FriendlyByteBuf` over Netty) 4; preparation + dry apply + statuses + compat DB v0 4; harness + 3 scenarios 4. Order: Dynamic FPS → AppleSkin → Mod Menu | | |
| M2 | Remaining Fabric B mods: Zoomify (+YACL, Fabric Language Kotlin), Veinminer Client (+Veinminer's client side), Jade, JEI (+its config library), Entity Culling, 3D Skin Layers, Not Enough Animations (+tr7zw's TRender and TRansition), Continuity (Fabric Renderer API). FerriteCore is "not needed" in the client and always in the server (Q10). Surface grows to about 964 classes and 2,872 members | M1. LibreBlock entity model parity (model parts, poses), item rendering in GUIs, recipe data on the client (JEI), chunk mesher hooks for the renderer API. Specs for model part posing and block-model quad emission | 160 |
| M3 | Mod management: Modrinth and CurseForge install and update (Q6), `.mrpack` and CurseForge pack import with the client/server split, installs into the singleplayer server, compat DB service and updates, config editor, statuses UI | M1 (can run alongside M2); SP; N6 answered for CurseForge | 45 |
| M4 | NeoForge front-end (Q4): FML emulation, event buses, `DeferredRegister`, `ModConfigSpec`, payloads, the extension interfaces the corpus uses. Targets the study's NeoForge A and B mods: JEI, AppleSkin, Veinminer (+Client), Mouse Tweaks, Jade, Zoomify, Dynamic FPS, 3D Skin Layers, Not Enough Animations, Entity Culling, and Xaero's World Map unless N5 makes it "not needed" (94 events, 335 members, 18 injected methods) | M2 surface; N2 answered for mods with server halves | 100 |
| M5 | Content mods and server handshakes: Fabric registry sync, NeoForge negotiation, mod blocks, items and entities with their models and renderers, mod data on the client | A new study of the top content mods (3 days, same method); M2; M4 for NeoForge | 120 |
| M6 | Older-version rename shims and the per-release update procedure | M2 | 20, then 10–20 per game release |

The built-in replacements (3.4) are LibreBlock features with their own plans and are not counted here.

M1 at 68 agent-days is mostly the one-off core (generator, bridge, GUI host, Fabric API base). The study's finding that hooks barely overlap means M2 grows linearly with the mods, not with shared infrastructure.

## 9. Risks and open questions

### 9.1 Risks

| Risk | Impact | Mitigation |
|---|---|---|
| Rendering mods rely on the game's render backend (the Blaze3D family, render types, vertex consumers); since 26.2 the game can switch between OpenGL and Vulkan [5] | M2 rendering mods fail or cost frame time | Vertex-sink bridge with batching; restrict to the corpus's calls; measure in M2 before promising |
| Boundary hooks apply but are never called | Broken mods with no error | Handler counters in tests (2.7); call-in list reviewed against specs |
| Shape debt: each structural target needs a hand-written body | Linear cost per mod | Shape checker; compat-DB patches; prefer mods' boundary hooks; accept "works with limits" |
| Hierarchy gaps (supertypes not inferable from mods) | `instanceof` or casts fail | Assignability inference; "hierarchy unknown" list as spec requests |
| Fabric Loader `impl` API changes | Launch breaks on a loader update | Pin the version; update deliberately with the M1 suite |
| Threading mismatch (LibreBlock multi-threaded, mods single-threaded) | Races, `ConcurrentModificationException` | Render-thread rule; snapshot views |
| Knot start-time cost for LibreBlock's own classes | Slower start | M0 measurement; narrow the transformable set |
| Legal: game names in a public jar | Takedown risk | Owner already accepted re-creating names as an interface (SCOPE, "it's ok"); names only from public mods' bytecode, with provenance per entry (1.8); *Google v. Oracle* [25] as background |
| Corpus drift: mods update weekly | Compat DB goes stale | sha1-keyed records; rolling L0–L3 runs |
| LibreBlock's Fabric API `impl` drifts from the real Fabric API on servers (networking channels, registry sync) | Handshake failures in singleplayer and multiplayer | Pin the `api` version to the server's Fabric API version; handshake scenarios in `modTest` |
| Lithium, FerriteCore or Fabric Loader have no build yet for a new game version | Singleplayer can't follow the client's update (N3) | Version check before the client update is offered |
| Two JVMs (client and singleplayer server) on low-memory machines | Swapping, slower start | Measure server heap with Lithium and FerriteCore in SP; set server `-Xmx` from total RAM |

### 9.2 Open questions for the project owner

Q1–Q10 are decided (see the sections marked "(Qn)"). The decisions raise these:

| # | Question | Options |
|---|---|---|
| N1 | The publisher's server only starts after its EULA is accepted. Who accepts it, and how? | (a) LibreBlock shows the EULA link on first singleplayer use and writes `eula.txt` only after the player agrees; (b) the player edits `eula.txt` themselves |
| N2 | NeoForge mods' server halves: the singleplayer server is Fabric only (Q10) | (a) only NeoForge mods with no server half, others "unsupported" in singleplayer; (b) run Kilt [14] (LGPL-2.1) unmodified in the server, if it supports the version; (c) a NeoForge server for packs with NeoForge mods, which reverses part of Q10 |
| N3 | No Lithium or FerriteCore build yet for a new game version | (a) start the server without them and say so; (b) hold the client update until they exist |
| N4 | MakeUp - Ultra Fast (3.4): two files have unclear origins (`lib/fxaa.glsl`, from a blog post with no licence; `lib/ao.glsl`, based on BSL, which is all rights reserved). And is the pack on by default on the iGPU reference machine? | Files: (a) ask the author where they came from and ship what the author clears; (b) replace both with LibreBlock's own FXAA and AO in the bundled copy; (c) ship without FXAA and AO until (a) or (b). Default: on / off |
| N5 | Does the built-in minimap include a full-screen world map, making world-map mods (Xaero's World Map, an M4 target) "not needed"? | (a) yes; (b) no, keep them as compatibility targets |
| N6 | CurseForge API key: whose account applies for it, and how is it kept out of the public repository? | (a) a build secret in official builds only (self-built binaries lack CurseForge); (b) players enter their own key |
| N7 | Inventory copies in the dirty room (1.8): specs can only cite numbers if spec writers see the name list | (a) `dirtyroom.py init` copies it read-only, as proposed; (b) spec writers describe behaviour in words and a clean-side reviewer adds the numbers |
| N8 | Q1 says Fabric Loader starts LibreBlock "when mods are installed". Do stable-API native mods alone also take the Knot path? | (a) no: only foreign or mixin-using mods do (1.5, as now); (b) yes: one modded path |

## Sources

1. Fabric Loader, Apache-2.0, including its dependency list in `build.gradle`: https://github.com/FabricMC/fabric-loader
2. `GameProvider` interface: https://github.com/FabricMC/fabric-loader/blob/master/src/main/java/net/fabricmc/loader/impl/game/GameProvider.java
3. Fabric Loader documentation (adaptable to other Java games such as Slay the Spire and StarMade; Mixin is the only supported transformation; nested jars): https://wiki.fabricmc.net/documentation:fabric_loader
4. "Removing Obfuscation from Fabric" (no Intermediary; the game's names at runtime): https://fabricmc.net/2025/10/31/obfuscation.html
5. Fabric's 26.1 announcement (older mods need recompiling; non-remapping Loom; Vulkan backend from 26.2): https://fabricmc.net/2026/03/14/261.html
6. Fabric dependency overrides: https://wiki.fabricmc.net/tutorial:dependency_overrides
7. Fabric API, Apache-2.0: https://github.com/FabricMC/fabric-api
8. Mixin, MIT: https://github.com/SpongePowered/Mixin; Fabric's fork, MIT: https://github.com/FabricMC/Mixin
9. Mixin `@Inject` javadoc (`require`, `expect`, "fail soft"): https://jenkins.liteloader.com/view/Other/job/Mixin/javadoc/org/spongepowered/asm/mixin/injection/Inject.html
10. MixinExtras, MIT: https://github.com/LlamaLad7/MixinExtras
11. Sinytra Connector, MIT: https://github.com/Sinytra/Connector and https://connector.sinytra.org
12. Forgified Fabric API, Apache-2.0: https://github.com/Sinytra/ForgifiedFabricAPI
13. Launchpad, GPL-3.0: https://github.com/Sinytra/Launchpad
14. Kilt ((Neo)Forge mods on Fabric), LGPL-2.1: https://github.com/KiltMC/Kilt
15. Patchwork (Forge on Fabric, archived), LGPL-2.1 / LGPL-3.0: https://github.com/PatchworkMC/patchwork-api, https://github.com/PatchworkMC/patchwork-patcher
16. Cardboard (Bukkit API on Fabric), GPL-3.0: https://github.com/CardboardPowered/cardboard
17. Arclight (Paper on modded servers with Mixin), GPL-3.0: https://github.com/IzzelAliz/Arclight
18. Babric's Fabric Loader fork, Apache-2.0: https://github.com/babric/fabric-loader
19. Legacy Fabric API, Apache-2.0: https://github.com/Legacy-Fabric/fabric
20. Ornithe Standard Libraries, Apache-2.0: https://github.com/OrnitheMC/ornithe-standard-libraries; Calamus, CC0: https://github.com/OrnitheMC/calamus
21. Quilt Loader, Apache-2.0: https://github.com/QuiltMC/quilt-loader
22. NeoForge, LGPL-2.1: https://github.com/neoforged/NeoForge; FancyModLoader: https://github.com/neoforged/FancyModLoader
23. Glowstone (a server of its own implementing the Bukkit API): https://github.com/GlowstoneMC/Glowstone
24. Wine conformance tests (clean-room API reimplementation checked by tests run against the original): https://gitlab.winehq.org/wine/wine/-/wikis/Conformance-Tests
25. *Google LLC v. Oracle America, Inc.*, 593 U.S. 1 (2021): https://www.supremecourt.gov/opinions/20pdf/18-956_d18f.pdf
26. FSF licence list (Apache-2.0 and LGPL compatibility with GPLv3): https://www.gnu.org/licenses/license-list.html
27. Modrinth modpack format (`.mrpack`, `env`): https://support.modrinth.com/en/articles/8802351-modrinth-modpack-format-mrpack
28. Iris, LGPL-3.0: https://github.com/IrisShaders/Iris
29. MakeUp - Ultra Fast, LGPLv3 (headers: no "or later"): https://github.com/javiergcim/MakeUpUltraFast and https://modrinth.com/shader/makeup-ultra-fast-shaders
30. Dropped candidates: Noble, GPLv3: https://github.com/BelmuTM/Noble; Sundial Lite, GPLv3: https://github.com/GeForceLegend/Sundial-Lite
31. CurseForge REST API (API key, third-party distribution flag, fingerprints): https://docs.curseforge.com/rest-api/
32. Lithium, LGPL-3.0: https://github.com/CaffeineMC/lithium
33. FerriteCore, MIT: https://github.com/malte0811/FerriteCore

### Prior art, what each teaches

| Project | Direction | Lesson for LibreBlock |
|---|---|---|
| Sinytra Connector + FFAPI + Launchpad [11][12][13] | Fabric mods on NeoForge | Jar transformation cache, mixin retargeting tables, a public compat site, a warning screen for mixins it can't fix; Fabric API impl over another platform's events |
| Kilt [14] | NeoForge mods on Fabric | A second loader's API can be hosted inside Fabric Loader's runtime; two maintainers, still "very experimental" |
| Patchwork [15] | Forge on Fabric (dead) | Chasing a moving API across versions killed it, so only the latest version gets a surface |
| Babric, Legacy Fabric, Ornithe [18][19][20] | Fabric Loader on other game versions | The loader is reusable; the API layer is per version |
| Cardboard, Arclight, Glowstone [16][17][23] | Plugin API on a different implementation | Bukkit's interface-based API is easy to re-host; the game's concrete classes are not, hence twins and shaped bodies |
| Wine, GNU Classpath [24] | Clean-room API reimplementation | Signature compatibility is checked mechanically; behaviour by tests against the original (LibreBlock: link check, shape check, parity tests) |
