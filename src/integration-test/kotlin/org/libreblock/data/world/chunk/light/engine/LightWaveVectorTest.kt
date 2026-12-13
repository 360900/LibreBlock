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
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.data
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.drain
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.lowest
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.set
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.store
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.world
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.ALL
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.entry
import org.libreblock.data.world.chunk.light.engine.LightQueue.Companion.except
import org.libreblock.data.world.chunk.light.engine.LightStorage.Companion.key
import org.libreblock.data.world.positions.ChunkPosition
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Wave, extension and check order test vectors of spec `light/engine` (sections 2.2.1, 9 and 11.6). */
@Test(groups = ["light"])
class LightWaveVectorTest {
    private val NORTH = 2
    private val SOUTH = 3
    private val WEST = 4
    private val EAST = 5

    private fun air(vararg chunks: Pair<Int, Int>): World {
        val world = world()
        for ((x, z) in chunks) world.chunks[ChunkPosition(x, z)] = data()
        return world
    }

    private fun block(): LightStorage {
        val world = air(0 to 0)
        world.light.setEmpty(0, 0, 0, false)
        return world.light.block
    }

    fun `darkening clears lower neighbours and brightens higher ones back`() {
        val block = block()
        block.set(8, 8, 8, 9)
        block.set(9, 8, 8, 8)
        block.set(7, 8, 8, 10)
        block.darken(CheckSet.pack(8, 8, 8), entry(9, ALL))
        assertEquals(block.level(9, 8, 8), 0)
        assertEquals(block.level(7, 8, 8), 10)
        val darkening = block.darkening.drain().single()
        assertEquals(listOf(darkening.x, darkening.y, darkening.z, darkening.level, darkening.directions), listOf(9, 8, 8, 8, except(WEST)))
        val brightening = block.brightening.drain().single()
        assertEquals(listOf(brightening.x, brightening.y, brightening.z, brightening.level, brightening.directions), listOf(7, 8, 8, 10, 1 shl EAST))
        assertFalse(brightening.shapeless)
    }

    fun `pull-in brightens neighbours back`() {
        val block = block()
        block.set(8, 8, 8, 7)
        block.set(8, 9, 8, 6)
        block.set(8, 8, 9, 3)
        block.darken(CheckSet.pack(8, 8, 8), entry(1, ALL))
        assertEquals(block.level(8, 8, 8), 7)
        assertEquals(block.level(8, 9, 8), 6)
        assertEquals(block.level(8, 8, 9), 3)
        assertTrue(block.darkening.empty)
        val entries = block.brightening.drain().map { listOf(it.x, it.y, it.z, it.level, it.directions) }
        assertEquals(entries, listOf(listOf(8, 9, 8, 6, 1 shl 0), listOf(8, 8, 9, 3, 1 shl NORTH)))
    }

    fun `outdated brightening entry is dropped`() {
        val block = block()
        block.set(8, 8, 8, 13)
        block.brighten(CheckSet.pack(8, 8, 8), entry(12, ALL))
        assertEquals(block.level(8, 8, 8), 13)
        assertEquals(block.level(9, 8, 8), 0)
        assertTrue(block.brightening.empty)
    }

    fun `emission entry raises the cell and spreads`() {
        val block = block()
        block.set(8, 8, 8, 5)
        block.brighten(CheckSet.pack(8, 8, 8), entry(12, ALL, emission = true))
        assertEquals(block.level(8, 8, 8), 12)
        assertEquals(block.level(9, 8, 8), 11)
        assertEquals(block.level(8, 7, 8), 11)
        assertEquals(block.brightening.drain().size, 6)
    }

    /** f's column (0, 0) stores only section 3, column (1, 0) stores sections 0 to 3, lowest ever 0. */
    private fun extension(): LightStorage {
        val world = air(0 to 0, 1 to 0)
        val sky = world.light.sky
        sky.store(0, 3, 0)
        for (sy in 0..3) sky.store(1, sy, 0)
        sky.lowest(0)
        return sky
    }

    fun `brightening extends under sections without data`() {
        val sky = extension()
        sky.set(15, 48, 0, 15)
        sky.set(16, 48, 0, 3)
        for (y in 0..47) sky.set(16, y, 0, y % 16)
        sky.brighten(CheckSet.pack(15, 48, 0), entry(15, 1 shl EAST))
        assertEquals(sky.level(16, 48, 0), 14)
        for (y in 0..47) assertEquals(sky.level(16, y, 0), 14, "y $y")
        val entries = sky.brightening.drain()
        assertEquals(entries.map { it.y }, listOf(48) + (47 downTo 0))
        for (entry in entries.drop(1)) {
            assertEquals(listOf(entry.x, entry.z, entry.level, entry.directions), listOf(16, 0, 14, except(WEST)))
            assertTrue(entry.shapeless)
        }
    }

