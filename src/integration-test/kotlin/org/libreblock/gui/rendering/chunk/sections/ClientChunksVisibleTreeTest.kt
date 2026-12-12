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

import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.camera.frustum.FrustumResults
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["client-chunks"])
class ClientChunksVisibleTreeTest {
    private val everything: (Int, Int, Int, Int, Int, Int) -> FrustumResults = { _, _, _, _, _, _ -> FrustumResults.PARTLY_INSIDE }

    private fun tree() = VisibleSectionTree(SectionPosition(0, 4, 0), 2, -64, 24)

    fun `root box`() {
        val tree = tree()
        assertEquals(tree.size, 8)
        assertEquals(tree.length, 128)
        assertEquals(tree.minX, -32)
        assertEquals(tree.minZ, -32)
        assertEquals(tree.minY, 32)
        assertEquals(Triple(tree.px, tree.py, tree.pz), Triple(8, 72, 8))
    }

    fun `root weights`() {
        val tree = tree()
        assertEquals(tree.childIndex(-32, 32, -32, 128, 0, 64, 0), 0)
        assertEquals(tree.childIndex(-32, 32, -32, 128, 32, 64, 0), 1)
        assertEquals(tree.childIndex(-32, 32, -32, 128, 0, 64, 32), 4)
    }

    fun `list order`() {
        val tree = tree()
        tree.add(SectionPosition(-1, 4, 0))
        for (z in 1 downTo 0) for (y in 5 downTo 4) for (x in 1 downTo 0) tree.add(SectionPosition(x, y, z))
        val list = ArrayList<SectionPosition>()
        tree.collect(everything, list)
        assertEquals(list, listOf(
            SectionPosition(0, 4, 0), SectionPosition(1, 4, 0), SectionPosition(0, 5, 0), SectionPosition(1, 5, 0),
            SectionPosition(0, 4, 1), SectionPosition(1, 4, 1), SectionPosition(0, 5, 1), SectionPosition(1, 5, 1),
            SectionPosition(-1, 4, 0),
        ))
    }

    fun `boxes outside the frustum are skipped`() {
        val tree = tree()
        tree.add(SectionPosition(0, 4, 0))
        tree.add(SectionPosition(-2, 4, 0))
        val list = ArrayList<SectionPosition>()
        tree.collect({ _, _, _, maxX, _, _ -> if (maxX <= 0) FrustumResults.OUTSIDE else FrustumResults.PARTLY_INSIDE }, list)
        assertEquals(list, listOf(SectionPosition(0, 4, 0)))
    }

    fun `adding twice keeps one entry`() {
        val tree = tree()
        assertEquals(tree.add(SectionPosition(0, 4, 0)), true)
        assertEquals(tree.add(SectionPosition(0, 4, 0)), false)
        assertEquals(tree.count, 1)
    }

    fun `low render distance starts at the camera layer minus two`() {
        assertEquals(VisibleSectionTree(SectionPosition(0, 4, 0), 2, -64, 24).minY, 32)
        assertEquals(VisibleSectionTree(SectionPosition(0, 4, 0), 2, 0, 8).minY, 0)
        assertEquals(VisibleSectionTree(SectionPosition(0, 4, 0), 12, -64, 24).size, 32)
        assertEquals(VisibleSectionTree(SectionPosition(0, 4, 0), 12, -64, 24).minY, -64)
    }
}
