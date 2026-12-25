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

package org.libreblock.data.world.iterator

import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.test.IT
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.annotations.Test
import java.util.Random

@Test(groups = ["world"])
class ChunkCursorTest {

    fun `reads what the world reads, also outside of the loaded chunks and the build height`() {
        val world = world().world
        val random = Random(5)
        repeat(400) { world[BlockPosition(random.nextInt(60) - 30, random.nextInt(40) + 50, random.nextInt(60) - 30)] = if (it % 3 == 0) IT.BLOCK_2 else IT.BLOCK_1 }
        val cursor = ChunkCursor(world)
        repeat(20000) {
            val position = BlockPosition(random.nextInt(120) - 60, random.nextInt(700) - 200, random.nextInt(120) - 60)
            assertSame(cursor[position], world[position], "$position")
        }
        assertNull(cursor[BlockPosition(100000, 64, 0)])
    }

    fun `sees blocks set after its first read`() {
        val world = world().world
        val cursor = ChunkCursor(world)
        val position = BlockPosition(1, 80, 1)
        assertNull(cursor[position])
        world[position] = IT.BLOCK_1
        assertSame(cursor[position], IT.BLOCK_1)
    }
}
