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
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.monster.ZombifiedPiglin
import org.libreblock.data.entities.entities.monster.piglin.AbstractPiglin
import org.libreblock.data.entities.entities.monster.piglin.Piglin
import org.libreblock.data.entities.entities.monster.piglin.PiglinBrute
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.ArmPose
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.arm
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.cos
import org.libreblock.gui.rendering.entities.model.code.sin
import org.libreblock.tags.MinecraftTagTypes
import kotlin.math.PI

/** Behaviors 55, 56 and 129: piglin, piglin brute and zombified piglin animation. */
object PiglinAnimation {
    private const val PI_F = PI.toFloat()

    enum class Pose { DEFAULT, ATTACKING_WITH_MELEE_WEAPON, CROSSBOW_HOLD, CROSSBOW_CHARGE, ADMIRING_ITEM, DANCING }

    private val LOVED = minecraft("piglin_loved")

    fun poseOf(entity: Piglin): Pose {
        val main = entity.equipment[EquipmentSlots.MAIN_HAND]
        val off = entity.equipment[EquipmentSlots.OFF_HAND]
        return when {
            entity.isDancing -> Pose.DANCING
            off != null && entity.session.tags[MinecraftTagTypes.ITEM]?.isIn(LOVED, off.item) == true -> Pose.ADMIRING_ITEM
            melee(entity) -> Pose.ATTACKING_WITH_MELEE_WEAPON
            entity.isChargingCrossbow -> Pose.CROSSBOW_CHARGE
            main != null && MobItems.holds(entity, MobItems.CROSSBOW) && ItemData.templates(main, "minecraft:charged_projectiles").isNotEmpty() -> Pose.CROSSBOW_HOLD
            else -> Pose.DEFAULT
        }
    }

    fun poseOf(entity: PiglinBrute) = if (melee(entity)) Pose.ATTACKING_WITH_MELEE_WEAPON else Pose.DEFAULT

    private fun melee(entity: AbstractPiglin) = entity.isAggressive && entity.equipment[EquipmentSlots.MAIN_HAND]?.let { ItemData.has(it, "minecraft:tool") } == true

    /** Behavior 55: piglin ears roll formula (adult default 30 deg, baby 5 deg). */
    fun ears(pose: ModelPose, age: Float, walkPosition: Float, walkSpeed: Float, baby: Boolean) {
        val f = 0.1f * age + 0.5f * walkPosition
        val a = 0.08f + 0.4f * walkSpeed
        val d = rad(if (baby) 5.0f else 30.0f)
        pose["left_ear"].roll = -d - cos(1.2f * f) * a
        pose["right_ear"].roll = d + cos(f) * a
    }

    /** Behavior 56: full piglin or piglin brute animation. */
    fun piglin(pose: ModelPose, state: LivingRenderState, piglinPose: Pose, baby: Boolean, input: HumanoidAnimation.Input, crossbowCharge: Float) {
        HumanoidAnimation.setup(pose, state, input)
        ears(pose, state.age, state.walkPosition, state.walkSpeed, baby)
        val head = pose["head"]
        val body = pose["body"]
        val right = pose["right_arm"]
        val left = pose["left_arm"]
        when (piglinPose) {
            Pose.DANCING -> {
                val d = state.age / 60.0f
                pose["right_ear"].roll = PI_F / 6.0f + rad(sin(30.0f * d) * 10.0f)
                pose["left_ear"].roll = -PI_F / 6.0f - rad(cos(30.0f * d) * 10.0f)
                head.x += sin(10.0f * d)
                head.y += sin(40.0f * d) + 0.4f
                val armRoll = rad(70.0f + cos(40.0f * d) * 10.0f)
                right.roll = armRoll
                left.roll = -armRoll
                right.y += sin(40.0f * d) * 0.5f - 0.5f
                left.y += sin(40.0f * d) * 0.5f + 0.5f
                body.y += sin(40.0f * d) * 0.35f
            }

            Pose.ATTACKING_WITH_MELEE_WEAPON -> {
                if (state.swing == 0.0f) pose.arm(state.mainArm).pitch = -1.8f
                else IllagerAnimation.weaponDownSwing(pose, state.mainArm, state.swing, state.age)
            }

            Pose.CROSSBOW_HOLD -> {
                val input = HumanoidAnimation.Input(
                    rightArm = if (state.mainArm == Arms.RIGHT) ArmPose.CROSSBOW_HOLD else ArmPose.EMPTY,
                    leftArm = if (state.mainArm == Arms.LEFT) ArmPose.CROSSBOW_HOLD else ArmPose.EMPTY,
                )
                HumanoidAnimation.apply(pose, state, input, state.mainArm)
            }

            Pose.CROSSBOW_CHARGE -> {
                val input = HumanoidAnimation.Input(
                    rightArm = if (state.mainArm == Arms.RIGHT) ArmPose.CROSSBOW_CHARGE else ArmPose.EMPTY,
                    leftArm = if (state.mainArm == Arms.LEFT) ArmPose.CROSSBOW_CHARGE else ArmPose.EMPTY,
                    crossbowCharge = crossbowCharge,
                )
                HumanoidAnimation.apply(pose, state, input, state.mainArm)
            }

            Pose.ADMIRING_ITEM -> {
                head.pitch = 0.5f
                head.yaw = 0.0f
                if (state.mainArm == Arms.LEFT) {
                    right.yaw = -0.5f; right.pitch = -0.9f
                } else {
                    left.yaw = 0.5f; left.pitch = -0.9f
                }
            }

            Pose.DEFAULT -> Unit
        }
    }

