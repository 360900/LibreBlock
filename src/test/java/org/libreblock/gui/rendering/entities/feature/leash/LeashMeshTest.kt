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

package org.libreblock.gui.rendering.entities.feature.leash

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LeashMeshTest {
    @Test
    fun descendingSingleRope() {
        val vertices = rope(Vec3d(2.0, -1.0, 0.0))
        assertEquals(100, vertices.size)
        assertEquals(Vec3f(1.0f, -0.7f, 0.025f), vertices[24].first)
        assertEquals(Vec3f(1.0f, -0.75f, -0.025f), vertices[25].first)
        assertEquals(RGBAColor(89, 71, 53), vertices[24].second)
    }

    @Test
    fun ascendingSingleAndQuadRopes() {
        val delta = Vec3d(0.0, 2.0, 4.0)
        val single = rope(delta)
        assertEquals(Vec3f(-0.025f, 0.55f, 2.0f), single[24].first)
        assertEquals(Vec3f(0.025f, 0.5f, 2.0f), single[25].first)
        val taut = rope(delta, taut = true)
        assertEquals(Vec3f(-0.025f, 1.05f, 2.0f), taut[24].first)
        assertEquals(Vec3f(0.025f, 1.0f, 2.0f), taut[25].first)
    }

    @Test
    fun lightAndColourAcrossBothPasses() {
        val vertices = rope(Vec3d(2.0, -1.0, 0.0))
        assertEquals(listOf(14, 7, 0), listOf(1, 12, 23).map { vertices[2 * it].third.block })
        assertEquals(listOf(0, 7, 14), listOf(1, 12, 23).map { vertices[2 * it].third.sky })
        assertEquals(RGBAColor(127, 102, 76), vertices[2].second)
        assertEquals(RGBAColor(89, 71, 53), vertices[96].second)
        assertEquals(vertices[2].third, vertices[96].third)
    }

    @Test
    fun verticalRopeHasNoStripAndDeltaKeepsWorldPrecision() {
        assertTrue(rope(Vec3d(0.0, 2.0, 0.0)).isEmpty())
        val start = Vec3d(30_000_000.0, 0.0, 0.0)
        val vertices = rope(Vec3d(0.125, 0.0, 0.0), start = start)
        assertEquals(Vec3f(0.125f, 0.0f, -0.025f), vertices[49].first)
    }

    private fun rope(delta: Vec3d, taut: Boolean = false, start: Vec3d = Vec3d.EMPTY): List<Triple<Vec3f, RGBAColor, LightLevel>> = buildList {
        LeashMesh.vertices(start, start + delta, taut, LightLevel(15, 0), LightLevel(0, 15)) { point, color, light ->
            add(Triple(point, color, light))
        }
    }
}
