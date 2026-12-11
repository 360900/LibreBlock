# sound-events

Spec: `data/sound-events`. Second of the stacked data jobs. Developed on `cloud/builtin-registries`; that job is in `origin/port/26.4` now (`f75dcc9ae`), so this branch is rebased onto `origin/port/26.4` at `163fc5b0b` and has no `parent`.

Rule numbers are the spec's Behavior statements 1 to 10.

## Base problem (not from this job)

Unmodified `origin/port/26.4` at `163fc5b0b` (texture atlases) joins the server but the window stays black under Xvfb: `IllegalStateException: Texture unit array overflow: 16 >= 16` in `OpenGlRenderSystem.allocateTextureIndex`, called from `RenderLoader.attachPlay`, then `No play session is attached to this render context` on every frame. Its parent `ff6ed3fe6` renders. This branch shows the same black window on `163fc5b0b`, so `joined-after-rebase.png` was taken with this branch's code commit applied to `ff6ed3fe6`, where it applies cleanly, joins and renders.

## Differences found and fixed

1. **Ids came from the game's data generator** (rule 1, Data and identifiers).
   - `VanillaRegistries.entries` read `minecraft:sound_event` from the generator's `registries.json`. It now takes the 2049 entries from `assets/libreblock/data/sound_events.json`, which `util/data/sound_events.py` generates from the spec's id table.
   - `BuiltinRegistries.TABLES` gained the file, so `BuiltinRegistries["sound_event"]` exists (no default), item component sounds are range-checked against the table, and tag id lists of `minecraft:sound_event` drop ids out of range (rule 3).
   - The generator is still used for blocks, items and entity types.
2. **Registry data could replace a built-in registry** (rule 1). `Registries.updateNbt` cleared and refilled any registered registry the server named in `minecraft:registry_data`, `sound_event` included. It now skips every registry in `BuiltinRegistries.names` (so also `block`, `item`, `fluid` and the rest) and does not record it in `synced`. See "Rebase" for what upstream changed here.
3. **No walk over the registry on engine start** (rule 4, edge case "Built-in entry missing from `sounds.json`").
   - `SoundEngine.reload()` forgets the warnings, then warns once per built-in entry without a definition, in id order, and marks it warned so a later play attempt stays quiet.
   - It runs when the audio player starts and on every `restart()`.
   - The warned set was never cleared before, so "once per id until the next reload" (`sound/engine` 3.2) did not hold either.
4. **Sound holder in packets** (rule 5). `PlayInByteBuffer.readSound` (sound, sound_entity, explode) uses the shared inline-or-id holder lookup. Ids out of range already failed, through a `NullPointerException` of the registry; the rule is now explicit and the same as for item components.
5. **No decoder for the data form** (rule 6). `SoundEvents.of(data, registry)` decodes the NBT/JSON form into the value the wire codec gives (`Codecs.IdOr`):
   - a string is a reference and fails when unknown;
   - a compound is inline with a required `sound_id` and a lenient `range` (any number converts, anything else is absent, negative zero becomes positive zero).
   - Nothing in the client calls it yet, see "Not finished or not verified".

Already as the spec says, only tests added: reference and inline wire encoding (`ItemComponentCodecs.SOUND`), the hashed data form (`ComponentDataForm`), fixed range ignored for playback (rule 7), no default entry (rule 2).

Other files touched: `AudioPlayer.kt` (passes the table to the engine), `util/ReadMe.md` (one line under "Data Tables").

## Rebase

One conflict, in `Registries.kt`: upstream (`ff6ed3fe6`, synced registries) added `syncedRegistry` and `putSynced` next to `updateNbt`; both sides are kept. Upstream now routes `minecraft:registry_data` through `SyncedRegistryCollector`, which only builds the 34 synchronized registries, so difference 2 is also enforced there. The guard in `Registries.updateNbt` remains for its remaining callers.

## Tests added

