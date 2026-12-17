/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.BlockPredicates.value
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.DustParticleData
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.world.World
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.input.interaction.InteractionSpecUtil.action
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** block/reactions-redstone test vectors: survival, not sneaking, both hands empty, fresh client level, block at (0, 64, 0), redstone experiments off. */
@Test(groups = ["interaction"])
class BlockReactionsIT {
    private val at = BlockPosition(0, 64, 0)
    private val above = BlockPosition(0, 65, 0)

    private class Draws(private val log: MutableList<String>, private val name: String, var float: Float, private val probe: () -> String) : Random() {
        override fun nextFloat(): Float {
            log += "$name float"
            return float
        }

        override fun nextInt(bound: Int): Int {
            log += "$name int $bound ${probe()}"
            return 0
        }

        override fun nextLong(): Long {
            log += "$name long ${probe()}"
            return 0L
        }
    }

    private inner class Level(u: Float = 0.5f) {
        val player = create().apply {
            session.registries.parent = CreativeTestUtil.vanilla
            forceTeleport(Vec3d(0.5, 64.0, 3.5))
        }
        val session = player.session
        val log = ArrayList<String>()
        private val probe = { session.world[at]?.value("powered") ?: "-" }
        val random = Draws(log, "level", u, probe)
        val particles: LevelEventTestUtil.Recorder
        val audio: LevelEventTestUtil.Audio

        init {
            val (particles, audio) = LevelEventTestUtil.setup(session)
            this.particles = particles
            this.audio = audio
            if (session.registries.particleType[DUST] == null) session.registries.particleType.add(null, ParticleType(DUST))
            LevelEventTestUtil.setRandom(session, random)
            session.world.neighborShapeUpdater = ShapeUpdates.UPDATER
            World::class.java.getDeclaredField("soundSeeds").apply { isAccessible = true }.set(session.world, Draws(log, "seed", u, probe))
            session.tags = TagManager(
                mapOf(
                    MinecraftTagTypes.ITEM to TagList(
                        mapOf(
                            minecraft("noteblock_top_instruments") to Tag(HEADS.map { item(session, it) }.toSet()),
                            minecraft("lectern_books") to Tag(setOf(item(session, "written_book"), item(session, "writable_book"))),
                        ),
                    ),
                ).unsafeCast(),
            )
            session.packets()
        }

        fun state(name: String, vararg properties: Pair<String, Any>): BlockState = properties.fold(session.registries.block[minecraft(name)]!!.states.default) { state, (key, value) -> state.with(key, value)!! }

        fun place(name: String, vararg properties: Pair<String, Any>, position: BlockPosition = at) = state(name, *properties).also { session.world[position] = it }

        fun hold(name: String?, count: Int = 1, slot: EquipmentSlots = EquipmentSlots.MAIN_HAND, components: Map<String, Any?> = emptyMap()) {
            player.items.inventory[slot] = name?.let { ItemStack(item(session, it), count, components = ItemComponents(components.mapKeys { minecraft(it.key) })) }
        }

        fun count(slot: EquipmentSlots = EquipmentSlots.MAIN_HAND) = player.items.inventory[slot]?.count

        fun use(face: Directions, hit: Vec3d = at.center + Vec3d(face.vectord.x * 0.5, face.vectord.y * 0.5, face.vectord.z * 0.5)): List<C2SPacket> {
            session.camera.target::result.forceSet(BlockTarget(hit, 1.0, face, session.world[at]!!, null, at))
            session.packets()
            session.camera.interactions.use.start()
            return session.packets()
        }

        fun attack(face: Directions = Directions.NORTH): List<C2SPacket> {
            session.packets()
            session.camera.interactions.breaking.start(at, face)
            return session.packets()
        }

        fun adventure() {
            player.testGamemode(Gamemodes.ADVENTURE)
            player.abilities = Abilities(mayBuild = false)
        }

        fun experiments() {
            session.features = setOf(minecraft("vanilla"), minecraft("redstone_experiments"))
        }

        val swung get() = player.swing.active?.hand
        val dust get() = particles.spawns.filter { it.type == DUST }
        fun sounds() = audio.played.map { it.sound.path }
    }

