# Various tools to make the development easier

## Server Wrapper

The script asks you for a version of minecraft, you enter it (can be a snapshot), The script copies the TEMPLATE folder and starts the server.jar. If the server.jar does not exist, it will download the correct file from mojangs servers.

#### Installation / Usage

1. Download the script
2. Create a folder called "TEMPLATE" with the lowest version possible (if you use 1.8 - 1.16 inclusive snapshots, create a world in 1.7) with your map (minecraft can upgrade a world, but it cannot downgrade versions, especially not after 1.13). It should contain an eula.txt, your ops.json, your world, and all files you need.
3. Adjust the `javaPath` in the file (edit with an editor). If Java 8 is your default JRE, just insert `java`.
4. Run the script with `python3 server_wrapper.py`. You can pass the parameter `download-all` and it will create an offline cache for all minecraft versions (latest - first)

## Assets Properties Generator

Adds a release to the `assets_properties.json` resource: `python3 util/assets_properties_generator.py <version>`.
It reads the hashes from Mojang's version manifest and runs the `assetsProperties` Gradle task to compute the jar assets hash.

## Data Tables

The client's own tables of the game's data are generated from the reviewed specs (`$LIBREBLOCK_SPECS`, default `$XDG_DATA_HOME/libreblock-specs`, or `--specs <dir>`) into `src/main/resources/assets/libreblock/data`, one script and one file per spec:

