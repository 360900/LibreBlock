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


package org.libreblock.gui.rendering.entities.renderer.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Primed TNT of rendering/entity-models behavior 85. */
class PrimedTNTTest {

    private fun assertVec(expected: Vec3f, actual: Vec3f, delta: Float = 1e-5f) {
        assertEquals(expected.x, actual.x, delta, "x of $actual")
        assertEquals(expected.y, actual.y, delta, "y of $actual")
        assertEquals(expected.z, actual.z, delta, "z of $actual")
    }

    @Test
    fun fuseRemaining4() {
        assertEquals(0.03888f, TNTRenderLogic.swell(4.0f), 1e-7f)
        assertTrue(TNTRenderLogic.flashes(4.0f))
        val matrix = MMat4f().apply { TNTRenderLogic.transform(this, 4.0f) }.unsafe
        // scale 1.03888 about the lifted origin; the block is centred on X and Z
        assertVec(Vec3f(-0.5f * 1.03888f, 0.5f - 0.5f * 1.03888f, -0.5f * 1.03888f), matrix * Vec3f(0.0f))
        assertVec(Vec3f(0.5f * 1.03888f, 0.5f + 0.5f * 1.03888f, 0.5f * 1.03888f), matrix * Vec3f(1.0f))
    }

    @Test
    fun fuseRemainingNegative() {
        assertEquals(0.3f, TNTRenderLogic.swell(-0.5f), 1e-7f)
        assertFalse(TNTRenderLogic.flashes(-0.5f))
        val matrix = MMat4f().apply { TNTRenderLogic.transform(this, -0.5f) }.unsafe
        assertVec(Vec3f(0.65f, 0.5f + 0.65f, 0.65f), matrix * Vec3f(1.0f))
    }

    @Test
    fun unswelledPlacement() {
        assertEquals(4.5f, PrimedTNTEntityRenderer.fuseRemaining(4, 0.5f))
        val matrix = MMat4f().apply { TNTRenderLogic.transform(this, 20.0f) }.unsafe
        assertVec(Vec3f(-0.5f, 0.0f, -0.5f), matrix * Vec3f(0.0f))
        assertVec(Vec3f(0.5f, 1.0f, 0.5f), matrix * Vec3f(1.0f))
        assertFalse(TNTRenderLogic.flashes(5.0f))
        assertEquals(0.5f, TNTRenderLogic.SHADOW)
    }
}