- `src/test/java/org/libreblock/data/builtin/SoundEventsTest.kt` (19):
  - count 2049, no default, namespace and uniqueness;
  - every group of section 3 (cat, chicken, cow, goat horn, pig, wolf, 121 full and 11 masked block sets, derived sets register nothing);
  - the edge cases (spellings, split `dried_ghast`, `icicle` before `ice_crystal`);
  - all wire test vectors (`01`, `81 10`, the reference varints, both inline byte strings with re-encoding, `82 10` and `FF FF FF FF 0F`);
  - unvalidated inline ranges, and an inline event named like an entry stays inline;
  - the four data form vectors;
  - the engine reload walk over the whole table.
- `src/integration-test/kotlin/org/libreblock/data/builtin/SoundEventLookupsTest.kt` (9):
  - the loaded 26.4 registry follows the table;
  - references, inline events and ids out of range in `readSound` and the sound packets;
  - registry data never replaces the registry;
  - tag ids out of range are dropped;
  - the hashed data form keeps the holder kind;
  - the default `break_sound` is id 653.
- `util/data/test_generate.py` (6 new, 21 in all): the generator on a synthetic spec and its error cases; the "integrated file is current" test covers both tables.

## Existing tests changed

- `BuiltinRegistriesTest`, `tables and counts`: the expected `BuiltinRegistries.names` gained `sound_event`. Spec statement: Summary and rule 1, "The built-in `minecraft:sound_event` registry in 26.4 contains 2049 entries" and is "built locally at client startup".

## Test result

`./gradlew test integrationTest` after the rebase: `BUILD SUCCESSFUL`. test: 3424 tests, 0 failures, 1 skipped. integrationTest: 2961 tests, 0 failures, 27 skipped (the existing "Not yet implemented!" skips).

`python3 -B util/data/test_generate.py`: 21 tests, OK. A fresh run of `util/data/sound_events.py` writes a file identical to the checked-in one.

## In game

Done on the pre-rebase build; For `joined-after-rebase.png` see "Base problem". The account name in chat lines is covered in the screenshots.

The client joins Pumpkin 26.4 and the world renders (`joined-world.png`). With `--verbose` the client log shows what each sound holder decoded to:

- **Sounds the server sends on its own, by id:** `entity.zombie.ambient`, `.step`, `.hurt`, `.death`, `entity.skeleton.ambient`, `.step`, `entity.bat.ambient`, `entity.enderman.ambient`, `block.stone.step`, `block.deepslate.step`, each in the fitting category (hostile, neutral). After `/summon minecraft:pig` and `/kill`: `entity.pig.ambient` and `entity.pig.death` (ids 893 and 895, inside the pig variant group).
- **`/summon minecraft:tnt`:** the explode packet's optional sound decoded to `entity.generic.explode`.
- **`/playsound ... master @s` for 18 sounds**, the test vector entries among them: each arrived under the name asked for (`playsound-feedback.png`, `playsound-feedback-chat.png`). Whether Pumpkin sends these by id or inline is not visible in the log. The 18 were `entity.allay.ambient_with_item`, `entity.baby_cat.ambient`, `entity.cat_royal.ambient`, `item.goat_horn.sound.0`, `entity.item.pickup`, `entity.pig.step`, `entity.pig_mini.ambient`, `entity.pig_big.ambient`, `entity.wolf.step`, `entity.wolf_cute.ambient`, `block.wood.break`, `block.wood.fall`, `block.icicle.break`, `block.ice_crystal.break`, `block.dried_ghast.place`, `block.dried_ghast.fall`, `block.cactus_flower.place`, `ui.button.click`.
- **`/playsound minecraft:custom.ping`:** decoded as an inline event and logged `Unable to play sound minecraft:custom.ping` once.
- **Engine start:** 872 `Missing sound for event` warnings, in id order, for the entries LibreBlock's default sounds do not define. Playing one of them later (`entity.allay.ambient_with_item`) logged nothing more.
- **Client log:** no decode error. It does contain `MemoryLeakException: Buffer has not been unloaded!` warnings from the renderer's finalizer and a failed download of `libreblock-pack-1.zip`; this job touches neither.

