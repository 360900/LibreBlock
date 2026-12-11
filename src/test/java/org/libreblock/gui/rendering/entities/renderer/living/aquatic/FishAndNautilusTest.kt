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

package org.libreblock.gui.rendering.entities.renderer.living.aquatic

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.entities.animal.water.TropicalFish
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Spec vectors and geometry checks for the nautilus, zombie nautilus, cod, salmon, tropical fish and pufferfish (behaviors 4, 77, 118 and 119). */
class FishAndNautilusTest {
    private val deg = (PI / 180.0).toFloat()

    @Test
    fun nautilusMeshes() {
        val adult = NautilusRenderer.ADULT
        assertEquals(Vec3f(0.0f, 29.0f, -6.0f), adult.find("nautilus_root")!!.pivot)
        assertEquals(3, adult.find("shell")!!.cubes.size)
        assertNull(adult.find("corals"))
        assertNotNull(adult.find("body")!!.children["lower_mouth"])
        assertEquals(-0.001f, adult.find("upper_mouth")!!.cubes.single().inflate)

        val armor = NautilusRenderer.BODY.mesh.find("shell")!!.cubes
        assertEquals(listOf(0.01f, 0.01f, 0.0f), armor.map { it.inflate })
        val saddle = NautilusRenderer.SADDLE.mesh.find("shell")!!.cubes.single()
        assertEquals(0.2f, saddle.inflate)
        assertEquals(Vec3f(14.0f, 10.0f, 16.0f), saddle.size)
        assertNotNull(NautilusRenderer.SADDLE.mesh.find("inner_mouth"))

        val corals = NautilusRenderer.CORAL.find("shell")!!.children.getValue("corals")
        assertEquals(Vec3f(8.0f, 4.5f, -8.0f), corals.pivot)
        assertEquals(listOf("yellow_coral", "pink_coral", "blue_coral", "red_coral"), corals.children.keys.toList())
        assertEquals(1, corals.children.getValue("pink_coral").cubes.size)

        val baby = NautilusRenderer.BABY
        assertEquals(Vec3f(-0.5f, 28.0f, -0.5f), baby.find("nautilus_root")!!.pivot)
        assertEquals(Vec3f(0.0f, -0.01f, 3.9f), baby.find("lower_mouth")!!.pivot)
        assertEquals(0.7f, NautilusRenderer.SHADOW)
    }

    @Test
    fun nautilusSwimming() {
        val pose = ModelPose(NautilusRenderer.ADULT)
        NautilusAnimation.animate(pose, 25.0f, -4.0f, 0.0f, 0.0f, 25.0f)
        assertEquals(10.0f * deg, pose["body"].yaw, 1e-5f)
        assertEquals(-4.0f * deg, pose["body"].pitch, 1e-5f)
        // (0 + 25 / 5) × 50 × 2 = 500 ms; amplitude min(1, (0 + 0.2) × 3) = 0.6
        assertEquals(30.0f * 0.6f * deg, pose["upper_mouth"].pitch, 1e-5f)
        assertEquals(-30.0f * 0.6f * deg, pose["lower_mouth"].pitch, 1e-5f)
        assertEquals(1.0f + 0.2f * 0.6f, pose["body"].sz, 1e-5f)
        assertEquals(1.0f - 0.2f * 0.6f, pose["inner_mouth"].sx, 1e-5f)

        pose.reset()
        NautilusAnimation.animate(pose, -30.0f, 30.0f, 0.0f, 1.0f, 25.0f)
        assertEquals(-10.0f * deg, pose["body"].yaw, 1e-5f)
        assertEquals(10.0f * deg, pose["body"].pitch, 1e-5f)
        assertEquals(30.0f * deg, pose["upper_mouth"].pitch, 1e-5f)
    }

    @Test
    fun fishShadows() {
        assertEquals(0.3f, EntityRenderLogic.shadowRadius(CodRenderer.SHADOW))
        assertEquals(0.4f, EntityRenderLogic.shadowRadius(SalmonRenderer.SHADOW))
        assertEquals(0.15f, EntityRenderLogic.shadowRadius(TropicalFishRenderer.SHADOW))
        assertEquals(0.1f, PufferfishRenderer.shadowRadius(0), 1e-6f)
        assertEquals(0.2f, PufferfishRenderer.shadowRadius(1), 1e-6f)
        assertEquals(0.3f, PufferfishRenderer.shadowRadius(2), 1e-6f)
    }

    @Test
    fun codInAndOutOfWater() {
        val age = 2.6179939f
        assertEquals(4.3f, FishAnimation.turn(FishAnimation.Kind.COD, age, true), 1e-5f)
        assertEquals(4.3f, FishAnimation.turn(FishAnimation.Kind.COD, age, false), 1e-5f)
        assertEquals(Vec3f(0.1f, 0.1f, -0.1f), FishAnimation.landOffset(FishAnimation.Kind.COD))
        val pose = ModelPose(CodRenderer.MODEL.mesh)
        FishAnimation.tail(pose, "tail_fin", age, true)
        assertEquals(-0.45f, pose["tail_fin"].yaw, 1e-5f)
        FishAnimation.tail(pose, "tail_fin", age, false)
        assertEquals(-0.675f, pose["tail_fin"].yaw, 1e-5f)

        val expected = MMat4f().apply {
            rotateYAssign(rad(4.3f))
            translateAssign(Vec3f(0.1f, 0.1f, -0.1f))
            rotateZAssign((PI / 2.0).toFloat())
        }
        val matrix = MMat4f().apply { FishAnimation.afterRotations(this, FishAnimation.Kind.COD, age, false) }
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(expected[row, column], matrix[row, column], 1e-5f)
    }

