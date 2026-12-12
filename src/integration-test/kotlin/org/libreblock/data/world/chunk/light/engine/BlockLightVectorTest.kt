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

import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.BOTTOM_SLAB
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.GLOWSTONE
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.STONE
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.TOP_SLAB
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.TORCH
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.w
import org.libreblock.data.world.positions.ChunkPosition
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Block light test vectors of spec `light/engine`. */
@Test(groups = ["light"])
class BlockLightVectorTest {

    fun `setup W`() {
        val world = w()
        assertEquals(world.light.block(8, 8, 8), 0)
        assertEquals(world.light.sky(8, 8, 8), 15)
        assertEquals(world.light.sky(8, 1, 8), 15)
        assertEquals(world.light.sky(8, 0, 8), 0)
        assertEquals(world.light.sky(8, 31, 8), 15)
        for (sx in -2..2) for (sy in -1..1) for (sz in -2..2) assertEquals(world.light.block.stored(LightStorage.key(sx, sy, sz)), true)
        assertEquals(world.light.block.stored(LightStorage.key(0, 2, 0)), false)
        assertEquals(world.chunks[ChunkPosition(0, 0)]!!.light.sources[8, 8], 1)
    }

    fun torch() {
        val world = w()
        world[8, 8, 8] = TORCH
        world.light.run()
        val light = world.light
        assertEquals(light.block(8, 8, 8), 14)
        assertEquals(light.block(9, 8, 8), 13)
        assertEquals(light.block(11, 10, 8), 9)
        assertEquals(light.block(8, 8, 0), 6)
        assertEquals(light.block(8, 1, 8), 7)
        assertEquals(light.block(8, 0, 8), 0)
        assertEquals(light.block(8, 21, 8), 1)
        assertEquals(light.block(8, 22, 8), 0)
        assertEquals(light.block(8, 8, 21), 1)
        assertEquals(light.block(8, 8, 22), 0)
    }

    fun glowstone() {
        val world = w()
        world[8, 8, 8] = GLOWSTONE
        world.light.run()
        assertEquals(world.light.block(8, 8, 8), 15)
        assertEquals(world.light.block(9, 8, 8), 14)
    }

    fun `bottom slab blocks light from below`() {
        val world = w()
        world[8, 8, 8] = TORCH
        world[8, 9, 8] = BOTTOM_SLAB
        world.light.run()
        assertEquals(world.light.block(8, 9, 8), 11)
        assertEquals(world.light.block(8, 10, 8), 10)
    }

    fun `top slab blocks light upward`() {
        val world = w()
        world[8, 8, 8] = TORCH
        world[8, 9, 8] = TOP_SLAB
        world.light.run()
        assertEquals(world.light.block(8, 9, 8), 13)
        assertEquals(world.light.block(8, 10, 8), 10)
    }

    fun `light goes around stone`() {
        val world = w()
        world[8, 8, 8] = TORCH
        world[9, 8, 8] = STONE
        world.light.run()
        assertEquals(world.light.block(9, 8, 8), 0)
        assertEquals(world.light.block(10, 8, 8), 10)
    }

    fun `breaking one of two torches`() {
        val world = w()
        world[8, 8, 8] = TORCH
        world[12, 8, 8] = TORCH
        world.light.run()
        world[8, 8, 8] = null
        world.light.run()
        assertEquals(world.light.block(8, 8, 8), 10)
        assertEquals(world.light.block(6, 8, 8), 8)
        assertEquals(world.light.block(10, 8, 8), 12)
    }

    fun `breaking the only torch`() {
        val world = w()
        world[8, 8, 8] = TORCH
        world.light.run()
        world[8, 8, 8] = null
        world.light.run()
        for (x in -8..24) for (y in -16..31) for (z in -8..24) assertEquals(world.light.block(x, y, z), 0, "($x, $y, $z)")
    }

    fun `glowstone raises a lit cell`() {
        val world = w()
        world[9, 8, 8] = TORCH
        world.light.run()
        assertEquals(world.light.block(8, 8, 8), 13)
        world[8, 8, 8] = GLOWSTONE
        world.light.run()
        assertEquals(world.light.block(8, 8, 8), 15)
        assertEquals(world.light.block(7, 8, 8), 14)
    }

    fun `no emission in a column that is not lit`() {
        val world = w { it != ChunkPosition(0, 0) }
        world[8, 8, 8] = TORCH
        world.light.run()
        for (x in -8..24) for (y in -16..31) for (z in -8..24) assertEquals(world.light.block(x, y, z), 0, "($x, $y, $z)")
        assertEquals(world.light.sky(8, 8, 8), 14)
        assertEquals(world.light.sky(9, 8, 8), 15)
        assertEquals(world.light.sky(8, 9, 8), 15)
        assertEquals(world.light.sky(8, 7, 8), 15)
    }

    fun `light does not enter a chunk that is not loaded`() {
        val world = w()
        assertEquals(world.light.block.stored(LightStorage.key(2, 0, 0)), true)
        world[31, 8, 8] = TORCH
        world.light.run()
        assertEquals(world.light.block(31, 8, 8), 14)
        assertEquals(world.light.block(32, 8, 8), 0)
    }
}
