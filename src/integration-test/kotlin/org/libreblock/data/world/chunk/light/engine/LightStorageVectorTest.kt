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

import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.STONE
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.TORCH
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.data
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.w
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.world
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.column
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.key
import org.libreblock.data.world.positions.ChunkPosition
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Storage, query and fill test vectors of spec `light/engine` (sections 3 to 6). */
@Test(groups = ["light"])
class LightStorageVectorTest {

    private fun stored(storage: LightStorage) = storage.layers.keys.filter { storage.stored(it) }.toSet()

    private fun cube(sx: IntRange, sy: IntRange, sz: IntRange) = HashSet<Long>().apply { for (x in sx) for (y in sy) for (z in sz) add(key(x, y, z)) }

    fun `a non-empty section stores its neighbours`() {
        val world = world()
        world.light.setEmpty(0, 5, 0, false)
        world.light.run()
        for (storage in listOf(world.light.block, world.light.sky)) {
            assertEquals(stored(storage), cube(-1..1, 4..6, -1..1))
            assertEquals(storage.issued.toSet(), cube(-2..2, 3..7, -2..2))
        }
    }

    fun `an empty section removes its neighbours at the apply step`() {
        val world = world()
        world.light.setEmpty(0, 5, 0, false)
        world.light.run()
        world.light.setEmpty(0, 5, 0, true)
        assertEquals(world.light.block.layers.size, 27)
        world.light.run()
        for (storage in listOf(world.light.block, world.light.sky)) {
            assertTrue(storage.layers.isEmpty())
            assertTrue(storage.issued.isEmpty())
        }
        assertEquals(world.light.sky(0, 80, 0), 15)
    }

    /** A section is stored exactly while its flag or a neighbour's is set, at every moment and in every order. */
    fun `any order of flag changes stores what the flags ask for`() {
        val world = world()
        val random = java.util.Random(5)
        val flags = HashSet<Triple<Int, Int, Int>>()
        repeat(400) { step ->
            val section = Triple(random.nextInt(5), random.nextInt(5), random.nextInt(5))
            val set = random.nextInt(step / 100 + 2) == 0
            if (set) flags += section else flags -= section
            world.light.setEmpty(section.first, section.second, section.third, !set)
            if (random.nextInt(6) == 0) world.light.run()
            val expected = HashSet<Long>()
            for ((x, y, z) in flags) expected += cube(x - 1..x + 1, y - 1..y + 1, z - 1..z + 1)
            for (storage in listOf(world.light.block, world.light.sky)) assertEquals(stored(storage), expected, "step $step")
        }
    }

    /** Whole columns at once do what the calls for their sections do one after another, sky layers copied from above included. */
    fun `columns set at once equal their sections one by one`() {
        val single = world()
        val columns = world()
        val random = java.util.Random(11)
        val light = LightEngineTestUtil.DIMENSION
        repeat(300) { step ->
            val x = random.nextInt(5) - 2
            val z = random.nextInt(5) - 2
            val bound = random.nextInt(4) + 1
            val empty = BooleanArray(light.sections) { random.nextInt(bound) != 0 }
            if (random.nextInt(3) == 0) {
                for (y in light.minSection..light.maxSection) single.light.setEmpty(x, y, z, true)
                columns.light.setEmpty(x, z)
            } else {
                for ((index, value) in empty.withIndex()) single.light.setEmpty(x, light.minSection + index, z, value)
                columns.light.setEmpty(x, light.minSection, z, empty)
            }
            if (random.nextInt(4) == 0) for (world in listOf(single, columns)) world.light.run()
            for ((expected, actual) in listOf(single.light.block to columns.light.block, single.light.sky to columns.light.sky)) {
                assertEquals(stored(actual), stored(expected), "step $step")
                assertEquals(actual.layers.keys.toSet(), expected.layers.keys.toSet(), "step $step")
                assertEquals(actual.published.size, expected.published.size, "step $step")
                assertEquals(actual.issued.toSet(), expected.issued.toSet(), "step $step")
            }
            assertEquals(columns.light.sky.tops.keys.associateWith { columns.light.sky.tops[it] }, single.light.sky.tops.keys.associateWith { single.light.sky.tops[it] }, "step $step")
        }
    }

