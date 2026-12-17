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

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.ComparatorBlockEntity
import org.libreblock.data.entities.block.test.TestBlockBlockEntity
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionSpecUtil
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** block/signals-pushable test vectors, Part A. */
@Test(groups = ["block"])
class BlockSignalsTest {
    private val registries: Registries get() = CreativeTestUtil.vanilla

    private class Level(override val registries: Registries) : BlockPlacement.Level {
        val blocks = HashMap<BlockPosition, BlockState>()
        val outputs = HashMap<BlockPosition, Int>()
        val songs = HashSet<BlockPosition>()
        val powered = HashSet<BlockPosition>()
        val lids = HashMap<BlockPosition, Double>()
        override val tags: TagManager? get() = null
        override val maxY get() = 319
        override fun get(position: BlockPosition) = blocks[position]
        override fun rawLight(position: BlockPosition) = 15
        override fun comparatorOutput(position: BlockPosition) = outputs[position] ?: 0
        override fun songSet(position: BlockPosition) = position in songs
        override fun testPowered(position: BlockPosition) = position in powered
        override fun shapeContext(position: BlockPosition) = ShapeContext(lid = lids[position] ?: 0.0)
    }

    private fun s(name: String, vararg properties: Pair<String, String>): BlockState {
        var state = registries.block[minecraft(name)]!!.states.default
        for ((key, value) in properties) {
            val property = state.properties.keys.first { it.name == key }
            state = state.withProperties(property to (state.block.states as PropertyStateManager).value(property, value)!!)
        }
        return state
    }

    private fun level(vararg blocks: Pair<BlockPosition, BlockState>) = Level(registries).also { it.blocks += blocks }

    private fun Level.sig(side: Directions = Directions.EAST) = with(BlockSignals) { signal(Q, side) }
    private fun Level.has() = with(BlockSignals) { hasSignal(Q) }
    private fun Level.best() = with(BlockSignals) { bestSignal(Q) }
    private fun Level.own() = with(BlockSignals) { ownSignal(Q) }
    private fun Level.input(diodes: Boolean) = with(BlockSignals) { sideInput(E, Directions.WEST, diodes) }

    private val stone get() = s("stone")
    private val torch get() = s("redstone_torch", "lit" to "true")
    private fun wire(power: Int, sides: String) = s("redstone_wire", "power" to power.toString(), "north" to sides, "east" to sides, "south" to sides, "west" to sides)
    private fun lever(face: String, facing: String = "north") = s("lever", "powered" to "true", "face" to face, "facing" to facing)

    fun `redstone block and torches`() {
        val block = level(E to s("redstone_block"))
        assertEquals(block.sig(), 15)
        assertEquals(block.has(), true)
        assertEquals(block.best(), 15)
        assertEquals(level(B to torch).sig(Directions.DOWN), 15)
        val above = level(A to torch)
        assertEquals(above.sig(Directions.UP), 0)
        assertEquals(above.has(), false)
        assertEquals(level(E to s("redstone_torch", "lit" to "false")).sig(), 0)
        assertEquals(level(E to s("redstone_wall_torch", "lit" to "true", "facing" to "east")).sig(), 0)
        assertEquals(level(E to s("redstone_wall_torch", "lit" to "true", "facing" to "west")).sig(), 15)
    }

    fun conductors() {
        assertEquals(level(E to stone, E + Directions.DOWN to torch).sig(), 15)
        assertEquals(level(E to stone, E2 to torch).sig(), 0)
        assertEquals(level(E to stone, EA to torch).sig(), 0)
        assertEquals(level(E to s("glass"), E + Directions.DOWN to torch).sig(), 0)
        assertEquals(level(E2 to s("redstone_block"), E to stone).sig(), 0)
        assertEquals(level(E to s("target", "power" to "0"), E + Directions.DOWN to torch).sig(), 15)
    }

    fun `an opening shulker box is no conductor`() {
        assertEquals(level(E to s("shulker_box"), E + Directions.DOWN to torch).sig(), 15)
        assertEquals(level(E to s("shulker_box"), E + Directions.DOWN to torch).also { it.lids[E] = 0.1 }.sig(), 0)
    }

