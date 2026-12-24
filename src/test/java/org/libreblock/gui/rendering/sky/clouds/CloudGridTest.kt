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

package org.libreblock.gui.rendering.sky.clouds

import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.rendering.sky.cloud.CloudC
import org.libreblock.gui.rendering.sky.clouds.CloudGrid.Face
import org.libreblock.gui.rendering.sky.clouds.CloudGrid.Relation
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of rendering/sky: clouds. */
class CloudGridTest {

    @Test
    fun `cloud grid coordinate scrolls toward positive x`() {
        val start = CloudGrid.origin(100.0, 50.0, 0, 0.0f, 256, 256)
        assertEquals(8, start.cellX)
        assertEquals(4.0f, start.offsetX, 0.0001f)
        assertEquals(53.96f, start.cellZ * 12 + start.offsetZ, 0.0001f)
        val next = CloudGrid.origin(100.0, 50.0, 1, 0.0f, 256, 256)
        assertEquals(4.030000001f, next.offsetX, 0.000001f)
        assertEquals(0.6f, (CloudGrid.origin(100.0, 50.0, 20, 0.0f, 256, 256).offsetX - start.offsetX), 0.0001f)
    }

    @Test
    fun `the lowest layer without a distance limit is the plain clouds`() {
        val plain = CloudGrid.origin(100.0, 50.0, 1234, 0.5f, 256, 256)
        val layer = CloudGrid.origin(0, 100.0, 50.0, 1234, 0.5f, 256, 256)
        assertEquals(listOf(plain.cellX, plain.cellZ, plain.offsetX, plain.offsetZ), listOf<Any>(layer.cellX, layer.cellZ, layer.offsetX, layer.offsetZ))
        for (y in listOf(-1000.0, 64.0, 192.33, 1000.0)) assertEquals(192.33f, CloudGrid.bottom(0, 192.33f, y, CloudC.UNLIMITED_DISTANCE))
    }

    @Test
    fun `the distance limit lowers clouds far above the camera and leaves others`() {
        assertEquals(124.0f, CloudGrid.bottom(0, 192.33f, 64.0, 60.0f))
        assertEquals(192.33f, CloudGrid.bottom(0, 192.33f, 150.0, 60.0f))
        assertEquals(192.33f, CloudGrid.bottom(0, 192.33f, 500.0, 60.0f))
    }

    @Test
    fun `layers lie on top of each other with other patterns`() {
        assertEquals(192.33f + 8.0f, CloudGrid.bottom(2, 192.33f, 64.0, CloudC.UNLIMITED_DISTANCE))
        val cells = (0..2).map { CloudGrid.origin(it, 100.0, 50.0, 0, 0.0f, 256, 256).cellX }
        assertEquals(3, cells.toSet().size)
    }

    @Test
    fun `cloud radius and first cells`() {
        assertEquals(3, CloudGrid.radius(2))
        val cells = CloudGrid.cells(3)
        val expected = listOf(0 to 0, -1 to 0, 0 to -1, 0 to 1, 1 to 0, -2 to 0, -1 to -1, -1 to 1, 0 to -2, 0 to 2, 1 to -1, 1 to 1, 2 to 0)
        assertEquals(expected, cells.take(13))
        assertFalse((-3 to 1) in cells)
        assertFalse((-1 to 3) in cells)
        assertFalse((0 to 4) in cells)
        assertTrue((-2 to 2) in cells && (-2 to -2) in cells)
    }

    @Test
    fun `cell offsets are the cells and cached per radius`() {
        for (radius in intArrayOf(0, 1, 3, 11, 3)) {
            val offsets = CloudGrid.offsets(radius)
            assertEquals(CloudGrid.cells(radius), List(offsets.size / 2) { offsets[it * 2] to offsets[it * 2 + 1] })
            assertSame(offsets, CloudGrid.offsets(radius))
        }
    }

    @Test
    fun `faces without lists in list order`() {
        for (relation in Relation.entries) for (bits in 0 until 16) for (x in -2..2) for (z in -2..2) {
            val cell = cell(bits and 1 != 0, bits and 2 != 0, bits and 4 != 0, bits and 8 != 0)
            val (faces, interior) = CloudGrid.faces(cell, x, z, relation)
            val emitted = ArrayList<Pair<Face, Boolean>>()
            CloudGrid.faces(cell, x, z, relation) { face, inside -> emitted += face to inside }
            assertEquals(faces.map { it to false } + interior.map { it to true }, emitted)
        }
    }

    @Test
    fun `camera relation to the cloud layer`() {
        assertEquals(Relation.INSIDE, CloudGrid.relation(192.33f, 192.33f.toDouble()))
        assertEquals(Relation.INSIDE, CloudGrid.relation(192.0f, 196.0))
        assertEquals(Relation.ABOVE, CloudGrid.relation(192.0f, 196.5))
        assertEquals(Relation.BELOW, CloudGrid.relation(192.0f, 100.0))
    }

    private fun cell(north: Boolean = false, east: Boolean = false, south: Boolean = false, west: Boolean = false) = CloudGrid.Cell(north, east, south, west)

    @Test
    fun `fancy faces`() {
        val (inside, interior) = CloudGrid.faces(cell(true, true, true, true), 0, 0, Relation.INSIDE)
        assertEquals(listOf(Face.TOP, Face.BOTTOM), inside)
        assertEquals(listOf(Face.BOTTOM, Face.TOP, Face.NORTH, Face.SOUTH, Face.WEST, Face.EAST), interior)
        val (below, belowInterior) = CloudGrid.faces(cell(west = true), 1, 0, Relation.BELOW)
        assertEquals(listOf(Face.BOTTOM, Face.WEST), below)
        assertEquals(6, belowInterior.size)
        val (above, aboveInterior) = CloudGrid.faces(cell(north = true, south = true), 0, 2, Relation.ABOVE)
        assertEquals(listOf(Face.TOP, Face.NORTH), above)
        assertTrue(aboveInterior.isEmpty())
        assertEquals(listOf(0.7f, 1.0f, 0.8f, 0.8f, 0.9f, 0.9f), Face.entries.map { it.brightness })
    }

    @Test
    fun `cloud texture cells`() {
        val texture = CloudGrid.CloudTexture(4, 4) { x, z -> if (x == 1 && z == 1) 255 else if (x == 2 && z == 1) 10 else 9 }
        assertNull(texture[0, 0])
        val cell = texture[1, 1]!!
        assertTrue(cell.north && cell.south && cell.west)
        assertFalse(cell.east)
        assertTrue(texture[2, 1]!!.east)
        assertTrue(texture[5, 5] === cell)
    }

    @Test
    fun `cloud fog alpha`() {
        assertEquals(0.4f, CloudGrid.fogAlpha(0.8f, 1024.0f, 2048.0f))
        assertEquals(0.0f, CloudGrid.fogAlpha(0.8f, 100.0f, 0.0f))
    }
}
