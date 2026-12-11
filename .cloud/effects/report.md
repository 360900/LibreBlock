# effects

Spec: `entity/effects`. Base: `origin/port/26.4` at `163fc5b0b` (developed on `3add8516e`, then rebased; see "Rebase" below).

## Summary

- The client's effect list follows the spec, with tests for every test vector except the two the client has no code path for (the inventory list's infinite-duration text and the fog returning to normal after blindness is removed).
- `./gradlew test integrationTest` after the rebase: `BUILD SUCCESSFUL`. test: 3421 tests, 0 failures, 1 skipped. integrationTest: 2965 tests, 0 failures, 27 skipped (the existing "Not yet implemented!" skips).
- The client joins Pumpkin 26.4 and rejoins with active effects (`joined-after-rebase.png`, see "Base problem").
- Not done: the effect list beside the inventory is not drawn by this job (see "Not done or not verified").
- Outside the spec: one sky bug found while checking nausea in game is fixed (see "Adjacent fix").
- The change contains no creative text of the game, only effect identifiers, colours and numeric constants from the spec's data table.

## Base problem (not from this job)

Unmodified `origin/port/26.4` at `163fc5b0b` (texture atlases) joins the server but the window stays black under Xvfb: `IllegalStateException: Texture unit array overflow: 16 >= 16` in `OpenGlRenderSystem.allocateTextureIndex`, called from `RenderLoader.attachPlay`, then `No play session is attached to this render context` on every frame. Its parent `ff6ed3fe6` renders. This branch shows the same black window on `163fc5b0b`, so `joined-after-rebase.png` was taken with this branch's code commit applied to `ff6ed3fe6`, where it applies cleanly, joins and renders.

## Differences found and fixed

| Spec | Was | Now |
|---|---|---|
| 3, 33 | Flag 0x02 was decoded inverted as `hideParticles` and dropped | `showParticles`, kept on the entry; the packet keeps the raw amplifier and duration |
| 4 | Amplifier stored as sent | Clamped to 0..255 on receipt |
| 5 | No immunity check | Entry dropped for the seven effect and `immune_to_*` entity type tag pairs |
| 6, 12 to 15 | No blend factor. Nausea had its own fade in `ScreenDistortion` that always started at 0; darkness was a constant 1 | Blend factor and previous value on the entry, blend constants on the effect type, blend start by flag, a replaced entry hands its factor over |
| 7, 9, 10, 11 | The client removed an entry when its countdown reached 0 | Never removed by the client; 0 and negative finite durations stay and do not count down; `endsWithin` added |
| 8 | The local list survived respawn and dimension change | Emptied in spawn preparation (login and respawn) |
| 9, 31 | Effect tick ran after movement. Effect particles (rule F1) were not implemented; the metadata field was typed as an int colour and unused | Countdown and blend run at the end of the living base tick, then at most one particle from metadata index 10 and 11 in the spec's draw order, through the ordinary add-particle path |
| 14 | No blend query | `LivingEntity.effectBlend(effect, partial)`: 0 without the entry, previous value snapped for a removed entity |
| 16 | Nausea intensity came from the separate fade | Camera distortion reads the blend query at the frame partial tick; spin uses the current tick's factor |
| 17 | Darkness was 1 in light texture and fog whenever present | Blend query at partial tick 1 (light texture) and at the frame partial tick (fog) |
| 18, 20, edge cases | Fog and night vision treated every negative duration as infinite | Only -1 is infinite; a negative finite duration uses the fading branch |
| 20, 21 | Light texture night vision applied only when the camera entity was the local player, otherwise fell through to conduit power | Read from the local player; conduit power only without night vision |
| 28 | Icon alpha used integer division for the first term and `kotlin.math.cos` | Float division and the table cosine; the 200-tick and ambient gate moved into `HudSpec.effectIconAlpha(ambient, remaining)` |
| 29 | No duration text for the list | `HudSpec.effectDuration(duration, tickRate)` |
| Data table | 14 integrated effects had other colours; `health_boost` was spelled `heath_boost`; weaving and the seven newer effects took colour and category from runtime data | All 41 effects are integrated with the spec's colour and category |