    private fun List<C2SPacket>.uses() = filterIsInstance<BlockInteractC2SP>().map { it.hand to it.sequence }

    private fun List<C2SPacket>.actions() = filterIsInstance<PlayerActionC2SP>().map { action(it) }

    private fun LevelEventTestUtil.Played.assert(sound: String, position: Vec3d, pitch: Float, volume: Float = 1.0f) {
        assertEquals(this.sound, minecraft(sound))
        assertEquals(this.position, position)
        assertEquals(this.category, SoundCategories.BLOCK)
        assertEquals(this.attenuation, SoundAttenuation.LINEAR)
        assertEquals(this.delay, 0)
        assertEquals(this.volume, volume)
        assertEquals(this.pitch, pitch)
    }

    private fun Level.door(name: String = "oak_door") {
        place(name, "half" to "lower", "facing" to "north", "open" to false)
        place(name, "half" to "upper", "facing" to "north", "open" to false, position = above)
    }

    fun `door used on the lower half`() {
        val level = Level(0.5f)
        level.door()
        val packets = level.use(Directions.NORTH)
        val world = level.session.world
        assertEquals(world[at], level.state("oak_door", "half" to "lower", "facing" to "north", "open" to true))
        assertEquals(world[above], level.state("oak_door", "half" to "upper", "facing" to "north", "open" to true))
        assertEquals(level.session.predictions[at]!!.sequence, 1)
        assertEquals(level.session.predictions[above]!!.sequence, 1)
        level.audio.played.single().assert("block.wooden_door.open", Vec3d(0.5, 64.5, 0.5), 0.949999988079071.toFloat())
        assertEquals(level.log, listOf("level float", "seed long false"))
        assertEquals(level.swung, Hands.MAIN)
        assertEquals(packets.uses(), listOf(Hands.MAIN to 1))
    }

    fun `door used on the upper half`() {
        val level = Level(0.0f)
        level.door()
        level.session.camera.target::result.forceSet(BlockTarget(Vec3d(0.5, 65.5, 0.0), 1.0, Directions.NORTH, level.session.world[above]!!, null, above))
        level.session.camera.interactions.use.start()
        assertEquals(level.session.world[above]!!.value("open"), "true")
        assertEquals(level.session.world[at]!!.value("open"), "true")
        level.audio.played.single().assert("block.wooden_door.open", Vec3d(0.5, 65.5, 0.5), 0.899999976158142.toFloat())
    }

