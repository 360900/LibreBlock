# Singleplayer

Singleplayer runs the game publisher's dedicated server with [Fabric Loader](https://github.com/FabricMC/fabric-loader), [Lithium](https://github.com/CaffeineMC/lithium-fabric) and [FerriteCore](https://github.com/malte0811/FerriteCore) as a child process, one per open world, and connects the client to it on `127.0.0.1`.

## First launch

Nothing is bundled. Before the first download a screen asks the player to accept downloading the server (about 70 MB) and its licence terms (EULA). The answer is stored in the `other` profile (`singleplayer.eula`); only after it does LibreBlock write `eula=true` into a world's folder. `--singleplayer` fails until it has been accepted in the GUI.

The client then downloads, verifies and keeps:

| Runtime | Source | Check |
|---------|--------|-------|
| Dedicated server | [version manifest](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json), the version's JSON, its `downloads.server` | SHA-1 of the version JSON and of the jar |
| Fabric Loader and its libraries | [Fabric meta](https://meta.fabricmc.net) `v2/versions/loader/<game>` (newest stable loader), then `v2/versions/loader/<game>/<loader>/server/json`: main class, JVM options and the library list | each library against the SHA-512, SHA-256 or SHA-1 the meta publishes; a library without a published hash (the loader itself) gets its SHA-256 recorded at the first download and checked on reuse |
| Lithium, FerriteCore and their required dependencies | [Modrinth](https://api.modrinth.com) `v2/project/<slug>/version` with `loaders=["fabric"]` and the game version; newest release | SHA-512 and size from Modrinth |

The three sources are asked at once, and the files download at once; the server unpacks while the libraries and mods download. A failed download or check is deleted and retried (3 attempts). Every later start re-hashes the files and reuses them without network access. A mod without a release for the game version is left out and named in the log; it is looked up again at each start while the network is available. The server runs on the client's own Java; when its feature version is below the version JSON's `javaVersion.majorVersion`, the world does not start and the error names the needed version.

Once per server jar the server is run with `--help` in `runtimes/server/<game>/unpacked/`, which unpacks its libraries and the game into `libraries/` and `versions/` there. Before each start these files and the Fabric libraries are hard-linked into the world folder (copied where the file system has no hard links), so a world adds only its own data and a new world's first start needs no network once the runtime exists.

| Platform | Data directory |
|----------|----------------|
| Linux | `$XDG_DATA_HOME/libreblock` or `~/.local/share/libreblock` |
| Flatpak | `~/.var/app/org.libreblock.LibreBlock/data/libreblock` |
| Windows | `%APPDATA%\LibreBlock` |
| macOS | `~/Library/Application Support/LibreBlock` |

Inside `singleplayer`:

- `runtimes/server/<game version>/server.jar`
- `runtimes/server/<game version>/unpacked/`: the server's unpacked `libraries/` and `versions/`.
- `runtimes/server/<game version>/cds/<key>.jsa`: the server's class data sharing archive (below).
- `runtimes/libraries/<maven path>`: Fabric Loader and its libraries.
- `runtimes/<mod>/<mod version>/<file>.jar`
- `runtimes/manifest.json`: the selected versions, URLs and hashes.
- `worlds/<world>/`: the server's working directory: `server.properties`, `eula.txt`, `ops.json`, `world/`, `logs/` (`logs/server.log` is the captured console), `crash/`, `mods/` (LibreBlock's mods are linked in and listed in `mods/.libreblock-managed`; other jars are left alone), and the hard-linked `libraries/`, `versions/` and `.fabric/server/<game>-server.jar`. A leftover `pumpkin.toml` from older versions is deleted when the world is opened.

The world list shows every folder in `worlds/` with a `world/level.dat` or `level.dat_old`. One without an entry in the `singleplayer` profile (a damaged or lost profile, a copied folder) gets a new entry when the list opens. A damaged profile file is kept as `Default.json.corrupt`, one of a newer version as `Default.json.newer`.

## Start and stop

The server is launched as `java -Xmx<heap> <Fabric JVM options> -XX:ErrorFile=logs/hs_err_pid%p.log -Dfabric.gameJarPath=.fabric/server/<game>-server.jar -cp <Fabric libraries> <Fabric main class> --nogui --universe . --world world`. The heap is a quarter of the system memory, rounded down to 256 MiB, within 1 to 4 GiB; `singleplayer.memory` in the `other` profile (MiB, 0 for automatic) overrides it.

The server's classes are shared through a dynamic class data sharing archive (AppCDS), one per runtime, Java and launch options (the key hashes the Java path and version, the options before `-cp` and the size and time of the server jar, the Fabric libraries and the mods). While none exists, the start adds `-XX:ArchiveClassesAtExit=<key>-<random>.jsa.part`; the JVM writes the archive (about 100 MB) when the server exits, which makes that one stop 3 to 5 seconds longer, and after an exit with code 0 it becomes `<key>.jsa` and replaces the archives of other keys. Later starts add `-XX:SharedArchiveFile=<key>.jsa` and skip loading and verifying those classes again (on a 20-thread machine the server was ready after 7.4 s instead of 9.8 s). The JVM checks every archived class against the bytes Fabric's class loader defines and loads a changed one normally, so a world with other mods or mod settings starts as it would without the archive; a missing, truncated or foreign archive is ignored. The JVM maps it only while the class path jars have the size and modification time they had when it was made, so the world's Fabric libraries get the times of the shared files, also where they are copies. Recordings left by a killed client are deleted after a day.

While the server starts, the client already loads the session's registries and assets, so it connects as soon as the server is ready.

Each start writes into `server.properties` (protocol/server-management 70): `server-ip=127.0.0.1`, a free loopback port, `online-mode=false`,
`enforce-secure-profile=false`, `white-list=false`, `spawn-protection=0`, `force-gamemode=false` (the server's own setting also moves operators, so LibreBlock
enforces the default game mode itself), the management API on a second free loopback port with a new 40-character secret (`management-server-enabled`, `-host`,
`-port`, `-secret`, TLS off), view and simulation distance. `gamemode` and `difficulty` come from the save's `level.dat` (`GameType`, `difficulty_settings`), so
changes made in the game (`/difficulty`, `/defaultgamemode`) survive the start's overwrite; the world list entry is updated from the save before each start and
after each stop. Opening the world to LAN restarts the server with an empty `server-ip` (every interface) and the chosen port; the client keeps joining it on
`127.0.0.1`. Only the first start, while the save holds no world (neither `world/level.dat` nor `world/level.dat_old`, links and unreadable files counting as a
world), writes the creation keys `level-name` (the world's name), `level-seed` and `hardcore`. A world whose dimensions these keys cannot express (single biome;
custom dimensions kept by Re-Create; a flat Re-Create whose overworld type, nether, end or extra dimensions differ from what the flat keys make) also gets
`world/data/minecraft/world_gen_settings.dat` and then `world/level.dat` written before that start, under the save's `session.lock`, which is released before
the server starts. Both are staged first and moved into place, `level.dat` last; the save, its folder and `data/minecraft` must be real folders, not links.
`level.dat` records commands as not allowed (only `ops.json` grants them) and `initialized` as 0: until the server has set the world up, the world counts as new
for later starts and retries, and the world list and Re-Create treat it as not yet saved (keeping the copied `datapacks` folder and pending game rules). The
creation settings keep the enabled features and the dimension tags, with their tag types, in the profile. Creation game rules are set after each start until the
saved `game_rules.dat` has their values; play waits at most 10 seconds for all of that together. Other keys are kept. `ops.json` keeps the entries the server
would read and gets the local player's offline UUID at level 4 when the world allows commands.

When the server logs `Json-RPC Management connection listening on 127.0.0.1:<port>`, the client connects to `ws://127.0.0.1:<port>/` with
`Authorization: Bearer <secret>` and the world is ready at `server/started` (or `server/status` reporting `started`); world upgrade notifications show as
progress. Without the API it falls back to the `Done (` log line. Difficulty, game rules and saving use the API (`serversettings/difficulty/set`, `gamerules`,
`gamerules/update`, `server/save`) with the console commands as fallback. Stopping calls `server/stop`, or sends `stop` on stdin when the API fails, waits up to
60 seconds, then ends that process.

A starting server reads the stop only once it is up, and its process outlives the final save by a few seconds. After Cancel the client therefore ends the
process as soon as it can take the save's `session.lock` itself: then the server does not have the world open. While the server holds the lock it gets the time
of a normal stop, and one that began to upgrade or optimise the world is never ended this way. A server that did not open the world within 5 minutes is ended as
well, and the start fails.

Before it opens the world, the server empties and writes `server.properties` and the mods' files in `config/`, so after such an end the client puts back what
they held before the launch and drops the mod loader's cache of unpacked mods. Until the world is free its row in the world list is locked and says that it
waits for the server; the other worlds can be played.

A world that cannot be started, loaded or upgraded does not crash the client, as a failing integrated server would: the error screen names the reason (with the server's crash report when it wrote one) and the client keeps running. A saves folder that cannot be read shows the world list's error screen (ui/world-list 13) instead of a crash, too.

A server that crashes or exits without a stop request while the player is in the world does not crash the client either, where a crashing integrated server would. A watchdog notices the ended process within 100 ms; when the player's connection closes first, the client gives the process up to 2 seconds to end before it treats the loss as a normal disconnect. The crash is recorded like a failed start (a log in `crash/`, the world list entry's last exit marked unexpected), the world lock is released, and a world opened to LAN stops its announcement; a crash log that cannot be written is skipped and logged, and the rest still happens. The world only shows as crashed once it is released. A server that a restart or a new start replaced while the client waited for it to end is not recorded as a crash. The client then shows the disconnected screen with a short reason ("The world's server stopped unexpectedly", pointing to the crash folder only when the crash log was written), no disconnection report and a button back to the title screen; a disconnect message the server sent before exiting is shown instead when there was one. The world files are left as the server last saved them.

## Updates

Runtime update checks are off by default (`updater.runtimes` in the `other` profile). When enabled, LibreBlock resolves the newest versions at most once a day and downloads them next to the old ones; a failed check or download keeps the previous runtime.

## Version support

The client uses 26.4 (protocol 778) and asks for the server, Fabric Loader and mods of that version. A new client version picks its own runtime the same way.

See [Credits](../Credits.md) for licenses and source links.
