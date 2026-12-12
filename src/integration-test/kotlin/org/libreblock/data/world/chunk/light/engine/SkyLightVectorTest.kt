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

package org.libreblock.data.world.chunk.light.engine

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.BOTTOM_SLAB
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.GLASS
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.LEAVES
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.STONE
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.TOP_SLAB
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.WATER
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.data
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.drain
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.w
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.world
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Sky light test vectors of spec `light/engine` (sections 8 and 11). */
@Test(groups = ["light"])
class SkyLightVectorTest {
    private val OPEN = Int.MIN_VALUE

    private fun packet(vararg states: Pair<Int, BlockState>): Chunk {
        val world = world()
        val position = ChunkPosition(0, 0)
        world.chunks[position] = data(*states.map { Triple(3, it.first, 5) to it.second }.toTypedArray())
        return world.chunks[position]!!
    }

    private fun Chunk.assertSources(height: Int) {
        assertEquals(light.sources[3, 5], height)
        assertEquals(light.sources[4, 5], OPEN)
    }

    fun `glass from a packet is open`() = packet(64 to GLASS).assertSources(OPEN)
    fun `leaves from a packet`() = packet(64 to LEAVES).assertSources(65)
    fun `bottom slab on top of an empty section from a packet is open`() = packet(64 to BOTTOM_SLAB).assertSources(OPEN)
    fun `bottom slab inside a section from a packet`() = packet(65 to BOTTOM_SLAB).assertSources(65)
    fun `top slab from a packet`() = packet(64 to TOP_SLAB).assertSources(65)
    fun `stone at the bottom from a packet`() = packet(-64 to STONE).assertSources(-63)
    fun `empty packet`() = packet().assertSources(OPEN)

    private fun Chunk.change(y: Int, state: BlockState?) {
        this[InChunkPosition(3, y, 5)] = state
    }

    fun `bottom slab above stone keeps the height`() {
        val chunk = packet(64 to STONE)
        chunk.change(65, BOTTOM_SLAB)
        chunk.assertSources(65)
    }

    fun `stone replaced by a bottom slab`() {
        val chunk = packet(64 to STONE)
        chunk.change(64, BOTTOM_SLAB)
        chunk.assertSources(64)
    }

    fun `bottom slab at the bottom of an open column`() {
        val chunk = packet()
        chunk.change(-64, BOTTOM_SLAB)
        chunk.assertSources(-64)
    }

    fun `placing stone`() {
        val world = w()
        world[8, 10, 8] = STONE
        assertEquals(world.chunks[ChunkPosition(0, 0)]!!.light.sources[8, 8], 11)
        world.light.run()
        assertEquals(world.light.sky(8, 10, 8), 0)
        assertEquals(world.light.sky(8, 9, 8), 14)
        assertEquals(world.light.sky(8, 1, 8), 14)
        assertEquals(world.light.sky(8, 11, 8), 15)
    }

    fun `placing stone clears the column below at once`() {
        val world = w()
        world[8, 10, 8] = STONE
        world.light.sky.runChecks()
        for (y in 1..10) assertEquals(world.light.sky.level(8, y, 8), 0, "y $y")
        assertEquals(world.light.sky.level(8, 0, 8), 0)
        assertEquals(world.light.sky.level(8, 11, 8), 15)
        val darkening = world.light.sky.darkening.drain()
        assertEquals(darkening.map { it.y }, (10 downTo 1).toList() + 10)
        assertEquals(darkening.first().directions, LightQueue.ALL)
        assertEquals(darkening[1].directions, LightQueue.ALL and LightQueue.UP.inv())
    }

    fun `breaking stone`() {
        val world = w()
        world[8, 10, 8] = STONE
        world.light.run()
        world[8, 10, 8] = null
        assertEquals(world.chunks[ChunkPosition(0, 0)]!!.light.sources[8, 8], 1)
        world.light.sky.runChecks()
        for (y in 1..10) assertEquals(world.light.sky.level(8, y, 8), 15, "y $y")
        assertEquals(world.light.sky.brightening.drain().map { it.y }, listOf(1, 10))
        assertEquals(world.light.sky.darkening.drain().map { it.y }, listOf(10))
    }

    fun `breaking stone restores the column`() {
        val world = w()
        world[8, 10, 8] = STONE
        world.light.run()
        world[8, 10, 8] = null
        world.light.run()
        for (y in 1..31) assertEquals(world.light.sky(8, y, 8), 15, "y $y")
    }

    fun `placing a bottom slab`() {
        val world = w()
        world[8, 5, 8] = BOTTOM_SLAB
        assertEquals(world.chunks[ChunkPosition(0, 0)]!!.light.sources[8, 8], 5)
        world.light.run()
        assertEquals(world.light.sky(8, 5, 8), 15)
        assertEquals(world.light.sky(8, 4, 8), 14)
    }

    fun `placing a top slab`() {
        val world = w()
        world[8, 5, 8] = TOP_SLAB
        assertEquals(world.chunks[ChunkPosition(0, 0)]!!.light.sources[8, 8], 6)
        world.light.run()
        assertEquals(world.light.sky(8, 5, 8), 14)
        assertEquals(world.light.sky(8, 4, 8), 14)
    }

    fun `placing water`() {
        val world = w()
        world[8, 5, 8] = WATER
        assertEquals(world.chunks[ChunkPosition(0, 0)]!!.light.sources[8, 8], 6)
        world.light.run()
        assertEquals(world.light.sky(8, 5, 8), 14)
    }
}
