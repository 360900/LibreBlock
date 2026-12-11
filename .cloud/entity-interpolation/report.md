# entity-interpolation

Spec: `entity/interpolation-tracking`. Base: `origin/port/26.4` at `4919df289` (developed on `a0a4984eb`, then rebased; see "Rebase").

## Summary

- The spec's five Behavior subsections are implemented: 54 existing files changed, 2 new (`data/entities/entities/properties/EntityAttachments.kt`, `InterpolationTrackingTest.kt`).
- `./gradlew test integrationTest` after the rebase: `BUILD SUCCESSFUL`. test: 3485 tests, 0 failures, 1 skipped. integrationTest: 3076 tests, 0 failures, 27 skipped (the existing "Not yet implemented!" skips).
- Before the rebase the full command was run three times after the last edit. The first run failed once with `java.lang.OutOfMemoryError: Java heap space` in `PixLyzerLoadingTest > blocks integrated`, a test this job does not touch (the test JVM has a 2G heap); the two runs after it passed with no change in between. The cause was not found.
- In game: the client joins a 26.4 Pumpkin server and stays connected; no exception from packet handling in the client log. On the rebased base itself the window stays black, see "Base problem"; `joined-after-rebase.png` is the join described there.
- No screenshot shows the account name.

## Base problem (not from this job)

Unmodified `origin/port/26.4` joins the server but the window stays black under Xvfb since `163fc5b0b` (texture atlases): `IllegalStateException: Texture unit array overflow: 16 >= 16` in `OpenGlRenderSystem.allocateTextureIndex`, called from `RenderLoader.attachPlay`, then `No play session is attached to this render context` on every frame. Its parent `ff6ed3fe6` renders. This branch on `4919df289` shows the same black window, so `joined-after-rebase.png` was taken with this branch's code commit applied to `ff6ed3fe6` (one conflict there, the `BREAK_SLOTS` line of `LivingEntity.kt`, kept as `ff6ed3fe6` has it): it joins and renders.

## To decide

1. Two reviewed specs contradict each other on the sine table (see "Unclear in the spec" 1). Both behaviors are kept side by side; one of the specs needs correcting.
2. Two existing test files had expected rider positions changed (16 values, cited below).
3. Small visibility changes made only so the vectors can be tested: `Entity.age` setter, `AbstractHorse.stand` and `oldStand` setters, `DisplayEntity` companion (its two constants made private instead), `Zombie.IS_BABY_DATA`, `Piglin.IS_BABY_DATA`, `DisplayEntity.POSITION_ROTATION_DURATION`.

## Rebase

The merged mob-client-ticks work overlaps this job. Conflicts in `Entity.kt`, `LivingEntity.kt`, `PolarBear.kt`, `Strider.kt`, `Camel.kt`, `Shulker.kt`, `UseHandler.kt`, resolved as follows:

- **Shulker** (rule 28): both jobs implemented the grid snap, the 6 tick visual teleport and the mount and dismount rules. Upstream's implementation is kept (`oldAttachBlock`, `teleportInterp`, `renderOffset`, the vehicle observer); this job's duplicate (`teleportOrigin`, `teleportTicks`, `teleportOffset`, `onMount`, `onDismount` overrides) is dropped. From this job remain: no interpolation handler, velocity ignored, `refreshDimensions()` on a peek change, and the renderer applying `renderOffset`. The shulker test vector now reads upstream's fields.
- **Horse rearing scalar** (rule 38c): upstream's `stand` and `oldStand` are used instead of this job's duplicate `standAnimation` fields; their setters are no longer private so the vector can be tested.
- **Polar bear**: upstream's tick is kept, with this job's `passengerPoint`.
- **`LivingEntity`**: upstream's `BREAK_SLOTS`; `MAX_POSITION` lives in `Entity` now (this job moved it).
- The rest are imports and one line each, both sides kept.

## Differences found and fixed

