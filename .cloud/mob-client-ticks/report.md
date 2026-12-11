# mob-client-ticks

Spec: `entity/mob-client-ticks`. Base: `origin/port/26.4` at `a0a4984eb` (developed on `56f3b4b7f`, then rebased; conflicts in `Chicken.kt` and `Wolf.kt` with the new synced variants, both sides kept). No existing test was changed.

## Result

- `./gradlew test integrationTest` after the rebase: `BUILD SUCCESSFUL`. test: 3314 tests, 0 failures, 1 skipped. integrationTest: 2914 tests, 0 failures, 27 skipped (the existing "Not yet implemented!" skips).
- 40 tests are new.
- The client still joins the 26.4 Pumpkin server (`joined-after-rebase.png`). Before the rebase it ticked about 60 mob types for several minutes without an exception from entity code.
- The changes contain no creative game text (only identifiers, numbers and code).

## What was implemented (spec section)

Notation and shared primitives
- Keyframe state tracker `animation/AnimationState.kt`, binary animator `animation/BinaryAnimator.kt`, elytra state `animation/ElytraAnimation.kt` (ticked for every living entity), flap state `animation/FlapAnimation.kt`.
- Mob ambient sound timer in `Mob.baseTick` with the intervals 80/120/160/200/400/720/900. The hook is muted for all mobs except the breeze.
- Hooks in `LivingEntity`: `baseTick()` is open, new `movementStep()` (the living movement step), so per type code can run before or after either.

1 to 13, projectiles (`projectile/Projectile.kt`, `projectile/ProjectileMotion.kt`)
- 1: hit margin `clamp((age - 2) / 20, 0, 0.3)`, entity ray test over the box expanded by the motion and grown by 1; the block clip now also clips the world border and reports block, axis and border flag.
- 2: deflection rule (`Entity.deflects`, tag `#minecraft:deflects_projectiles`, breeze exception for wind charges), `lastDeflectedBy`, border bounce for arrows, tridents and the fishing bobber, dispatch to per type entity and block callbacks. The left owner rule of `entity/client-entities` 39 was added because the entity test needs it.
- 3: block hook: big dripleaf `tilt=full` plus one level random float; target block `power` from the hit offset.
- 4: client hurtability (`ProjectileMotion.hurts`).
- 5: arrows: multi entity step move, pierced set, entity hit callback (damage, critical draw, frozen ticks clear, discard on a hurtable target with pierce 0), non self movement (unstick), render distance.
- 6: trident: `dealtDamage`, single nearest hit, starts the loyalty return, always renders.
- 7: wind charges: no deflect timer (5) on `minecraft:wind_charge`, filter without wind charges and end crystals, render suppression.
- 8: firework: hit test and handling, entity inside on the hit block, hidden while attached or at dist² >= 4096.
- 9: fishing bobber: hit test while flying, item entities accepted, velocity rescale on a block hit, dist² < 4096.
- 10: shulker bullet: never on fire, dist² < 16384.
- 11: llama spit: hit handling.
- 12: ender pearl: 32 portal particles on any hit.
- 13: throwables, eye of ender, hurting projectiles, fireballs: render rules; wither skull never on fire.
- `Entity.rendersAt(dist², viewScale)` is wired into `VisibilityManager` with the view scale `clamp(e / 8, 1, 2.5)`.

14 to 17, bosses
- 14, 15: ender dragon: sitting phases, phase sync, own movement step (flap, growl, crystal, flight history, breath, sub parts), landing pitch.
- 16: wither: velocity, yaw from motion, side heads, smoke and effect particles.
- 17: end crystal: always renders with a beam target.

