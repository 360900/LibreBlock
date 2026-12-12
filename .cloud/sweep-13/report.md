# sweep-13: survival play session

Branch `cloud/sweep-13`, based on `port/26.4` at cd4aa32. Played against Pumpkin built from the fork's `main` (84bac97). GUI scale 2, window 854 × 480 on a private Xvfb (llvmpipe), driven with xdotool; mouse look does not reach the client under Xvfb, so facing was set with absolute `/tp`. Screenshots are crops of the client window; `zoom-*` are enlarged crops. Client run with `--verbose`; every played sound event, packet and chat line is in the client log.

## What I played

About 41 minutes of play (16:31 to 17:12 UTC) in one survival world, with one rejoin.

| Activity | Result | Shots |
|---|---|---|
| Join, tutorial toasts, F3 | OK | s91-nether-f3 |
| Punch trees, pick up logs, 2 × 2 crafting (planks, sticks, table) | OK | s24-logs |
| Crafting table: wooden and stone pickaxe, sword, furnace, doors, bed | OK, advancement toasts and chat lines | |
| Mine stone, coal and iron with the crack overlay, pick up drops | OK | |
| Smelt iron (flame and arrow progress, take result) | OK | s44-smelting |
| Shelter with a door (place, open, close) and a bed; sleep and skip the night | OK; "Get Up" button while sleeping | s53-inside, s55-sleeping, s56-morning |
| Melee: kill a zombie with the sword | OK; the zombie burned in daylight and set me on fire | s59-hit, s61-onfire |
| Fall damage (5 hp) | OK | s64-landed |
| Drowning: bubbles, then death ("root drowned"), respawn at the bed | OK | s66-drowning, s67-respawn-bed |
| Suffocation in a block: in-wall overlay, damage | OK | s68-suffocate |
| Fire: first-person fire overlay | OK | s61-onfire |
| Hunger effect (green shanks), get hungry, eat bread until full | OK | s70-eating, s71-full, s108-hungry, s109-ate |
| Bucket: fill from water, pour | OK | s74-poured |
| Enchanting table (costs 1, 9, 3; Efficiency II + Unbreaking I), anvil repair (cost 2) | OK | s76-enchanted, s80-repaired |
| Bow: draw, three shots, arrows 16 → 13, "Take Aim" | OK | s82-shot, s83-after-bow |
| Shield in the offhand (F), hold use against a husk | OK; raised while held, lowered on release | s84-blocking |
| Obsidian frame, light it with flint and steel, go to the Nether, come back through the same portal | OK; portal overlay, Nether fog and light, return respawn | s87-lit, s88-in-portal, s90-nether |
| Deaths: by zombie twice, by drowning, by a fall (seen at rejoin), by `/kill`; death screen and Respawn | OK | s100-zombie-death |
| Dig dirt with a shovel, pick up the drops | OK | s105-dig, s106-pickup |
| F1 (hide HUD), F2 (screenshot stored and announced), F3, F3+2 (frame-time chart), F3+B (hitboxes), F3+G (chunk borders), F5 (back, front, first person) | OK | s95-f1, s98-f3b-f3g, s92-f3-2-frametime, zoom-frametime, s102-f5-1, s103-f5-2 |

Frame time (F3+2, Nether, s92-f3-2-frametime and zoom-frametime): 13 ms min, 23 ms avg, 74 ms max, with isolated spikes. The overworld ran at 4 to 54 fps depending on the view and the Nether at 36 to 44 fps. The client ticks at about 12.5 per second because the four CPUs are saturated (client at 350 % with llvmpipe); this comes from the machine, not the client (world/time-weather-sync rules 18 to 20 cap catch-up at 10 ticks per run). No freeze longer than one stutter spike.

Client log over the whole session: no ERROR lines. Warnings: 1744 "Missing sound for event" lines, all at asset load (none for a sound that played); the pack-1 download 404 (`libreblock-pack-1.zip`); two "Passengers for unknown vehicle"; the CLI end-of-file warning (no terminal on stdin). No untranslated keys in any screen or chat line, and no Minecraft or Mojang branding was drawn.

## Problems

1. **Fixed: joining (or closing the last screen) while dead left the player stuck with no screen.** After Pumpkin kicked me for flying and I rejoined, Pumpkin sent health 0 at join but no `player_combat_kill` (only the chat line "root took a long fall"). The client opened nothing, so there was no Respawn button and no way to play on (s16-rejoin-dead). Closing the last screen while dead did the same. Spec: ui/screens statement 7: "Opening "no screen" while the local player is dead opens the death screen (with no cause text) when the show-death-screen flag (statement 25) is true, otherwise it sends client_command action 0 (perform respawn)." Fix: `GUIManager.openNoScreen` (used where the stack empties and after `Client.enterPlay` clears the GUI) opens `RespawnMenu.openDead`, which shows the death screen without a cause or respawns. After the fix the same rejoin shows "You Died!" with no cause, and Respawn works (s17-rejoin-dead-fixed, s18-respawned).
2. **Server: Pumpkin does not resend experience after coming back from the Nether.** Going in, Pumpkin sent `Respawn` then `Experience set (level=26)`; coming back it sent `Respawn` and no experience packet, so the bar and level vanished (zoom-xp-nether, then zoom-xp-back and s94-overworld-out). The client is right to reset: other/gaps-7 statement 17 says every respawn makes a new local player and experience starts fresh. Not changed.
3. **Server: Pumpkin sends no `player_combat_kill` for a fall death on join** (the trigger of problem 1); it does send one for zombie and drowning deaths. Not changed.
4. **Server: `/tp root ~ ~ ~ yaw pitch` moved the player to (0, 200, 0)**, and Pumpkin then kicked "for flying" during the fall. Not changed.
5. **Not verified: the first-person hand keeps its item while dead.** On the death screen the hotbar is empty (Pumpkin dropped the items), but the hand still shows the last held item (flint and steel; zoom-hand-dead, s100-zombie-death). I found no spec statement on when the first-person held item follows the selected slot, so I left it alone.
6. **Not a client problem: the "Look Around" tutorial toast stays up all session.** It waits for mouse movement, which never reaches the client under Xvfb.

## Tests

Added in `src/integration-test/kotlin/org/libreblock/gui/rendering/gui/gui/GuiManagerStackTest.kt`:

- `entering play while dead opens the death screen`
- `closing the last screen while dead opens the death screen` (fails without the fix)
- `closing the last screen alive leaves no screen`

No existing test changed.

Results: `./gradlew test integrationTest`: BUILD SUCCESSFUL in 5m 23s; 8606 passed (baseline 8603 plus the 3 new), 28 skipped (same as baseline), none failed.

## Does the client still join

Yes. With the fix installed the client joined Pumpkin, rejoined after a kick (dead and alive), changed dimension twice, respawned after five deaths and played on for 41 minutes.

## Unclear spec points

1. ui/screens statement 7 ends with "Otherwise a preserved chat screen (statements 55 and 52) is reopened." The client had no such path before this change and I did not add one; this sweep did not exercise it.
2. No statement covers when the first-person held item follows the selected slot (problem 5).
3. The specs give no effect colours, so I could not check the order or tint of effect icons beyond their sprites.

## Message to the orchestrator

This job was played on Pumpkin (84bac97), the test server when I pulled before starting (984719a). Commit 71b9da1, which replaces Pumpkin with the publisher's 26.4 server, arrived after that pull. Problems 2 to 4 are Pumpkin's and may not occur on the new server; the client fix (problem 1) does not depend on the server.
