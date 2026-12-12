# sweep-12: block interaction play-test

Agent B, base `origin/port/26.4` at 6a2f0fbc. Specs: block/reactions-redstone, block/reactions-containers, block/destroy-overrides, block/placement-state, block/client-prediction, entity/interaction-results.

## Result

One spec violation fixed: with a block item in the main hand, using a barrel, furnace, crafting table, anvil, enchanting table, brewing stand, smithing table, loom (and the other workstations of statement 8), a bed, a decorated pot, a dragon egg or a ripe sweet berry bush predicted a placement of the held block next to it. The server then opened the menu (or did nothing) and rolled the block back, so the block flickered and the count jumped. These blocks now give the reaction result their statements require and place nothing.

The client joins the local Pumpkin server, and every case below was played there with two temporary debug lines: one logging every `minecraft:block_update` with the client's state before it, and one logging every pending prediction that `minecraft:block_changed_ack` rolled back (predicted state against the server state). A rollback is the flicker the brief asks about. Both lines were removed before the tests and the commit.

## Fixed

| Problem | Statement | Before | After |
|---|---|---|---|
| Dirt in hand on a barrel, furnace, crafting table, anvil, enchanting table, brewing stand, smithing table, loom: menu opens, but dirt was predicted at the clicked face and rolled back | block/reactions-containers 8: item reaction fallback, empty-hand reaction success, nothing local | 1 rollback each | 0 rollbacks, menu opens, count unchanged |
| Dirt in hand on a bed: dirt predicted on top and rolled back | 47: empty-hand reaction server success (no local swing), nothing local | 1 rollback | 0, no swing |
| Dirt in hand on a decorated pot: dirt predicted and rolled back | 44: item reaction success for every stack, nothing local | 1 rollback | 0 |
| Dirt in hand on a dragon egg: dirt predicted and rolled back (the server teleports the egg) | 49: empty-hand reaction success, nothing local | 1 rollback | 0 |
| Dirt in hand on a sweet berry bush at `age` 3: dirt predicted and rolled back (the server picks the berries) | 39: empty-hand reaction success at `age` above 1; bone meal below `age` 3 passes to the bone meal use | 1 rollback | 0 |

Chests, shulker boxes, ender chests, hoppers and dispensers already succeeded (their block classes are block entities with a use handler); the workstation blocks above are not. The rule now sits with the other result-only reactions in `ItemUsePredictions.react`, keyed by block id, so it no longer depends on the block class.

Change: `src/main/java/org/libreblock/input/interaction/use/ItemUsePredictions.kt`. Test: `src/integration-test/kotlin/org/libreblock/input/interaction/BlockContainerReactionsIT.kt` (containers and workstations with stone in the main hand: one `use_item_on` for the main hand, no `use_item`, swing, block and count unchanged, nothing placed; beds: no swing; decorated pot and dragon egg; sweet berry bush at `age` 1, 2 and 3; bone meal on a ripe bush).

## Cases tried

Survival unless noted. "Match" means the client state before each server update equalled the server state and nothing was rolled back.

