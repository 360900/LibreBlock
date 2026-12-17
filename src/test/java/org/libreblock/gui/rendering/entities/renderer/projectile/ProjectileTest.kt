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


package org.libreblock.gui.rendering.entities.renderer.projectile

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Projectile models of rendering/entity-models behavior 83. */
class ProjectileTest {
    private val trig = 5e-4f

    private fun assertVec(expected: Vec3f, actual: Vec3f, delta: Float = 1e-5f) {
        assertEquals(expected.x, actual.x, delta, "x of $actual")
        assertEquals(expected.y, actual.y, delta, "y of $actual")
        assertEquals(expected.z, actual.z, delta, "z of $actual")
    }

    @Test
    fun arrowMesh() {
        val root = ArrowRenderer.MESH.find(EntityMesh.ROOT)!!
        assertEquals(Vec3f(0.9f), root.scale)
        assertEquals(Vec3f.EMPTY, root.pivot)
        val back = ArrowRenderer.MESH.find("back")!!
        assertEquals(Vec3f(-11.0f, 0.0f, 0.0f), back.pivot)
        assertEquals(Vec3f(0.8f), back.scale)
        assertEquals((PI / 4).toFloat(), back.rotation.x, 1e-6f)
        assertEquals(Vec3f(0.0f, 5.0f, 5.0f), back.cubes.single().size)
        assertEquals(1.0f, back.cubes.single().vScale)
        val cross = ArrowRenderer.MESH.find("cross_2")!!
        assertEquals((3 * PI / 4).toFloat(), cross.rotation.x, 1e-6f)
        assertEquals(Vec3f(-12.0f, -2.0f, 0.0f), cross.cubes.single().from)
        assertEquals(0.8f, cross.cubes.single().vScale)
        assertEquals(1.0f, cross.cubes.single().uScale)
        assertEquals("projectiles/arrow_spectral", ArrowRenderer.SPECTRAL.texture)
        assertEquals("projectiles/arrow_tipped", ArrowRenderer.TIPPED.texture)
    }

    @Test
    fun arrowShakeAndTurn() {
        assertEquals(0.0f, ArrowRenderer.shakeRoll(0.0f))
        assertEquals(0.0f, ArrowRenderer.shakeRoll(-0.5f))
        assertEquals(Math.toRadians(-sin(6.5 * 3) * 6.5).toFloat(), ArrowRenderer.shakeRoll(6.5f), 1e-5f)
        val pose = ModelPose(ArrowRenderer.MESH)
        assertEquals(0.9f, pose[EntityMesh.ROOT].sx)

        // yaw 90 and pitch 0 leave the model unturned; yaw 0 turns +X to +Z
        assertVec(Vec3f(1.0f, 0.0f, 0.0f), MMat4f().apply { ArrowRenderer.turn(this, 90.0f, 0.0f) }.unsafe * Vec3f(1.0f, 0.0f, 0.0f), trig)
        assertVec(Vec3f(0.0f, 0.0f, 1.0f), MMat4f().apply { ArrowRenderer.turn(this, 0.0f, 0.0f) }.unsafe * Vec3f(1.0f, 0.0f, 0.0f), trig)
        assertVec(Vec3f(0.0f, 1.0f, 0.0f), MMat4f().apply { ArrowRenderer.turn(this, 90.0f, 90.0f) }.unsafe * Vec3f(1.0f, 0.0f, 0.0f), trig)
    }

    @Test
    fun trident() {
        val pole = TridentRenderer.MESH.find("pole")!!
        assertEquals(Vec3f(-0.5f, 2.0f, -0.5f), pole.cubes.single().from)
        assertEquals(Vec3f(1.0f, 25.0f, 1.0f), pole.cubes.single().size)
        assertEquals(4, pole.children.size)
        val right = TridentRenderer.MESH.find("right_spike")!!.cubes.single()
        assertTrue(right.mirror)
        assertEquals(Vec3f(1.5f, -3.0f, -0.5f), right.from)
        assertEquals(Vec3f(-0.5f, -4.0f, -0.5f), TridentRenderer.MESH.find("middle_spike")!!.cubes.single().from)
        // yaw 90, pitch 0: the pole (model +Y) turns to −X
        assertVec(Vec3f(-1.0f, 0.0f, 0.0f), MMat4f().apply { TridentRenderer.turn(this, 90.0f, 0.0f) }.unsafe * Vec3f(0.0f, 1.0f, 0.0f), trig)
    }

    @Test
    fun shulkerBullet() {
        val main = ShulkerBulletRenderer.MESH.find("main")!!
        assertEquals(3, main.cubes.size)
        assertEquals(Vec3f(-4.0f, -1.0f, -4.0f), main.cubes[2].from)
        assertEquals(20, main.cubes[2].textureOffset.x)
        // age 0: Y by 0, X by 180, Z by 0 degrees, then scale −0.5, −0.5, 0.5 after the 0.15 lift
        val matrix = MMat4f().apply { ShulkerBulletRenderer.transform(this, 0.0f) }.unsafe
        assertVec(Vec3f(-0.5f, 0.65f, -0.5f), matrix * Vec3f(1.0f), trig)
    }

    @Test
    fun windCharge() {
        val wind = WindChargeRenderer.MESH.find("wind")!!
        assertEquals(-0.7854f, wind.rotation.y)
        assertEquals(Vec3f(8.0f, 2.0f, 8.0f), wind.cubes[0].size)
        assertEquals(15, wind.cubes[0].textureOffset.x)
        assertEquals(Vec3f(4.0f, 4.0f, 4.0f), WindChargeRenderer.MESH.find("core")!!.cubes.single().size)
        val pose = ModelPose(WindChargeRenderer.MESH)
        WindChargeRenderer.animate(pose, 2.0f)
        assertEquals(Math.toRadians(-32.0).toFloat(), pose["core"].yaw, 1e-6f)
        assertEquals(Math.toRadians(32.0).toFloat(), pose["wind"].yaw, 1e-6f)
    }

    @Test
    fun `wind charge scrolls its texture along U`() {
        assertEquals(0.3f, WindChargeRenderer.scroll(10.0f), 1e-6f)
        assertEquals(0.2f, WindChargeRenderer.scroll(40.0f), 1e-5f)
    }

    @Test
    fun llamaSpit() {
        val cubes = LlamaSpitRenderer.MESH.find("main")!!.cubes
        assertEquals(7, cubes.size)
        assertEquals(Vec3f(-4.0f, 0.0f, 0.0f), cubes[0].from)
        assertEquals(Vec3f(0.0f, 0.0f, 2.0f), cubes[6].from)
        assertVec(Vec3f(0.0f, 0.15f, 0.0f), MMat4f().apply { LlamaSpitRenderer.transform(this, 10.0f, 20.0f) }.unsafe * Vec3f(0.0f))
    }
}
