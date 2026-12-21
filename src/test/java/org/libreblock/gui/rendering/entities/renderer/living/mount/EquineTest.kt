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

package org.libreblock.gui.rendering.entities.renderer.living.mount

import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec test vectors for the equine animation and the equine saddle layer (behaviors 124 and 157). */
class EquineTest {

    @Test
    fun adultHorseWalksOnLand() {
        val pose = ModelPose(EquineRenderer.HORSE_TYPE.adult)
        EquineAnimation.animate(pose, EquineAnimation.Form.ADULT, EquineAnimation.Input(walkPosition = 0.0f, walkSpeed = 0.5f, headYaw = 30.0f, headPitch = 0.0f))
        assertEquals(0.598599f, pose["head_parts"].pitch, 1e-5f)
        assertEquals(0.349066f, pose["head_parts"].yaw, 1e-5f)
        assertEquals(-0.4f, pose["left_front_leg"].pitch, 1e-5f)
        assertEquals(0.4f, pose["right_front_leg"].pitch, 1e-5f)
        assertEquals(0.25f, pose["left_hind_leg"].pitch, 1e-5f)
        assertEquals(-0.25f, pose["right_hind_leg"].pitch, 1e-5f)
        val tail = pose["tail"]
        assertEquals(0.898599f, tail.pitch, 1e-5f)
        assertEquals(tail.rest.pivot.y + 0.5f, tail.y, 1e-5f)
        assertEquals(tail.rest.pivot.z + 1.0f, tail.z, 1e-5f)
    }

    @Test
    fun babyDonkeyHeadIsLevel() {
        for (pitch in listOf(-40.0f, 0.0f, 35.0f)) {
            val pose = ModelPose(EquineRenderer.DONKEY_TYPE.baby)
            EquineAnimation.animate(pose, EquineAnimation.Form.BABY_DONKEY, EquineAnimation.Input(headPitch = pitch))
            assertEquals(0.0f, pose["head_parts"].pitch, 1e-6f)
        }
    }

    @Test
    fun horseSaddleModel() {
        val use = EquineRenderer.HORSE_TYPE.saddle
        assertEquals("horse_saddle", use.type)
        assertEquals(1.1f, use.mesh.parts[EntityMesh.ROOT]!!.scale.x, 1e-6f)
        val body = use.mesh.find("body")!!
        assertEquals(0.0f, body.pivot.x); assertEquals(11.0f, body.pivot.y); assertEquals(5.0f, body.pivot.z)
        val saddle = use.mesh.find("saddle")!!.cubes.single()
        assertEquals(listOf(-5.5f, -8.5f, -9.5f), listOf(saddle.from.x - saddle.inflate, saddle.from.y - saddle.inflate, saddle.from.z - saddle.inflate))
        assertEquals(listOf(5.5f, 1.5f, 0.5f), listOf(saddle.from.x + saddle.size.x + saddle.inflate, saddle.from.y + saddle.size.y + saddle.inflate, saddle.from.z + saddle.size.z + saddle.inflate))
    }

    @Test
    fun saddleLinesShowOnlyWithARider() {
        val mesh = EquineRenderer.HORSE_TYPE.saddle.mesh
        val pose = ModelPose(mesh)
        EquineRenderer.saddleLines(pose, ridden = false)
        assertFalse(pose["left_saddle_line"].visible)
        assertFalse(pose["right_saddle_line"].visible)
        EquineRenderer.saddleLines(pose, ridden = true)
        assertTrue(pose["left_saddle_line"].visible)
        assertTrue(pose["right_saddle_line"].visible)
        for (line in listOf("left_saddle_line", "right_saddle_line")) {
            assertEquals((-PI / 6).toFloat(), pose[line].pitch, 1e-6f)
            assertTrue(line in mesh.find("head_parts")!!.children)
        }
    }

    @Test
    fun babyDrawsNoSaddleOrArmor() {
        assertFalse(EquineRenderer.equipment(baby = true))
        assertTrue(EquineRenderer.equipment(baby = false))
    }

    @Test
    fun skeletonHorseSaddle() {
        val use = EquineRenderer.SKELETON_HORSE_TYPE.saddle
        assertEquals("skeleton_horse_saddle", use.type)
        assertEquals(1.0f, use.mesh.parts[EntityMesh.ROOT]!!.scale.x)
        assertEquals("zombie_horse_saddle", EquineRenderer.ZOMBIE_HORSE_TYPE.saddle.type)
    }

    @Test
    fun horseArmorLeavesEarsDeflated() {
        val armor = EquineMeshes.adult(g = 0.1f)
        for (name in listOf("left_ear", "right_ear")) assertEquals(-0.001f, armor.find(name)!!.cubes.single().inflate, 1e-6f)
        assertEquals(0.1f, armor.find("head")!!.cubes.single().inflate, 1e-6f)
    }

    @Test
    fun donkeySaddleKeepsEarsAndChests() {
        val use = EquineRenderer.DONKEY_TYPE.saddle
        assertEquals("donkey_saddle", use.type)
        assertEquals(0.87f, use.mesh.parts[EntityMesh.ROOT]!!.scale.x, 1e-6f)
        assertEquals(7.0f, use.mesh.find("left_ear")!!.cubes.single().size.y)
        assertEquals(1, use.mesh.find("left_chest")!!.cubes.size)
        assertEquals(1, use.mesh.find("right_chest")!!.cubes.size)
        assertEquals(0.92f, EquineRenderer.MULE_TYPE.saddle.mesh.parts[EntityMesh.ROOT]!!.scale.x, 1e-6f)

        val base = ModelPose(EquineRenderer.DONKEY_TYPE.adult)
        EquineRenderer.chests(base, chest = false)
        assertFalse(base["left_chest"].visible)
        assertFalse(base["right_chest"].visible)
        assertTrue(ModelPose(use.mesh)["left_chest"].visible)
    }
}