### Client entity storage, tracking, and tick order
- Rule 2: adding an entity with an id already in use removes the old entity first (it kept both).
- Rule 3: an entity whose UUID is already tracked is kept out of the id and UUID lookups with a warning, but still added.
- Rule 4: new ticking test (`Entity.isTicking`): players always, others only in a loaded chunk. The entity ticker skips entities outside it.
- Rules 5, 6: removal dismounts the entity, ejects its passengers (last first) and runs a removal hook. Before, only the destroy packet unlinked passengers. The old handling of the local player in `WorldEntities.remove` is kept as it was.
- Rule 8c: passengers tick with their vehicle only when in the ticking set (players always); a stale passenger link is dropped through the dismount path.
- Rule 9a: llamas no longer override the controlling passenger to none.

### Client packet state transitions
- Rule 10: `add_entity` with id 0 is a packet error; it clears the former vehicle id; unknown types log a warning; the spawn snaps position and rotation with their old values; x and z are clamped for living entities; paintings need a horizontal direction and frames take the direction from `|data mod 6|`; a warden with data 1 spawns emerging; a fishing hook registers with its owner; initial velocity goes through the type's rule (minecarts, shulkers).
- Rule 11: `remove_entities` remembers the removed vehicle of the local player; a removed fishing bobber is cleared from its owner.
- Rule 12: relative move and rotation packets always move the delta base and do nothing else for a locally authoritative entity; they set on ground with the supporting block check.
- Rule 13: `entity_position_sync` sets the delta base first, is ignored for authoritative vehicles, lerps the head, interpolates only for a ticking entity within 64 blocks, else snaps, and puts the local player back on the vehicle after a snap. An empty stepped path is a packet error.
- Rule 14: `teleport_entity` resolves the relative flags against the interpolation target and the known movement, picks interpolate or snap by the rule's condition, rewrites old position and rotation on a snap, answers with `move_vehicle` for an authoritative vehicle carrying the player, and moves the local player when the id is the removed vehicle.
- Rule 15: `move_vehicle` snaps only above `1e-5` (single) from the current position and always answers.
- Rule 16: `move_minecart_along_track` queues its steps on experimental minecarts only.
- Rule 18c, edge case 4: non-finite velocities are ignored. Shulkers ignore velocity.
- Rule 19: `set_passengers` keeps the packet order, ejects current riders first with the boarding cooldown, mounts with the forced client mount (pose reset, leash dropped, self and cycle refusal, marker and ominous item spawner refuse riders), and for the local player snaps yaw on boats and shows and narrates `mount.onboard` or `mount.sit`, once per listing.
- Edge case 1: `take_item_entity` with a non-living collector is a packet error. `move_entity_pos` with more steps than bytes already was.

### Interpolation handlers and per-class rules
- Rule 22: the collision-shift check of an interpolation also tests entities.
- Rule 25d: a classic minecart that is not interpolating refreshes its box and wraps its rotation each tick; known movement of classic minecarts is clamped to `±0.4` with NaN vectors zeroed (rule 14c).
- Rule 27: experimental minecarts (`minecraft:minecart_improvements`) have no interpolation handler and follow the track curve with `lerp_delay`, including the memo of edge case 10. Rule 27d: a passenger's rendered position follows the curve.
- Rule 28: see "Rebase".
- Rule 29a: goats clamp the head yaw in the setter (`±15`), not in the lerp step.
- Rule 29d: drag and zeroing of the shared AI step were already right; they are two functions now (`drag()`, `zero()` in `LivingEntityPhysics`) so the vectors can be tested.
- Rule 30d, 30e: a frame of an entity with tick count 0 resets its old position; a frozen entity is drawn at partial tick 1. Render positions come from the physics old and current values, so a teleport's rewrite of the old values is what gets drawn.

### Bounding box refresh rules
- Rules 32, 33: `Entity.refreshDimensions()` runs after every metadata packet, when the applied scale of a living entity changes, when a shulker's peek amount changes and when a polar bear's standing state changes. A slime size change also snaps yaw and body yaw to the head yaw (33d).

