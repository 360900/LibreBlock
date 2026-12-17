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

package org.libreblock.gui.rendering.particle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.particle.ParticleTestUtil.Scripted
import org.libreblock.gui.rendering.particle.mesh.ParticleConsumer
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.particle.types.ShriekParticle
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** The drawing vectors of spec `rendering/particles`, rules 140 to 143. */
@Test(groups = ["particle"])
class ParticleDrawTest {

    private class Quad(val x: Double, val y: Double, val z: Double, val right: Vec3f, val up: Vec3f, val light: Int, val u0: Float, val u1: Float, val v0: Float, val v1: Float) {

        /** The corners in the geometry shader's emission order, paired with their texture coordinates. */
        fun corners() = listOf(1.0f to -1.0f, 1.0f to 1.0f, -1.0f to 1.0f, -1.0f to -1.0f).map { (a, b) ->
            Vec3d(x + right.x * a + up.x * b, y + right.y * a + up.y * b, z + right.z * a + up.z * b) to Pair(if (a > 0) u1 else u0, if (b > 0) v0 else v1)
        }

        /** The front-face normal; a quad is culled when the camera lies behind it. */
        fun normal() = right cross up
    }

    private class Capture(front: Vec3f) : ParticleConsumer(mapOf(ParticleMeshLayer.PARTICLES_OPAQUE to null, ParticleMeshLayer.PARTICLES_TRANSLUCENT to null), Vec3d.EMPTY, ParticleRenderer.vectors(front).first, ParticleRenderer.vectors(front).second, ParticleRenderer.vectors(front).third, ParticleRenderer.UP, { _, _ -> null }) {
        val quads = mutableListOf<Quad>()

        override fun quad(particle: BillboardParticle, partial: Float, x: Double, y: Double, z: Double, rightX: Float, rightY: Float, rightZ: Float, upX: Float, upY: Float, upZ: Float, light: Int, texture: Texture?) {
            quads += Quad(x, y, z, Vec3f(rightX, rightY, rightZ), Vec3f(upX, upY, upZ), light, particle.u0, particle.u1, particle.v0, particle.v1)
        }
    }

    private class Billboard(session: org.libreblock.protocol.network.session.play.PlaySession) : BillboardParticle(session, 0.0, 0.0, 5.0, Vec3d.EMPTY, Scripted()) {
        init {
            quadSize = 0.5f
            u0 = 0.25f; u1 = 0.5f; v0 = 0.0f; v1 = 0.125f
        }
    }

    private fun assertVector(actual: Vec3d, x: Double, y: Double, z: Double) {
        assertEquals(actual.x, x, 1.0E-6); assertEquals(actual.y, y, 1.0E-6); assertEquals(actual.z, z, 1.0E-6)
    }

    private fun assertCorners(quad: Quad, vararg expected: Pair<Vec3d, Pair<Float, Float>>) {
        val corners = quad.corners()
        for ((index, corner) in corners.withIndex()) {
            assertVector(corner.first, expected[index].first.x, expected[index].first.y, expected[index].first.z)
            assertEquals(corner.second, expected[index].second)
        }
    }

    fun `camera facing billboard`() {
        val session = ParticleTestUtil.session()
        val capture = Capture(Vec3f(0.0f, 0.0f, 1.0f))
        Billboard(session).render(capture, 0.0f)
        assertCorners(capture.quads.single(),
            Vec3d(-0.5, -0.5, 5.0) to (0.5f to 0.125f),
            Vec3d(-0.5, 0.5, 5.0) to (0.5f to 0.0f),
            Vec3d(0.5, 0.5, 5.0) to (0.25f to 0.0f),
            Vec3d(0.5, -0.5, 5.0) to (0.25f to 0.125f),
        )
    }

    fun `rolled billboard`() {
        val session = ParticleTestUtil.session()
        val capture = Capture(Vec3f(0.0f, 0.0f, 1.0f))
        Billboard(session).apply { roll = (Math.PI / 2).toFloat(); previousRoll = roll }.render(capture, 0.0f)
        assertCorners(capture.quads.single(),
            Vec3d(-0.5, 0.5, 5.0) to (0.5f to 0.125f),
            Vec3d(0.5, 0.5, 5.0) to (0.5f to 0.0f),
            Vec3d(0.5, -0.5, 5.0) to (0.25f to 0.0f),
            Vec3d(-0.5, -0.5, 5.0) to (0.25f to 0.125f),
        )
    }

    fun `shriek culls its back quad`() {
        val session = ParticleTestUtil.session()
        val shriek = ShriekParticle(session, 0.0, 64.0, 0.0, Scripted(), 0).apply { age = 15 }
        val capture = Capture(Vec3f(0.0f, 0.0f, 1.0f))
        shriek.render(capture, 0.0f)
        assertEquals(capture.quads.size, 2)
        val (first, second) = capture.quads
        val normal = first.normal().normalize()
        assertEquals(normal.x, 0.0f, 1.0E-6f); assertEquals(normal.y, 0.8660254f, 1.0E-5f); assertEquals(normal.z, 0.5f, 1.0E-5f)
        fun facing(quad: Quad, x: Double, y: Double, z: Double) = quad.normal().let { it.x * (x - quad.x) + it.y * (y - quad.y) + it.z * (z - quad.z) } > 0.0
        assertEquals(facing(first, 0.0, 69.0, 3.0) to facing(second, 0.0, 69.0, 3.0), true to false)
        assertEquals(facing(first, 0.0, 59.0, -3.0) to facing(second, 0.0, 59.0, -3.0), false to true)
    }

    fun `lightmap sample point`() {
        val sample = ParticleLight.sample(15728880)
        assertEquals(sample[0], 0.96875f); assertEquals(sample[1], 0.96875f)
    }

    fun `alpha discard`() {
        assertEquals(BillboardParticle.byte(0.15f), 38)
        assertEquals(ParticleLight.discarded(38, 0.5f), true)
        assertEquals(ParticleLight.discarded(38, 1.0f), false)
        assertEquals(BillboardParticle.byte(0.1f), 25)
        assertEquals(ParticleLight.discarded(25, 1.0f), true)
        assertEquals(ParticleLight.discarded(255, 0.0f), true)
    }
}
