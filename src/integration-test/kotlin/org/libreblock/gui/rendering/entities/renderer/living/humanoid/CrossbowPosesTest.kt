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

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.monster.piglin.Piglin
import org.libreblock.data.entities.entities.monster.piglin.PiglinBrute
import org.libreblock.data.entities.entities.monster.raid.Pillager
import org.libreblock.data.entities.entities.monster.raid.Raider
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Which pose pillagers and piglins take from their synced data, and the arms it gives. */
@Test(groups = ["entity_renderer", "rendering"])
class CrossbowPosesTest {
    private fun <E : LivingEntity> entity(factory: EntityFactory<E>): E {
        val session = createSession().apply { registries.parent = CreativeTestUtil.vanilla }
        session.tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(minecraft("piglin_loved") to Tag<RegistryItem>(setOf(session.registries.item[minecraft("gold_ingot")]!!))))))
        return EntityRendererTestUtil.create(session).createEntity(factory)
    }

    private fun field(type: Class<*>, name: String) = type.getDeclaredField(name).apply { isAccessible = true }.get(null) as EntityDataField

    private fun LivingEntity.hold(main: String?, off: String? = null, loaded: Boolean = false) {
        fun stack(name: String?) = name?.let {
            val components = if (loaded && it == "crossbow") ItemComponents(added = mapOf(minecraft("charged_projectiles") to listOf(mapOf("item" to 1)))) else ItemComponents.EMPTY
            ItemStack(session.registries.item[minecraft(it)]!!, components = components)
        }
        equipment[EquipmentSlots.MAIN_HAND] = stack(main)
        equipment[EquipmentSlots.OFF_HAND] = stack(off)
    }

    private fun Mob.flags(aggressive: Boolean = false, left: Boolean = false) {
        data[field(Mob::class.java, "FLAGS_DATA")] = ((if (aggressive) 0x04 else 0) or (if (left) 0x02 else 0)).toByte()
    }

    private fun Pillager.arms(): ModelPose {
        val state = LivingRenderState().apply { extract(this@arms, 0.0f, 0.0f, 0.0f, false); age = 0.0f; headYaw = 0.0f; headPitch = 0.0f }
        return ModelPose(IllagerRenderer.PILLAGER_MODEL.mesh).also { IllagerAnimation.animate(it, state, IllagerAnimation.pillagerPose(this), equipment[EquipmentSlots.MAIN_HAND] == null, HumanoidAnimation.crossbowCharge(this)) }
    }

    fun `a pillager holds any crossbow up`() {
        val pillager = entity(Pillager)
        pillager.hold("crossbow")
        assertEquals(IllagerAnimation.pillagerPose(pillager), IllagerAnimation.Pose.CROSSBOW_HOLD)
        pillager.data[field(Raider::class.java, "IS_CELEBRATING_DATA")] = true
        assertEquals(IllagerAnimation.pillagerPose(pillager), IllagerAnimation.Pose.CROSSBOW_HOLD)
        pillager.hold(null, "crossbow")
        assertEquals(IllagerAnimation.pillagerPose(pillager), IllagerAnimation.Pose.CROSSBOW_HOLD)
        for (left in listOf(false, true)) {
            pillager.flags(left = left)
            val pose = pillager.arms()
            assertEquals(pose["right_arm"].yaw, -0.3f, 1.0E-6f)
            assertEquals(pose["left_arm"].yaw, 0.6f, 1.0E-6f)
        }
    }

    fun `a pillager without a crossbow attacks or lets its arms hang`() {
        val pillager = entity(Pillager)
        pillager.hold("iron_sword")
        assertEquals(IllagerAnimation.pillagerPose(pillager), IllagerAnimation.Pose.NEUTRAL)
        val hanging = pillager.arms()
        assertFalse(hanging["arms"].visible)
        assertTrue(hanging["right_arm"].visible && hanging["left_arm"].visible)

        pillager.flags(aggressive = true, left = true)
        assertEquals(pillager.isLeftHanded, true)
        assertEquals(IllagerAnimation.pillagerPose(pillager), IllagerAnimation.Pose.ATTACKING)
        val raised = pillager.arms()
        assertEquals(raised["left_arm"].pitch, -1.7349558f, 1.0E-6f)
        assertEquals(raised["right_arm"].pitch, 0.5f, 1.0E-6f)

        pillager.hold(null)
        val both = pillager.arms()
        assertEquals(both["left_arm"].pitch, both["right_arm"].pitch, 1.0E-6f)
    }

    fun `a charging pillager pulls with its left arm`() {
        val pillager = entity(Pillager)
        pillager.data[field(Pillager::class.java, "IS_CHARGING_CROSSBOW_DATA")] = true
        assertEquals(IllagerAnimation.pillagerPose(pillager), IllagerAnimation.Pose.CROSSBOW_CHARGE)
        assertEquals(HumanoidAnimation.crossbowCharge(pillager, 0.5f), 0.0f)
        assertEquals(pillager.arms()["left_arm"].yaw, 0.4f, 1.0E-6f)

        pillager.hold("crossbow")
        pillager.data[field(LivingEntity::class.java, "LIVING_FLAGS_DATA")] = 0x01.toByte()
        val tick = LivingEntity::class.java.getDeclaredMethod("tickRemoteUse").apply { isAccessible = true }
        repeat(10) { tick.invoke(pillager) }
        assertEquals(pillager.usingTicks, 10)
        assertEquals(HumanoidAnimation.crossbowCharge(pillager), 0.4f, 1.0E-6f)
        assertEquals(HumanoidAnimation.crossbowCharge(pillager, 0.5f), 0.42f, 1.0E-6f)
        val pose = pillager.arms()
        assertEquals(pose["right_arm"].yaw, -0.8f, 1.0E-6f)
        assertEquals(pose["left_arm"].yaw, 0.58f, 1.0E-6f)
        assertEquals(pose["left_arm"].pitch, -1.2107964f, 1.0E-6f)
    }

    fun `a piglin holds up only a loaded crossbow`() {
        val piglin = entity(Piglin)
        piglin.hold("crossbow")
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.DEFAULT)
        piglin.hold("crossbow", loaded = true)
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.CROSSBOW_HOLD)
        piglin.hold("golden_sword", "crossbow", loaded = true)
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.DEFAULT)
        piglin.data[field(Piglin::class.java, "IS_CHARGING_CROSSBOW_DATA")] = true
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.CROSSBOW_CHARGE)
        piglin.flags(aggressive = true)
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.ATTACKING_WITH_MELEE_WEAPON)
        piglin.hold("crossbow", loaded = true)
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.CROSSBOW_CHARGE)
    }

    fun `a piglin admires only what it loves`() {
        val piglin = entity(Piglin)
        piglin.hold("crossbow", "gold_ingot", loaded = true)
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.ADMIRING_ITEM)
        piglin.flags(aggressive = true)
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.ADMIRING_ITEM)
        piglin.data[field(Piglin::class.java, "IS_DANCING_DATA")] = true
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.DANCING)
        piglin.data[field(Piglin::class.java, "IS_DANCING_DATA")] = false
        piglin.flags()
        piglin.hold(null, "stone")
        assertEquals(PiglinAnimation.poseOf(piglin), PiglinAnimation.Pose.DEFAULT)
    }

    fun `a piglin brute never takes a crossbow pose`() {
        val brute = entity(PiglinBrute)
        brute.hold("crossbow", loaded = true)
        assertEquals(PiglinAnimation.poseOf(brute), PiglinAnimation.Pose.DEFAULT)
        brute.flags(aggressive = true)
        assertEquals(PiglinAnimation.poseOf(brute), PiglinAnimation.Pose.DEFAULT)
        brute.hold("golden_axe")
        assertEquals(PiglinAnimation.poseOf(brute), PiglinAnimation.Pose.ATTACKING_WITH_MELEE_WEAPON)
    }

    fun `a left handed piglin holds the crossbow with its left arm`() {
        val piglin = entity(Piglin)
        piglin.hold("crossbow", loaded = true)
        piglin.flags(left = true)
        val state = LivingRenderState().apply { extract(piglin, 0.0f, 0.0f, 0.0f, false); headYaw = 0.0f; headPitch = 0.0f }
        assertEquals(state.mainArm, Arms.LEFT)
        val pose = ModelPose(PiglinRenderer.PIGLIN_ADULT.mesh)
        PiglinAnimation.piglin(pose, state, PiglinAnimation.poseOf(piglin), false, HumanoidAnimation.Input(), 0.0f)
        assertEquals(pose["left_arm"].yaw, 0.3f, 1.0E-6f)
        assertEquals(pose["right_arm"].yaw, -0.6f, 1.0E-6f)
    }
}