18 to 44, mobs
- 18 guardian and elder guardian, 19 wolf, 20 bat, 21 phantom, 22 squid and glow squid, 23 bee, 24 axolotl, 25 frog, 26 warden, 27 allay, 28 sniffer, 29 armadillo, 30 breeze, 31 creaking, 32 creeper, 33 blaze, 34 enderman and endermite, 35 silverfish, 36 shulker, 37 illusioner, 38 slime, magma cube, sulfur cube, 39 ravager, hoglin, zoglin, vex, strider, 40 iron golem and copper golem, 41 cat, fox, panda, polar bear, 42 rabbit, sheep, goat, 43 chicken, parrot, dolphin, fish, 44 horse family, camel, nautilus, pig, villager, baby dimension refresh (`Entity.refreshDimensions`), mount body yaw sync for the skeleton family and drowned.

## Differences found in existing code and fixed

- Enderman extended `AbstractSkeleton`; it now extends `Monster` (44, the skeleton family rule must not apply to it).
- `AgeableMob.isBaby` was a data delegate. Data observers run in no fixed order (they are kept in a HashSet), so the baby flag could be stale while the dimensions were rebuilt. It is a plain data getter now (44).
- Creaking: the eye toggle every 4 death ticks is replaced by the blink of 31; its own ambient timer moved to `Mob`.
- Dragon `die()` used its own sitting list; it uses the phases of 14 now.
- Parrot jukebox check moved from the tick into the movement step (43).
- Wolf `shakeProgress` fields replaced by the state of 19.
- Wind charge and breeze lost their `@Deprecated("TODO")`.
- Polar bear standing size now follows the stand counter and refreshes the box (41).

## Tests added

- `src/test/java/org/libreblock/data/entities/MobClientTicksUnitTest.kt` (7): hit margin, target power, box segment clip, render helpers, view scale, keyframe tracker, binary animator.
- `src/integration-test/kotlin/org/libreblock/data/entities/MobClientTicksTest.kt` (33): all remaining spec vectors (dragon flap, sub parts, landing pitch, wither right head, guardian tail and beam, wolf, warden, sheep, goat, creeper, shulker offset, horse, panda eat counter, elytra, target block through a real snowball hit) plus ambient timer, panda sneeze, polar bear, cat, chicken, rabbit, villager, creeper swell, ender pearl burst, left owner rule, arrow on mob and boat, piercing arrow, trident, wind charge and breeze, render distance rules, baby dimension refresh.

## In game check

Pumpkin 26.4, client on its own Xvfb display with `ALSOFT_DRIVERS=null`. Done on the pre-rebase build, whose particle shader did not compile (fixed upstream in `a9d98989d`); the upstream hunk was applied for the run only and is not part of this branch.

- Joined, world rendered, commands worked.
- Most mobs have no model in this client, so they were checked through hit boxes (F3+B) and particles.
- `blaze-enderman-wither-particles-shulker-box.png`: blaze large smoke, enderman portal particles, wither head smoke with boss bar, shulker box snapped to the block grid.
- `ender-pearl-hit-on-pig.png`: pearl thrown at a pig; the player was teleported onto it and a few portal particles are visible. This does not prove the client side hit burst on its own, the server also handles the pearl.
- `sixty-mob-types-ticking-hitboxes.png`: the 60 summoned types ticking, flame particles on the left (most likely the magma cube).
- Slime landing particles were seen.
- Not verified in game: animation amounts (no models consume them yet), arrows, tridents, wind charges, fireworks, fishing bobber, dragon, anything that needs water or lava, the render distance rules.
- The log shows many `MemoryLeakException: Buffer has not been unloaded!` warnings. They started before the first mob was summoned, so they most likely do not come from this work. Not investigated.

## Not finished or simplified

