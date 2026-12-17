/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.blocks.signals

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.ComparatorBlockEntity
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.container.LecternBlockEntity
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.signals.AnalogOutputs.analog
import org.libreblock.data.registries.blocks.signals.ComparatorSignals.input
import org.libreblock.data.registries.blocks.signals.ComparatorSignals.side
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.input.interaction.use.UseHandler
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.annotations.Test
import java.util.*

/** other/gaps-5 test vectors, Part 1. */
@Test(groups = ["block"])
class ComparatorSignalsTest {
    private val registries: Registries get() = CreativeTestUtil.vanilla

    private class Setup(val session: PlaySession, val audio: LevelEventTestUtil.Audio) {
        val level = ComparatorSignals.WorldLevel(session.world)
        val stored get() = (session.world.getBlockEntity(P) as ComparatorBlockEntity).outputSignal

        fun use(): UseHandler.Results {
            val target = BlockTarget(P.center, 1.0, Directions.UP, session.world[P]!!, null, P)
            return session.camera.interactions.use.useOn(target, Hands.MAIN)
        }
    }

    private fun setup(): Setup {
        val session = createSession(1)
        session.registries.parent = registries
        val audio = LevelEventTestUtil.setup(session).second
        createPlayer(session).forceTeleport(Vec3d(0.5, 64.0, 2.5))
        session.camera.interactions.init()
        return Setup(session, audio)
    }

    private fun s(name: String, vararg properties: Pair<String, String>): BlockState {
        var state = registries.block[minecraft(name)]!!.states.default
        for ((key, value) in properties) {
            val property = state.properties.keys.first { it.name == key }
            state = state.withProperties(property to (state.block.states as PropertyStateManager).value(property, value)!!)
        }
        return state
    }

    private fun comparator(mode: String = "compare", powered: Boolean = false) = s("comparator", "facing" to "north", "mode" to mode, "powered" to powered.toString())
    private fun PlaySession.value(name: String): String {
        val state = world[P]!!
        val (property, value) = state.properties.entries.first { it.key.name == name }
        return (state.block.states as PropertyStateManager).name(property, value)
    }
    private fun stack(name: String, count: Int = 1, components: Map<String, Any?> = emptyMap()) = ItemStack(registries.item[minecraft(name)]!!, count, components = ItemComponents(components.mapKeys { minecraft(it.key) }))

    private fun Setup.pot(count: Int) {
        session.world[N] = s("decorated_pot")
        (session.world.getBlockEntity(N) as DecoratedPotBlockEntity).item = stack("stone", count)
    }

    private fun Setup.frame(rotation: Int, facing: Directions = Directions.NORTH, position: Vec3d = M.center - facing.vectord * 0.46875): ItemFrame {
        val frame: ItemFrame = registries.entityType[ItemFrame]!!.build(session, position, EntityRotation.EMPTY, EntityData(session), UUID.randomUUID())!!.unsafeCast()
        frame.init()
        session.world.entities.add(null, null, frame)
        frame.facing = facing
        frame.set("ITEM_FRAME_ITEM", stack("stick"))
        frame.set("ITEM_FRAME_ROTATION", rotation)
        frame.forceTeleport(position)
        return frame
    }

    private fun Entity.set(name: String, value: Any?) {
        var registries: Registries? = session.registries
        while (registries != null) {
            registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.let { return data.set(it.value, value) }
            registries = registries.parent
        }
        throw NoSuchElementException(name)
    }

    private fun Setup.input() = with(level) { input(P, session.world[P]!!) }
    private fun Setup.side() = with(level) { side(P, session.world[P]!!) }

    fun `use reads the pot and powers the comparator`() {
        val setup = setup()
        val session = setup.session
        session.world[P] = comparator()
        setup.pot(32)
        assertEquals(setup.input(), 8)
        assertEquals(setup.side(), 0)
        assertEquals(setup.use(), UseHandler.Results.SUCCESS)
        assertEquals(session.value("mode"), "subtract")
        assertEquals(session.value("powered"), "true")
        assertEquals(setup.stored, 8)
        val click = setup.audio.played.single()
        assertEquals(click.sound, minecraft("block.comparator.click"))
        assertEquals(click.position, P.center)
        assertEquals(click.category, org.libreblock.data.SoundCategories.BLOCK)
        assertEquals(click.volume, 0.3f)
        assertEquals(click.pitch, 0.55f)
        assertEquals(click.delay, 0)
        assertNotNull(click.seed)

        assertEquals(setup.use(), UseHandler.Results.SUCCESS)
        assertEquals(session.value("mode"), "compare")
        assertEquals(session.value("powered"), "true")
        assertEquals(setup.stored, 8)
        assertEquals(setup.audio.played.last().pitch, 0.5f)
    }

