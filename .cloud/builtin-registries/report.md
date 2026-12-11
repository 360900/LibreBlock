# builtin-registries

Spec: `data/builtin-registries`. Base: `origin/port/26.4` at `42dc9c443` (developed on `56f3b4b7f`, then rebased; one conflict in `ItemRegistry.kt`, both sides kept). First of the stacked data jobs, so no `parent`.

Section numbers: "B" is Behavior, "D" is Data and identifiers.

## Differences found and fixed

1. **Ids came from the game's data generator** (B2, D1 to D26). `VanillaRegistries.entries` read every id table from the generator's `registries.json`. It now takes all 26 tabulated registries from `assets/libreblock/data/builtin_registries.json`, which `util/data/builtin_registries.py` generates from the spec (29 registries, 859 entries; `entity_type`, `block` and `item` carry only their default). Only `sound_event` still comes from the generator (the spec defers it), as do blocks, items and entities.
2. **`game_event` and `point_of_interest_type` had no registry** (D14, D26). Added `Registries.vibrationEvent` (wire `minecraft:game_event`, separate from the existing `gameEvent` packet ids) and `Registries.pointOfInterestType`.
3. **Component type ids were a hard-coded list** (D12). `ItemComponentCodecs.COMPONENT_IDS` is now built from the `data_component_type` table.
4. **Direct value lookup, defaulted registries** (B1). An add-entity packet with an out-of-range type was skipped with a log line; it now becomes the default `pig`. Block action and the beehive debug subscription now fall back to `air`. The `entity_data` and bee item components fall back to `pig`.
5. **Direct value lookup, registries without a default** (B1). An unknown block entity type (block entity data packet, chunk block entities) was skipped with a log line; it is now a decode error. A recipe book entry with an unknown `recipe_book_category` id is now a decode error.
6. **Direct holder lookup** (B1). Out-of-range ids are now decode errors, also in defaulted registries: debug subscription POI type and game event, and the item component fields for mob effect, attribute, potion, block entity type, predicate type, item, component type and sound event.
7. **Inline-or-id holder** (B1). A negative value is now a decode error (`Codecs.idOr`, `RegistryLookups.readHolderOr`); `Int.MIN_VALUE` no longer wraps into a valid id.
8. **Holder set** (B1). A negative count is a decode error, preallocation is capped at 65536, a tag must be bound in the received tags, and ids of built-in registries are range-checked (`RegistryLookups.readHolderSet`, `ItemComponentCodecs.holderSet`, `ItemStacks.readItemIdSet`, `TagManager.bound`).
9. **Tag id lists** (B1). For built-in registries `TagsS2CP` now drops out-of-range ids, keeps duplicates and applies no default fallback (`RegistryLookups.tag`, `tagIds`).
10. **`ItemRegistry.contains(0)` was false** although `air` is entry 0 (B2, cited `item` default). Fixed so range checks accept it.

Other existing files touched: `VanillaData.kt` (doc comment only), `PlayInByteBuffer.kt` (`readRegistryItem` with a default), `util/ReadMe.md` (new "Data Tables" section).

## Tests added

- `src/test/java/org/libreblock/data/builtin/BuiltinRegistriesTest.kt` (17): tables and counts of all 26 tables against the spec, the defaulted registries, test vector rows 2 to 12, the edge-case orders, the differences from 26.3, component ids out of range, and that the client's own tables (map pin types, recipe book categories, component codecs) follow the registries.
- `src/integration-test/kotlin/org/libreblock/data/builtin/BuiltinRegistryLookupsTest.kt` (9): loaded 26.4 registries follow the tables, cited registries have every id, test vector row 1 (block 0, 1310, 1311, -1), add-entity default, block entity types out of range, tag id lists, holder sets in item components, entity data default, debug subscription ids.
- `util/data/test_generate.py` (15): the generator and its spec helpers on a synthetic spec, its error cases, and that the checked-in file equals a fresh generation (skipped when the specs are not installed).

## Existing tests changed

None.

## Test result

`./gradlew test integrationTest` after the rebase: `BUILD SUCCESSFUL`. test: 3257 tests, 0 failures, 1 skipped. integrationTest: 2857 tests, 0 failures, 27 skipped (the existing "Not yet implemented!" skips).

