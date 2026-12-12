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


package org.libreblock.gui.rendering.entities.feature.hitbox

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.shapes.aabb.AABB

/** Spec rendering/camera rules 65 to 69. */
class HitboxGeometryTest {

    private fun assertVec(expected: Vec3d, actual: Vec3d) {
        assertEquals(expected.x, actual.x, 1.0E-9)
        assertEquals(expected.y, actual.y, 1.0E-9)
        assertEquals(expected.z, actual.z, 1.0E-9)
    }

    @Test
    fun colors() {
        assertEquals(0xFFFFFFFF.toInt(), HitboxGeometry.WHITE.argb)
        assertEquals(0xFFFFFF00.toInt(), HitboxGeometry.YELLOW.argb)
        assertEquals(0xFFFF0000.toInt(), HitboxGeometry.RED.argb)
        assertEquals(0xFF3FFF00.toInt(), HitboxGeometry.DRAGON.argb)
        assertEquals(0xFF0000FF.toInt(), HitboxGeometry.BLUE.argb)
    }

    @Test
    fun eye() {
        val box = HitboxGeometry.eye(AABB(0.2, 64.0, 0.2, 0.8, 65.8, 0.8), 1.62)
        assertEquals(AABB(0.2, 65.61, 0.2, 0.8, 65.63, 0.8).min.y, box.min.y, 1.0E-9)
        assertEquals(65.63, box.max.y, 1.0E-9)
        assertEquals(0.2, box.min.x)
        assertEquals(0.8, box.max.z)
    }

    @Test
    fun `dragon part box follows its own interpolation`() {
        // rule 68: the part's box moved by interpolated minus current position, here old (0, 70, -6) to current (0, 70, -6.5) at partial 0.25
        val box = HitboxGeometry.part(AABB(-0.5, 70.0, -7.0, 0.5, 71.0, -6.0), Vec3d(0.0, 70.0, -6.0), Vec3d(0.0, 70.0, -6.5), 0.25f)
        assertVec(Vec3d(-0.5, 70.0, -6.625), box.min)
        assertVec(Vec3d(0.5, 71.0, -5.625), box.max)
    }

    @Test
    fun riding() {
        val box = HitboxGeometry.riding(Vec3d(1.0, 64.5, 2.0), 1.375, 0.6)
        assertVec(Vec3d(0.7, 64.5, 1.7), box.min)
        assertVec(Vec3d(1.3, 64.5625, 2.3), box.max)
    }

    @Test
    fun `arrow along x`() {
        val lines = HitboxGeometry.arrow(Vec3d(0.0, 1.0, 0.0), Vec3d(1.0, 0.0, 0.0))
        assertEquals(5, lines.size)
        val tip = Vec3d(2.0, 1.0, 0.0)
        assertVec(tip, lines[0].second)
        assertVec(Vec3d(1.8, 1.2, 0.0), lines[1].first)
        assertVec(Vec3d(1.8, 0.8, 0.0), lines[2].first)
        assertVec(Vec3d(1.8, 1.0, 0.2), lines[3].first)
        assertVec(Vec3d(1.8, 1.0, -0.2), lines[4].first)
        for (line in lines.drop(1)) assertVec(tip, line.second)
    }

    @Test
    fun `arrow along z`() {
        val lines = HitboxGeometry.arrow(Vec3d.EMPTY, Vec3d(0.0, 0.0, 1.0))
        assertVec(Vec3d(0.0, 0.2, 1.8), lines[1].first)
        assertVec(Vec3d(0.0, -0.2, 1.8), lines[2].first)
    }

    @Test
    fun `arrow backwards`() {
        val lines = HitboxGeometry.arrow(Vec3d.EMPTY, Vec3d(-1.0, 0.0, 0.0))
        assertEquals(-1.8, lines[1].first.x, 1.0E-9)
    }
}