### Passenger and vehicle riding offsets
- Rules 35 to 37: rider position is `vehicle position + passenger attachment - rider vehicle attachment`, with the spec's attachment tables (adult, baby, age scale) in the new `EntityAttachments`, rotated with the table sine of rule 36. This replaces the old `mountHeightOffset` and `heightOffset` numbers. The rider hitbox uses the same point.
- Rule 38: boats and rafts (seat offsets, chest variants), minecarts with villagers and wandering traders, rearing equines, camels (front and rear seat, pose transition), strider bobbing, slimes, polar bear cubs, goats in a long jump.
- Rule 39: players and mannequins `0.6 × scale` in standing or sneaking pose, spiders and cave spiders on narrower vehicles.
- Rule 40a: boat riders get the body yaw and yaw clamp. 40b: minecart rotation offsets (accumulated for every regular minecart, reset on use, consumed only with the feature flag). 40c: equines snap a new rider's rotation and copy the body yaw; chickens copy the body yaw. 40e: baby piglins are redirected on hoglins.

### Found on the way
- `Marker`'s factory built an `ItemFrame`, and the class extended the living entity. It is a plain entity now.

## Tests added

`src/integration-test/kotlin/org/libreblock/data/entities/InterpolationTrackingTest.kt`, 47 tests. Every row of the spec's test vector table has a test: the three delta decodes, angle bytes, linear boat, stepped zombie with rotation, remote player at 40 ticks per second, experimental minecart track, head lerp, mob body control over 21 ticks, the four AI step velocity rows, goat head setter, display with `teleport_duration = -1`, frame at tick count 0, frozen frame, both minecart rotation rows, remote player motion impulse, shulker teleport, both `teleport_entity` rows, `move_vehicle`, boat riders, minecart riders, rearing horse, spider riders, lazy leash holder, both hoglin rows, local player listed twice.

Further tests without a vector: step count above the bytes left, classic minecarts ignoring track steps, shulkers ignoring velocity, teleport of the removed vehicle, `move_vehicle` without a vehicle, authoritative vehicles only moving the delta base, `set_passengers` ejecting riders, id replacement and removal unlinking, duplicate UUID, ticking needs a loaded chunk, position sync interpolating and snapping, empty stepped sync, non-living item collector, non-finite velocity.

The integration tests run on 1.20.4 registries. The test builds `oak_boat` with the 26.4 size (1.375 × 0.5625) and registers a data field index when the old data lacks it, to be able to run the vectors.

## Existing tests changed (expected rider positions only)

- `HorseRidingTest`: `horseFalling`, `horseWalking1`, `horseWalking2`, `horseWalkSideways1`, `horseWalkSideways2`, `horseWalkUnsaddled`. Rule 35 with the adult table (`minecraft:horse` passenger attachment `(0, 1.44375, 0)`) and rule 36 (player vehicle attachment is the double `0.6`): the rider is `0.84375` above the horse, not `0.85`. The saddled tests set every horse flag bit, the rearing bit included, so rule 38c adds `(0, 0.15, -0.7) × stand_anim_prev` with `stand_anim_prev = 1`: Y `+0.15`, Z `-0.7`.
- `PigRidingTest`: all 10 rider positions. Rule 35 with the adult table (`minecraft:pig` passenger attachment `(0, 0.86875, 0)`): the rider is `0.26875` above the pig, not `0.325`.

## In game (Pumpkin 26.4, private display)

Done on the pre-rebase build.

- Joined, creative mode, summoned boat, minecart, pig, cow, chicken, zombie, spider.
- A walking chicken moves in small steps from frame to frame (`chicken-walking-six-frames.png`). `/tp` of a chicken shows it at the target (`chicken-teleported-three-frames.png`).
- Right click on a boat and on a minecart: seated, overlay shown (`boat-and-minecart-spawned.png`, `boat-boarded-mount-overlay.png`, `boat-rider-third-person.png`, `boat-rider-third-person-zoom.png`, `minecart-rider-third-person.png`). Sneak dismounts.
- `/ride`: a chicken in a minecart, a pig on a cow (`chicken-riding-minecart.png`, `pig-riding-cow-zoom.png`), the player in a boat, then `/kill` of that boat while riding: the player stands again and the client keeps running (`boat-ride-by-command-then-boat-removed.png`).
- `/tick freeze`: two frames one second apart are pixel identical (`tick-frozen-frame.png`); `/tick unfreeze` resumes.