The 14 recoloured effects are speed, slowness, strength, instant_damage, jump_boost, resistance, fire_resistance, water_breathing, invisibility, night_vision, poison, wither, luck and slow_falling. The seven newer ones are trial_omen, raid_omen, wind_charged, oozing, infested, breath_of_the_nautilus and freezing.

Already matching the spec and now only covered by tests: mining speed (23), swing duration (24), field of view from the attribute (22), HUD order and rows (28). Nothing derives invisibility or glowing from the list (27) or applies attribute modifiers for effects (8).

One small extra: `ItemUsePredictions` passes the particle flag of a locally predicted effect.

### Adjacent fix (outside entity/effects)

While nausea distorted the view, the whole sky turned to the fog colour. The sky pass overwrote two depth entries of a projection that already contained the camera transform. With the nausea stretch, that matrix's far plane lay behind the camera, so the sky occluder (`rendering/sky` rule 14) covered the screen.

`SkyGeometry.depthRange` rebuilds the depth row from the transform and `SkyRenderer` uses it. It touches only `SkyGeometry.kt` and `SkyRenderer.kt` plus one test; drop it if unwanted.

## Rebase

- `LivingEntity.tick` conflicted with the merged mob-client-ticks work: upstream's `movementStep()` is kept, and `effects.tick()` stays where this job moved it (end of the base tick).
- `StatusEffectInstance.remaining` is now an `Int` (ticks, -1 when infinite) instead of `Ticks`. The container screen merged upstream since this job started read `remaining.ticks` in three places (`ContainerScreen.kt` twice, `ContainerTooltips.kt` once); they now read `remaining`.

## Tests added

- `src/test/java/org/libreblock/data/entities/EffectsSpecTest.kt` (15 tests): the 41-row data table (colour, category, blend constants); countdown, ends-within, blend start and replacement; every blend vector with exact 32-bit values; nausea spin, fog and night vision by raw duration; field of view, swing and icon alpha vectors; HUD order and positions, natural order, duration text.
- `src/integration-test/kotlin/org/libreblock/data/entities/EffectsTest.kt` (12 tests): 26.4 registry ids 0 to 40 and no id 41; update packet bytes and flags, decode error for id 41 in both packets; amplifier clamp, duration 0 kept, unknown and non-living entity ignored; immunity for all seven pairs, remove packet; blend flag ignored for an effect already present, blend query for a removed entity; list emptied on spawn preparation; effect particle draws and positions for the four odds (4, 20, 15, 75); an entity with a particle list still has no effect entry.
- `BreakingIT`: new method `haste, conduit power and mining fatigue factors`.
- `AttackIT.swing duration with effects`: added lines (conduit power with mining fatigue gives 5).
- `SkyGeometryTest`: `depth range keeps a camera transform`.

## Existing tests changed

- `ScreenDistortionTest.nausea`: it called `ScreenDistortion.tickNausea(remaining)`, which is gone. The same expected values are asserted on the effect entry's blend factor and on `tickSpin`: 1/150 after one tick, 1 after 200 ticks, 0.95 on the first fading tick, 0.975 at partial 0.5, 0 without nausea. Reason: statement 16 ("the nausea intensity ... is the local player's nausea blend query") with statements 6 and 13.
- `ScreenDistortionTest.spin`: `tickNausea(200); tickSpin()` became `tickSpin(1/150)`. Expected 27 is unchanged. Same reason.
- `ContainerScreenVectorsTest` line 777 (merged upstream since this job started): `it.remaining.ticks` became `it.remaining`, following the type change above. Expected values `100, 200` are unchanged.

No expected value of any other existing test changed.

## In game (Pumpkin 26.4, Xvfb)

Done on the pre-rebase build. The account name in chat lines is covered in the screenshots.

