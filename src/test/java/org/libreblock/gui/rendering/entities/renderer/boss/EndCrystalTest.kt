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


package org.libreblock.gui.rendering.entities.renderer.boss

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The end crystal of rendering/entity-models behavior 85. */
class EndCrystalTest {
    private val trig = 5e-4f

    private fun assertVec(expected: Vec3f, actual: Vec3f, delta: Float = 1e-5f) {
        assertEquals(expected.x, actual.x, delta, "x of $actual")
        assertEquals(expected.y, actual.y, delta, "y of $actual")
        assertEquals(expected.z, actual.z, delta, "z of $actual")
    }

    @Test
    fun meshes() {
        assertEquals(Vec3f(-4.0f), EndCrystalRenderer.GLASS_MESH.find("glass")!!.cubes.single().from)
        assertEquals(32, EndCrystalRenderer.CUBE_MESH.find("cube")!!.cubes.single().textureOffset.x)
        val base = EndCrystalRenderer.BASE_MESH.find("base")!!.cubes.single()
        assertEquals(Vec3f(-6.0f, 0.0f, -6.0f), base.from)
        assertEquals(Vec3f(12.0f, 4.0f, 12.0f), base.size)
        assertEquals(16, base.textureOffset.y)
        assertEquals(0.5f, EndCrystalRenderer.SHADOW)
    }

    @Test
    fun heightAndChain() {
        assertEquals(-1.1f, EndCrystalRenderer.height(0.0f), 1e-6f)
        for (t in listOf(3.0f, 17.5f, 99.0f)) assertTrue(EndCrystalRenderer.height(t) in -1.4f..-0.6f)
        val outer = EndCrystalRenderer.outer(MMat4f(), 0.0f)
        assertVec(Vec3f(0.0f, (24.0f - 8.8f) / 16.0f, 0.0f), outer.unsafe * Vec3f(0.0f))
        // the chained scales: a unit offset in the cube frame is 0.875 × 0.765625 long in the outer frame
        val cube = EndCrystalRenderer.cube(EndCrystalRenderer.inner(MMat4f(), 5.0f), 5.0f).unsafe
        val unit = cube * Vec3f(1.0f, 0.0f, 0.0f)
        assertEquals(0.875f * 0.765625f, sqrt(unit.x * unit.x + unit.y * unit.y + unit.z * unit.z), 1e-5f)
        val root = MMat4f().apply { EndCrystalRenderer.root(this) }.unsafe
        assertVec(Vec3f(2.0f, 1.0f, 0.0f), root * Vec3f(1.0f, 1.0f, 0.0f))
    }

    @Test
    fun beamOfLength32() {
        val t = 10.0f
        val quads = EndCrystalRenderer.beam(32.0f, t)
        assertEquals(8, quads.size)
        for (quad in quads) {
            for (vertex in quad) {
                val radius = sqrt(vertex.position.x * vertex.position.x + vertex.position.y * vertex.position.y)
                if (vertex.black) {
                    assertEquals(0.15f, radius, 1e-5f); assertEquals(0.0f, vertex.position.z); assertEquals(-0.01f * t, vertex.v, 1e-6f)
                } else {
                    assertEquals(0.75f, radius, 1e-5f); assertEquals(32.0f, vertex.position.z); assertEquals(1.0f - 0.01f * t, vertex.v, 1e-6f)
                }
            }
        }
        assertEquals(0.0f, quads[0][0].u); assertEquals(0.125f, quads[0][1].u); assertEquals(1.0f, quads[7][1].u)
        assertVec(Vec3f(0.0f, 0.15f, 0.0f), quads[0][0].position)
    }

    @Test
    fun beamPointsFromTheTargetToTheCrystal() {
        val matrix = MMat4f()
        val length = EndCrystalRenderer.beamTransform(matrix, Vec3f(-3.0f, -4.0f, 0.0f), 0.0f)
        assertEquals(5.0f, length, 1e-6f)
        assertVec(Vec3f(-3.0f, -2.0f, 0.0f), matrix.unsafe * Vec3f(0.0f))
        assertVec(Vec3f(0.0f, 2.0f, 0.0f), matrix.unsafe * Vec3f(0.0f, 0.0f, length), trig * 10)
    }

    @Test
    fun beamVerticesAreBlackAtTheTargetAndWhiteAtTheCrystal() {
        val vertices = EndCrystalRenderer.beamVertices(MMat4f().unsafe, 32.0f, 10.0f)
        assertEquals(32, vertices.size)
        for (vertex in vertices) {
            val black = vertex.position.z == 0.0f
            assertEquals(if (black) 0xFF000000.toInt() else -1, vertex.color)
            assertVec(Vec3f(0.0f, -1.0f, 0.0f), vertex.normal)
        }
    }

    @Test
    fun tubeEndsAtTheBobbingGlass() {
        // behavior 103 healing beam: deltas = crystal position + h - dragon position; the tube's far end is the outer glass centre
        val h = EndCrystalRenderer.height(0.0f)
        val matrix = MMat4f()
        val length = EndCrystalRenderer.tube(matrix, 10.0f, h, 0.0f)
        assertVec(Vec3f(0.0f, 2.0f, 0.0f), matrix.unsafe * Vec3f(0.0f))
        val glass = EndCrystalRenderer.outer(MMat4f().apply { EndCrystalRenderer.root(this) }, 0.0f).unsafe * Vec3f(0.0f)
        assertVec(Vec3f(10.0f, 0.0f, 0.0f) + glass, matrix.unsafe * Vec3f(0.0f, 0.0f, length), trig * 10)
        val normal = EndCrystalRenderer.beamVertices(matrix.unsafe, length, 0.0f).first().normal
        val axis = Vec3f(10.0f, h, 0.0f) / length
        assertEquals(0.0f, normal.x * axis.x + normal.y * axis.y + normal.z * axis.z, trig)
    }
}