## Not finished or not verified

- **`SoundEvents.of` has no caller yet.**
  - The places that read a sound holder from NBT or JSON (jukebox songs, biome and attribute sounds, sound variants, instruments, default item components) each take the location with their own lenient code. They belong to `data/synced-registries`, `sound/music-jukebox` and `data/item-defaults`.
  - Making them strict would turn an unknown sound id into a failed registry, which the client today only logs.
  - The jukebox registry already fails on an unknown reference when configuration finishes.
- **Captions** were not seen in game: a GUI profile with `hud.subtitles` on was written before the start, no caption showed. Not looked into, captions are not part of this spec.
- **Block sound sets** (section 3, ids 1417 to 2048) are only in the table; `SoundGroup` still expects data nothing provides.
- **872 warnings per engine start** follow rule 4, but they are a lot for the default sounds as they are. To decide: keep, lower the level, or print one summary line.

## Unclear in the spec

- **Truncated inline event on the wire.**
  - Rule 5 gives the wire range as a plain optional Float, and the edge cases call only the NBT/JSON range lenient.
  - `protocol/item-components` (Notation, "Sound") calls the range lenient without naming the form.
  - `ItemComponentCodecs` therefore swallows a failed wire read of the range (only possible when the bytes run out), while `readSound` fails. Left as it is.
- **Rule 4** says "on every sound engine reload (sound/engine, section 12.5)". Read as: every engine start, so also the first one and a restart after a device change.

## For the next data job

The advice of the builtin-registries report holds (format, `util/data/` generator layout, `BuiltinData.read`, `BuiltinRegistries.TABLES`, `VanillaRegistries.entries`). In addition:

- **Single-table spec:** `util/data/sound_events.py` is the short pattern for one.
  - `entries` checks sequential ids, duplicates and namespace.
  - `constants` reads the count in "Constants and formulas".
  - `CITED` is a regular expression that checks every "`entry` (id)" and "`id` (`minecraft:entry`)" the prose and the test vectors cite against the table. It found 33 citations here, all consistent.
- **Generator tests:** `IntegratedTest` in `util/data/test_generate.py` loops over the generator modules; add yours to the two tuples.
- **Names matter:** `BuiltinRegistries.names` also decides which registries `registry_data` may not replace and whose tag ids are filtered.
  - `block`, `item` and `entity_type` are already in it through their defaults, so giving them `entries` needs no change there.
  - `BuiltinRegistriesTest` pins the names and asserts that those three have no table yet; that assertion has to change with the job that adds one.
- **Generator leftovers:** after this job `VanillaData.registries` is read only for `minecraft:block`, `minecraft:item` and `minecraft:entity_type` (`VanillaRegistries.blocks`, `items`, `entities`). Once those have tables, drop `registries` from `VanillaData`.
- **Sounds in item defaults:** default components come from the generator as raw JSON, with sounds as strings or `{sound_id, range}`. `SoundEvents.of(data, registries.soundEvent)` turns that into the `Codecs.IdOr` value the wire codec and `ComponentDataForm` use. `ItemDefaults.common` builds the default `break_sound` as such a value from the registry id (653).
- **Block sounds:** the block sound sets are `block.<set>.<break|step|place|hit|fall>` at ids 1417 to 2048 (masked sets lack some actions, `dried_ghast.place` is id 382).
- **In-game checks:**
  - `--verbose` logs every OpenGL call; pipe the client through `grep --line-buffered -v "\[RENDERING\]"`.
  - Sound packets show as `Sound event (...)` and `Explosion (...)` lines.
  - Audio is off by default in the profile; set `ALSOFT_DRIVERS=null` anyway.