    fun `iron door passes for both hands`() {
        val level = Level()
        level.place("iron_door", "half" to "lower", "facing" to "north")
        val packets = level.use(Directions.NORTH)
        assertEquals(level.session.world[at]!!.value("open"), "false")
        assertTrue(level.audio.played.isEmpty())
        assertNull(level.swung)
        assertEquals(packets.uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertTrue(packets.none { it is UseItemC2SP })
    }

    fun `door with dirt in the main hand`() {
        for (creative in listOf(false, true)) {
            val level = Level()
            if (creative) level.player.testGamemode(Gamemodes.CREATIVE)
            level.door()
            level.hold("dirt", 5)
            level.player.hands.height[0] = 1.0f
            level.use(Directions.UP)
            assertEquals(level.session.world[at]!!.value("open"), "true")
            assertEquals(level.swung, Hands.MAIN)
            assertEquals(level.count(), 5)
            assertEquals(level.session.world[BlockPosition(0, 66, 0)], null)
            if (creative) assertNotEquals(level.player.hands.height[0], 1.0f) else assertEquals(level.player.hands.height[0], 1.0f)
        }
    }

    fun `sneaking skips the door`() {
        val level = Level()
        level.place("oak_door", "half" to "lower", "facing" to "north")
        level.hold("dirt", 5)
        level.player.input = PlayerMovementInput(sneak = true)
        level.use(Directions.NORTH)
        assertEquals(level.session.world[at]!!.value("open"), "false")
        assertEquals(level.session.world[BlockPosition(0, 64, -1)], level.state("dirt"))
    }

    fun `copper door in adventure`() {
        val level = Level()
        level.adventure()
        level.door("copper_door")
        level.use(Directions.NORTH)
        assertEquals(level.session.world[at]!!.value("open"), "true")
        assertEquals(level.sounds(), listOf("block.copper_door.open"))
    }

    fun trapdoors() {
        val level = Level()
        level.place("oak_trapdoor", "open" to false)
        level.use(Directions.UP)
        assertEquals(level.session.world[at]!!.value("open"), "true")
        level.audio.played.single().assert("block.wooden_trapdoor.open", Vec3d(0.5, 64.5, 0.5), 0.95f)
        assertEquals(level.swung, Hands.MAIN)

        val iron = Level()
        iron.place("iron_trapdoor", "open" to false)
        assertEquals(iron.use(Directions.UP).uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertEquals(iron.session.world[at]!!.value("open"), "false")
        assertNull(iron.swung)
    }

    fun `fence gates`() {
        for ((yaw, facing) in listOf(0.0f to "south", 180.0f to "north", 90.0f to "north")) {
            val level = Level()
            level.player.physics.forceSetRotation(EntityRotation(yaw, 0.0f))
            level.place("oak_fence_gate", "facing" to "north", "open" to false)
            level.use(Directions.UP)
            assertEquals(level.session.world[at], level.state("oak_fence_gate", "facing" to facing, "open" to true), "yaw $yaw")
            assertEquals(level.sounds(), listOf("block.fence_gate.open"))
            assertEquals(level.swung, Hands.MAIN)
        }
        val level = Level()
        level.player.physics.forceSetRotation(EntityRotation(45.0f, 0.0f))
        level.place("oak_fence_gate", "facing" to "south", "open" to true)
        level.use(Directions.UP)
        assertEquals(level.session.world[at], level.state("oak_fence_gate", "facing" to "south", "open" to false))
        assertEquals(level.sounds(), listOf("block.fence_gate.close"))

        val west = Level()
        west.player.physics.forceSetRotation(EntityRotation(45.0f, 0.0f))
        west.place("oak_fence_gate", "facing" to "east", "open" to false)
        west.use(Directions.UP)
        assertEquals(west.session.world[at]!!.value("facing"), "west")
    }

    fun levers() {
        val cases = listOf(
            listOf("wall", "north") to Vec3d(0.5, 64.5, 0.8),
            listOf("floor", "north") to Vec3d(0.5, 64.3, 0.6),
            listOf("floor", "east") to Vec3d(0.4, 64.3, 0.5),
            listOf("ceiling", "north") to Vec3d(0.5, 64.7, 0.6),
        )
        for ((properties, position) in cases) {
            val level = Level()
            val lever = level.place("lever", "face" to properties[0], "facing" to properties[1], "powered" to false)
            val packets = level.use(Directions.UP)
            assertEquals(level.session.world[at], lever)
            assertNull(level.session.predictions[at])
            assertTrue(level.audio.played.isEmpty())
            val dust = level.dust.single()
            assertEquals(dust.position, position, properties.toString())
            assertEquals(dust.velocity, Vec3d(0.0, 0.0, 0.0))
            assertEquals((dust.data as DustParticleData).scale, 1.0f)
            assertEquals((dust.data as DustParticleData).color, Colors.TRUE_RED.rgba())
            assertEquals(level.swung, Hands.MAIN)
            assertEquals(packets.uses(), listOf(Hands.MAIN to 1))
            assertTrue(level.log.isEmpty())
        }
        val powered = Level()
        powered.place("lever", "powered" to true)
        powered.use(Directions.UP)
        assertTrue(powered.dust.isEmpty())
        assertEquals(powered.swung, Hands.MAIN)
    }

    fun buttons() {
        val level = Level()
        level.place("stone_button", "powered" to false)
        level.use(Directions.UP)
        assertEquals(level.session.world[at]!!.value("powered"), "true")
        level.audio.played.single().assert("block.stone_button.click_on", Vec3d(0.5, 64.5, 0.5), 1.0f)
        assertEquals(level.log, listOf("seed long true"))
        assertEquals(level.swung, Hands.MAIN)
        level.player.forceTick()
        assertEquals(level.session.world[at]!!.value("powered"), "true")

        val experiments = Level()
        experiments.experiments()
        experiments.place("stone_button", "powered" to false)
        experiments.use(Directions.UP)
        assertEquals(experiments.log, listOf("level int 48 true", "seed long true"))

        val pressed = Level()
        pressed.place("oak_button", "powered" to true)
        val packets = pressed.use(Directions.UP)
        assertEquals(packets.uses(), listOf(Hands.MAIN to 1))
        assertTrue(pressed.audio.played.isEmpty())
        assertNull(pressed.swung)
        assertNull(pressed.session.predictions[at])
    }

    fun `note blocks`() {
        val level = Level()
        level.place("note_block", "note" to 3)
        assertEquals(level.use(Directions.UP).uses(), listOf(Hands.MAIN to 1))
        assertEquals(level.swung, Hands.MAIN)
        assertEquals(level.session.world[at]!!.value("note"), "3")

        val head = Level()
        head.place("note_block")
        head.hold("zombie_head")
        head.use(Directions.UP)
        assertEquals(head.session.world[above]?.block?.identifier, minecraft("zombie_head"))

        val north = Level()
        north.place("note_block")
        north.hold("zombie_head")
        north.use(Directions.NORTH)
        assertEquals(north.swung, Hands.MAIN)
        assertNull(north.session.world[BlockPosition(0, 64, -1)])
        assertEquals(north.count(), 1)
    }

    fun `note block attack`() {
        val level = Level()
        val state = level.place("note_block", "note" to 3)
        assertEquals(level.attack().actions(), listOf(action(PlayerActionC2SP.Actions.START_DIGGING, at, Directions.NORTH, 1)))
        assertEquals(level.session.world[at], state)
        assertTrue(level.dust.isEmpty())
    }

    fun repeaters() {
        for ((delay, next) in listOf(1 to 2, 4 to 1)) {
            val level = Level()
            level.place("repeater", "delay" to delay)
            level.use(Directions.UP)
            assertEquals(level.session.world[at]!!.value("delay"), next.toString())
            assertEquals(level.swung, Hands.MAIN)
            assertTrue(level.audio.played.isEmpty())
            assertTrue(level.log.isEmpty())
        }
        val adventure = Level()
        adventure.adventure()
        adventure.place("repeater", "delay" to 1)
        assertEquals(adventure.use(Directions.UP).uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertEquals(adventure.session.world[at]!!.value("delay"), "1")
    }

    fun comparators() {
        val level = Level()
        level.place("comparator", "mode" to "compare", "powered" to false)
        level.use(Directions.UP)
        assertEquals(level.session.world[at], level.state("comparator", "mode" to "subtract", "powered" to false))
        level.audio.played.single().assert("block.comparator.click", Vec3d(0.5, 64.5, 0.5), 0.55f, 0.3f)
        assertEquals(level.log, listOf("seed long false"))
        assertEquals(level.swung, Hands.MAIN)
    }

    fun `daylight detectors`() {
        val level = Level()
        level.place("daylight_detector", "inverted" to false)
        level.use(Directions.UP)
        assertEquals(level.swung, Hands.MAIN)
        assertEquals(level.session.world[at]!!.value("inverted"), "false")

        val adventure = Level()
        adventure.adventure()
        adventure.place("daylight_detector", "inverted" to false)
        assertEquals(adventure.use(Directions.UP).uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertNull(adventure.swung)
    }

    private fun Level.wire(north: String, east: String, south: String, west: String, power: Int = 0, position: BlockPosition = at) =
        place("redstone_wire", "north" to north, "east" to east, "south" to south, "west" to west, "power" to power, position = position)

    fun `wire dot becomes a cross`() {
        val level = Level()
        level.wire("none", "none", "none", "none", 5)
        level.use(Directions.UP)
        assertEquals(level.session.world[at], level.state("redstone_wire", "north" to "side", "east" to "side", "south" to "side", "west" to "side", "power" to 5))
        assertEquals(level.swung, Hands.MAIN)
        assertTrue(level.log.isEmpty())
    }

    fun `wire cross becomes a dot`() {
        val level = Level()
        level.experiments()
        level.wire("side", "side", "side", "side")
        level.use(Directions.UP)
        assertEquals(level.session.world[at], level.state("redstone_wire", "north" to "none", "east" to "none", "south" to "none", "west" to "none"))
        assertEquals(level.log.single(), "level int 48 -")
        assertEquals(level.swung, Hands.MAIN)
    }

    fun `wire dot with a wire to the north`() {
        val level = Level()
        level.wire("none", "none", "side", "none", position = BlockPosition(0, 64, -1))
        level.wire("none", "none", "none", "none")
        level.use(Directions.UP)
        val wire = level.session.world[at]!!
        assertEquals(listOf("north", "east", "south", "west").map { wire.value(it) }, listOf("side", "none", "side", "none"))
        assertEquals(level.swung, Hands.MAIN)
    }

    fun `wire line and full cross pass`() {
        val line = Level()
        val state = line.wire("side", "none", "side", "none")
        assertEquals(line.use(Directions.UP).uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertEquals(line.session.world[at], state)
        assertNull(line.session.predictions[at])

        val cross = Level()
        for (direction in listOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)) cross.wire("side", "side", "side", "side", position = at + direction)
        val full = cross.wire("side", "side", "side", "side")
        assertEquals(cross.use(Directions.UP).uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertEquals(cross.session.world[at], full)
        assertNull(cross.swung)

        val adventure = Level()
        adventure.adventure()
        val dot = adventure.wire("none", "none", "none", "none")
        adventure.use(Directions.UP)
        assertEquals(adventure.session.world[at], dot)
    }

    fun `copper bulbs and pressure plates pass`() {
        val bulb = Level()
        bulb.place("copper_bulb")
        assertEquals(bulb.use(Directions.UP).uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertNull(bulb.swung)

        val plate = Level()
        plate.place("stone_pressure_plate")
        plate.hold("dirt", 5)
        plate.use(Directions.UP)
        assertEquals(plate.session.world[above], plate.state("dirt"))
    }

    private fun bell(attachment: String, face: Directions, h: Double = 0.5): Boolean {
        val level = Level()
        level.place("bell", "attachment" to attachment, "facing" to "north")
        val hit = Vec3d(0.5 + face.vectord.x * 0.5, 64.0 + h, 0.5 + face.vectord.z * 0.5)
        val uses = level.use(face, hit).uses()
        assertTrue(level.audio.played.isEmpty())
        return (uses == listOf(Hands.MAIN to 1) && level.swung == Hands.MAIN).also { if (!it) assertEquals(uses, listOf(Hands.MAIN to 1, Hands.OFF to 2)) }
    }

    fun bells() {
        assertTrue(bell("floor", Directions.NORTH))
        assertTrue(!bell("floor", Directions.EAST))
        assertTrue(!bell("floor", Directions.NORTH, 0.8124))
        assertTrue(bell("floor", Directions.NORTH, 0.8123999834060669))
        assertTrue(bell("single_wall", Directions.EAST))
        assertTrue(!bell("single_wall", Directions.NORTH))
        assertTrue(!bell("ceiling", Directions.UP))
    }

    private val oreDust = listOf(Vec3d(0.5, 63.9375, 0.5), Vec3d(0.5, 65.0625, 0.5), Vec3d(0.5, 64.5, -0.0625), Vec3d(0.5, 64.5, 1.0625), Vec3d(-0.0625, 64.5, 0.5), Vec3d(1.0625, 64.5, 0.5))

    fun `redstone ore use`() {
        val level = Level()
        level.place("redstone_ore", "lit" to false)
        level.use(Directions.UP)
        assertEquals(level.log, List(12) { "level float" })
        assertEquals(level.dust.map { it.position }, oreDust)
        assertEquals(level.session.world[at]!!.value("lit"), "false")
        assertEquals(level.swung, Hands.MAIN)

        val stone = Level()
        stone.place("stone", position = BlockPosition(0, 63, 0))
        stone.place("redstone_ore", "lit" to false)
        stone.use(Directions.UP)
        assertEquals(stone.dust.map { it.position }, oreDust.drop(1))
        assertEquals(stone.log.size, 10)
    }

    fun `redstone ore dust neighbour test is the solid-render flag`() {
        val sides = listOf(BlockPosition(0, 63, 0), BlockPosition(0, 64, -1), BlockPosition(0, 64, 1), BlockPosition(-1, 64, 0), BlockPosition(1, 64, 0))
        fun use(above: String, vararg properties: Pair<String, Any>): Level {
            val level = Level()
            for (side in sides) level.place("stone", position = side)
            level.place(above, *properties, position = this.above)
            level.place("redstone_ore", "lit" to false)
            level.use(Directions.UP)
            return level
        }
        for (level in listOf(use("stone_slab", "type" to "bottom"), use("glass"))) {
            assertEquals(level.dust.map { it.position }, listOf(oreDust[1]))
            assertEquals(level.log.count { it == "level float" }, 2)
        }
        val double = use("stone_slab", "type" to "double")
        assertTrue(double.dust.isEmpty())
        val stone = use("stone")
        assertTrue(stone.dust.isEmpty())
        assertEquals(stone.log.count { it == "level float" }, 0)
    }

    fun `redstone ore with items`() {
        val dirt = Level()
        dirt.place("redstone_ore", "lit" to false)
        dirt.hold("dirt", 5)
        dirt.use(Directions.UP)
        assertEquals(dirt.dust.size, 6)
        assertEquals(dirt.session.world[above], dirt.state("dirt"))
        assertEquals(dirt.count(), 4)

        val pickaxe = Level()
        pickaxe.place("redstone_ore", "lit" to false)
        pickaxe.hold("diamond_pickaxe")
        assertEquals(pickaxe.use(Directions.UP).uses(), listOf(Hands.MAIN to 1))
        assertEquals(pickaxe.dust.size, 6)
        assertEquals(pickaxe.swung, Hands.MAIN)

        val candle = Level()
        candle.place("redstone_ore", "lit" to false)
        candle.place("candle", "candles" to 1, position = above)
        candle.hold("candle", 5)
        candle.use(Directions.UP)
        assertEquals(candle.dust.size, 6)
        assertEquals(candle.session.world[above]!!.value("candles"), "2")
        assertEquals(candle.count(), 4)
    }

    fun `redstone ore under a candle that the held candle can extend`() {
        val level = Level()
        level.place("redstone_ore", "lit" to false)
        level.place("candle", "candles" to 1, position = above)
        level.hold("candle", 5)
        level.use(Directions.UP)
        assertEquals(level.session.world[above]!!.value("candles"), "2")
        assertEquals(level.count(), 4)
    }

    fun `block items placing a block of another id`() {
        val ore = Level()
        ore.place("redstone_ore", "lit" to false)
        ore.hold("redstone", 5)
        val packets = ore.use(Directions.UP)
        assertEquals(packets.uses(), listOf(Hands.MAIN to 1))
        assertTrue(packets.none { it is UseItemC2SP })
        assertEquals(ore.dust.size, 6)
        assertEquals(ore.session.world[above]!!.block.identifier, minecraft("redstone_wire"))
        assertEquals(ore.count(), 4)
        assertEquals(ore.swung, Hands.MAIN)

        val seeds = Level()
        seeds.place("stone")
        seeds.hold("wheat_seeds", 5)
        val failed = seeds.use(Directions.UP)
        assertEquals(failed.uses(), listOf(Hands.MAIN to 1))
        assertTrue(failed.none { it is UseItemC2SP })
        assertNull(seeds.session.world[above])
        assertEquals(seeds.count(), 5)
    }

    fun `redstone ore attack`() {
        val level = Level()
        level.place("redstone_ore", "lit" to false)
        assertEquals(level.attack().actions(), listOf(action(PlayerActionC2SP.Actions.START_DIGGING, at, Directions.NORTH, 1)))
        assertEquals(level.dust.map { it.position }, oreDust)
        assertTrue(level.particles.spawns.drop(6).none { it.type == DUST })
        assertEquals(level.session.world[at]!!.value("lit"), "true")
        assertEquals(level.session.predictions[at]!!.sequence, 1)

        val creative = Level()
        creative.player.testGamemode(Gamemodes.CREATIVE)
        creative.player.abilities = Abilities(infiniteMaterials = true)
        creative.place("redstone_ore", "lit" to false)
        creative.attack()
        assertTrue(creative.dust.isEmpty())
        assertNull(creative.session.world[at])
    }

    fun `tnt with flint and steel`() {
        val level = Level()
        val tnt = level.place("tnt")
        level.hold("flint_and_steel", components = mapOf("damage" to 0, "max_damage" to 64))
        assertEquals(level.use(Directions.UP).uses(), listOf(Hands.MAIN to 1))
        assertEquals(level.swung, Hands.MAIN)
        assertEquals(level.session.world[at], tnt)
        assertNull(level.session.world[above])
        assertEquals(level.player.items.inventory[EquipmentSlots.MAIN_HAND]!!.components[minecraft("damage")], 0)
        assertTrue(level.audio.played.isEmpty())
    }

    fun droppers() {
        val level = Level()
        val dropper = level.place("dropper")
        assertEquals(level.use(Directions.UP).uses(), listOf(Hands.MAIN to 1))
        assertEquals(level.swung, Hands.MAIN)
        assertEquals(level.session.world[at], dropper)
    }

    fun lecterns() {
        val book = Level()
        book.place("lectern", "has_book" to false)
        book.hold("writable_book")
        assertEquals(book.use(Directions.UP).uses(), listOf(Hands.MAIN to 1))
        assertEquals(book.swung, Hands.MAIN)

        val dirt = Level()
        dirt.place("lectern", "has_book" to false)
        dirt.hold("dirt", 5)
        assertEquals(dirt.use(Directions.UP).uses(), listOf(Hands.MAIN to 1))
        assertNull(dirt.swung)
        assertNull(dirt.session.world[above])
        assertEquals(dirt.count(), 5)

        val empty = Level()
        empty.place("lectern", "has_book" to false)
        assertEquals(empty.use(Directions.UP).uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertNull(empty.swung)

        val full = Level()
        full.place("lectern", "has_book" to true)
        full.hold("dirt", 5)
        assertEquals(full.use(Directions.UP).uses(), listOf(Hands.MAIN to 1))
        assertEquals(full.swung, Hands.MAIN)
    }

    fun `jukebox disc in the off hand`() {
        val level = Level()
        level.place("jukebox", "has_record" to false)
        level.hold("music_disc_cat", slot = EquipmentSlots.OFF_HAND)
        assertEquals(level.use(Directions.UP).uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertEquals(level.swung, Hands.OFF)
        assertEquals(level.count(EquipmentSlots.OFF_HAND), 1)
    }

    fun `moving piston, tripwire and observer pass`() {
        for (name in listOf("moving_piston", "tripwire", "observer")) {
            val level = Level()
            val state = level.place(name)
            assertEquals(level.use(Directions.UP).uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2), name)
            assertNull(level.swung, name)
            assertEquals(level.session.world[at], state, name)
        }
    }

    fun `dirt is used on hooks, pistons and lamps`() {
        for ((name, properties) in listOf("tripwire_hook" to arrayOf<Pair<String, Any>>(), "piston" to arrayOf("facing" to "north"), "redstone_lamp" to arrayOf("lit" to false))) {
            val level = Level()
            val state = level.place(name, *properties)
            level.hold("dirt", 5)
            assertEquals(level.use(Directions.UP).uses(), listOf(Hands.MAIN to 1), name)
            assertEquals(level.session.world[at], state, name)
            assertEquals(level.session.world[above], level.state("dirt"), name)
            assertEquals(level.count(), 4, name)
        }
    }

    fun `sticky piston and target attack`() {
        for (name in listOf("sticky_piston", "target")) {
            val level = Level()
            val state = level.place(name)
            assertEquals(level.attack().actions(), listOf(action(PlayerActionC2SP.Actions.START_DIGGING, at, Directions.NORTH, 1)), name)
            assertEquals(level.session.world[at], state, name)
            assertTrue(level.dust.isEmpty())
        }
    }

    private companion object {
        val DUST = minecraft("dust")
        val HEADS = listOf("skeleton_skull", "wither_skeleton_skull", "player_head", "zombie_head", "creeper_head", "piglin_head", "dragon_head")
    }
}