`python3 -B util/data/test_generate.py`: 15 tests, OK. A fresh run of `util/data/builtin_registries.py` writes a file identical to the checked-in one.

## In game

The client joins Pumpkin 26.4 and the world renders (`joined-world.png`; after the rebase: `joined-after-rebase.png`). Checked through commands on the pre-rebase build:

- `/effect give` with speed, haste and breath_of_the_nautilus: accepted, the three icons show (`effect-icons-speed-haste-nautilus.png`). With `--verbose` the effect packets decoded to the right names, including the last two ids of `mob_effect` (39, 40).
- `/particle` with heart and end_rod: both render (`particles-heart-end-rod.png`).
- `/give` of a potion with `potion_contents` and of a spyglass: both arrive and render in the hotbar and hand (`given-potion-and-spyglass.png`).
- No decode error or exception in the client log apart from missing-asset warnings (textures, models, sounds).

The pre-rebase base did not compile its particle shader (fixed upstream in `a9d98989d`); the upstream hunk was applied for the check only and is not part of this branch.

## Not finished or not verified

- **Award stats** (B1 fallback for `block`, `item`, `entity_type` stat keys, D19, D20): `StatisticsS2CP` is untouched, it belongs to the `advancements-stats` job. The tables for `stat_type` and `custom_stat` are loaded and tested.
- **Commands packet** (D11, D23, D24): the tables are loaded and tested; the packet's readers are untouched, they belong to the `command-arguments` job.
- **Holder sets of synchronized registries** (damage type, banner pattern and so on): ids are not range-checked, that needs `data/synced-registries`.
- **`sound_event`**: still from the generator; inline-or-id sound ids are checked against the session's sound registry.
- **Hard-coded lists in test utilities** (`PlayPacketTestUtil`) are left as they are.
- **Summoned villager**: `/summon minecraft:villager` is accepted and decodes without error, but the villager was not brought into view, so villager type and profession are covered by tests only.
- **Particle 31 (`freezing`) in entity metadata**: with the freezing effect Pumpkin sends 4 more bytes after particle id 31 (`0a 11 01 1f 07 01 8c 01 ff`) than the client's particle payload table expects, which logs a `ByteBufferUnderflowException` warning for that metadata packet. The id itself matches the table. The payload belongs to the particle spec or is a Pumpkin quirk; not changed here.

## Unclear in the spec

- Open questions 1 and 2: there is no normative id table for `block` and `item`. Nothing guessed: both keep the generator's ids and only their default (`air`) is in the data file.

## For the next data job

- **Format**: one JSON file per spec in `src/main/resources/assets/libreblock/data/<name>.json`, compact, one top-level key per line so diffs stay readable. Identifiers are stored without the `minecraft:` namespace. A registry is `{"default": "<entry>", "entries": ["<entry>", ...]}`, index = protocol id, both keys optional.
- **Generator**: `util/data/<name>.py` per spec, on top of `util/data/spec.py` (`read`, `sections`, `section`, `tables`, `code`, `path`, `dump`, `write`). Each script cross-checks the spec against itself (counts in headings, sequential ids, duplicates) and fails instead of writing a partial file. Options: `--specs`, `--output`. Add its cases to `util/data/test_generate.py` and a line to `util/ReadMe.md` ("Data Tables"). Run the Python tests with `python3 -B` so no `__pycache__` is left in the tree.
- **Loading**: `BuiltinData.read<T>("<name>")` reads a file from the integrated assets. A table of registry ids only needs its file name added to `BuiltinRegistries.TABLES`: files merge per registry, so adding `entries` for `sound_event`, `block`, `item` or `entity_type` gives them a table without code changes, and `ItemComponentCodecs.registry()` then uses it instead of the session registry.
- **Replacing generator data**: `VanillaRegistries.entries` is the one place that maps tables to the format `Registries.load` reads; `ids("<registry>")` takes a registry from the tables. Move a line from `registries[...]` or `data.*` to a table there, and drop the matching generator output from `VanillaData` once nothing reads it.
- **Tests**: unit tests need `IntegratedAssets.DEFAULT.load()` first; 26.4 registries in integration tests come from `CreativeTestUtil.vanilla`.

## Process note

The implementing agent's first client start opened the machine's real audio device for about 40 seconds before it was restarted with `ALSOFT_DRIVERS=null`.