- `python3 util/data/builtin_registries.py`: `builtin_registries.json`, the built-in registries in protocol id order, from `data/builtin-registries`.
- `python3 util/data/sound_events.py`: `sound_events.json`, the `sound_event` registry in protocol id order, from `data/sound-events`.
- `python3 util/data/sound_subtitles.py`: `sound_subtitles.json`, the subtitle key of every `sound_event` entry that has one, in protocol id order, from `data/sound-subtitles`; it reads `sound_events.json`. The default sounds keep these keys for the events they replace.
- `python3 util/data/block_states.py`: `block_states.json`, the block registry in id order with each block's state schema (properties, their values in declared order, default state), from `data/block-states`; global state ids follow from it.
- `python3 util/data/item_defaults.py`: `item_defaults.json`, the item registry in id order with each item's default data components in their data form (the common map, then the item's additions and overrides), and the cooking times of the fuel references, from `data/item-defaults`.
- `python3 util/data/packet_ids.py`: `packet_ids.json`, the 26.4 packet names of every state and direction in packet id order, from `protocol/packet-changes`; the per-state specs `protocol/packets-login-configuration`, `protocol/packets-play-clientbound` and `protocol/packets-play-serverbound` must agree with it.
- `python3 util/data/entity_types.py`: `entity_types.json`, the `entity_type` registry in protocol id order, from the type table of `entity/types`; its count and default must agree with `data/builtin-registries`.
- `python3 util/data/core_pack.py`: the built-in data pack the client reads synchronized registry entries listed without data from, `core_pack/<registry path>.json` per synchronized registry (entries in the data form of the registry's network schema, by entry path) and `known_packs.json`, the known packs the client trusts, from `data/core-pack-world`, `data/core-pack-items`, `data/core-pack-variants` and `data/core-pack-blocks`; keyframes come from `rendering/sky` and the default states of copied blocks from `data/block-states`.

The names that block and item files of resource packs had in older releases come from the Minecraft Wiki, not from a spec: `python3 util/data/renamed_files.py <page>` writes `flattened_files.json` (1.13) and `renamed_files.json` (later releases) into `src/main/resources/assets/libreblock/mapping`. The script names the pages, the revision to save as `<page>` and the corrections to it, and stops at a new name that the client's own tables do not have.

Test with `python3 util/data/test_generate.py`.

## Fonts

Galmuri7: `python3 util/fonts/generate_galmuri7.py` builds the integrated bitmap sheets and `default.json`.

Unifont: `python3 util/fonts/generate_unifont.py` builds `font/unifont.zip`, `font/unifont_jp.zip` (the Japanese variants) and `font/include/unifont.json` from the pinned GNU Unifont release, and writes the OFL license next to them.

Other fonts: `python3 util/pack/art/fonts.py` builds the Standard Galactic Alphabet, illageralt, accented Latin and non-Latin European sheets and their font definitions in the integrated assets.

## Sounds

Builds the default sounds resource pack from the repositories at the commits pinned in `util/sounds/mapping.json`: `python3 util/sounds/generate_sounds.py [<mineclonia> <VoxeLibre>] [--output <zip>]`.

Without paths it shallow-fetches the pinned commits into `$XDG_CACHE_HOME/libreblock/sounds` (default `~/.cache/libreblock/sounds`). Existing checkouts can be passed instead. The zip contains the `sounds.json` overlay, the `.ogg` files, `SOUNDS.md` and the license texts; it is deterministic, with sorted entries and fixed timestamps and permissions. The default output is `build/sounds/libreblock-sounds-1.zip`; the command prints its size and sha256.

The same run regenerates `SOUNDS.md` and the music track names shown in the now-playing toast, `src/main/resources/assets_defaults/libreblock/lang/en_us.json` (`Author - Title` from each file name). Test with `python3 util/sounds/test_generate.py`.

To publish, create the GitHub release `sounds-1` and upload the zip as `libreblock-sounds-1.zip`, then update `URL`, `SIZE` and `SHA256` in `src/main/java/org/libreblock/assets/sounds/DefaultSounds.kt`.

## Default Pack

Builds the default resource pack from our own files in `pack/assets/minecraft`, Pixel Perfection Legacy and the Pixel Perfection Fidelity files listed in `util/pack/fidelity.txt`: `python3 util/pack/generate_pack.py [<pixel perfection> <fidelity>] [--output <zip>]`.

Without paths the generator downloads and verifies both pinned zips in `$XDG_CACHE_HOME/libreblock/pack` (default `~/.cache/libreblock/pack`). Our files override both packs. `util/pack/exclude.txt` drops unwanted Legacy files, including branding. `util/pack/vanilla_overlap.txt` blocks stock textures and their metadata from either source and from derived assets. `restore_alternates` fills specific gaps with artwork verified against XSSheep's Pixel Perfection V3.6.

`util/pack/derive.py` makes the textures neither pack has, puts paper strips under the dark labels of the containers and turns the shield patterns into white masks with alpha. Old model keys are brought to the current format, and texture names that no file has or that stand for a copy of a plain texture become the plain name (`MODEL_TEXTURES`, `MODEL_SLOTS`). The build fails when a model still names a texture that neither the pack nor the client's own assets have, when a picture is completely transparent without a reason in `EMPTY`, when a blinking heart equals the plain one, and when a box of a model shows transparent pixels with nothing solid behind them without a reason in `SEE_THROUGH`.

`util/pack/recolor.py` then matches the third-party textures to the brightness, contrast and hue of the originals. `util/pack/colors.json` holds only averages: mean L, a and b and the deviation of L and of chroma in OKLab per texture. Its tables name the families that share one color map, the textures the game tints, the parts with a map of their own, our own textures that are matched too and the textures left alone. The credits mark every changed file as recolored.

The default output is `build/pack/libreblock-pack-3.zip`. Entries are sorted with fixed timestamps and permissions. The zip includes `pack/pack.mcmeta` (the build fails when it does not name the current pack format), `pack.png`, per-file credits and license texts.

Test with `python3 util/pack/test_generate.py` and `python3 util/pack/test_recolor.py`.

Before release, run `python3 util/pack/check_vanilla.py <client.jar> <pack.zip> [--threshold 0.2] [--tolerance 0]`. It reports identical files and identical visible PNGs under any name. At matching paths it also checks for at least 20 percent visible pixel overlap after scaling. Any match returns exit code 1.

To publish, create the GitHub release `pack-3` and upload the zip as `libreblock-pack-3.zip`, then update `URL`, `SIZE` and `SHA512` in `src/main/java/org/libreblock/assets/resource/DefaultResourcePack.kt`.

## World Art

Redraws the armor trims with their own key palette (`palettes/libreblock_trim_key.png`), the trim palettes, piglin banner and shield, the `mojang` banner pattern (a star on the banner, shield and pattern item), conduit wind, end crystal beam, end flash, End sky, chiseled soulshale and the turtle egg shells in `pack/assets/minecraft/textures`: `python3 util/pack/art/world.py`.

## Filled Art

Our replacements for the stock textures that `util/pack/vanilla_overlap.txt` keeps out, and for the game screenshots and unsourced paintings in the upstream packs:

- `python3 util/pack/art/paintings.py` downloads the scans listed in `util/pack/art/paintings.json` (pinned by hash), crops and scales them.
- `python3 util/pack/art/entities.py` draws the villager professions, player skins, tropical fish, ghasts and small entity layers.
- `python3 util/pack/art/fills.py` draws the menu, block, weather and trim textures.
- `python3 util/pack/art/redraws.py` draws the particles, blocks, icons and glints that the upstream packs only recolored from the originals.
- `python3 util/pack/art/interface.py` draws the interface pictures that are empty upstream (icons of empty slots, buttons, frames, recipe overlays) and the blinking hearts, most of them from other pictures of the pack.

`util/pack/origins.json` records the origin of every own file that is not drawn from scratch (painting, model sample or derived), which ends up in the credits.

## Missing Language Keys

`python3 util/lang/missing_keys.py <vanilla en_us.json>` prints the keys missing from the integrated English file (`src/main/resources/assets_defaults/minecraft/lang/en_us.json`) and the keys it has that the vanilla file no longer has.

## Missing Assets

`python3 util/assets/missing_assets.py <client.jar> <asset index.json> <vanilla sounds.json> <default pack.zip>` writes `doc/MissingAssets.md`: the vanilla assets and sound events that the default resource pack, the default sounds and the integrated assets (`assets/`, `assets_override/`, `assets_defaults/` and `pack/assets/minecraft`) do not replace yet, and the default pack's files that are identical to vanilla.

## Translations

`python3 util/lang/translate.py [LOCALE...]` translates the integrated English text into every locale in `util/lang/locales.json` (or the ones given) with opencode agents, into `$XDG_CACHE_HOME/libreblock/lang` (default `~/.cache/libreblock/lang`). It resumes where it stopped, translates game names first and reuses them as a glossary, and only keeps strings whose placeholders and line breaks match the English. `--rephrase <file>` retranslates the keys of a `{locale: [keys]}` file with independent wording, steering away from their current wording. Next to each `<locale>.json` it records in `<locale>.from.json` the English text each value was translated from. `--models`, `--jobs` and `--chunk` tune the run.

`python3 util/lang/bundle.py [DIR]` copies the complete translations into `src/main/resources/assets_defaults/minecraft/lang` and lists them in its `pack.mcmeta`, so the language menu shows them. Locales missing keys are skipped; translating them again fills the gap. When a recorded English text differs from the current one, the locale is skipped, the outdated keys are listed and `pack.mcmeta` is left unchanged; retranslate them with `--rephrase`.