    fun `levers and diodes`() {
        assertEquals(level(E to stone, EA to lever("floor")).sig(), 15)
        assertEquals(level(E to stone, E2 to lever("wall", "east")).sig(), 15)
        assertEquals(level(E to stone, E2 to lever("wall", "west")).sig(), 0)
        for (face in listOf("floor", "wall", "ceiling")) assertEquals(level(E to lever(face)).sig(), 15)
        assertEquals(level(E to s("stone_button", "powered" to "true", "face" to "ceiling")).sig(), 15)
        assertEquals(level(E to stone, E + Directions.DOWN to s("stone_button", "powered" to "true", "face" to "ceiling")).sig(), 15)
        assertEquals(level(E to s("repeater", "powered" to "true", "facing" to "east")).sig(), 15)
        for (facing in listOf("west", "north", "south")) assertEquals(level(E to s("repeater", "powered" to "true", "facing" to facing)).sig(), 0)
        assertEquals(level(E to stone, E2 to s("repeater", "powered" to "true", "facing" to "east")).sig(), 15)
        assertEquals(level(A to s("observer", "powered" to "true", "facing" to "up")).sig(Directions.UP), 15)
        assertEquals(level(A to s("observer", "powered" to "true", "facing" to "down")).sig(Directions.UP), 0)
    }

    fun comparator() {
        val level = level(E to s("comparator", "powered" to "true", "facing" to "east"))
        assertEquals(level.sig(), 0)
        assertEquals(level.has(), false)
        for ((output, best) in listOf(7 to 7, 20 to 15, -3 to 0)) {
            level.outputs[E] = output
            assertEquals(level.sig(), output)
            assertEquals(level.best(), best)
            assertEquals(level.has(), output > 0)
        }
        level.blocks[E] = s("comparator", "powered" to "false", "facing" to "east")
        assertEquals(level.sig(), 0)
    }

    fun `redstone wire`() {
        val below = E + Directions.DOWN
        assertEquals(level(E to wire(9, "side"), below to stone).sig(), 9)
        assertEquals(level(E to wire(9, "none"), below to stone).sig(), 0)
        assertEquals(level(E to wire(9, "side"), below to stone, E + Directions.SOUTH to wire(0, "side"), below + Directions.SOUTH to stone).sig(), 0)
        assertEquals(level(A to wire(9, "side")).sig(Directions.UP), 9)
        assertEquals(level(A to wire(9, "none")).sig(Directions.UP), 9)
        assertEquals(level(B to wire(9, "side")).sig(Directions.DOWN), 0)
        assertEquals(level(E to stone, EA to wire(5, "side")).sig(), 5)
        assertEquals(level(E to stone, E2 to wire(5, "side"), E2 + Directions.DOWN to stone).sig(), 5)
        assertEquals(level(E to wire(0, "side"), below to stone).sig(), 0)
    }

    /** A server-sent wire whose stored sides disagree with the level outputs by the level (Edge cases). */
    fun `wire output follows the recomputed sides`() {
        val north = E + Directions.NORTH
        val stored = s("redstone_wire", "power" to "9", "west" to "side")
        assertEquals(level(E to stored, north to wire(0, "side")).sig(), 0)
        assertEquals(level(north to stored, E to wire(0, "side")).let { with(BlockSignals) { it.output(north, Directions.NORTH, false) } }, 9)
    }

    fun `plates, rails, hooks and rods`() {
        assertEquals(level(E to stone, EA to s("stone_pressure_plate", "powered" to "true")).sig(), 15)
        assertEquals(level(E to s("light_weighted_pressure_plate", "power" to "3")).sig(), 3)
        assertEquals(level(E to stone, E2 to s("tripwire_hook", "powered" to "true", "facing" to "east")).sig(), 15)
        assertEquals(level(E to stone, E2 to s("tripwire_hook", "powered" to "true", "facing" to "west")).sig(), 0)
        assertEquals(level(E to stone, EA to s("lightning_rod", "powered" to "true", "facing" to "up")).sig(), 15)
        assertEquals(level(E to stone, EA to s("waxed_oxidized_lightning_rod", "powered" to "true", "facing" to "down")).sig(), 0)
        assertEquals(level(E to stone, EA to s("detector_rail", "powered" to "true")).sig(), 15)
        assertEquals(level(E to stone, EA to s("lectern", "powered" to "true")).sig(), 15)
        assertEquals(level(E to s("lectern", "powered" to "true")).sig(), 15)
    }

