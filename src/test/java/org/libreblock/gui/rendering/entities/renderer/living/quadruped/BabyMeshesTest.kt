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

package org.libreblock.gui.rendering.entities.renderer.living.quadruped

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.ModelCube
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import kotlin.test.Test
import kotlin.test.assertEquals

/** Baby model geometry test vectors of rendering/entity-models (cow, pig, sheep, rabbit, polar bear and goat). */
class BabyMeshesTest {
    private val legs = listOf("right_front_leg", "left_front_leg", "right_hind_leg", "left_hind_leg")

    private fun assertVec(x: Float, y: Float, z: Float, actual: Vec3f) {
        assertEquals(x, actual.x, 1e-4f); assertEquals(y, actual.y, 1e-4f); assertEquals(z, actual.z, 1e-4f)
    }

    private fun BlockEntityModel.pivot(part: String) = find(part)!!.pivot
    private fun BlockEntityModel.cube(part: String, index: Int = 0): ModelCube = find(part)!!.cubes[index]

    private fun BlockEntityModel.assertLegs(size: Vec3f, y: Float) {
        for (leg in legs) {
            assertEquals(size, cube(leg).size, leg)
            assertEquals(y, pivot(leg).y, leg)
        }
    }

    @Test
    fun babyCow() {
        val mesh = FarmMeshes.babyCow()
        assertVec(0.0f, 13.569f, -5.1667f, mesh.pivot("head"))
        assertVec(3.0f, 19.0f, -5.0f, mesh.pivot("body"))
        mesh.assertLegs(Vec3f(3.0f, 6.0f, 3.0f), 18.0f)
    }

    @Test
    fun babyPig() {
        val mesh = FarmMeshes.babyPig()
        assertEquals(Vec3f(7.0f, 6.0f, 9.0f), mesh.cube("body").size)
        assertVec(0.0f, 19.0f, 0.5f, mesh.pivot("body"))
        assertEquals(Vec3f(7.0f, 6.0f, 6.0f), mesh.cube("head").size)
        assertVec(0.0f, 19.0f, -2.0f, mesh.pivot("head"))
        mesh.assertLegs(Vec3f(2.0f, 2.0f, 2.0f), 22.0f)
    }

    @Test
    fun babySheep() {
        val mesh = FarmMeshes.babySheep()
        assertEquals(Vec3f(6.0f, 4.0f, 9.0f), mesh.cube("body").size)
        assertVec(0.0f, 17.0f, 0.5f, mesh.pivot("body"))
        assertEquals(Vec3f(5.0f, 5.0f, 5.0f), mesh.cube("head").size)
        assertVec(0.0f, 15.5f, -2.5f, mesh.pivot("head"))
        mesh.assertLegs(Vec3f(2.0f, 5.0f, 2.0f), 19.0f)
    }

    @Test
    fun babyRabbit() {
        val mesh = PetMeshes.babyRabbit()
        assertVec(0.0f, 23.0f, 1.6f, mesh.pivot("body"))
        val body = mesh.cube("body_cube")
        assertEquals(Vec3f(4.0f, 3.0f, 6.0f), body.size)
        assertEquals(Vec3f(-2.0f, -2.0f, -3.0f), body.from)
        assertEquals(Vec2i(0, 8), body.textureOffset)
        assertVec(0.0f, -2.0f, -1.6f, mesh.pivot("body_cube"))
        assertEquals(Vec3f(5.0f, 4.0f, 4.0f), mesh.cube("head").size)
        assertVec(0.0f, -5.0f, -2.6f, mesh.pivot("head"))
        val tail = mesh.cube("tail_cube")
        assertVec(-1.4f, -2.0268f, -1.0177f, tail.from)
        assertEquals(Vec2i(0, 21), tail.textureOffset)
        assertVec(-0.1f, 0.0f, 0.0f, mesh.pivot("tail_cube"))
    }

    @Test
    fun babyPolarBear() {
        val mesh = PetMeshes.babyPolarBear()
        val body = mesh.cube("body")
        assertEquals(Vec3f(8.0f, 7.0f, 12.0f), body.size)
        assertVec(-4.0f, -3.5f, -6.0f, body.from)
        assertVec(0.0f, 17.5f, 0.0f, mesh.pivot("body"))
        assertVec(0.0f, 18.625f, -5.75f, mesh.pivot("head"))
        val leg = mesh.cube("right_hind_leg")
        assertEquals(Vec3f(3.0f, 3.0f, 3.0f), leg.size)
        assertEquals(Vec2i(0, 34), leg.textureOffset)
        assertVec(-2.5f, 21.5f, 4.5f, mesh.pivot("right_hind_leg"))
    }

    @Test
    fun babyGoat() {
        val mesh = PetMeshes.babyGoat()
        assertVec(0.0f, 15.5f, -3.0f, mesh.pivot("head"))
        val head = mesh.cube("head")
        assertEquals(Vec3f(4.0f, 4.0f, 6.0f), head.size)
        assertVec(-2.0f, -3.8126f, -5.1548f, head.from)
        assertVec(0.0f, 17.8f, 0.0f, mesh.pivot("body"))
        mesh.assertLegs(Vec3f(2.0f, 5.0f, 2.0f), 19.5f)
    }
}