    fun `darkening extends under sections without data`() {
        val sky = extension()
        sky.set(15, 48, 0, 15)
        sky.set(16, 48, 0, 14)
        for (y in 0..47) sky.set(16, y, 0, 14)
        sky.darken(CheckSet.pack(15, 48, 0), entry(15, 1 shl EAST))
        assertEquals(sky.level(16, 48, 0), 0)
        for (y in 0..47) assertEquals(sky.level(16, y, 0), 0, "y $y")
        val entries = sky.darkening.drain()
        assertEquals(entries.map { it.y }, listOf(48) + (47 downTo 0))
        for (entry in entries) assertEquals(listOf(entry.x, entry.z, entry.level, entry.directions), listOf(16, 0, 14, except(WEST)))
    }

    fun `no extension inside a column`() {
        val sky = extension()
        sky.set(7, 48, 5, 15)
        sky.brighten(CheckSet.pack(7, 48, 5), entry(15, 1 shl EAST))
        assertEquals(sky.level(8, 48, 5), 14)
        assertEquals(sky.brightening.drain().size, 1)
    }

    private fun firstOrder(reversed: Boolean): Int {
        val world = air(-1 to 0, 0 to 0)
        world.chunks[ChunkPosition(-1, 0)] = data(Triple(15, 0, 1) to STONE, Triple(14, -1, 1) to STONE)
        val sky = world.light.sky
        sky.store(0, 0, 0)
        sky.store(-1, 0, 0)
        sky.store(-1, -1, 0)
        sky.lowest(-1)
        sky.set(1, 0, 0, 10)
        sky.set(-1, -1, 2, 15)
        val checks = listOf(CheckSet.pack(-1, -1, 1), CheckSet.pack(0, 0, 0))
        for (check in if (reversed) checks.reversed() else checks) sky.queue(CheckSet.x(check), CheckSet.y(check), CheckSet.z(check))
        sky.run()
        return sky.level(-1, -1, 0)
    }

    fun `sky checks run in hash order 1`() {
        assertEquals(firstOrder(false), 13)
        assertEquals(firstOrder(true), 13)
    }

    private fun secondOrder(reversed: Boolean): Int {
        val world = air(-1 to -1, 0 to -1, 0 to 0)
        world.chunks[ChunkPosition(0, 0)] = data(Triple(0, 1, 0) to STONE, Triple(1, 0, 0) to STONE)
        val sky = world.light.sky
        sky.store(-1, 1, -1)
        sky.store(0, 1, -1)
        sky.store(0, 0, -1)
        sky.store(0, 0, 0)
        sky.lowest(0)
        sky.set(-2, 16, -1, 10)
        sky.set(0, 0, 1, 15)
        val checks = listOf(CheckSet.pack(-1, 16, -1), CheckSet.pack(0, 0, 0))
        for (check in if (reversed) checks.reversed() else checks) sky.queue(CheckSet.x(check), CheckSet.y(check), CheckSet.z(check))
        sky.run()
        return sky.level(0, 0, -1)
    }

    fun `sky checks run in hash order 2`() {
        assertEquals(secondOrder(false), 8)
        assertEquals(secondOrder(true), 8)
    }

    fun `level writes gather re-mesh marks`() {
        val world = world()
        world.light.setEmpty(0, 0, 0, false)
        world.light.setEmpty(1, 4, 1, false)
        world.light.run()
        val block = world.light.block

        block.write(8, 8, 8, 3)
        world.light.run()
        assertEquals(block.issued.toSet(), setOf(key(0, 0, 0)))

        block.write(0, 8, 8, 3)
        world.light.run()
        assertEquals(block.issued.toSet(), setOf(key(-1, 0, 0), key(0, 0, 0)))

        block.write(16, 64, 31, 3)
        world.light.run()
        assertEquals(block.issued.toSet(), HashSet<Long>().apply { for (x in 0..1) for (y in 3..4) for (z in 1..2) add(key(x, y, z)) })

        block.write(8, 8, 8, 3)
        block.write(8, 8, 8, 4)
        block.write(9, 8, 8, 4)
        world.light.run()
        assertEquals(block.issued.toSet(), setOf(key(0, 0, 0)))
    }
}