    /** Sections far from the origin over many columns, whose keys share hash buckets under [Long.hashCode]. */
    fun `a large far region stores, publishes and removes like one section`() {
        val world = world()
        val sources = ArrayList<Triple<Int, Int, Int>>()
        for (x in 1240..1260) for (z in -947..-927) sources += Triple(x, 2 + ((x xor z) and 3), z)
        for ((x, y, z) in sources) world.light.setEmpty(x, y, z, false)
        world.light.run()
        val stored = HashSet<Long>()
        val marked = HashSet<Long>()
        val tops = HashMap<Long, Int>()
        for ((x, y, z) in sources) {
            stored += cube(x - 1..x + 1, y - 1..y + 1, z - 1..z + 1)
            marked += cube(x - 2..x + 2, y - 2..y + 2, z - 2..z + 2)
            for (cx in x - 1..x + 1) for (cz in z - 1..z + 1) tops.merge(column(cx, cz), y + 2, ::maxOf)
        }
        for (storage in listOf(world.light.block, world.light.sky)) {
            assertEquals(stored(storage), stored)
            assertEquals(storage.issued.toSet(), marked)
            assertEquals(storage.published.size, stored.size)
            for (key in stored) assertTrue(key in storage.published)
        }
        val sky = world.light.sky
        assertEquals(sky.tops.keys.associateWith { sky.tops[it] }, tops)
        assertEquals(sky.publishedTops.size, tops.size)
        for ((column, top) in tops) assertEquals(sky.publishedTops[column], top)

        for ((x, y, z) in sources) world.light.setEmpty(x, y, z, true)
        world.light.run()
        for (storage in listOf(world.light.block, world.light.sky)) {
            assertTrue(storage.layers.isEmpty())
            assertTrue(storage.issued.isEmpty())
            assertTrue(storage.published.isEmpty())
        }
        assertTrue(sky.tops.isEmpty())
        assertTrue(sky.publishedTops.isEmpty())
    }

    fun `neighbour counts`() {
        val world = world()
        world.light.setEmpty(0, 5, 0, false)
        world.light.setEmpty(1, 5, 0, false)
        val block = world.light.block
        assertEquals(stored(block).size, 36)
        assertEquals(block.count(key(0, 5, 0)), 1)
        assertEquals(block.count(key(1, 5, 1)), 2)
    }

    fun `setting a flag that is already set does nothing`() {
        val world = world()
        world.light.setEmpty(0, 5, 0, false)
        world.light.setEmpty(0, 5, 0, false)
        assertEquals(world.light.block.count(key(1, 5, 0)), 1)
        world.light.setEmpty(3, 5, 0, true)
        assertEquals(world.light.block.count(key(2, 5, 0)), 0)
    }

    fun `cancelled removal keeps the old layer`() {
        val world = world()
        world.light.setEmpty(0, 5, 0, false)
        world.light.run()
        val layers = world.light.block.layers.keys.associateWith { world.light.block.layers[it] }
        world.light.setEmpty(0, 5, 0, true)
        world.light.setEmpty(0, 5, 0, false)
        world.light.run()
        for ((key, layer) in layers) assertSame(world.light.block.layers[key], layer)
        assertTrue(world.light.block.issued.isEmpty())
        assertTrue(world.light.sky.issued.isEmpty())
    }

    private fun publish(world: World, x: Int, z: Int, top: Int, vararg layers: Pair<Int, LightLayer>) {
        for ((sy, layer) in layers) world.light.sky.published[key(x, sy, z)] = layer
        world.light.sky.publishedTops[column(x, z)] = top
    }

    fun `sky below the lowest stored section`() {
        val world = world()
        val bottom = LightLayer().apply { this[LightStorage.index(3, 64, 5)] = 9 }
        publish(world, 0, 0, 7, 4 to bottom, 5 to LightLayer(), 6 to LightLayer())
        assertEquals(world.light.sky(3, 50, 5), 9)
        assertEquals(world.light.sky(3, -100, 5), 9)
    }

    fun `sky between stored sections`() {
        val world = world()
        val lowest = LightLayer().apply { this[LightStorage.index(8, -16, 8)] = 6 }
        val five = LightLayer().apply { this[LightStorage.index(8, 80, 8)] = 14 }
        publish(world, 0, 0, 8, -1 to lowest, 0 to LightLayer(), 1 to LightLayer(), 5 to five, 6 to LightLayer(), 7 to LightLayer())
        assertEquals(world.light.sky(8, 50, 8), 14)
        assertEquals(world.light.sky(8, -40, 8), 6)
        assertEquals(world.light.sky(8, 130, 8), 15)
    }

    fun `column without stored sections`() {
        val world = world()
        for (y in intArrayOf(-64, 0, 100, 319)) {
            assertEquals(world.light.sky(8, y, 8), 15)
            assertEquals(world.light.block(8, y, 8), 0)
        }
    }

    fun `no sky engine`() {
        val world = world(sky = false)
        world.light.setEmpty(0, 5, 0, false)
        world.light.run()
        assertEquals(world.light.sky(8, 80, 8), 0)
        assertEquals(world.light.sky(8, 500, 8), 0)
        assertTrue(world.light.sky.layers.isEmpty())
    }