- Animation accessors (`headRoll`, `swelling`, `stand`, trackers and so on) are state only. Models that read them belong to `rendering/entity-models`.
- Default render distance rule of `ui/options-video` (`box size x 64 x view scale`) is not implemented: `Entity.rendersAt` defaults to true. There is no entity distance scaling option, so the scale is 1.
- Light brightness 1.0 (10, 13) and "cannot be pushed" (7): the code has no such hooks.
- 4: invulnerability, item frame "fixed", cushion "breaking denied" and "item can be hurt by source" are not known on the client; they are treated as hurtable.
- 5: player versus player harm filter, "last hurt mob" and saved fire ticks are not implemented (no such client state). The unstick path only runs through `physics.move(..., pushed = true)`; only the shulker push calls that today.
- 13: the filter "excludes entities with physics disabled" is not implemented (no entity level flag).
- 12: bubble columns already clamp every entity in `BubbleColumnBlock`; the unclamped rule for other projectiles is `entity/client-entities` 40 and was not touched.
- 11: llama spit keeps the existing next position (block clip point); `entity/client-entities` 44 says position + v. Not touched.
- 15: dragon sub parts are position holders, not world entities. The crystal heal adds 1 without a cap.
- 38: the slime water splash effect is not implemented, only its `n(20)` draw.
- 40: iron golem sprint particles have no emitter, only the condition.
- 41: the panda sneeze does not make nearby pandas jump.
- 42, 41: rabbit event 1 sprint particles and fox event 45 are `entity/combat-visuals` and were not touched.
- 44: nothing sets the horse mouth and stand counters on the client.
- Entity hit tests copy the world entity list once per projectile per tick. Fine for now, could be slow with very many projectiles.

## Unclear in the spec

- 1, 2: the base "matching entity" filter is not defined here. Used: not removed, alive, not a spectator, pickable (the rule of the camera target code), owner stack until the projectile left it.
- 5: start point of the collider ray that verifies an inflated arrow hit. Used: from the inflated hit point to the box center.
- 5: whether the frozen tick clear needs any condition besides the arrow burning. Used: always when the arrow burns.
- 15: "head look vector": used pitch with the head yaw. 18: guardian look control angles: used the wither formulas from the eye position.
- "view vector(0)" (18, 43): used the previous tick pitch and head yaw.
- 16: wither colors converted to ARGB by floor(v x 255).
- 28: sniffer "forward": used the pitch and yaw view vector.
- 30, 36: "non invisible render shape" treated as non air; "swept box" and "physics enabled" of the shulker push are not defined (current box used). "In rain" uses world raining, the motion blocking height and the biome precipitation.
- 39: ravager "immobile": used any of attack, stun or roar ticks > 0. Strider lava float condition is loosely worded.
- 41: cat "block box": used the entity block cell inflated by 2.
- 43: initial `flapping` value of chicken and parrot (used 0); whether `m = 1.2 - 0.7 f` of the dolphin is drawn once or per pair (used per pair); draws of the muted parrot imitation check.
- 44: the horse counters read as unconditional ("increments mouth counter"), which contradicts the test vector (standing for 2 ticks). Implemented as "while > 0". "Dash metadata update (after first tick)": used `age > 0`. Where exactly "interacting with a baby villager" sets the counter: done in `UseHandler.interact` for non spectators.
- Muted ambient and other muted sounds: the per type random draws are not given, so none are made unless a section states them.
- Particle draw order follows the order of the spec text (position, then velocity).
- Order of "movement step" additions where the section does not say before or after: rabbit after, fish and horse tail before.

The unclear points above were resolved with the stated readings rather than left open; each is a place where the spec should be tightened and the code rechecked.

## Files to look at

- `src/main/java/org/libreblock/data/entities/entities/projectile/Projectile.kt`, `ProjectileMotion.kt`, `AbstractArrow.kt`
- `src/main/java/org/libreblock/data/entities/entities/LivingEntity.kt`, `Mob.kt`, `Entity.kt`
- `src/main/java/org/libreblock/data/entities/entities/boss/enderdragon/EnderDragon.kt`, `boss/wither/WitherBoss.kt`
- `src/main/java/org/libreblock/data/entities/entities/monster/Shulker.kt`, `monster/Guardian.kt`, `animal/Panda.kt`
- `src/main/java/org/libreblock/gui/rendering/entities/visibility/VisibilityManager.kt`
- `src/main/java/org/libreblock/input/interaction/use/UseHandler.kt` (villager)
