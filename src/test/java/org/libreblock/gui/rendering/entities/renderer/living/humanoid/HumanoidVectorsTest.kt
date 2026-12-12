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

package org.libreblock.gui.rendering.entities.renderer.living.humanoid

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.easteregg.EntityEasterEggs
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EquipmentLayers
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** rendering/entity-models test vectors for humanoid meshes, the upside-down names and armor layers that the other humanoid tests leave out. */
class HumanoidVectorsTest {

    @Test
    fun playerFlipsByItsProfileName() {
        val name = EntityEasterEggs.flipName(player = true, profile = "Alex", custom = "Dinnerbone")
        assertEquals("Alex", name)
        assertFalse(EntityEasterEggs.isUpsideDown(true, name, avatar = true, cape = true))
        assertEquals("Grumm", EntityEasterEggs.flipName(player = false, profile = null, custom = "Grumm"))
    }

    @Test
    fun endermanAtRest() {
        val mesh = HumanoidMeshes.enderman()
        assertEquals(Vec3f(8.0f, 8.0f, 8.0f), mesh.find("head")!!.cubes.single().size)
        assertEquals(Vec3f(8.0f, 12.0f, 4.0f), mesh.find("body")!!.cubes.single().size)
        for (limb in listOf("right_arm", "left_arm", "right_leg", "left_leg")) assertEquals(Vec3f(2.0f, 30.0f, 2.0f), mesh.find(limb)!!.cubes.single().size, limb)
    }

    @Test
    fun villagerHeadAtTheOrigin() {
        assertEquals(Vec3f(0.0f, 0.0f, 0.0f), HumanoidMeshes.villager().find("head")!!.pivot)
    }

    @Test
    fun smallArmorStandHeadCube() {
        val head = HumanoidMeshes.small(HumanoidMeshes.armorStand(), headCubes = true).find("head")!!.cubes.single()
        assertEquals(Vec3f(2.0f, 7.0f, 2.0f), head.size)
        assertEquals(4.0f / 3.0f, head.size.x + 2.0f * head.inflateAxes!!.x, 1e-6f)
    }

    @Test
    fun adultPiglinBodyAndHead() {
        val mesh = HumanoidMeshes.piglin()
        val body = mesh.find("body")!!.cubes.single()
        assertEquals(Vec3f(8.0f, 12.0f, 4.0f), body.size)
        assertEquals(Vec2i(16, 16), body.textureOffset)
        val head = mesh.find("head")!!.cubes.first()
        assertEquals(Vec3f(10.0f, 8.0f, 8.0f), head.size)
        assertEquals(Vec3f(-5.0f, -8.0f, -4.0f), head.from)
        for (overlay in listOf("jacket", "left_sleeve", "right_sleeve", "left_pants", "right_pants")) assertEquals(0.25f, mesh.find(overlay)!!.cubes.single().inflate, overlay)
    }

    @Test
    fun babyPiglinEarChain() {
        val mesh = HumanoidMeshes.babyPiglin()
        val flap = mesh.find("left_ear_flap")!!
        assertEquals(Vec3f(1.0f, 1.75f, 0.0f), flap.pivot)
        val pose = ModelPose(mesh)
        PiglinAnimation.ears(pose, 0.0f, 0.0f, 0.0f, true)
        assertEquals(-0.7781665f, pose["left_ear"].roll + flap.rotation.z, 1e-5f)
    }

    @Test
    fun boggedMushroomsHideWhenSheared() {
        val pose = ModelPose(HumanoidMeshes.skeleton(mushrooms = true))
        SkeletonRenderer.mushrooms(pose, sheared = false)
        assertTrue(pose["mushrooms"].visible)
        SkeletonRenderer.mushrooms(pose, sheared = true)
        assertFalse(pose["mushrooms"].visible)
    }

    @Test
    fun piglinArmorAndBrute() {
        val chest = EquipmentLayers.adultArmor(EquipmentSlots.CHEST, piglin = true)
        assertEquals(Vec2i(64, 32), chest.find("body")!!.cubes.single().textureSize)
        assertSame(PiglinRenderer.PIGLIN_ADULT.mesh, PiglinRenderer.BRUTE_ADULT.mesh)
        assertEquals("piglin/piglin_brute", PiglinRenderer.BRUTE_ADULT.texture)
    }

    @Test
    fun armorLayerTexturesAndTints() {
        val leather = EquipmentLayers.Asset(
            mapOf(
                "humanoid" to listOf(EquipmentLayers.Layer(minecraft("leather"), dyeable = true, undyed = 0xA06540), EquipmentLayers.Layer(minecraft("leather_overlay"))),
                "humanoid_leggings" to listOf(EquipmentLayers.Layer(minecraft("leather"), dyeable = true, undyed = 0xA06540), EquipmentLayers.Layer(minecraft("leather_overlay"))),
            ),
        )
        val chest = EquipmentLayers.resolve(leather, EquipmentLayers.armorLayerType(EquipmentSlots.CHEST, baby = false), startOrder = 1)
        assertEquals(listOf(1, 2), chest.submissions.map { it.order })
        assertTrue(chest.submissions.all { it.kind == EquipmentLayers.PassKind.LAYER && !it.glint })

        val legs = EquipmentLayers.resolve(leather, EquipmentLayers.armorLayerType(EquipmentSlots.LEGS, baby = false), startOrder = 1)
        assertEquals(minecraft("textures/entity/equipment/humanoid_leggings/leather.png"), legs.submissions[0].texture)

        val copper = EquipmentLayers.Asset(
            layers = mapOf("humanoid" to listOf(EquipmentLayers.Layer(minecraft("copper")))),
            trimOverrides = listOf(EquipmentLayers.TrimOverride(material = minecraft("copper"), palette = minecraft("trim/copper_darker"))),
        )
        val trimmed = EquipmentLayers.resolve(copper, "humanoid", trim = EquipmentLayers.Trim(minecraft("coast"), minecraft("coast"), minecraft("copper"), minecraft("trim/copper")), startOrder = 1)
        val base = trimmed.submissions[0]
        assertEquals(minecraft("textures/entity/equipment/humanoid/copper.png"), base.texture)
        assertEquals(EquipmentLayers.WHITE, base.color)
        assertEquals(1, base.order)
        assertEquals(EquipmentLayers.WHITE, trimmed.submissions[1].color)
        assertEquals(2, trimmed.submissions[1].order)
    }
}
