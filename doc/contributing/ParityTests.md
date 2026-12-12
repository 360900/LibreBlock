# Parity tests

Tests in `src/parity-test` run LibreBlock against a real vanilla server and compare what it does with what vanilla does. Only observable behavior is used: RCON responses, the vanilla data generator reports and what the client receives. Never read or decompile Minecraft's code.

Run them with `./gradlew parityTest` (needs network on the first run, not part of `check`).

Only the parity tests download the vanilla server and run its data generator; the client reads its own tables (`util/data`). Server jars and generated data are cached in `${XDG_CACHE_HOME:-~/.cache}/libreblock/parity/<version>/`, the client's runtime downloads in `.../parity/client/`.
Never commit Mojang files: jars, generated reports, worlds.
