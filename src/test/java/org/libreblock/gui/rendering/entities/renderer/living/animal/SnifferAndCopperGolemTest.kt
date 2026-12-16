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

package org.libreblock.gui.rendering.entities.renderer.living.animal

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.entities.entities.animal.CopperGolem
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Spec test vectors for the sniffer, snifflet and copper golem (behaviors 101, 108, 125, 149 and 150). */
class SnifferAndCopperGolemTest {
    private val deg = (PI / 180.0).toFloat()

    @Test
    fun snifferMeshes() {
        val adult = SnifferRenderer.SKIN.adult.mesh
        val bone = adult.find("bone")!!
        assertEquals(Vec3f(0.0f, 5.0f, 0.0f), bone.pivot)
        assertEquals(setOf("body", "right_front_leg", "left_front_leg", "right_mid_leg", "left_mid_leg", "right_hind_leg", "left_hind_leg"), bone.children.keys)
        assertEquals(Vec3f(-7.5f, 10.0f, 15.0f), adult.find("right_hind_leg")!!.pivot)
        assertEquals(123, adult.find("right_hind_leg")!!.cubes.single().textureOffset.y)
        assertEquals(listOf(0.0f, 0.5f, 0.0f), adult.find("body")!!.cubes.map { it.inflate })
        assertNotNull(adult.find("head")!!.children["lower_beak"])

        val baby = SnifferRenderer.SKIN.baby.mesh
        assertEquals(Vec3f(6.0f, -3.0f, -9.5f), baby.find("body")!!.pivot)
        assertEquals(Vec3f(4.0f, -4.0f, 7.0f), baby.find("left_hind_leg")!!.pivot)
        assertEquals(87, baby.find("left_hind_leg")!!.cubes.single().textureOffset.y)
        assertEquals("sniffer/snifflet", SnifferRenderer.SKIN.baby.texture)
        assertEquals(1.1f, EntityRenderLogic.shadowRadius(SnifferRenderer.SHADOW))
    }

    @Test
    fun snifferLongSniff() {
        val pose = ModelPose(SnifferRenderer.SKIN.adult.mesh)
        SnifferAnimation.LONG_SNIFF.apply(pose, 0.7083f)
        assertEquals(Vec3f(1.0f, 4.0f, 1.0f), Vec3f(pose["nose"].sx, pose["nose"].sy, pose["nose"].sz))
        pose.reset()
        SnifferAnimation.LONG_SNIFF.apply(pose, 0.875f)
        assertEquals(-20.0f * deg, pose["head"].pitch, 1e-5f)
    }

    @Test
    fun snifferDigging() {
        val pose = ModelPose(SnifferRenderer.SKIN.adult.mesh)
        SnifferAnimation.DIG.apply(pose, 1.5f)
        assertEquals(7.0f, pose["body"].y, 1e-5f)
        assertEquals(6.5f - 1.0f, pose["head"].y, 1e-5f)
        assertEquals(90.0f * deg, pose["right_front_leg"].roll, 1e-5f)
        pose.reset()
        SnifferAnimation.DIG.apply(pose, 1.4167f)
        assertEquals(90.0f * deg, pose["right_mid_leg"].roll, 1e-5f)
    }

    @Test
    fun snifferSearchSharesWalkLegs() {
        val walk = ModelPose(SnifferRenderer.SKIN.adult.mesh)
        val search = ModelPose(SnifferRenderer.SKIN.adult.mesh)
        SnifferAnimation.WALK.apply(walk, 0.75f)
        SnifferAnimation.SNIFF_SEARCH.apply(search, 0.75f)
        assertEquals(walk["left_mid_leg"].pitch, search["left_mid_leg"].pitch)
        assertEquals(walk["right_front_leg"].y, search["right_front_leg"].y)
        assertEquals(6.5f + 2.0f, search["head"].y, 1e-5f)
    }

    @Test
    fun babySnifferTransform() {
        val pose = ModelPose(SnifferRenderer.SKIN.baby.mesh)
        SnifferAnimation.animate(pose, true, false, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, SnifferAnimation.States(AnimationState(), AnimationState(), AnimationState(), AnimationState(), AnimationState()))
        assertEquals(1.2f, pose["head"].sx, 1e-6f)
        assertEquals(-4.75f - 1.0f, pose["head"].y, 1e-6f)
        assertEquals(1.0f, pose["head"].z, 1e-6f)
    }

    @Test
    fun copperGolemMeshAndTextures() {
        val mesh = CopperGolemRenderer.MESH
        assertEquals(Vec3f(0.0f, 24.0f, 0.0f), mesh.find("copper_golem_root")!!.pivot)
        assertEquals(listOf(0.015f, 0.0f, -0.015f, -0.015f), mesh.find("head")!!.cubes.map { it.inflate })
        assertNotNull(mesh.find("body")!!.children["left_arm"])
        assertEquals("copper_golem/copper_golem", CopperGolemRenderer.SKINS.getValue(CopperGolem.Oxidation.UNAFFECTED).texture)
        assertEquals("copper_golem/copper_golem_oxidized", CopperGolemRenderer.SKINS.getValue(CopperGolem.Oxidation.OXIDIZED).texture)
        assertEquals(0.5f, CopperGolemRenderer.SHADOW)
    }

    @Test
    fun copperGolemWalking() {
        val pose = ModelPose(CopperGolemRenderer.MESH)
        CopperGolemAnimation.WALK.apply(pose, 0.4167f)
        assertEquals(10.0f * deg, pose["body"].pitch, 1e-5f)
        assertEquals(-15.0f * deg, pose["body"].yaw, 1e-5f)
        assertEquals(0.0f, pose["body"].roll, 1e-5f)
        assertEquals(-80.0f * deg, pose["right_arm"].pitch, 1e-5f)
        assertEquals(70.0f * deg, pose["left_arm"].pitch, 1e-5f)
        assertEquals(60.0f * deg, pose["right_leg"].pitch, 1e-5f)
        assertEquals(-60.0f * deg, pose["left_leg"].pitch, 1e-5f)
    }

    @Test
    fun copperGolemItemArmClamps() {
        val pose = ModelPose(CopperGolemRenderer.MESH)
        CopperGolemAnimation.clampArms(pose)
        assertEquals(-0.87266463f, pose["right_arm"].pitch)
        assertEquals(-0.1134464f, pose["right_arm"].yaw)
        assertEquals(0.1134464f, pose["left_arm"].yaw)
        assertEquals(-0.064577185f, pose["right_arm"].roll)
        assertEquals(0.064577185f, pose["left_arm"].roll)
        pose["left_arm"].pitch = -2.0f
        CopperGolemAnimation.clampArms(pose)
        assertEquals(-2.0f, pose["left_arm"].pitch)
    }
}
