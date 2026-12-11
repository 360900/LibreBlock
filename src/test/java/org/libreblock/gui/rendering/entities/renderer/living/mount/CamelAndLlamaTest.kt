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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Spec test vectors for camel, camel husk, llama and trader llama (behaviors 99, 122, 123 and 148). */
class CamelAndLlamaTest {
    private val deg = (PI / 180.0).toFloat()

    @Test
    fun camelHeadClampsAndJumpCooldown() {
        val (yaw, pitch) = CamelAnimation.head(50.0f, 40.0f, 11.0f)
        assertEquals(30.0f, yaw)
        assertEquals(49.0f, pitch, 1e-4f)
        assertEquals(45.0f, CamelAnimation.head(0.0f, 60.0f, 0.0f).second)

        val pose = ModelPose(CamelRenderer.ADULT_MESH)
        CamelAnimation.animate(pose, false, 50.0f, 40.0f, 11.0f, 0.0f, 0.0f, 0.0f, CamelAnimation.States())
        assertEquals(30.0f * deg, pose["head"].yaw, 1e-5f)
        assertEquals(49.0f * deg, pose["head"].pitch, 1e-5f)
    }

    @Test
    fun camelHusk() {
        val husk = CamelRenderer.HUSK_TYPE
        assertSame(CamelRenderer.ADULT_MESH, husk.skin.adult.mesh)
        assertEquals("camel/camel_husk", husk.skin.adult.texture)
        assertEquals("camel_husk_saddle", husk.saddle.type)
        assertEquals("camel_saddle", CamelRenderer.CAMEL_TYPE.saddle.type)
        assertEquals(0.7f, CamelRenderer.SHADOW)
    }

    @Test
    fun camelMeshes() {
        val adult = CamelRenderer.ADULT_MESH
        assertEquals(3, adult.find("head")!!.cubes.size)
        assertNotNull(adult.find("body")!!.children["hump"])
        assertNull(adult.find("saddle"))
        val saddle = CamelRenderer.SADDLE_MESH
        assertEquals(3, saddle.find("saddle")!!.cubes.size)
        assertEquals(5, saddle.find("bridle")!!.cubes.size)
        assertEquals(3, saddle.find("reins")!!.cubes.size)
        assertEquals(11.5f, CamelRenderer.BABY_MESH.find("left_hind_leg")!!.pivot.y)
    }

    @Test
    fun babyCamelWalk() {
        val pose = ModelPose(CamelRenderer.BABY_MESH)
        CamelAnimation.BABY.walk.walk(pose, 7.5f, 0.4f, 2.0f, 2.5f)
        assertEquals(-2.5f * deg, pose["root"].roll, 1e-5f)
        assertEquals(2.5f * deg, pose["head"].pitch, 1e-5f)
        assertEquals(22.5f * deg, pose["right_front_leg"].pitch, 1e-5f)
        assertEquals(-22.5f * deg, pose["left_front_leg"].pitch, 1e-5f)
        assertEquals(-10.86f * deg, pose["left_hind_leg"].pitch, 0.01f * deg)
        assertEquals(22.5f * deg, pose["right_hind_leg"].pitch, 1e-5f)
        assertEquals(15.94f * deg, pose["tail"].pitch, 1e-5f)
        assertEquals(8.42f * deg, pose["tail"].yaw, 1e-5f)
        assertEquals(-20.94f * deg, pose["tail"].roll, 1e-5f)
        assertEquals(7.6f, pose["body"].y, 1e-5f)

        pose.reset()
        CamelAnimation.BABY.walk.walk(pose, 7.5f, 0.2f, 2.0f, 2.5f)
        assertEquals(22.5f * 0.5f * deg, pose["right_front_leg"].pitch, 1e-5f)
    }

    @Test
    fun camelPoseTime() {
        assertEquals(0L, CamelAnimation.poseTime(1000, -1000))
        assertEquals(53L, CamelAnimation.poseTime(1000, 947))
        assertEquals(true, CamelAnimation.inTransition(true, 0))
        assertEquals(false, CamelAnimation.inTransition(false, 53))
    }

    @Test
    fun adultLlamaWithChest() {
        val mesh = LlamaRenderer.ADULT
        for ((name, x) in listOf("right_chest" to -8.5f, "left_chest" to 5.5f)) {
            val chest = mesh.find(name)!!
            assertEquals(Vec3f(x, 3.0f, 3.0f), chest.pivot)
            assertEquals((PI / 2.0).toFloat(), chest.rotation.y)
        }
        val pose = ModelPose(mesh)
        LlamaAnimation.animate(pose, false, true, 0.0f, 0.0f, 0.0f, 0.0f)
        assertTrue(pose["right_chest"].visible)
        assertTrue(pose["left_chest"].visible)
        LlamaAnimation.animate(pose, false, false, 0.0f, 0.0f, 0.0f, 0.0f)
        assertFalse(pose["left_chest"].visible)
        val baby = ModelPose(LlamaRenderer.BABY)
        LlamaAnimation.animate(baby, true, true, 0.0f, 0.0f, 0.0f, 0.0f)
        assertFalse(baby["right_chest"].visible)
        assertEquals(4.0f, LlamaRenderer.BABY.find("right_chest")!!.pivot.y)
        assertEquals(0.7f, LlamaRenderer.SHADOW)
    }

    @Test
    fun llamaDecorSelection() {
        assertEquals(LlamaDecor.TRADER_BABY, LlamaDecor.of(baby = true, trader = true, equipped = false))
        assertEquals(LlamaDecor.TRADER, LlamaDecor.of(baby = false, trader = true, equipped = false))
        assertEquals(LlamaDecor.EQUIPMENT, LlamaDecor.of(baby = false, trader = true, equipped = true))
        assertEquals(LlamaDecor.NONE, LlamaDecor.of(baby = true, trader = false, equipped = true))
        assertEquals(LlamaDecor.TRADER_BABY, LlamaDecor.of(baby = true, trader = true, equipped = true))
    }

    @Test
    fun traderLlamaDecor() {
        val baby = LlamaRenderer.TRADER_BABY
        assertEquals("equipment/llama_body/trader_llama_baby", baby.texture)
        assertSame(LlamaRenderer.BABY_DECOR, baby.mesh)
        assertEquals(0.2f, baby.mesh.find("body")!!.cubes.first().inflate)
        val adult = LlamaRenderer.TRADER
        assertEquals("equipment/llama_body/trader_llama", adult.texture)
        assertEquals(0.5f, adult.mesh.find("body")!!.cubes.first().inflate)
        assertEquals(0.0f, LlamaRenderer.ADULT.find("body")!!.cubes.first().inflate)
    }

    @Test
    fun llamaRedCarpet() {
        val layers = MountEquipment.parse(mapOf("layers" to mapOf("llama_body" to listOf(mapOf("texture" to "minecraft:red")))))
        val layer = layers.getValue("llama_body").single()
        assertEquals(minecraft("entity/equipment/llama_body/red"), MountEquipment.texture("llama_body", layer.texture))
        assertEquals(-1, MountEquipment.color(layer, 0))
    }
}
