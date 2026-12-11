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


package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import kotlin.test.Test
import kotlin.test.assertEquals

/** Test vectors of rendering/entity-models behavior 154 (spear). */
class SpearAnimationTest {

    @Test
    fun `in out back`() {
        assertEquals(-0.0996818f, SpearAnimation.inOutBack(0.25f), 1.0E-6f)
        assertEquals(0.5f, SpearAnimation.inOutBack(0.5f), 1.0E-6f)
        assertEquals(1.0996818f, SpearAnimation.inOutBack(0.75f), 1.0E-6f)
    }

    @Test
    fun `fully raised spear arm`() {
        val use = SpearAnimation.Use(SpearAnimation.Kinetic(10.0f), 10.0f)
        assertEquals(1.0f, use.raise)
        assertEquals(-30.0f, -40.0f * use.raiseStart + 30.0f * use.raiseMiddle - 20.0f * use.raiseEnd)
    }

    @Test
    fun `half raised use item pose`() {
        val use = SpearAnimation.Use(SpearAnimation.Kinetic(10.0f), 5.0f)
        assertEquals(0.5f, use.raise)
        assertEquals(0.75f, use.sway)
        assertEquals(0.0f, use.back)
        assertEquals(1.0876975f, SpearAnimation.outBack(0.5f), 1.0E-6f)
        val forward = 2.0f
        val actual = MMat4f().apply { SpearAnimation.useItem(this, SpearAnimation.Kinetic(10.0f, forward = forward), 5.0f, 1.0f, 0.0f, 0.0f) }
        val expected = MMat4f().apply {
            translateAssign(Vec3f(0.0f, 0.0f, 0.0876975f * forward))
            translateAssign(Vec3f(0.0f, -0.03125f, 0.125f)); rotateXAssign(-EntityRenderLogic.rad(35.0f)); translateAssign(Vec3f(0.0f, 0.03125f, -0.125f))
            translateAssign(Vec3f(0.0f, 0.0f, 0.125f)); rotateYAssign(EntityRenderLogic.rad(-22.5f)); translateAssign(Vec3f(0.0f, 0.0f, -0.125f))
        }
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(expected[row, column], actual[row, column], 1.0E-5f)
    }

    @Test
    fun `stab swing at 0_2`() {
        assertEquals(1.0f, SpearAnimation.prepare(0.2f))
        assertEquals(1.0f, SpearAnimation.attack(0.2f))
        assertEquals(0.0f, SpearAnimation.retract(0.2f))
        val pose = ModelPose(EntityMesh.mesh(64, 64) { part("body"); part("head"); part("right_arm"); part("left_arm") })
        SpearAnimation.stab(pose, pose["right_arm"], 0.2f)
        assertEquals(EntityRenderLogic.rad(-30.0f), pose["right_arm"].pitch, 1.0E-6f)
    }

    @Test
    fun `stab item without kinetic data`() {
        val actual = MMat4f().apply { SpearAnimation.stabItem(this, 0.2f, 0.0f) }
        val expected = MMat4f().apply { translateAssign(Vec3f(0.0f, -0.125f, 0.125f)); rotateXAssign(-EntityRenderLogic.rad(70.0f)); translateAssign(Vec3f(0.0f, 0.125f, -0.125f)) }
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(expected[row, column], actual[row, column], 1.0E-5f)
    }
}
