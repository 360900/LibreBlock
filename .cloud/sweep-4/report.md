# sweep-4: movement and physics play-test

Agent B, base `origin/port/26.4` at 5673b407. Specs: physics/movement, physics/vehicles, entity specs.

## Result

No client physics mismatch found. Every case below was played on the local Pumpkin server with a temporary debug line logging each received position packet (`PositionRotationS2CP`) and vehicle move (`MoveVehicleS2CP`), plus the player's position, velocity, keys and pose every 10 ticks. The only position packets were the ones the test itself caused (`/tp`, the ender pearl landing, dismounts); the server never corrected the player or a vehicle. The debug lines were removed again; this branch has no code change.

Where a case gives a closed-form value, the logged velocity was checked against the spec:

| Case | Result | Check against the spec |
|---|---|---|
| Walk | ok, 0 corrections | |
| Sprint (double tap W) | ok | stored velocity 0.1532148, statement 24 gives 0.1532167 |
| Sneak at an edge, straight and diagonal | ok | stops at x = 61.2944 on a block edge at 61 (box edge 0.0056 short), corner stops on both axes (statements 107 ff., vector 61) |
| Jump, held jump, sprint-jump, strafe, backwards | ok | |
| Swim, sprint-swim (swimming pose), sink with shift, jump up in water | ok | still water sinks to −0.025 (statement 45) |
| Ice, blue ice, packed ice | ok | approaching 0.2079 and 0.1969 terminal |
| Soul sand | ok | 0.027384 = 0.098 × 0.546 × 0.4 ÷ (1 − 0.2184) |
| Honey | ok | same as soul sand; block/properties gives honey friction 0.6, speed 0.4 |
| Slime | ok | 0.017940, from friction 0.8 and the step factor 0.4 + 0.0784 × 0.2 |
| Powder snow | ok | velocity zero after each move (stuck multiplier) |
| Fall into water, onto hay | ok | |
| Bubble column up and down | ok | down column holds −0.3 (statement 58) |
| Ladder, vine | ok | climbs at 0.1176 (statement 64) |
| Ladder with shift held | ok | position held while shift is down (statement 62) |
| Scaffolding up (jump) and down (shift) | ok | |
| Creative flight: double jump, up, forward, sprint, down, landing | ok | vertical terminal 0.225; horizontal approaches 0.4955 and 0.991; landing ends flight |
| Elytra glide | ok | |
| Firework boost while gliding | ok | about 1.68 blocks per tick level flight |
| Ender pearl | ok | one server teleport on landing, as expected |
| Riptide in rain | not tested | see below |
| Boat on water (row, turn) | ok, 0 vehicle corrections | |
| Boat on packed ice | ok, 0 vehicle corrections | |
| Minecart on rails | ok | server-simulated; the client follows it smoothly |
| Horse jump | not tested | see below |
| Pig with carrot on a stick | ok, 0 vehicle corrections | |
| Strider on lava with warped fungus on a stick | ok, 0 vehicle corrections | |
| Happy ghast (forward, up, dismount) | ok, 0 vehicle corrections | |

One run looked wrong at first: while sneaking toward the edge at night, the player was thrown up and sideways off the edge. The server had spawned 349 mobs around the arena by then; with mobs killed and spawning off, the same run stops at the edge every time. I read it as mob knockback, which edge protection does not cover in the air.

## Not tested, and why

- **Riptide:** Pumpkin's `/give` with `minecraft:enchantments={"minecraft:riptide":3}` hands out a trident without the enchantment (no glint, nothing triggers), and `/data get` is not available to check it.
- **Horse jump:** Pumpkin ignores `Tame` and `SaddleItem` in `/summon` NBT, so the horse can be mounted but not saddled or steered, and has no jump bar.
- **Happy ghast:** the harness right-click does nothing on Pumpkin; I equipped it with `/item replace ... armor.body` and mounted with `/ride`.

## Server differences

Pumpkin sent no movement corrections at all, so the server is a weak check here: it does not seem to validate client movement in these cases.

## Found outside this sweep (not changed)

These are not physics, so I left them alone; each may need its own job.

1. **Sprint key never works (ui/controls).** Left Control is the sprint key, but it is also the modifier of the narrator hotkey (Ctrl+B). `BindingsManager.onKey` skips plain bindings on a key that starts a combination, so `move_sprint` is never pressed. Double tapping W still sprints. Seen in the debug line as `sprint=false` while Ctrl was held, with shift and W reading normally.
2. **Disconnect on a server chat message (text components).** The server's feedback for `/item replace entity root armor.chest with minecraft:air` ("Replaced a slot on root with [Air]") fails in `TextComponentDecoder` with "No text component content matches" (from `ChatMessageS2CP` and `PlayInByteBuffer.readNbtChatComponent`), and the client disconnects.
3. **No death screen when joining as a dead player.** If the player is already dead when the client joins, the session goes to DEAD, ticks stop and nothing offers a respawn (`rejoin-dead-no-screen.png`). Dying in game does show the death screen (`death-screen.png`).

## Environment notes

- HANDOFF.md names the Pumpkin branch `libreblock/26.4`; 360900/Pumpkin has no such branch. I built `main` (tag `0.2.2+26.4-26.70-libreblock.1`).
- With the headless JDK 25 package, AWT is missing and every texture fails to decode (`headless-jdk-missing-textures.png`); the full `openjdk-25-jdk` fixes it. Worth a line in the setup steps.
- The pack asset `releases/download/pack-1/libreblock-pack-1.zip` on 360900/LibreBlock returns 404; the client warns and goes on.

## Tests

No test was added or changed, because no code changed. The movement and vehicle spec vectors are already covered by `MovementSpecIT` and `VehiclesSpecIT`. `./gradlew test integrationTest` passed on this base before the play-test (BUILD SUCCESSFUL), and the worktree is back to that state.

## Joining

The client joins the server, plays, rides and respawns.

## Screenshots

`arena.png`, `elytra-firework.png`, `boat-water.png`, `minecart.png`, `pig-carrot.png`, `strider.png`, `happy-ghast.png`, `horse-unsaddled.png` (no jump bar), `sneak-edge-corner.png` (stopped on the corner edge), `death-screen.png`, `rejoin-dead-no-screen.png`, `headless-jdk-missing-textures.png`.
