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


package org.libreblock.gui.rendering.chunk.sections

import de.bixilon.kutil.bit.set.ArrayBitSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.container.block.occlusion.FaceVisibility
import org.libreblock.data.world.positions.InSectionPosition
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["client-chunks"])
class ClientChunksFaceVisibilityTest {

    private fun compute(solid: (x: Int, y: Int, z: Int) -> Boolean): FaceVisibility {
        val set = ArrayBitSet(4096)
        var count = 0
        for (y in 0 until 16) for (z in 0 until 16) for (x in 0 until 16) {
            if (!solid(x, y, z)) continue
            set[InSectionPosition(x, y, z).index] = true
            count++
        }
        return FaceVisibility.compute(set, count)
    }

    private fun FaceVisibility.pairs() = Directions.VALUES.flatMap { a -> Directions.VALUES.filter { b -> canSee(a, b) }.map { a to it } }.toSet()

    private fun all() = Directions.VALUES.flatMap { a -> Directions.VALUES.map { a to it } }.toSet()

    fun `255 solid cells see everything`() {
        val visibility = compute { x, y, z -> y == 0 && (x != 15 || z != 15) }
        assertEquals(visibility.pairs(), all())
        assertEquals(visibility.canSee(Directions.DOWN, Directions.UP), true)
    }

    fun `full bottom layer hides down`() {
        val visibility = compute { _, y, _ -> y == 0 }
        assertEquals(visibility.pairs(), all().filter { it.first != Directions.DOWN && it.second != Directions.DOWN }.toSet())
    }

    fun `full section sees nothing`() {
        assertEquals(compute { _, _, _ -> true }.pairs(), emptySet<Pair<Directions, Directions>>())
    }

    fun `wall at x 8 splits west and east`() {
        val visibility = compute { x, _, _ -> x == 8 }
        val west = setOf(Directions.DOWN, Directions.UP, Directions.NORTH, Directions.SOUTH, Directions.WEST)
        val east = setOf(Directions.DOWN, Directions.UP, Directions.NORTH, Directions.SOUTH, Directions.EAST)
        assertEquals(Directions.VALUES.filter { visibility.canSee(Directions.WEST, it) }.toSet(), west)
        assertEquals(Directions.VALUES.filter { visibility.canSee(Directions.EAST, it) }.toSet(), east)
        assertEquals(visibility.canSee(Directions.WEST, Directions.EAST), false)
    }
}
