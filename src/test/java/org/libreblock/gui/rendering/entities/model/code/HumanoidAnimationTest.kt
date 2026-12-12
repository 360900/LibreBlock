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

import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.scaled
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidMeshes
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals

/** Test vectors of rendering/entity-models behaviors 22 and 45 (zombie and skeleton arms). */
class HumanoidAnimationTest {
    private val pi = PI.toFloat()

    private fun pose() = ModelPose(HumanoidMeshes.humanoid()).apply { reset() }

    private fun zombie(aggressive: Boolean, raised: Boolean, swing: Float): ModelPose {
        val pose = pose()
        HumanoidAnimation.zombieArms(pose, aggressive, raised, swing)
        HumanoidAnimation.bob(pose, Arms.RIGHT, 0.0f)
        HumanoidAnimation.bob(pose, Arms.LEFT, 0.0f)
        return pose
    }

    @Test
    fun `aggressive zombie at rest`() {
        val pose = zombie(true, true, 0.0f)
        assertEquals(-pi / 1.5f, pose["right_arm"].pitch, 1.0E-5f)
        assertEquals(-pi / 1.5f, pose["left_arm"].pitch, 1.0E-5f)
        assertEquals(-0.1f, pose["right_arm"].yaw, 1.0E-5f)
        assertEquals(0.1f, pose["left_arm"].yaw, 1.0E-5f)
        assertEquals(0.1f, pose["right_arm"].roll, 1.0E-5f)
        assertEquals(-0.1f, pose["left_arm"].roll, 1.0E-5f)
    }

    @Test
    fun `aggressive zombie mid swing`() {
        val pose = zombie(true, true, 0.5f)
        val pitch = -pi / 1.5f + 1.2f - 0.4f * 0.7071068f // the vector's formula; its printed −1.177249 is a rounding slip of −1.1772378
        assertEquals(pitch, pose["right_arm"].pitch, 1.0E-5f)
        assertEquals(pitch, pose["left_arm"].pitch, 1.0E-5f)
        assertEquals(0.5f, pose["right_arm"].yaw, 1.0E-5f)
        assertEquals(-0.5f, pose["left_arm"].yaw, 1.0E-5f)
        assertEquals(0.1f, pose["right_arm"].roll, 1.0E-5f)
        assertEquals(-0.1f, pose["left_arm"].roll, 1.0E-5f)
    }

    @Test
    fun `baby zombie holding an item mid swing`() {
        val pose = zombie(true, false, 0.5f)
        assertEquals(-1.482843f, pose["right_arm"].pitch, 1.0E-5f)
        assertEquals(0.7f, pose["right_arm"].yaw, 1.0E-5f)
        assertEquals(-0.7f, pose["left_arm"].yaw, 1.0E-5f)
        assertEquals(0.1f, pose["right_arm"].roll, 1.0E-5f)
        assertEquals(-1.482843f, pose["left_arm"].pitch, 1.0E-5f)
        assertEquals(-0.1f, pose["left_arm"].roll, 1.0E-5f)
    }

    @Test
    fun `standard biped walk`() {
        val pose = pose()
        HumanoidAnimation.walk(pose, 0.0f, 1.0f)
        assertEquals(-1.0f, pose["right_arm"].pitch, 1.0E-5f)
        assertEquals(1.0f, pose["left_arm"].pitch, 1.0E-5f)
        assertEquals(1.4f, pose["right_leg"].pitch, 1.0E-5f)
        assertEquals(-1.4f, pose["left_leg"].pitch, 1.0E-5f)
        assertEquals(0.005f, pose["right_leg"].yaw)
        assertEquals(-0.005f, pose["left_leg"].roll)
    }

    @Test
    fun `humanoid mesh scales`() {
        assertEquals(-1.501f, HumanoidMeshes.humanoid(scale = 1.0625f).find("root")!!.pivot.y, 1.0E-4f)
        assertEquals(-120.08f, HumanoidMeshes.humanoid(scale = 6.0f).find("root")!!.pivot.y, 1.0E-3f)
        assertEquals(-4.8032f, HumanoidMeshes.humanoid(scale = 1.2f).find("root")!!.pivot.y, 1.0E-4f)
        assertEquals(1.501f, HumanoidMeshes.humanoid(scale = 0.9375f).find("root")!!.pivot.y, 1.0E-4f)
        val twice = HumanoidMeshes.humanoid(scale = 4.0f).scaled(0.2375f).find("root")!!
        assertEquals(0.95f, twice.scale.x, 1.0E-5f)
        assertEquals(1.2008f, twice.pivot.y, 1.0E-3f)
    }

    @Test
    fun `swim arm targets`() {
        val start = HumanoidAnimation.swimArms(0.0f)
        assertEquals(pi, start[2], 1.0E-5f)
        val end = HumanoidAnimation.swimArms(22.0f)
        assertEquals(pi / 2.0f, end[0], 1.0E-5f)
    }
}
