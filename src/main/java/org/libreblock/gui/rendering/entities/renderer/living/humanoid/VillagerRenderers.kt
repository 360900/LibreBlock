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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.monster.ZombieVillager
import org.libreblock.data.entities.entities.monster.raid.Witch
import org.libreblock.data.entities.entities.npc.villager.Villager
import org.libreblock.data.entities.entities.npc.villager.WanderingTrader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.replace
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.cos
import org.libreblock.gui.rendering.entities.model.code.sin
import kotlin.math.PI

/** Behaviors 49, 51 and 102: villager, wandering trader and witch animations. */
object VillagerAnimation {
    private const val PI_F = PI.toFloat()

    /** Behavior 49: head, unhappy shake and half-amplitude legs (adult and baby). */
    fun villager(pose: ModelPose, headYaw: Float, headPitch: Float, position: Float, speed: Float, age: Float, unhappy: Boolean) {
        pose.reset()
        val head = pose["head"]
        head.yaw = rad(headYaw)
        head.pitch = rad(headPitch)
        if (unhappy) {
            head.roll = 0.3f * sin(0.45f * age)
            head.pitch = 0.4f
        } else {
            head.roll = 0.0f
        }
        val swing = cos(position * 0.6662f) * 0.7f * speed
        pose["right_leg"].pitch = swing
        pose["left_leg"].pitch = -swing
        pose["right_leg"].yaw = 0.0f
        pose["left_leg"].yaw = 0.0f
    }

    /** Behavior 102: witch animation (villager head/legs plus nose wobble or held-item offset). */
    fun witch(pose: ModelPose, headYaw: Float, headPitch: Float, position: Float, speed: Float, age: Float, entityId: Int, holdingItem: Boolean) {
        villager(pose, headYaw, headPitch, position, speed, age, false)
        val nose = pose["nose"]
        if (holdingItem) {
            nose.offset(0.0f, 1.0f, -1.5f)
            nose.pitch = -0.9f
            nose.roll = 0.0f
        } else {
            val rate = 0.01f * (entityId % 10)
            nose.pitch = rad(sin(age * rate) * 4.5f)
            nose.roll = rad(cos(age * rate) * 2.5f)
        }
    }
}

/** Behaviors 49 and 50: villager with profession/type/level overlays. */
class VillagerRenderer(renderer: EntitiesRenderer, entity: Villager) : LivingModelRenderer<Villager>(renderer, entity) {
    private val adult = ModelPose(ADULT.mesh)
    private val baby = ModelPose(BABY.mesh)
    private val worn = WornHead.Layer(this, WornHead.VILLAGER)
    private val crossed = HeldItems.CrossedArms(this)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val pose = if (state.baby) baby else adult
        val model = if (state.baby) BABY else ADULT
        VillagerAnimation.villager(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, entity.unhappyTimer > 0)
        submitBase(model.name, model.mesh, pose, base)
        worn.submit(base, pose, state.baby, state.headWalkPosition)
        crossed.submit(entity, base, pose)
        if (state.invisible) return
        for (overlay in VillagerOverlays.overlays("villager", entity.villagerData, state.baby, VillagerOverlays.hats(renderer.context.environment.assets))) {
            val textured = OVERLAYS[overlay] ?: continue
            submit(textured.name, textured.mesh, pose, base, order = overlay.order)
        }
    }

    companion object {
        private val ADULT_MESH = HumanoidMeshes.villager()
        private val BABY_MESH = HumanoidMeshes.babyVillager()
        val ADULT = Textured("villager", ADULT_MESH, "villager/villager")
        val BABY = Textured("baby_villager", BABY_MESH, "villager/villager_baby")
        val OVERLAYS = VillagerOverlays.Layer("villager", "villager", ADULT_MESH, BABY_MESH)

        val VILLAGER = Factory<Villager>(Villager.identifier, { listOf(ADULT, BABY) + OVERLAYS.all }) { renderer, entity -> VillagerRenderer(renderer, entity) }
    }
}

