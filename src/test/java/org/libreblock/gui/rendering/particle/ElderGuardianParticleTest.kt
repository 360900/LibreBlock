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

package org.libreblock.gui.rendering.particle

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.particle.types.ElderGuardianParticle

/** The camera-space pose and alpha of the elder guardian particle (rendering/particles rule 126). */
class ElderGuardianParticleTest {

    private fun transform(matrix: Mat4f, x: Float, y: Float, z: Float) = Vec3f(
        matrix[0, 0] * x + matrix[0, 1] * y + matrix[0, 2] * z + matrix[0, 3],
        matrix[1, 0] * x + matrix[1, 1] * y + matrix[1, 2] * z + matrix[1, 3],
        matrix[2, 0] * x + matrix[2, 1] * y + matrix[2, 2] * z + matrix[2, 3],
    )

    private fun assertVec(expected: Vec3f, actual: Vec3f) {
        assertEquals(expected.x, actual.x, 1.0E-4f)
        assertEquals(expected.y, actual.y, 1.0E-4f)
        assertEquals(expected.z, actual.z, 1.0E-4f)
    }

    @Test
    fun `camera space pose`() {
        val identity = Mat4f()
        assertVec(Vec3f(0.0f, 0.2382979f, -1.4893617f), transform(ElderGuardianParticle.matrix(identity, 0.4f).unsafe, 0.0f, 0.0f, 0.0f))
        assertVec(Vec3f(0.0f, 1.408978f, -0.538307f), transform(ElderGuardianParticle.matrix(identity, 0.0f).unsafe, 0.0f, 0.0f, 0.0f))
    }

    @Test
    fun `pose follows the camera`() {
        val eye = Vec3f(10.0f, 70.0f, -4.0f)
        val view = CameraUtil.lookAt(eye, eye + Vec3f(1.0f, 0.0f, 0.0f), Vec3f(0.0f, 1.0f, 0.0f))
        val world = transform(ElderGuardianParticle.matrix(view, 0.4f).unsafe, 0.0f, 0.0f, 0.0f)
        assertVec(Vec3f(10.0f + 1.4893617f, 70.0f + 0.2382979f, -4.0f), world)
        assertVec(Vec3f(0.0f, 0.2382979f, -1.4893617f), transform(view, world.x, world.y, world.z))
    }

    @Test
    fun alpha() {
        assertEquals(0.05f, ElderGuardianParticle.alpha(0.0f), 1.0E-6f)
        assertEquals(0.55f, ElderGuardianParticle.alpha(0.5f), 1.0E-6f)
    }
}