    fun `a stronger side input switches the comparator off`() {
        val setup = setup()
        val session = setup.session
        session.world[P] = comparator("subtract", powered = true)
        (session.world.getBlockEntity(P) as ComparatorBlockEntity).outputSignal = 8
        setup.pot(32)
        session.world[P + Directions.EAST] = s("redstone_block")
        assertEquals(setup.side(), 15)
        assertEquals(setup.use(), UseHandler.Results.SUCCESS)
        assertEquals(session.value("mode"), "compare")
        assertEquals(setup.stored, 0)
        assertEquals(session.value("powered"), "false")
    }

    fun `an unchanged output in subtract direction keeps a stale powered`() {
        val setup = setup()
        val session = setup.session
        session.world[P] = comparator(powered = true)
        assertEquals(setup.use(), UseHandler.Results.SUCCESS)
        assertEquals(session.value("mode"), "subtract")
        assertEquals(setup.stored, 0)
        assertEquals(session.value("powered"), "true")
    }

    fun `adventure passes without a change`() {
        val setup = setup()
        val session = setup.session
        session.player.testGamemode(Gamemodes.ADVENTURE)
        session.world[P] = comparator()
        setup.pot(32)
        assertEquals(setup.use(), UseHandler.Results.PASS)
        assertEquals(session.world[P], comparator())
        assertEquals(setup.stored, 0)
        assertEquals(setup.audio.played.size, 0)
    }

    fun `the off hand does not use the comparator`() {
        val setup = setup()
        val session = setup.session
        session.world[P] = comparator()
        val target = BlockTarget(P.center, 1.0, Directions.UP, session.world[P]!!, null, P)
        assertEquals(session.camera.interactions.use.useOn(target, Hands.OFF), UseHandler.Results.PASS)
        assertEquals(session.world[P], comparator())
    }

    fun `a rollback keeps the stored output`() {
        val setup = setup()
        val session = setup.session
        session.world[P] = comparator()
        setup.pot(32)
        setup.use()
        session.predictions.acknowledge(Int.MAX_VALUE)
        assertEquals(session.world[P], comparator())
        assertEquals(setup.stored, 8)
    }

    fun `redstone experiments draw one orientation`() {
        val setup = setup()
        val session = setup.session
        var draws = 0
        val level = object : ComparatorSignals.WorldLevel(session.world) {
            override val experiments get() = true
            override fun random(bound: Int): Int {
                assertEquals(bound, 48)
                draws++
                return 0
            }
        }
        session.world[P] = comparator("subtract")
        with(ComparatorSignals) { level.refresh(P, session.world[P]!!) }
        assertEquals(draws, 0)
        session.world[P] = comparator()
        with(ComparatorSignals) { level.refresh(P, session.world[P]!!) }
        assertEquals(draws, 1)
    }

    fun `frame behind a conductor`() {
        val setup = setup()
        val session = setup.session
        session.world[P] = comparator()
        session.world[N] = s("stone")
        assertEquals(setup.input(), 0)
        val frame = setup.frame(3)
        assertEquals(setup.input(), 4)
        frame.set("ITEM_FRAME_ROTATION", -3)
        assertEquals(setup.input(), -2)
        assertEquals(ComparatorSignals.output(-2, 0, false), 0)
        assertEquals(ComparatorSignals.on(-2, 0, false), false)
        frame.set("ITEM_FRAME_ITEM", null)
        assertEquals(setup.input(), 0)
        frame.set("ITEM_FRAME_ITEM", stack("stick"))
        setup.frame(5, Directions.EAST)
        assertEquals(setup.input(), -2)
        setup.frame(5)
        assertEquals(setup.input(), 0)
    }

    fun `frame level`() {
        assertEquals(ComparatorSignals.frame(0, true), 0)
        assertEquals(ComparatorSignals.frame(0, false), 1)
        assertEquals(ComparatorSignals.frame(7, false), 8)
        assertEquals(ComparatorSignals.frame(11, false), 4)
        assertEquals(ComparatorSignals.frame(-3, false), -2)
    }