    fun `new sky section copies the bottom row above`() {
        val world = world()
        val sky = world.light.sky
        sky.handoff(key(0, 4, 0), LightLayer(ByteArray(LightLayer.SIZE) { if (it < LightLayer.ROW) it.toByte() else 0x55 }))
        world.light.setEmpty(0, 5, 0, false)
        world.light.setEmpty(0, 2, 0, false)
        val bytes = sky.layers[key(0, 3, 0)]!!.bytes!!
        for (j in 0 until LightLayer.SIZE) assertEquals(bytes[j], (j % 128).toByte())
    }

    fun `new sky section without data above`() {
        val world = world()
        world.light.setLit(ChunkPosition(0, 0), true)
        world.light.setEmpty(0, 5, 0, false)
        val lit = world.light.sky.layers[key(0, 5, 0)]!!
        assertTrue(lit.byteless)
        assertEquals(lit.value, 15)
        world.light.setEmpty(5, 5, 0, false)
        val unlit = world.light.sky.layers[key(5, 5, 0)]!!
        assertTrue(unlit.byteless)
        assertEquals(unlit.value, 0)
    }

    /** Sections 3 to 6 of column (0, 0) stored with byte-less 0 sky, lowest ever −5. */
    private fun fillWorld(vararg stone: Int, loaded: Boolean = true): World {
        val world = world()
        if (loaded) world.chunks[ChunkPosition(0, 0)] = data(*stone.map { Triple(4, it, 4) to STONE }.toTypedArray())
        world.light.setEmpty(0, 4, 0, false)
        world.light.setEmpty(0, 5, 0, false)
        world.light.setEmpty(9, -4, 9, false)
        assertEquals(world.light.sky.lowest, -5)
        return world
    }

    private fun World.filled(sy: Int) = light.sky.layers[key(0, sy, 0)]!!.let { it.byteless && it.value == 15 }

    fun `switching on fills the sections above the highest source`() {
        val world = fillWorld(69)
        assertEquals(world.chunks[ChunkPosition(0, 0)]!!.light.sources.highest(), 70)
        world.light.run()
        world.light.setLit(ChunkPosition(0, 0), true)
        assertEquals((3..6).map { world.filled(it) }, listOf(false, false, true, true))
        world.light.run()
        assertTrue(world.light.sky.issued.isEmpty())
        assertEquals(world.light.sky(0, 80, 0), 15)
        assertEquals(world.light.sky(0, 64, 0), 0)
    }

    fun `fill start at height 64`() {
        val world = fillWorld(63)
        world.light.setLit(ChunkPosition(0, 0), true)
        assertEquals((3..6).map { world.filled(it) }, listOf(false, true, true, true))
    }

    fun `fill start at height minus 10`() {
        val world = fillWorld(-11)
        world.light.setEmpty(0, 0, 0, false)
        world.light.setEmpty(0, 2, 0, false)
        world.light.setLit(ChunkPosition(0, 0), true)
        assertEquals((-1..6).map { world.filled(it) }, listOf(false, true, true, true, true, true, true, true))
    }

    fun `open chunk fills nothing`() {
        val world = fillWorld()
        world.light.setLit(ChunkPosition(0, 0), true)
        assertEquals((3..6).map { world.filled(it) }, listOf(false, false, false, false))
    }

    fun `chunk that is not loaded fills nothing`() {
        val world = fillWorld(loaded = false)
        world.light.setLit(ChunkPosition(0, 0), true)
        assertEquals((3..6).map { world.filled(it) }, listOf(false, false, false, false))
    }

    fun `fill then the apply step installs the pending layer`() {
        val world = fillWorld(69)
        val pending = LightLayer(ByteArray(LightLayer.SIZE) { 0x33 })
        world.light.sky.handoff(key(0, 6, 0), pending)
        world.light.setLit(ChunkPosition(0, 0), true)
        assertTrue(world.filled(6))
        world.light.run()
        assertSame(world.light.sky.layers[key(0, 6, 0)], pending)
        assertTrue(world.light.sky.pending.isEmpty())
    }

    fun `writes into a pending layer that became the section layer are kept`() {
        val world = w()
        val pending = LightLayer(ByteArray(LightLayer.SIZE) { 0x55 })
        assertFalse(world.light.block.stored(key(0, 5, 0)))
        world.light.block.handoff(key(0, 5, 0), pending)
        world[8, 88, 8] = TORCH
        assertSame(world.light.block.layers[key(0, 5, 0)], pending)
        world.light.run()
        assertEquals(world.light.block(8, 88, 8), 14)
        assertEquals(world.light.block(0, 80, 0), 5)
    }

    fun `a later pending layer replaces the run's writes`() {
        val world = w()
        val previous = world.light.block.layers[key(0, 0, 0)]
        world.light.block.handoff(key(0, 0, 0), LightLayer(ByteArray(LightLayer.SIZE) { 0x55 }))
        world[8, 8, 8] = TORCH
        world.light.run()
        assertNotSame(world.light.block.layers[key(0, 0, 0)], previous)
        assertEquals(world.light.block(8, 8, 8), 5)
    }
}
