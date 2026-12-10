# Singleplayer

Singleplayer runs [Pumpkin](https://github.com/Pumpkin-MC/Pumpkin) as a local server and connects the client to it. When the client and Pumpkin protocols differ, [ViaProxy](https://github.com/ViaVersion/ViaProxy) runs between them. Both are separate GPL-3.0 projects, downloaded unmodified from their upstream releases.

## First launch

Nothing is bundled. The first launch downloads the pinned runtime into the app data directory and verifies its SHA-256 before use. A failed download is deleted and retried. Later launches reuse the verified files.

| Platform | Data directory |
|----------|----------------|
| Linux | `$XDG_DATA_HOME/libreblock` or `~/.local/share/libreblock` |
| Flatpak | `~/.var/app/org.libreblock.LibreBlock/data/libreblock` |
| Windows | `%APPDATA%\LibreBlock` |
| macOS | `~/Library/Application Support/LibreBlock` |

Inside `singleplayer`:

- `runtimes/pumpkin/<version>/<platform>/`: one directory per Pumpkin version.
- `runtimes/viaproxy/<version>/universal/`: one directory per ViaProxy version.
- `runtimes/manifest.json`: the runtime versions in use.
- `runtimes/update.json`: the last update check and its result.
- `worlds/<world-id>/`: the Pumpkin working directory, its `world/`, `logs/`, and the ViaProxy configuration.

Pumpkin and ViaProxy run from the data directory, so the Linux packages need no extra sandbox permissions.

## Runtime updates

Runtime update checks are off by default. When enabled, LibreBlock checks for new stable Pumpkin and ViaProxy releases at most once a day. A new version is downloaded next to the old one, verified against the release's published SHA-256, and used only if it is compatible with the running client. The previous version is kept, and a running server is never replaced.

## Version support

Singleplayer needs a Pumpkin or ViaProxy release that supports the client's Minecraft version. The client uses 26.4 (protocol 778). No Pumpkin release supports 26.4 yet, so LibreBlock pins its own build of Pumpkin's 26.4 branch from [360900/Pumpkin](https://github.com/360900/Pumpkin) and connects to it directly. The update check switches to an upstream Pumpkin release once one supports 26.4. ViaProxy 3.4.14 supports up to 26.3 (protocol 777) and is only used when the runtime's protocol differs from the client's.

See [Credits](../Credits.md) for licenses and source links.
