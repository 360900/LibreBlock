/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.chunk.light.LightTaskQueue
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.DIMENSION
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.GLOWSTONE
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.STONE
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.data
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.state
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.world
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.column
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.key
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.sections.SectionMeshManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Sky light before a chunk's light data arrives, other/gaps-11 Part 3. */
@Test(groups = ["light"])
class LightBeforeDataTest {

    private fun none() = LightData(BitSet(), BitSet(), BitSet(), BitSet(), emptyList(), emptyList())

    private fun bit(sy: Int) = sy - DIMENSION.minSection + 1

    private fun stone(vararg sections: Int) = data(*sections.map { Triple(4, it * 16, 4) to STONE }.toTypedArray())

    private fun SkyLightStorage.column(sx: Int, sz: Int) = layers.keys.filter { LightStorage.x(it) == sx && LightStorage.z(it) == sz && stored(it) }.map { LightStorage.y(it) }.sorted()

    private fun LightStorage.zero(sx: Int, sy: Int, sz: Int) = layers[key(sx, sy, sz)]!!.let { it.byteless && it.value == 0 }

    /** Chunk (0, 0) lit with [lit] non-empty, chunk (1, 0) loaded with [other] non-empty and its task not run. */
    private fun neighbour(lit: IntArray, other: ChunkData = stone(0)): World {
        val world = world()
        world.chunks[ChunkPosition(0, 0)] = stone(*lit)
        world.chunks[ChunkPosition(1, 0)] = other
        world.lightTasks.chunk(ChunkPosition(0, 0), none())
        world.lightTasks.frame()
        return world
    }

    fun `a lit neighbour stores byte-less 0 sky in an unlit column`() {
        val world = neighbour((-4..4).toList().toIntArray())
        val sky = world.light.sky
        assertEquals(sky.column(1, 0), (-5..5).toList())
        for (sy in -5..5) assertTrue(sky.zero(1, sy, 0), "section $sy")
        assertEquals(sky.tops[column(1, 0)], 6)
        assertFalse(world.light.isLit(1, 0))
    }

    fun `queries in the unlit column`() {
        val world = neighbour((-4..4).toList().toIntArray())
        assertEquals(world.light.sky(20, 95, 8), 0)
        assertEquals(world.light.sky(20, 96, 8), 15)
        assertEquals(world.light.sky(20, -100, 8), 0)
        for (y in intArrayOf(95, 96, -100)) assertEquals(world.light.block(20, y, 8), 0)
    }

    fun `glowstone in the window gives no light and is not re-checked`() {
        val world = neighbour((-4..4).toList().toIntArray())
        world[20, 70, 8] = GLOWSTONE
        world.light.run()
        assertEquals(world.light.block(20, 70, 8), 0)
        assertEquals(world.light.sky(20, 70, 8), 0)

        val mask = BitSet().apply { set(bit(4)) }
        world.lightTasks.chunk(ChunkPosition(1, 0), LightData(mask, mask, BitSet(), BitSet(), listOf(ByteArray(LightData.ARRAY_SIZE) { 0x77 }), listOf(ByteArray(LightData.ARRAY_SIZE) { 0x22 })))
        world.lightTasks.frame()
        assertTrue(world.light.isLit(1, 0))
        assertEquals(world.light.block(20, 70, 8), 2)
        assertEquals(world.light.sky(20, 70, 8), 7)
    }

    fun `a block change that keeps the section non-empty stores nothing`() {
        val world = neighbour(intArrayOf(8, 9, 10), data(Triple(4, 40, 8) to STONE))
        assertEquals(world.light.sky.column(1, 0), (7..11).toList())
        val stored = world.light.sky.layers.keys.filter(world.light.sky::stored).toSet()
        world[20, 40, 8] = state("dirt")
        world.light.run()
        assertEquals(world.light.sky.layers.keys.filter(world.light.sky::stored).toSet(), stored)
        assertEquals(world.light.sky(20, 40, 8), 0)
        assertEquals(world.light.block(20, 40, 8), 0)
        assertEquals(world.light.sky(20, 200, 8), 15)
    }

    fun `first mesh of an unlit column waits only for its neighbours`() {
        val world = world()
        for (x in 0..2) for (z in -1..1) world.chunks[ChunkPosition(x, z)] = stone(4)
        for (x in 0..2) for (z in -1..1) if (x != 1 || z != 0) world.lightTasks.chunk(ChunkPosition(x, z), none())
        world.lightTasks.frame()
        assertFalse(world.light.isLit(1, 0))
        assertTrue(world.light.sky.zero(1, 4, 0))
        assertTrue(SectionMeshManager.neighboursReady(world, SectionPosition(1, 4, 0)))
        assertFalse(SectionMeshManager.neighboursReady(world, SectionPosition(0, 4, 0)))
        assertEquals(world.light.sky(24, 72, 8), 0)
    }

    fun `a block change that fills an empty section stores 27 byte-less 0 sections`() {
        val world = world()
        world.chunks[ChunkPosition(0, 0)] = stone(4)
        world[8, 170, 8] = STONE
        val sky = world.light.sky
        val stored = sky.layers.keys.filter(sky::stored).toSet()
        val expected = HashSet<Long>().apply { for (x in -1..1) for (y in 9..11) for (z in -1..1) add(key(x, y, z)) }
        assertEquals(stored, expected)
        for (key in stored) assertTrue(sky.zero(LightStorage.x(key), LightStorage.y(key), LightStorage.z(key)))
        world.light.run()
        assertEquals(world.light.sky(8, 64, 8), 0)
        assertEquals(world.light.sky(8, 192, 8), 15)
    }

    fun `a block change in a non-empty section of an unlit column stores nothing`() {
        val world = world()
        world.chunks[ChunkPosition(0, 0)] = stone(4)
        world[8, 70, 8] = STONE
        world.light.run()
        assertTrue(world.light.sky.layers.isEmpty())
        assertEquals(world.light.sky(8, 70, 8), 15)
        assertEquals(world.light.block(8, 70, 8), 0)
    }

    private fun frames(queued: Int): List<Int> {
        val counts = ArrayList<Int>()
        var left = queued
        while (left > 0) LightTaskQueue.count(left).let { counts += it; left -= it }
        return counts
    }

    fun `light task rate`() {
        val n999 = frames(999)
        assertEquals(n999.take(23), listOf(99, 90, 81, 72, 65, 59, 53, 48, 43, 38, 35, 31, 28, 25, 23, 20, 18, 17, 15, 13, 12, 11, 10))
        assertEquals(999 - n999.take(23).sum(), 93)
        assertEquals(n999.size, 33)
        assertEquals(n999.last(), 3)
        assertEquals(n999.drop(23).dropLast(1), List(9) { 10 })
        assertEquals(frames(1000), listOf(1000))
        val n150 = frames(150)
        assertEquals(n150.take(4), listOf(15, 13, 12, 11))
        assertEquals(n150.size, 14)
        assertEquals(n150.last(), 9)
        assertEquals(frames(5), listOf(5))
    }

    fun `the last of 150 queued tasks runs in frame 14`() {
        val world = world()
        for (i in 0 until 150) world.lightTasks.chunk(ChunkPosition(100 + i, 0), none())
        val last = ChunkPosition(249, 0)
        for (frame in 1..14) {
            assertFalse(world.light.isLit(last.x, last.z), "frame $frame")
            world.lightTasks.frame()
        }
        assertTrue(world.light.isLit(last.x, last.z))
    }
}