- `joined.png`: the client joined.
- `hud-six-effects.png`, `hud-icons-order-rows.png`: row 1 shows speed 100 s, haste 200 s, regeneration 40000 s and infinite night vision from left to right; row 2 shows slowness and glowing. This is the order statement 28 gives.
- `hud-icon-flicker-last-10s-strip.png`: a 12 s slowness icon goes from opaque to flickering while its background and the glowing icon stay opaque.
- `nausea-before-fadein-full-full-removed.png`, `nausea-full-distortion-and-effect-particle.png`: fade-in, full distortion with the sky intact, an effect particle in the nausea colour, instant removal.
- `darkness-fadein-full-pulse-removed-and-blindness.png`: darkness fading in, full, removed at once; then blindness.
- `night-vision-midnight-and-fading-pulse.png`: midnight without and with night vision, and the brightness pulse in the last seconds.
- `rejoin-effects-resent-nausea-at-full-strength.png`: after a reconnect all three effects are back and the view is already distorted in the first capture after joining.

A temporary log line confirmed the countdown and blend run as specified in the real client (rise by 1/150 per tick, fall by 1/20 from 60 ticks left). It was removed again.

## Not done or not verified

- **Inventory effect list:** this job does not draw the list beside the inventory (statements 28 and 29, `inventory/containers` "Active effects"). Only the order and the duration text exist as tested functions here. The container screen merged upstream meanwhile has its own effect rows; they were only adapted to the type change, not checked against this spec.
- **Nausea overlay:** the screen overlay of `ui/hud` statement 12 is not drawn by the client; only the world distortion is. It would only show with the screen effect option below 1.
- **Checked by tests only, not in game:** immunity, amplifier clamp, zero and negative durations, mining speed and swing duration.
- **Not exercised at all:** a ridden vehicle's list and ambient entries (which need a beacon). They use the same code paths as the tested cases.
- **Client tick rate:** under Xvfb with software rendering the client ran at about 15 ticks per second, so its countdown lagged the server. Not investigated; this change does not touch the ticker.
- **One bad rejoin:** on the first server directory, one rejoin showed no world, no health and no ticking. The player had spent several minutes in survival at night and was probably dead on the server; not confirmed. A fresh server directory worked, and a later rejoin in creative worked.
- **Test registries:** the integration tests' default registry version has only 33 effects, so `EffectsTest` takes the 26.4 ids from `CreativeTestUtil.vanilla`.

## Unclear in the spec

- **Blindness fog, negative duration:** the edge cases say the distance for a zero or negative finite duration uses "a factor of 0 or below"; `rendering/sky` rule 45 clamps the factor to 0..1. The clamp is kept (distance = render distance).
- **Local effect adds:** the summary says the list is fed only by the two packets, but `item/client-behavior` 53.3 adds bad omen and suspicious stew effects locally. That prediction is left in place; such entries take the blend-flag-clear path.
- **Tick position:** statement 9 does not say where in the base tick the countdown sits relative to movement. It runs at the end of the living base tick, before movement.
- **Cosine precision:** statement 28 does not say whether the cosine argument is computed in 32 or 64 bits. The 32-bit product is kept, widened for the table lookup.
- **Duration division:** statement 29 does not give the precision of "ticks ÷ tick rate". Divided in 32-bit floats.

## Files to look at

- `src/main/java/org/libreblock/data/entities/StatusEffectInstance.kt`
- `src/main/java/org/libreblock/data/entities/entities/properties/StatusEffectProperty.kt`
- `src/main/java/org/libreblock/data/entities/entities/LivingEntity.kt` (`tickEffectParticles`, `addEffect`, `effectBlend`)
- `src/main/java/org/libreblock/protocol/packets/s2c/play/entity/effect/EntityEffectS2CP.kt`
- `src/main/java/org/libreblock/data/entities/entities/player/local/ScreenDistortion.kt`
- `src/main/java/org/libreblock/gui/rendering/camera/fog/FogManager.kt` and `FogCalculator.kt`
- `src/main/java/org/libreblock/gui/rendering/light/updater/normal/NormalLightmapUpdater.kt`
- `src/main/java/org/libreblock/gui/rendering/gui/hud/spec/HudSpec.kt`
- `src/main/java/org/libreblock/data/registries/effects/` (colours, new effects, blend constants)
- `src/main/java/org/libreblock/gui/rendering/sky/SkyGeometry.kt` and `SkyRenderer.kt` (the adjacent fix)