    @Test
    fun salmonOutOfWater() {
        val age = 1.5399896f
        assertEquals(5.59f, FishAnimation.turn(FishAnimation.Kind.SALMON, age, false), 1e-4f)
        assertEquals(Vec3f(0.2f, 0.1f, 0.0f), FishAnimation.landOffset(FishAnimation.Kind.SALMON))
        val pose = ModelPose(SalmonRenderer.SIZES[1].mesh)
        FishAnimation.salmon(pose, age, false)
        assertEquals(-0.325f, pose["body_back"].yaw, 1e-5f)
    }

    @Test
    fun largeSalmon() {
        val mesh = SalmonRenderer.SIZES[2].mesh
        val root = mesh.parts.getValue("root")
        assertEquals(Vec3f(0.0f, -12.008f, 0.0f), root.pivot)
        assertEquals(Vec3f(1.5f), root.scale)
        val front = root.children.getValue("body_front").pivot
        assertEquals(17.992f, root.pivot.y + root.scale.y * front.y, 1e-4f)
        assertEquals(-10.8f, root.scale.z * front.z, 1e-5f)
        assertEquals(12.008f, SalmonRenderer.SIZES[0].mesh.parts.getValue("root").pivot.y, 1e-4f)
    }

    @Test
    fun pufferfish() {
        assertEquals(0.08f, FishAnimation.pufferfishLift(0.0f), 1e-6f)
        assertEquals(0.0739104f, FishAnimation.pufferfishLift(7.853982f), 1e-6f)
        val small = ModelPose(PufferfishRenderer.SMALL.mesh)
        FishAnimation.pufferfish(small, true, 0.0f)
        assertEquals(-0.2f, small["right_fin"].roll, 1e-6f)
        assertEquals(0.2f, small["left_fin"].roll, 1e-6f)
        val big = ModelPose(PufferfishRenderer.BIG.mesh)
        FishAnimation.pufferfish(big, false, 7.853982f)
        assertEquals(0.2f, big["right_blue_fin"].roll, 1e-6f)
        assertEquals(-0.2f, big["left_blue_fin"].roll, 1e-6f)
        assertEquals(0.0f, FishAnimation.turn(FishAnimation.Kind.PUFFERFISH, 3.0f, false))
        assertNull(FishAnimation.landOffset(FishAnimation.Kind.PUFFERFISH))

        assertSame(PufferfishRenderer.MEDIUM, PufferfishRenderer.model(1))
        assertSame(PufferfishRenderer.BIG, PufferfishRenderer.model(5))
        val medium = PufferfishRenderer.MEDIUM.mesh.parts.getValue("root").children
        assertEquals(11, medium.size)
        assertEquals(13, PufferfishRenderer.BIG.mesh.parts.getValue("root").children.size)
        val fin = medium.getValue("bottom_front_fin")
        assertEquals(Vec3f(5.0f, 1.0f, 1.0f), fin.cubes.single().size)
        assertEquals(Vec2i(17, 19), fin.cubes.single().textureOffset)
        assertEquals(Vec3f(0.0f, 22.0f, -2.5f), fin.pivot)
        assertEquals((-PI / 4.0).toFloat(), fin.rotation.x)
    }

    @Test
    fun tropicalFishKobAndClayfish() {
        val kob = TropicalFishRenderer.skin(TropicalFish.TropicalFishVariants.KOB, DyeColors.WHITE, DyeColors.RED)
        assertSame(TropicalFishRenderer.SMALL, kob.base)
        assertEquals("fish/tropical_a", kob.base.texture)
        assertEquals(0xF9FFFE, kob.baseTint.rgb)
        assertEquals("fish/tropical_a_pattern_1", kob.pattern.texture)
        assertEquals(0.008f, kob.pattern.mesh.find("body")!!.cubes.single().inflate)
        assertEquals(0xB02E26, kob.patternTint.rgb)

        val clayfish = TropicalFishRenderer.skin(TropicalFish.TropicalFishVariants.CLAYFISH, DyeColors.BLACK, DyeColors.LIME)
        assertSame(TropicalFishRenderer.LARGE, clayfish.base)
        assertEquals("fish/tropical_b", clayfish.base.texture)
        assertEquals(0x1D1D21, clayfish.baseTint.rgb)
        assertEquals("fish/tropical_b_pattern_6", clayfish.pattern.texture)
        assertEquals(0x80C71F, clayfish.patternTint.rgb)
        assertNotNull(clayfish.pattern.mesh.find("bottom_fin"))

        assertFalse(TropicalFishRenderer.patternDrawn(true))
        assertTrue(TropicalFishRenderer.patternDrawn(false))
    }
}