    fun `a powered conductor hides the frame`() {
        val setup = setup()
        val session = setup.session
        session.world[P] = comparator()
        session.world[N] = s("stone")
        session.world[N + Directions.UP] = s("lever", "face" to "floor", "powered" to "true")
        setup.frame(3)
        assertEquals(setup.input(), 15)
    }

    fun `an analog output replaces a stronger signal`() {
        val setup = setup()
        val session = setup.session
        session.world[P] = comparator()
        session.world[N] = s("command_block")
        session.world[N + Directions.UP] = s("lever", "face" to "floor", "powered" to "true")
        assertEquals(with(BlockSignals) { setup.level.signal(P, Directions.NORTH) }, 15)
        assertEquals(setup.input(), 0)
        session.world[N] = s("cake", "bites" to "2")
        assertEquals(setup.input(), 10)
    }

    fun `wire in front and the analog output behind a conductor`() {
        val setup = setup()
        val session = setup.session
        session.world[P] = comparator()
        session.world[N] = s("redstone_wire", "power" to "6")
        assertEquals(setup.input(), 6)
        session.world[N] = s("stone")
        session.world[M] = s("composter", "level" to "5")
        assertEquals(setup.input(), 5)
        setup.frame(7)
        assertEquals(setup.input(), 8)
        session.world[N] = s("glass")
        assertEquals(setup.input(), 0)
    }

    fun `output and on`() {
        assertEquals(ComparatorSignals.output(8, 0, true), 8)
        assertEquals(ComparatorSignals.output(8, 3, true), 5)
        assertEquals(ComparatorSignals.output(8, 3, false), 8)
        assertEquals(ComparatorSignals.output(8, 15, false), 0)
        assertEquals(ComparatorSignals.output(0, 0, false), 0)
        assertEquals(ComparatorSignals.output(20, 3, true), 17)
        assertEquals(ComparatorSignals.on(0, 0, false), false)
        assertEquals(ComparatorSignals.on(8, 3, true), true)
        assertEquals(ComparatorSignals.on(8, 8, false), true)
        assertEquals(ComparatorSignals.on(8, 8, true), false)
        assertEquals(ComparatorSignals.on(8, 15, false), false)
    }

    fun fill() {
        assertEquals(1.0f / 64.0f / 27.0f, 0.0005787f, 1.0E-7f)
        assertEquals(AnalogOutputs.fill(27, listOf(1 to 64)), 1)
        assertEquals(AnalogOutputs.fill(27, List(9) { 64 to 64 }), 5)
        assertEquals(AnalogOutputs.fill(5, listOf(64 to 64)), 3)
        assertEquals(AnalogOutputs.fill(1, listOf(5 to 64)), 2)
        assertEquals(AnalogOutputs.fill(1, listOf(1 to 1)), 15)
        assertEquals(AnalogOutputs.fill(1, emptyList()), 0)
        assertEquals(AnalogOutputs.fill(1, listOf(99 to 200)), 15)
        assertEquals(AnalogOutputs.fill(null), 0)
        assertEquals(AnalogOutputs.fill(listOf(stack("stone", 32))), 8)
        assertEquals(AnalogOutputs.fill(listOf(stack("iron_sword"))), 15)
    }

    fun lectern() {
        val setup = setup()
        val session = setup.session
        session.world[N] = s("lectern", "has_book" to "true")
        val level = setup.level
        assertEquals(with(level) { analog(N, session.world[N]!!) }, 14)
        val entity = session.world.getBlockEntity(N) as LecternBlockEntity
        entity.book = stack("writable_book", components = mapOf("writable_book_content" to mapOf("pages" to List(10) { "page" })))
        entity.page = 3
        assertEquals(entity.pages, 10)
        assertEquals(with(level) { analog(N, session.world[N]!!) }, 5)
        session.world[N] = s("lectern", "has_book" to "false")
        assertEquals(with(level) { analog(N, session.world[N]!!) }, 0)
        assertEquals(AnalogOutputs.lectern(3, 10, true), 5)
        assertEquals(AnalogOutputs.lectern(0, 0, false), 14)
        assertEquals(AnalogOutputs.lectern(0, 1, true), 15)
    }

