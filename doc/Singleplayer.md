# Singleplayer

Singleplayer runs the game publisher's dedicated server with [Fabric Loader](https://github.com/FabricMC/fabric-loader), [Lithium](https://github.com/CaffeineMC/lithium-fabric) and [FerriteCore](https://github.com/malte0811/FerriteCore) as a child process, one per open world, and connects the client to it on `127.0.0.1`.

## First launch

Nothing is bundled. Before the first download a screen asks the player to accept downloading the server (about 70 MB) and its licence terms (EULA). The answer is stored in the `other` profile (`singleplayer.eula`); only after it does LibreBlock write `eula=true` into a world's folder. `--singleplayer` fails until it has been accepted in the GUI.

The client then downloads, verifies and keeps:

| Runtime | Source | Check |
|---------|--------|-------|
| Dedicated server | [version manifest](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json), the version's JSON, its `downloads.server` | SHA-1 of the version JSON and of the jar |
| Fabric server launcher | [Fabric meta](https://meta.fabricmc.net) `v2/versions/loader/<game>`, `v2/versions/installer`, `.../server/jar`; newest stable loader and installer | jar with a main class and `install.properties` naming the game and loader version; its SHA-256 is recorded and checked on reuse |
| Lithium, FerriteCore and their required dependencies | [Modrinth](https://api.modrinth.com) `v2/project/<slug>/version` with `loaders=["fabric"]` and the game version; newest release | SHA-512 and size from Modrinth |

A failed download or check is deleted and retried (3 attempts). Every later start re-hashes the files and reuses them without network access. A mod without a release for the game version is left out and named in the log. The server runs on the client's own Java; when its feature version is below the version JSON's `javaVersion.majorVersion`, the world does not start and the error names the needed version.

On a world's first start the Fabric launcher fetches its own libraries from Fabric's maven and unpacks the server's libraries into the world folder, so that start needs network access and about 140 MB of disk.

| Platform | Data directory |
|----------|----------------|
| Linux | `$XDG_DATA_HOME/libreblock` or `~/.local/share/libreblock` |
| Flatpak | `~/.var/app/org.libreblock.LibreBlock/data/libreblock` |
| Windows | `%APPDATA%\LibreBlock` |
| macOS | `~/Library/Application Support/LibreBlock` |

Inside `singleplayer`:

- `runtimes/server/<game version>/server.jar`
- `runtimes/fabric/<loader version>/fabric-server-mc.<game>-loader.<loader>-launcher.<installer>.jar`
- `runtimes/<mod>/<mod version>/<file>.jar`
- `runtimes/manifest.json`: the selected versions, URLs and hashes.
- `worlds/<world>/`: the server's working directory: `server.properties`, `eula.txt`, `ops.json`, `world/`, `logs/` (`logs/server.log` is the captured console), `crash/`, `mods/` (LibreBlock's mods are linked in and listed in `mods/.libreblock-managed`; other jars are left alone).

## Start and stop

Each start writes into `server.properties`: `server-ip=127.0.0.1`, a free loopback port, `online-mode=false`, `enforce-secure-profile=false`, `white-list=false`, `spawn-protection=0`, the management server on a second free loopback port with a new random secret (`management-server-enabled`, `-host`, `-port`, `-secret`, TLS off), and the world's seed, game mode, difficulty, hardcore flag, view and simulation distance. Other keys are kept. `ops.json` gets the local player's offline UUID at level 4 when the world allows commands. The world is ready at the server's `Done (` log line. Stopping sends `stop` on stdin, waits up to 60 seconds, then ends that process.

## Updates

Runtime update checks are off by default (`updater.runtimes` in the `other` profile). When enabled, LibreBlock resolves the newest versions at most once a day and downloads them next to the old ones; a failed check or download keeps the previous runtime.

## Version support

The client uses 26.4 (protocol 778) and asks for the server, Fabric Loader and mods of that version. A new client version picks its own runtime the same way.

See [Credits](../Credits.md) for licenses and source links.
