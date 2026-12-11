# player-slots

Spec: `inventory/player-slots`. Base: `origin/port/26.4` at `3add8516e` (developed on `56f3b4b7f`, then rebased; one conflict in `HotbarElement.kt`, resolved by keeping the upstream glint and tint arguments together with the pop offset).

## Tests

`./gradlew test integrationTest` after the rebase: `BUILD SUCCESSFUL`.

- test: 3238 tests, 0 failures, 1 skipped.
- integrationTest: 2870 tests, 0 failures, 27 skipped. All 27 are existing "Not yet implemented!" skips.

## Differences found and fixed

**Backing inventory (rules 1 to 4)**
- The client had no backing index space: `PlayerInventory` was keyed by menu slot only, and body and saddle threw. Added `PlayerSlots` (pure index mappings) and `PlayerInventory.getBacking/setBacking` for indices 0 to 42.
- Body (41) and saddle (42) live in the player's equipment map; main hand reads and writes backing `selected`.
- Already matching: HUD hotbar and offhand, swap buttons 0 to 8 and 40, book edit slot, recipe book scan of backing 0 to 35.

**`set_player_inventory` (rules 5 to 8)**
- The packet had no handler. It now writes the backing index; 43 and above is ignored, a negative slot is a handling error (disconnect).
- It leaves state ids, pop time and the change counter alone.

**Shared backing (rules 7, 10)**
- The player block of an open menu was a separate copy that never reached the player inventory, because the `onAdd/onSet/onRemove` hooks of `Container` were never called. The HUD hotbar stayed stale until the server resynced.
- `InventorySynchronizedContainer` now mirrors both ways at once and shares the inventory's lock. The dead hooks are removed.
- Menu types without a client class (anvil, beacon, brewing stand, grindstone, hopper, loom, merchant, smithing, stonecutter, generic 3x3, crafter, jukebox) get a player block through `UnknownContainer.build`. The bases come from the Menu layouts table of `inventory/containers`.
- `Container.size` is the menu's slot count from the same table, null when unknown.

**Equipment (rules 11 to 14)**
- `EquipmentSlots` carries the whole table: component wire id, `set_equipment` wire id (ordinal), backing index, menu slot, command id, break event, stack limit, and the 11 slot groups. `LivingEntity` takes its break events from it.
- `set_equipment` for the local player only changed the derived equipment map. It now writes backing `selected` or 36 to 42.
- A slot byte with low 7 bits of 8 or more now throws `InvalidPacketDataError` (disconnect); it used to be a logged read error.

**Hotbar selection (rules 15 to 18)**
- `set_held_slot` accepted 9, and its range `check` was never called. Now 0 to 8 is applied and anything else is ignored.
- `selected` was not reset on respawn. `PlayerItemManager.reset()` sets it to 0; the last sent index is kept, so the next tick sends `set_carried_item(0)`.
- Scroll, key selection and the sync points already matched.

**Creative and command slots (rules 19 to 21)**
- Wire ids already matched. The picker and command index spaces are mapping functions in `PlayerSlots`.

**Container packets (rules 22 to 24)**
- `container_set_slot`: window 0 always targets the player inventory, any other id only the open menu. It used to hit any registered container, and a negative slot set the carried stack.
- Slots outside the menu are a handling error. While the creative screen is open the range check applies to every window id, including -1, which the old code exempted.
- Window 0 slots 36 to 45 get pop time 5 when the stack grew. `ItemStack.popTime` counts down in the player tick.
- `container_set_content`: the carried stack is always replaced (an empty one used to be skipped), more stacks than slots is a handling error, other window ids are ignored.
- `set_cursor_item` is ignored while the creative screen is open.
- `PlayerInventory.changes` grows on menu slot updates of slots 5 to 45, not on direct backing writes. `RecipeBookWidget` compares this counter instead of a snapshot (`ui/recipe-book` rule 19).

**Outside this spec's own text**
- The hotbar pop squeeze of `ui/hud` statement 21 is drawn, because the pop time would otherwise be invisible. Drop the hunks in `HotbarElement.kt` and `HudSpec.kt` if unwanted.

## Tests added

