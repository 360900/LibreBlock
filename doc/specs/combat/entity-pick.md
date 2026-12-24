---
id: combat/entity-pick
title: Item and slot a server chooses when the player picks an entity
area: combat
source: test
game-version: "26.4"
status: draft
author: claude-opus-5-6, clean room session impl-fx-leftovers-8
reviewer: ""
evidence: ["EntityPickParityTest#givenItemsEqualServer"]
implemented-in: []
---

## Summary

A 26.4 server answers `minecraft:pick_item_from_entity` itself. Servers before 1.21.4 have no such packet, so for them the client chooses the item and the slot by the same rules.

## Behavior

1. The item:
   1. An item frame or glow item frame that holds an item gives that item with its components; an empty one gives the frame's own item.
   2. Boats, rafts, minecarts, armor stands, end crystals and paintings give the item with the entity type's id. `minecraft:spawner_minecart` gives `minecraft:minecart`.
   3. `minecraft:leash_knot` gives `minecraft:lead`. `minecraft:cushion` gives the cushion item of its color.
   4. Other living entities give the item `X_spawn_egg` for type `X`, without the entity's name, or nothing when there is no such item (`minecraft:giant`, `minecraft:illusioner`, `minecraft:mannequin`).
   5. Everything else gives nothing: projectiles, thrown items, dropped items, falling blocks, primed tnt, displays, interactions.
2. If a stack with the same item and components is in the hotbar, its slot is selected.
3. If it is in the main inventory, it changes places with the target slot (statement 5), which is selected.
4. If it is in neither, a creative player gets one of it in the target slot, which is selected; the stack that was there moves to the first empty slot of hotbar and main inventory, and is lost when there is none. Any other player gets nothing and keeps the selected slot.
5. The target slot is the first empty hotbar slot, counted from the selected one upwards and around. Without an empty one it is the first, in the same order, whose stack is not enchanted.

## Constants and formulas

| Name | Value | Unit | Notes |
|------|-------|------|-------|
| Count of a new stack | 1 | items | creative only |

## Data and identifiers

- Request: `minecraft:pick_item_from_entity`, entity id and include-data flag.

## Edge cases

- The offhand is not searched.
- A spectator with the item in the hotbar has its slot selected too.

## Test vectors

| Given | When | Then |
|-------|------|------|
| creative, slot 1 selected and holding stone, rest empty | pick a pig | slot 2 holds `minecraft:pig_spawn_egg` 1 and is selected |
| creative, hotbar full, slot 2 selected, main inventory empty | pick a pig | egg in slot 2, its stack in slot 9 |
| same, slot 2 holds an enchanted sword | pick a pig | egg in slot 3, which is selected; its stack in slot 9 |
| creative, all 36 slots full, slot 3 selected | pick a pig | egg in slot 3, its stack is gone |
| survival, eggs 5 in slot 12, hotbar full, slot 5 selected | pick a pig | eggs in slot 5, the stack of slot 5 in slot 12 |
| survival, no egg | pick a pig | nothing changes |
| creative, slot 6 selected and empty, renamed egg in slot 7 | pick a pig | plain egg in slot 6 |

## Open questions

- The target slot when all nine hotbar stacks are enchanted was not observed.
- Which rules servers older than 26.4 had for their own clients was not observed.