| Case | Result |
|---|---|
| Oak door: place (hit left and right of centre), open, close | match; hinge follows the hit as in placement-state 49.3 |
| Oak door placed with the hit exactly at x = 0.5 (player at x 0.5, yaw 180) | rollback: client hinge left, server hinge right. Statement 49.3 gives left for x = 0.5 (strictly greater for right); Pumpkin chooses right. Server difference, not changed |
| Iron door: use twice | nothing local, nothing from the server (Part 1) |
| Oak trapdoor: place, open, close; oak fence gate: open, close from the other side | match |
| Lever, stone and oak buttons, repeater (delay cycle), comparator (mode cycle) | match; lever state comes from the server as statement 15 says, buttons and repeater/comparator predicted |
| Note block (empty hand and dirt in hand), daylight detector | no local change, server tunes / inverts (statements 20, 24) |
| Redstone wire dot/cross with dirt in hand | match |
| Copper bulb with dirt | dirt placed, match |
| Cake: full food, hungry; candle on cake; flint and steel on candle cake; candles (add, light, put out by hand); campfire with shovel, water bucket, flint and steel | see "Not fixed": none of the block/reactions-containers cake, candle and campfire writes is predicted |
| Cauldron, water cauldron, composter, beehive, flower pot, potted flower, lectern, jukebox, chiseled bookshelf, decorated pot, respawn anchor, bell, every container and workstation, sweet berry bush, cave vines: dirt in hand and empty hand | after the fix only the flower pot, potted flower and chiseled bookshelf still roll back the dirt (see "Not fixed"); empty hand: no rollback anywhere |
| Pumpkin with shears | server carves, nothing local (statement 50), match |
| Break in creative: door lower half, upper half, bed foot, tall grass upper half, decorated pot | both halves go, match |
| Break in survival: door with a diamond axe, door by hand, bed by hand, decorated pot with a sword and by hand | match. Door by hand took about 7.8 s against 4.5 s at 20 ticks per second: a temporary log of statement 38 showed p = 0.011111111 (time 3, divisor 30, on ground), and only about 13 client ticks ran per second under software rendering, so the slower break is the test machine |
| Break kelp in the middle of a column | rollback of the kelp below: client head `age` 8, server `age` 15. shape-updates vector 249 draws the head age from the client's own random, so this cannot match; expected |
| Break seagrass, piston head (extended piston below), waterlogged oak slab | match |
| Place stairs (floor, upper side, west), slabs (bottom, double, top), logs (three axes), rails, chests side by side (pair), doors next to doors (hinge to the neighbour) | match |
| Rail placed next to a north-south rail | rollback to the server's curve/connection: placement-state 52.2 and vector 298 say the client predicts a straight rail only; expected |
| Sign: place, type, done; red dye, glow ink sac, honeycomb, empty hand on the waxed sign | match, counts drop by one each, text recoloured, glowing, waxed |
| Cow: bucket (milk to the inventory, then in hand), wheat (love, then again), lead, blank name tag | as expected |
| Sheep: blue dye, shears, shears again | dyed, sheared once, second shears nothing |
| Pig: saddle, carrot | as expected |

## Not fixed

1. block/reactions-containers is approved but not implemented (`implemented-in: []`). Every local write it describes is missing, so these cases wait for the server: cake eaten (19), candle put on a cake (18; the client instead predicts a candle placed against the cake and rolls it back), candle put out by hand (22), campfire doused with a shovel (16.2), composter emptied (24), beehive harvested with a bottle (25), respawn anchor charged (27), flower pot filled and emptied (34, 35; dirt on an empty or filled pot is predicted as a placement and rolled back), chiseled bookshelf slots (41, 42; dirt is predicted as a placement and rolled back), cauldron results (13, 14). This is a feature, not a small fix; I fixed only the result-only statements whose wrong prediction caused visible flicker.
2. Pumpkin chooses hinge right for a door hit at exactly x = 0.5 (above). Server behaviour, client unchanged.

## Tests

`./gradlew test integrationTest` passes (BUILD SUCCESSFUL, 8603 test results PASSED, none failed), including the 5 new tests in `BlockContainerReactionsIT`. The client still joins the local Pumpkin server with the final build.

## Environment

- `integrationTest` downloads the pixlyzer data from gitlab.com on every run; for a while gitlab.com answered 429 and the other mirrors are not reachable from this sandbox, which made the executor exit before any test. A later run passed (above).
- Pumpkin's game rules are the 26.x names (`advance_time`, `spawn_mobs`, `fall_damage`); the old names are refused and the day cycle was not kept across a server restart.
- `xdotool type` is too fast for the sign editor; single key presses work.

## Screenshots

- `door-placed-through-open-door.png`: first use opened the door, the second went through the opening and placed a door behind it.
- `fence-gate-open.png`, `trapdoor-open.png`, `cauldron-dirt-placed.png`, `bed-placed.png`.
- `decorated-pot-broken-creative.png`, `door-broken-axe-survival.png`, `kelp-broken.png`.
- `chests-side-by-side.png`, `doors-side-by-side.png`.
- `sign-editor.png`, `sign-edited.png`.
- `sheep-dyed.png`, `sheep-sheared.png`, `cow-milked.png`, `cow-fed.png`.
- `furnace-dirt-after-fix.png`: furnace used with dirt in hand after the fix, menu open, nothing placed.
