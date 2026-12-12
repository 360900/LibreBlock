# sweep-5: container and workstation play-test

Branch `cloud/sweep-5`, based on `port/26.4` at 5673b40. Played against Pumpkin built from the fork's `main` (84bac97, tag 0.2.2+26.4-26.70-libreblock.1); the `libreblock/26.4` branch named by the tools does not exist. GUI scale 2, window 854 × 480 on a private Xvfb, driven with xdotool. Screenshots are crops of the client window.

## Screens tried

| Screen | What was done | Result | Shots |
|---|---|---|---|
| Chest | click, right-split, right-place, shift (goes to the last hotbar slot first), charitable and greedy drag, double-click collect, number-key swap, Q and Ctrl+Q, close and reopen | OK; server state on reopen matched the client | 1b-chest-reopen |
| Double chest, ender chest, barrel | layout, shift both ways | OK | 20-doublechest |
| Shulker box | layout, shift, place a shulker box inside | client refuses as specified; see problem 3 (server) | 23-shulker, 24-shulker-refuse, 25b-shulker-reopen |
| Hopper, dropper, dispenser | layout, shift in and back | OK | 26-hopper, 28-dispenser |
| Furnace, smoker, blast furnace | flame and arrow, smelting, shift result, recipe book | OK | 30-furnaceb-lit, 32-blastb-lit, 35-furnace-book |
| Crafting table | craft, shift result, recipe book, search | OK | 43-craft-book |
| Brewing stand | shift routing to fuel, ingredient and bottles; fuel bar | OK; brewing progress not seen within 2 s (not verified) | 50-brewing, 51-brewing-run |
| Enchanting table | options, costs (Pumpkin offers 1, 7, 5), tooltip, alternate-font names | OK | 54-enchant-hover |
| Anvil | repair (cost 2), rename field focus and typing, error icon | OK | 56-anvil-repair, 59-anvil-typed |
| Grindstone | inputs and result | OK | 60-grindstoneb |
| Smithing table | title, preview, routing | OK | 61-smithingb |
| Loom | banner and dye in, pattern list | list shows; the result disconnects, see problem 2 (server) | 62-loomc |
| Cartography table | scaling preview and result | OK | 63-cartob |
| Stonecutter | input | recipe list empty, see problem 4 (server) | 64-stonec |
| Beacon | right-click | does not open, see problem 5 (server) | 70c |
| Crafter | slot toggle, disabled sprite, result | OK | 77-crafter-items |
| Lectern | book view, Done and Take Book, page indicator, page button | OK | 81-lectern, 83 |
| Villager trading | open, select, hover, shift take | disconnected before the fix (problem 1); OK after it | 84c, 85-trade-select, 86-trade-hover, 87-trade-take |
| Horse | saddle and armour slots, shift in, take saddle out, model | OK except no title, see unclear point 1 | 91-horse, 91z, 92-horse-equip |
| Llama with chest | 3 columns, body slot only, carpet to body, shift in and back, Q | OK; a saddle goes to the chest since a llama cannot equip one (containers, slot acceptance table) | 96-llama, 97-llama-shift, 99-llama-q |
| Player inventory | armour and offhand shift routing, 2 × 2 craft and shift result, recipe book, effects list | OK | a1-inv-equip, a3-craft2-shift, a4-inv-book |
| Creative inventory | tabs, pick, scroll, chat key to search, search tab click and typing, tab tooltip line, inventory tab, destroy slot, number-key copy, Q, survival reopen | OK; the survival inventory afterwards matched | b0-creative, b7-search-key, b8-search-tab, b9-inv-tab, ba-destroy, bb-numkey, bc-survival-after |

## Problems

1. **Fixed: opening any villager trade screen disconnected the client.** `VillagerTradesS2CP` read the two costs of each offer as full item slots. In `minecraft:merchant_offers` a cost is a trade item: item id, count, then the exact components as a count of type and value pairs; only the result is a full slot. The client read too far and threw `PacketReadException`. Captured offer list (2 offers): `030292090400018c0800000000000000000000000c0000000a000000003d4ccccd000000008c080b00018c0b01002e011b01019209010000000000000000000c00000005000000003e4ccccd0000000002000101`. Fix: `readTradeItem` in `ItemStacks.kt`, used for both costs. Shots: 84c, 85-trade-select, 86-trade-hover, 87-trade-take (after). Spec: protocol/packets-play-clientbound line 108 says only `54 minecraft:merchant_offers unchanged`; the trade item layout comes from the public protocol documentation (see unclear point 2).
2. **Server: a patterned banner disconnects the client.** Pumpkin writes a `banner_patterns` entry's pattern holder as `00` (inline) with no inline body (`... 4b 01 00 0e ...`), so the client reads the colour as the start of a pattern. Any patterned banner (loom result or `/give`) does it. Spec: protocol/item-components line 395 and the "ID or inline" holder rule (0 means an inline value follows). Not changed. Shot: 62-loomc.
3. **Server: Pumpkin accepts a shulker box inside a shulker box.** The client refuses the click as specified (inventory/containers, shulker box slots refuse `*shulker_box`), but the server places it and sends it back on reopen. Shots: 24-shulker-refuse, 25b-shulker-reopen.
4. **Server: the stonecutter list is empty.** Pumpkin sends no update-recipes packet (no `Recipes (` line in the verbose log), so the client has no stonecutter recipes. Shot: 64-stonec.
5. **Server: the beacon does not open in Pumpkin.** No open-screen packet arrives. Shot: 70c.

## Unclear spec points

1. Mount screen title. inventory/containers gives the horse screen title position (8, 6) in the chrome table, but no statement gives its text, and `minecraft:mount_screen_open` carries none. The client uses the mount's custom name, so an unnamed horse shows no title (91z). Not changed.
2. `minecraft:merchant_offers` has no layout in the bundle; packets-play-clientbound only says "unchanged". The fix follows the public protocol documentation. A spec statement for the trade item layout would help.
3. No spec covers the client prediction when a writable book is used on a lectern: the server places it and the client also opens the book editor.
4. Whether clicking a slot unfocuses the anvil rename field is not specified.
5. Rejoining while dead showed no death screen (ui/screens statement 7); outside this brief's screens, noted only.
6. The loom pattern icons all looked alike; not verified, since the loom result is blocked by problem 2.
7. The effect order beside the inventory cannot be checked: it depends on effect colours, which the specs do not list.

## Client log

Besides 872 missing-sound warnings: the pack download `https://github.com/360900/LibreBlock/releases/download/pack-1/libreblock-pack-1.zip` returns 404, and item models `minecraft:item/compass`, `minecraft:item/clock` and `minecraft:item/recovery_compass` are not found. No errors during container use after the fix. One JVM crash dump (SIGSEGV in libc under `XEventsQueued`, AWT-XAWT thread) came from stopping the Xvfb display while a client was still running; not a client fault.

## Tests

Added `src/integration-test/kotlin/org/libreblock/protocol/packets/s2c/play/MerchantOffersPacketTest.kt`: one offer with a plain cost, one with a second cost carrying exact components (repair cost), disabled flag, uses, special price and demand. No existing test changed.

`./gradlew test integrationTest`: BUILD SUCCESSFUL, 8426 passed (baseline 8424 plus the 2 new), 0 failed, 30 skipped (the same 30 as on the clean baseline).

## Joining

The client joins Pumpkin before and after the fix.
