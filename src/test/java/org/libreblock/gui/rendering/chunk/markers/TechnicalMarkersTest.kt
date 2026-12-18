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

package org.libreblock.gui.rendering.chunk.markers

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.markers.GameTestHighlights
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.protocol.buffers.play.DebugStructureInfo
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Test vectors of spec `rendering/block-breaking-outline`, section "Technical markers and gizmos". */
class TechnicalMarkersTest {

    private fun assertBox(expected: AABB, actual: AABB) {
        assertEquals(expected.min.x, actual.min.x, 1.0E-9); assertEquals(expected.min.y, actual.min.y, 1.0E-9); assertEquals(expected.min.z, actual.min.z, 1.0E-9)
        assertEquals(expected.max.x, actual.max.x, 1.0E-9); assertEquals(expected.max.y, actual.max.y, 1.0E-9); assertEquals(expected.max.z, actual.max.z, 1.0E-9)
    }

    @Test
    fun `debug structure boxes`() {
        val info = DebugStructureInfo(BlockPosition(10, 64, -5), BlockPosition(15, 70, -1), listOf(DebugStructureInfo.Piece(BlockPosition(10, 64, -5), BlockPosition(15, 70, -1), true)))
        assertEquals(emptyList(), GizmoLogic.structures(info, false))
        val boxes = GizmoLogic.structures(info, true)
        assertEquals(2, boxes.size)
        assertBox(AABB(10.0, 64.0, -5.0, 16.0, 71.0, 0.0), boxes[0].box)
        assertBox(AABB(10.0, 64.0, -5.0, 16.0, 71.0, 0.0), boxes[1].box)
        assertEquals(GizmoLogic.Cuboid(AABB(10.0, 64.0, -5.0, 16.0, 71.0, 0.0), 0xFF00FF00.toInt(), 2.5f), boxes[1])
        assertEquals(0xFFFFFFFF.toInt(), boxes[0].color)
        val other = GizmoLogic.structures(DebugStructureInfo(BlockPosition(0, 0, 0), BlockPosition(0, 0, 0), listOf(DebugStructureInfo.Piece(BlockPosition(0, 0, 0), BlockPosition(0, 0, 0), false))), true)
        assertBox(AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0), other[0].box)
        assertBox(AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0), other[1].box)
        assertEquals(0xFF0000FF.toInt(), other[1].color)
    }

    @Test
    fun `gizmo line near plane clipping`() {
        val start = Vec3d(0.0, 0.0, -1.0)
        val end = Vec3d(0.0, 0.0, 0.95)
        val (clippedStart, clippedEnd) = GizmoLogic.clip(start, end, start.z, end.z)!!
        assertEquals(start, clippedStart)
        val k = 0.95 / 1.95
        assertEquals(0.4871795, k, 1.0E-7)
        assertEquals(-1.0 + 1.95 * k, clippedEnd.z, 1.0E-12)
        assertNull(GizmoLogic.clip(Vec3d(1.0, 0.0, 0.0), Vec3d(0.0, 1.0, 0.0), 0.0, 0.0))
        assertEquals(Pair(start, start), GizmoLogic.clip(start, start, -1.0, -1.0))
    }

    @Test
    fun `gizmo phases`() {
        assertEquals(GizmoLogic.Phase.SOLID, GizmoLogic.phase(0xFF00FF00.toInt(), false))
        assertEquals(GizmoLogic.Phase.TRANSLUCENT, GizmoLogic.phase(GameTestHighlights.COLOR, false))
        assertEquals(GizmoLogic.Phase.ALWAYS_ON_TOP, GizmoLogic.phase(-1, true))
    }

    @Test
    fun `game test highlight`() {
        val highlights = GameTestHighlights()
        highlights.add(BlockPosition(10, 64, 20), BlockPosition(1, 2, 3), 1000)
        val marker = highlights.extract(11000).single()
        assertBox(AABB(9.98, 63.98, 19.98, 11.02, 65.02, 21.02), marker.box)
        assertEquals("1, 2, 3", marker.text)
        assertEquals(Vec3d(10.5, 65.2, 20.5), marker.textPosition)
        assertEquals(1610678016, GameTestHighlights.COLOR)
        assertEquals(0.16f, GameTestHighlights.TEXT_SCALE)
        assertEquals(emptyList(), highlights.extract(11001))
    }

    @Test
    fun `game test highlight replaces by absolute position`() {
        val highlights = GameTestHighlights()
        highlights.add(BlockPosition(10, 64, 20), BlockPosition(1, 2, 3), 0)
        highlights.add(BlockPosition(10, 64, 20), BlockPosition(4, 5, 6), 5000)
        assertEquals("4, 5, 6", highlights.extract(14000).single().text)
        highlights.clear()
        assertEquals(emptyList(), highlights.extract(14000))
    }
}
