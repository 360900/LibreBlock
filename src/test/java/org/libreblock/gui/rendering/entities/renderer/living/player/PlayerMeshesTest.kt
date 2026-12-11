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


package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Test vectors of rendering/entity-models behaviors 30 to 36 (player). */
class PlayerMeshesTest {

    @Test
    fun `wide player`() {
        val mesh = PlayerMeshes.WIDE
        assertEquals(0.9375f, PlayerRenderer.SCALE)
        val head = mesh.find("head")!!
        assertEquals(Vec3f.EMPTY, head.pivot)
        assertEquals(Vec3f(-4.0f, -8.0f, -4.0f), head.cubes[0].from)
        assertEquals(Vec3f(8.0f, 8.0f, 8.0f), head.cubes[0].size)
        val right = mesh.find("right_arm")!!
        assertEquals(Vec3f(-5.0f, 2.0f, 0.0f), right.pivot)
        assertEquals(Vec3f(-3.0f, -2.0f, -2.0f), right.cubes[0].from)
        assertEquals(Vec3f(4.0f, 12.0f, 4.0f), right.cubes[0].size)
        val left = mesh.find("left_arm")!!
        assertEquals(Vec2i(32, 48), left.cubes[0].textureOffset)
        assertFalse(left.cubes[0].mirror)
        val leftLeg = mesh.find("left_leg")!!
        assertEquals(Vec2i(16, 48), leftLeg.cubes[0].textureOffset)
        assertFalse(leftLeg.cubes[0].mirror)
    }

    @Test
    fun `slim player`() {
        val mesh = PlayerMeshes.SLIM
        val left = mesh.find("left_arm")!!
        val right = mesh.find("right_arm")!!
        assertEquals(Vec3f(3.0f, 12.0f, 4.0f), left.cubes[0].size)
        assertEquals(Vec3f(3.0f, 12.0f, 4.0f), right.cubes[0].size)
        assertEquals(Vec3f(5.0f, 2.0f, 0.0f), left.pivot)
        assertEquals(Vec2i(32, 48), left.cubes[0].textureOffset)
        assertEquals(Vec3f(-2.0f, -2.0f, -2.0f), right.cubes[0].from)
        assertEquals(Vec3f(-2.0f, -2.0f, -2.0f), mesh.find("right_sleeve")!!.cubes[0].from)
    }

    @Test
    fun `overlay parts`() {
        val mesh = PlayerMeshes.WIDE
        assertEquals(0.5f, mesh.find("hat")!!.cubes[0].inflate)
        assertEquals(Vec2i(48, 48), mesh.find("left_sleeve")!!.cubes[0].textureOffset)
        assertEquals(Vec2i(40, 32), mesh.find("right_sleeve")!!.cubes[0].textureOffset)
        assertEquals(Vec2i(0, 48), mesh.find("left_pants")!!.cubes[0].textureOffset)
        assertEquals(Vec2i(0, 32), mesh.find("right_pants")!!.cubes[0].textureOffset)
        assertEquals(Vec2i(16, 32), mesh.find("jacket")!!.cubes[0].textureOffset)
        assertEquals(0.25f, mesh.find("jacket")!!.cubes[0].inflate)
        assertEquals(Vec3f(-3.0f, -2.0f, -2.0f), mesh.find("right_sleeve")!!.cubes[0].from)
    }

    @Test
    fun `crouching player drops 0_125 blocks`() {
        assertEquals(-0.125f, PlayerMeshes.crouchOffset(1.0f))
    }

    @Test
    fun `fall flying scale cancels the cape lean`() {
        val scale = PlayerMeshes.flyingScale(10.0f)
        assertEquals(1.0f, scale)
        assertEquals(0.0f, PlayerMeshes.capeLean(1.0f, scale))
        assertEquals(100.0f, PlayerMeshes.capeLean(1.0f, 0.0f))
    }
}
