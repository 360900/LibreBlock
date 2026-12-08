# Parity tests

Tests in `src/parity-test` run LibreBlock against a real vanilla server and compare what it does with what vanilla does. Only observable behavior is used: RCON responses, the vanilla data generator reports and what the client receives. Never read or decompile Minecraft's code.

Run them with `./gradlew parityTest` (needs network on the first run, not part of `check`). If the version needs a newer Java than the one running the tests, pass `-Dlibreblock.parity.java=/path/to/java`.

Server jars and generated reports are cached in `${XDG_CACHE_HOME:-~/.cache}/libreblock/parity/<version>/`, the client's runtime downloads in `.../parity/client/`.
Never commit Mojang files: jars, generated reports, worlds.