    /** Behavior 56: zombified piglin animation (humanoid + ears + zombie arms). */
    fun zombifiedPiglin(pose: ModelPose, state: LivingRenderState, aggressive: Boolean, mainHandEmpty: Boolean, baby: Boolean, input: HumanoidAnimation.Input) {
        ZombieRenderer.zombie(pose, state, input, aggressive, !baby || mainHandEmpty)
        ears(pose, state.age, state.walkPosition, state.walkSpeed, baby)
    }
}

/** Behaviors 55, 56 and 129: piglin, piglin brute and zombified piglin (translucent base model). */
class PiglinRenderer<E : LivingEntity>(
    renderer: EntitiesRenderer,
    entity: E,
    private val adultModel: Textured,
    private val babyModel: Textured,
    private val zombified: Boolean = false,
    armorMeshes: HumanoidArmor.Meshes = HumanoidArmor.PIGLIN,
) : LivingModelRenderer<E>(renderer, entity) {
    private val adult = ModelPose(adultModel.mesh)
    private val baby = ModelPose(babyModel.mesh)
    private val worn = WornHead.Layer(this, WornHead.PIGLIN)
    private val held = HeldItems.Layer(this)
    private val armor = HumanoidArmor.Layer(armorMeshes)
    private val wings = Wings.Layer()
    private val input = HumanoidAnimation.Input()

    override fun isShaking() = super.isShaking() || (entity is AbstractPiglin && entity.isShaking)

    private fun poseOf(): PiglinAnimation.Pose = when (entity) {
        is Piglin -> PiglinAnimation.poseOf(entity)
        is PiglinBrute -> PiglinAnimation.poseOf(entity)
        else -> PiglinAnimation.Pose.DEFAULT
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val isBaby = state.baby && entity !is PiglinBrute
        val pose = if (isBaby) baby else adult
        val model = if (isBaby) babyModel else adultModel
        MobItems.poses(entity, input, state.mainArm)
        if (zombified) {
            val z = entity as ZombifiedPiglin
            PiglinAnimation.zombifiedPiglin(pose, state, z.isAggressive, MobItems.mainHandEmpty(z), isBaby, input)
        } else {
            PiglinAnimation.piglin(pose, state, poseOf(), isBaby, input, HumanoidAnimation.crossbowCharge(entity, state.partial))
        }
        submitBase(model.name, model.mesh, pose, base, translucent = true)
        worn.submit(base, pose, isBaby, state.headWalkPosition)
        wings.submit(this, base, state.baby, state.partial, state.crouching)
        held.submit(entity, state, base) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }
        armor.submit(this, base, pose, state.baby)
    }

    companion object {
        private val ADULT_MESH = HumanoidMeshes.piglin()
        private val BABY_MESH = HumanoidMeshes.babyPiglin()
        val PIGLIN_ADULT = Textured("piglin", ADULT_MESH, "piglin/piglin")
        val PIGLIN_BABY = Textured("baby_piglin", BABY_MESH, "piglin/piglin_baby")
        val BRUTE_ADULT = Textured("piglin", ADULT_MESH, "piglin/piglin_brute")
        val ZOMBIFIED_ADULT = Textured("piglin", ADULT_MESH, "piglin/zombified_piglin")
        val ZOMBIFIED_BABY = Textured("baby_piglin", BABY_MESH, "piglin/zombified_piglin_baby")

        val PIGLIN = Factory<Piglin>(Piglin.identifier, { listOf(PIGLIN_ADULT, PIGLIN_BABY) }, { HumanoidArmor.register(it, HumanoidArmor.PIGLIN) }) { r, e -> PiglinRenderer(r, e, PIGLIN_ADULT, PIGLIN_BABY) }
        val PIGLIN_BRUTE = Factory<PiglinBrute>(PiglinBrute.identifier, { listOf(BRUTE_ADULT) }, { HumanoidArmor.register(it, HumanoidArmor.PIGLIN_BRUTE) }) { r, e -> PiglinRenderer(r, e, BRUTE_ADULT, BRUTE_ADULT, armorMeshes = HumanoidArmor.PIGLIN_BRUTE) }
        val ZOMBIFIED_PIGLIN = Factory<ZombifiedPiglin>(ZombifiedPiglin.identifier, { listOf(ZOMBIFIED_ADULT, ZOMBIFIED_BABY) }, { HumanoidArmor.register(it, HumanoidArmor.PIGLIN) }) { r, e -> PiglinRenderer(r, e, ZOMBIFIED_ADULT, ZOMBIFIED_BABY, zombified = true) }
    }
}