/** Behavior 51: wandering trader. */
class WanderingTraderRenderer(renderer: EntitiesRenderer, entity: WanderingTrader) : LivingModelRenderer<WanderingTrader>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)
    private val worn = WornHead.Layer(this)
    private val crossed = HeldItems.CrossedArms(this)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        VillagerAnimation.villager(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, entity.unhappyTimer > 0)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
        worn.submit(base, pose, state.baby, state.headWalkPosition)
        crossed.submit(entity, base, pose)
    }

    companion object {
        val MODEL = Textured("villager", HumanoidMeshes.villager(), "wandering_trader/wandering_trader")
        val WANDERING_TRADER = Factory<WanderingTrader>(WanderingTrader.identifier, { listOf(MODEL) }) { renderer, entity -> WanderingTraderRenderer(renderer, entity) }
    }
}

/** Behaviors 51, 58 and 128: zombie villager with profession overlays and shaking while converting. */
class ZombieVillagerRenderer(renderer: EntitiesRenderer, entity: ZombieVillager) : LivingModelRenderer<ZombieVillager>(renderer, entity) {
    private val adult = ModelPose(ADULT.mesh)
    private val baby = ModelPose(BABY.mesh)
    private val input = HumanoidAnimation.Input()
    private val worn = WornHead.Layer(this, WornHead.VILLAGER)
    private val held = HeldItems.Layer(this)
    private val armor = HumanoidArmor.Layer(HumanoidArmor.ZOMBIE_VILLAGER)
    private val wings = Wings.Layer()

    override fun isShaking() = super.isShaking() || entity.isConverting

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val pose = if (state.baby) baby else adult
        val model = if (state.baby) BABY else ADULT
        MobItems.poses(entity, input, state.mainArm)
        ZombieRenderer.zombie(pose, state, input, entity.isAggressive, !state.baby || entity.equipment[EquipmentSlots.MAIN_HAND] == null)
        submitBase(model.name, model.mesh, pose, base)
        worn.submit(base, pose, state.baby, state.headWalkPosition)
        wings.submit(this, base, state.baby, state.partial, state.crouching)
        held.submit(entity, state, base) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }
        armor.submit(this, base, pose, state.baby)
        if (state.invisible) return
        for (overlay in VillagerOverlays.overlays("zombie_villager", entity.villagerData, state.baby, VillagerOverlays.hats(renderer.context.environment.assets))) {
            val textured = OVERLAYS[overlay] ?: continue
            submit(textured.name, textured.mesh, pose, base, order = overlay.order)
        }
    }

    companion object {
        private val ADULT_MESH = HumanoidMeshes.zombieVillager()
        private val BABY_MESH = HumanoidMeshes.babyZombieVillager()
        val ADULT = Textured("zombie_villager", ADULT_MESH, "zombie_villager/zombie_villager")
        val BABY = Textured("baby_zombie_villager", BABY_MESH, "zombie_villager/zombie_villager_baby")
        val OVERLAYS = VillagerOverlays.Layer(
            "zombie_villager", "zombie_villager", ADULT_MESH, BABY_MESH,
            babyNoHat = BABY_MESH.replace("head") { it.copy(cubes = emptyList(), children = emptyMap()) },
        )

        val ZOMBIE_VILLAGER = Factory<ZombieVillager>(ZombieVillager.identifier, { listOf(ADULT, BABY) + OVERLAYS.all }, { HumanoidArmor.register(it, HumanoidArmor.ZOMBIE_VILLAGER) }) { renderer, entity -> ZombieVillagerRenderer(renderer, entity) }
    }
}

/** Behavior 102: witch. */
class WitchRenderer(renderer: EntitiesRenderer, entity: Witch) : LivingModelRenderer<Witch>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)
    private val item = HeldItems.CrossedArms(this)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val main = entity.equipment[EquipmentSlots.MAIN_HAND]
        val holding = main != null || entity.isDrinkingPotion
        VillagerAnimation.witch(pose, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, entity.id ?: 0, holding)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
        if (main?.item?.identifier == POTION) item.submit(entity, base, pose) { HeldItems.witchPotion(it, pose) } else item.submit(entity, base, pose)
    }

    companion object {
        private val POTION = minecraft("potion")
        val MODEL = Textured("witch", HumanoidMeshes.witch(), "witch/witch")
        val WITCH = Factory<Witch>(Witch.identifier, { listOf(MODEL) }) { renderer, entity -> WitchRenderer(renderer, entity) }
    }
}