Seen but outside this spec, not changed: mobs summoned while the game is frozen are drawn black until ticks resume; the rider of a minecart standing on the ground is drawn dark; the overlay names the key `LEFT_SHIFT`; the client log has about 250 `MemoryLeakException: Buffer has not been unloaded!` warnings (not compared with the base line). A zombie put on a spider with `/ride` disappeared a moment later, twice, leaving item drops; read as a death on the server and not investigated, so there is no screenshot of it.

## Not finished or not verified

- Rule 30b: the renderers do not use the body yaw at all, so body yaw interpolation and the body yaw of a rider on a living vehicle are not drawn.
- Rule 27d is implemented for the passenger, but the minecart's own drawing along the curve is not in this spec and was not touched. Experimental minecarts were not seen in game (the server does not enable the flag); only tests cover rules 16 and 27.
- Rule 40a: the boat's `delta_rotation` for a locally authoritative rider and the clamp while the rider turns the view are missing.
- Rule 10c: ender dragon part ids are not assigned (the client has no dragon parts). Falling block start position was not touched.
- No test for `add_entity` with id 0 or a vertical painting (the checks are in the code).
- Camel, strider, slime, polar bear and goat offsets, the equine rotation snap and the baby and scale tables beyond the vector rows have no test and were not seen in game.
- The riding, teleport and shulker behavior after the rebase is covered by the tests only; the in-game checks above were not repeated on the merged code.

## Unclear in the spec

1. Sine table. Rule 36 and the `teleport_entity` vector need `C(-1.5707963705062866) = 0` exactly, as `block/entities` (Sine table) says. `physics/movement` 17a and its vectors 110 and 115 say the same table entry is `1.2246469e-16`, "not 0", and the existing recorded walking tests agree with that. The movement table is kept for player movement and `player_position`, and the exact table is used for attachment rotation and `teleport_entity` (`exact` parameter in `PositionRotationS2CP.rotate`). No movement test changed.
2. Rule 14c, "current client position" in the distance check: read as the interpolation target while interpolating, the term the same rule defines.
3. Rule 14c, known movement of a player: not defined; its velocity is used.
4. Rule 8a, invulnerability timer: no use is given; not implemented.
5. Rule 19b, boarding cooldown: only set to 60; no countdown or effect is given.
6. Rule 5: the client has no separate player list or dragon part list to update. Rule 1: the spatial section index is not observable and was not added.
7. Rule 40a, mobs "clamp head rotation to body": no range given; left out.
8. Rule 40d, "controlled pathfinder mob": the set is not given; left out.
9. Rule 40b, the minecart rotation option: no option is defined; it is a flag on the local player (`rotateWithMinecart`), off by default, with no settings entry.
10. Rule 38e, strider bobbing: which walk animation values; the client's walk position and speed are used.
11. Rule 10c, hanging entity rotation from `horizontal_index`: not defined; not set.
12. Rule 9a, a controlling mob "not in `#non_controlling_rider`": not modelled; a mob rider cannot make a vehicle locally authoritative here.
13. Rule 33 lists single triggers; dimensions are refreshed after every metadata packet, which covers them and more.

## Files to look at

- `src/integration-test/kotlin/org/libreblock/data/entities/InterpolationTrackingTest.kt`
- `src/main/java/org/libreblock/data/entities/entities/properties/EntityAttachments.kt` and `EntityAttachment.kt`
- `src/main/java/org/libreblock/data/entities/entities/Entity.kt`, `data/world/entities/WorldEntities.kt`, `data/world/entities/EntityTicker.kt`, `data/entities/EntityRenderInfo.kt`
- `src/main/java/org/libreblock/protocol/packets/s2c/play/entity/move/` (`TeleportS2CP.kt`, `PositionRotationS2CP.kt`, `EntityPositionSyncS2CP.kt`, `MoveVehicleS2CP.kt`), `passenger/EntityPassengerS2CP.kt`, `spawn/EntityObjectSpawnS2CP.kt`
- `src/main/java/org/libreblock/data/entities/entities/vehicle/` (`AbstractMinecart.kt`, `Minecart.kt`, `boat/Boat.kt`), `monster/Shulker.kt`, `animal/horse/AbstractHorse.kt`
- `src/integration-test/kotlin/org/libreblock/data/physics/riding/HorseRidingTest.kt`, `PigRidingTest.kt` (changed expectations)