    fun `sensors, chest, target, jukebox and test block`() {
        assertEquals(level(E to s("calibrated_sculk_sensor", "power" to "4", "facing" to "east")).sig(), 0)
        assertEquals(level(E to s("calibrated_sculk_sensor", "power" to "4", "facing" to "north")).sig(), 4)
        assertEquals(level(E to stone, EA to s("sculk_sensor", "power" to "4")).sig(), 4)
        assertEquals(level(E to stone, EA to s("calibrated_sculk_sensor", "power" to "4")).sig(), 4)
        assertEquals(level(E to s("trapped_chest")).sig(), 0)
        assertEquals(level(E to s("target", "power" to "6")).sig(), 6)
        assertEquals(level(E to s("daylight_detector", "power" to "11")).sig(), 11)
        assertEquals(level(E to stone, EA to s("daylight_detector", "power" to "11")).sig(), 0)
        val jukebox = level(E to s("jukebox", "has_record" to "true"))
        assertEquals(jukebox.sig(), 0)
        jukebox.songs += E
        assertEquals(jukebox.sig(), 15)
        val start = level(E to s("test_block", "mode" to "start"))
        assertEquals(start.sig(), 0)
        start.powered += E
        assertEquals(start.sig(), 15)
        start.blocks[E] = s("test_block", "mode" to "log")
        assertEquals(start.sig(), 0)
    }

    fun `best and own-or-neighbour signal`() {
        assertEquals(level(W to s("light_weighted_pressure_plate", "power" to "3"), E to s("target", "power" to "6")).best(), 6)
        assertEquals(level(Q to s("target", "power" to "8"), E to s("target", "power" to "6")).own(), 8)
        assertEquals(level(Q to s("target", "power" to "2"), E to s("target", "power" to "6")).own(), 6)
        assertEquals(level(Q to wire(7, "none")).own(), 7)
        val test = level(Q to s("test_block", "mode" to "start"))
        test.powered += Q
        assertEquals(test.own(), 0)
    }

    fun `side input`() {
        assertEquals(level(E to s("repeater", "powered" to "true", "facing" to "east")).input(true), 15)
        assertEquals(level(E to s("repeater", "powered" to "true", "facing" to "north")).input(true), 0)
        val block = level(E to s("redstone_block"))
        assertEquals(block.input(true), 0)
        assertEquals(block.input(false), 15)
        assertEquals(level(E to wire(4, "none")).input(false), 4)
        assertEquals(level(E to wire(4, "none")).input(true), 0)
        assertEquals(level(E to lever("floor")).input(false), 0)
        assertEquals(level(E to lever("wall", "east")).input(false), 15)
        assertEquals(level(E to stone).input(false), 0)
    }

    /** A direct input stops at the first neighbour that reaches 15 (statement 5). */
    fun `direct input scan`() {
        val level = level(E to stone, E2 to s("comparator", "powered" to "true", "facing" to "east"), EA to lever("floor"))
        level.outputs[E2] = 20
        assertEquals(with(BlockSignals) { level.directInput(E) }, 15)
        level.blocks -= EA
        assertEquals(with(BlockSignals) { level.directInput(E) }, 20)
        assertEquals(level.sig(), 20)
    }

    /** Statements 12 to 15 against the block entities of the client level. */
    fun `client level block entities`() {
        val world = InteractionSpecUtil.create().session.apply { registries.parent = this@BlockSignalsTest.registries }.world
        val level = BlockPlacement.WorldLevel(world)
        world[E] = s("comparator", "powered" to "true", "facing" to "east")
        assertEquals(with(BlockSignals) { level.signal(Q, Directions.EAST) }, 0)
        (world.getBlockEntity(E) as ComparatorBlockEntity).outputSignal = 7
        assertEquals(with(BlockSignals) { level.signal(Q, Directions.EAST) }, 7)
        assertEquals(with(BlockSignals) { level.sideInput(E, Directions.WEST, true) }, 7)

        world[A] = s("test_block", "mode" to "start")
        assertEquals(with(BlockSignals) { level.signal(Q, Directions.UP) }, 0)
        (world.getBlockEntity(A) as TestBlockBlockEntity).powered = true
        assertEquals(with(BlockSignals) { level.signal(Q, Directions.UP) }, 15)

        world[W] = s("jukebox", "has_record" to "true")
        assertEquals(with(BlockSignals) { level.signal(Q, Directions.WEST) }, 0)
        world[B] = s("trapped_chest")
        assertEquals(with(BlockSignals) { level.signal(Q, Directions.DOWN) }, 0)
        assertEquals(with(BlockSignals) { level.bestSignal(Q) }, 15)
    }

    private companion object {
        val Q = BlockPosition(0, 64, 0)
        val B = BlockPosition(0, 63, 0)
        val A = BlockPosition(0, 65, 0)
        val W = BlockPosition(-1, 64, 0)
        val E = BlockPosition(1, 64, 0)
        val E2 = BlockPosition(2, 64, 0)
        val EA = BlockPosition(1, 65, 0)
    }
}