- `src/test/java/org/libreblock/data/container/PlayerSlotsTest.kt` (9 tests): menu to backing vectors, backing 20 in generic_9x3, hotbar 4 in each menu, block bounds, all menu bases and sizes, creative picker positions, equipment table, slot groups, command slot ids.
- `src/test/java/org/libreblock/input/controls/ScrollInputTest.kt` (2 added): the four scroll vectors and diagonal scroll.
- `src/integration-test/kotlin/org/libreblock/data/container/PlayerSlotsPacketTest.kt` (18 tests): every packet vector in the spec, plus bounds, foreign windows, the change counter, player blocks of every menu type, and a closed menu.

## Existing test changed

`CreativeInventorySyncTest`, "set slot outside the menu is a handling error while the screen is open": its first line sent slot 46 to window 0 with the screen closed and expected no error. Rule 22 says: "If `s < 0` or `s > 45`, the 26.4 client crashes; a reimplementation treats it as a packet handling error". The line now uses window 5 (no open menu, ignored), which keeps what it checked.

## In game (Pumpkin 26.4)

The client joins and plays. Checked on the pre-rebase build, whose particle shader did not compile (fixed upstream in `a9d98989d`); the shader was patched for the check only and is not part of this branch. After the rebase the client was built and joined again: `joined-after-rebase.png`.

| Check | Result | Screenshot |
|---|---|---|
| Join | Joins and plays | `joined.png` |
| Keys and wheel | Key 5, wheel up, 6 wheel downs (wraps 8 to 0), key 9 then wheel down; sent `set_carried_item` 4 3 4 5 6 7 8 0 8 0 | `hotbar-selection-key5_wheel-up_6x-wheel-down_key9-wheel-down.png` |
| `/give` | Arrives as `container_set_slot` window 0 slot 38 and pops | `pop-give-apple-30fps-frames.png` |
| `/item replace` | Head, chest, offhand, hotbar.8, inventory.10 land in menu slots 5, 6, 45, 44, 19 | `inventory-screen-after-item-replace.png` |
| Chest | Player block shows the inventory; a shift click and a move to hotbar slot 6 show in the HUD behind the screen at once | `chest-open-player-block.png`, `chest-moves-show-in-hud-hotbar.png` |
| Respawn with slot 6 selected | Selection returns to 0 and the client sends `set_carried_item(0)` | `death-slot-6-selected.png`, `respawn-selection-reset-to-0.png` |
| Creative screen | Hotbar click sends wire slot 38; number key 5 on a grid cell sends wire slot 40 | `creative-hotbar-click-and-number-key.png` |

Pumpkin sent no `set_player_inventory`, `set_cursor_item` or non-zero `set_held_slot`, and no `set_equipment` for the local player was seen in game, so those are covered by tests only.

Observed, not changed:
- Pumpkin sends each `/item replace` twice as `container_set_slot` window 0: first with the backing index as slot and revision 0 (39, 40, 38, 8), then with the menu slot. The client applies both as the spec says, so ghost items show in the hotbar until the next full sync (`item-replace-hud-pumpkin-double-packets.png`).
- The chest screen draws only one of its three chest rows (existing GUI code).

## Not done

- Tutorial notifications (rules 6, 22, 24): the client has no tutorial.
- Projectile ammo lookup and local stack insertion (rule 4): the client has no such code and nothing would call it. Their owners are `item/client-behavior` and `inventory/containers` click rule 11.
- Swap click with button 40 in a menu other than the player inventory still does nothing (`getSlotSwap` returns null there). It needs the click model of `inventory/containers`.
- Horse and nautilus menus are not implemented in the client (`OpenEntityContainerS2CP` is a TODO); only `PlayerSlots.horseBase` exists.
- The command slot mappings, slot groups, component wire id and creative picker index functions have no runtime caller yet. They are tables with tests.
- Other packet decode errors are still only logged by the network layer; only the `set_equipment` slot check disconnects.

## Unclear in the spec

- Rule 13 does not say whether `set_equipment` grows the inventory change counter. Treated as a direct write (no growth), like `set_player_inventory`.
- Rule 22 says the counter grows on each menu slot write. Here it grows only when slot content changes; the recipe book cannot tell the difference.

## Process note

While looking for a log option, the implementing agent once listed file names in the client's config directory under its temporary XDG directory. It read no file there.