    fun `block state levels`() {
        val level = setup().level
        fun level(state: BlockState) = with(level) { analog(N, state) }
        assertEquals(level(s("respawn_anchor", "charges" to "2")), 7)
        assertEquals((0..4).map { AnalogOutputs.anchor(it) }, listOf(0, 3, 7, 11, 15))
        assertEquals((0..6).map { AnalogOutputs.cake(it) }, listOf(14, 12, 10, 8, 6, 4, 2))
        assertEquals(level(s("candle_cake")), 14)
        assertEquals(level(s("red_candle_cake")), 14)
        assertEquals(level(s("composter", "level" to "8")), 8)
        assertEquals(level(s("cauldron")), 0)
        assertEquals(level(s("water_cauldron", "level" to "2")), 2)
        assertEquals(level(s("powder_snow_cauldron", "level" to "3")), 3)
        assertEquals(level(s("lava_cauldron")), 3)
        assertEquals(level(s("end_portal_frame", "eye" to "true")), 15)
        assertEquals(level(s("end_portal_frame")), 0)
        assertEquals(level(s("bee_nest", "honey_level" to "4")), 4)
        assertEquals(level(s("waxed_exposed_copper_bulb", "lit" to "true")), 15)
        assertEquals(level(s("copper_bulb")), 0)
        assertEquals(listOf("standing", "sitting", "running", "star").map { level(s("oxidized_copper_golem_statue", "copper_golem_pose" to it)) }, listOf(1, 2, 3, 4))
        assertEquals(level(s("detector_rail", "powered" to "true")), 0)
        assertEquals(level(s("chiseled_bookshelf")), 0)
        assertEquals(level(s("oak_shelf")), 0)
        assertEquals(level(s("creaking_heart")), 0)
        assertEquals(level(s("sculk_sensor", "sculk_sensor_phase" to "active")), 0)
        assertEquals(level(s("crafter")), 0)
        assertEquals(level(s("jukebox")), 0)
        assertNull(level(s("ender_chest")))
        assertNull(level(s("stone")))
        assertNull(level(s("redstone_block")))
    }

    fun chests() {
        val setup = setup()
        val session = setup.session
        val level = setup.level
        val right = N + Directions.EAST
        fun fill(position: BlockPosition, slot: Int, count: Int) {
            (session.world.getBlockEntity(position) as org.libreblock.data.entities.block.container.ContainerBlockEntity).items[slot] = stack("stone", count)
        }
        fun level(position: BlockPosition = N) = with(level) { analog(position, session.world[position]!!) }
        session.world[N] = s("chest", "facing" to "north")
        assertEquals(level(), 0)
        for (slot in 0 until 9) fill(N, slot, 64)
        assertEquals(level(), 5)
        session.world[N + Directions.UP] = s("stone")
        assertEquals(level(), 0)
        session.world[N + Directions.UP] = s("glass")
        assertEquals(level(), 5)
        session.world[N + Directions.UP] = s("shulker_box")
        assertEquals(level(), 0)
        (session.world.getBlockEntity(N + Directions.UP) as ShulkerBoxBlockEntity).apply { setBlockActionData(1, 1); tick() }
        assertEquals(level(), 5)
        session.world[N + Directions.UP] = null

        session.world[N] = s("chest", "facing" to "north", "type" to "left")
        for (slot in 0 until 9) fill(N, slot, 64)
        assertEquals(level(), 5)
        session.world[right] = s("chest", "facing" to "north", "type" to "right")
        assertEquals(level(), 3)
        assertEquals(level(right), 3)
        session.world[right + Directions.UP] = s("stone")
        assertEquals(level(), 0)
        session.world[right + Directions.UP] = null
        session.world[right] = s("trapped_chest", "facing" to "north", "type" to "right")
        assertEquals(level(), 5)
        session.world[right] = s("chest", "facing" to "south", "type" to "right")
        assertEquals(level(), 5)

        session.world[N] = s("copper_chest", "facing" to "north", "type" to "left")
        for (slot in 0 until 9) fill(N, slot, 64)
        session.world[right] = s("exposed_copper_chest", "facing" to "north", "type" to "right")
        assertEquals(level(), 5)
        session.world[right] = s("copper_chest", "facing" to "north", "type" to "right")
        assertEquals(level(), 3)
    }

    private companion object {
        val P = BlockPosition(0, 64, 0)
        val N = P + Directions.NORTH
        val M = N + Directions.NORTH
    }
}
