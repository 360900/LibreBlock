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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.entities.entities.monster.raid.AbstractIllager
import org.libreblock.data.entities.entities.monster.raid.Evoker
import org.libreblock.data.entities.entities.monster.raid.Illusioner
import org.libreblock.data.entities.entities.monster.raid.Pillager
import org.libreblock.data.entities.entities.monster.raid.SpellcasterIllager
import org.libreblock.data.entities.entities.monster.raid.Vindicator
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.lerp
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.ArmPose
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import java.util.Random

/** Behavior 53: illager poses and animation. */
object IllagerAnimation {
    private const val PI_F = PI.toFloat()

    enum class Pose { CROSSED, ATTACKING, SPELLCASTING, BOW_AND_ARROW, CROSSBOW_HOLD, CROSSBOW_CHARGE, CELEBRATING, NEUTRAL }

    /** Behavior 53: weapon-down swing shared by illagers and piglins (behavior 56). */
    fun weaponDownSwing(pose: ModelPose, mainArm: Arms, swing: Float, age: Float) {
        val a2 = sin(swing * PI_F)
        val a = sin((1.0f - (1.0f - swing) * (1.0f - swing)) * PI_F)
        val right = pose["right_arm"]
        val left = pose["left_arm"]
        right.roll = 0.0f; left.roll = 0.0f
        right.yaw = PI_F / 20.0f; left.yaw = -PI_F / 20.0f
        val main = if (mainArm == Arms.RIGHT) right else left
        val other = if (mainArm == Arms.RIGHT) left else right
        main.pitch = -1.8849558f + cos(age * 0.09f) * 0.15f + a2 * 2.2f - a * 0.4f
        other.pitch = cos(age * 0.19f) * 0.5f + a2 * 1.2f - a * 0.4f
    }

    fun animate(pose: ModelPose, state: LivingRenderState, armPose: Pose, mainHandEmpty: Boolean, crossbowCharge: Float = 0.0f, showHat: Boolean = false) {
        pose.reset()
        val head = pose["head"]
        head.yaw = rad(state.headYaw)
        head.pitch = rad(state.headPitch)
        pose["hat"].visible = showHat
        val right = pose["right_arm"]
        val left = pose["left_arm"]
        val rightLeg = pose["right_leg"]
        val leftLeg = pose["left_leg"]
        if (state.passenger) {
            right.rotation(-PI_F / 5.0f, 0.0f, 0.0f)
            left.rotation(-PI_F / 5.0f, 0.0f, 0.0f)
            rightLeg.rotation(-1.4137167f, PI_F / 10.0f, 0.07853982f)
            leftLeg.rotation(-1.4137167f, -PI_F / 10.0f, -0.07853982f)
        } else {
            right.rotation(cos(state.walkPosition * 0.6662f + PI_F) * state.walkSpeed, 0.0f, 0.0f)
            left.rotation(cos(state.walkPosition * 0.6662f) * state.walkSpeed, 0.0f, 0.0f)
            rightLeg.rotation(cos(state.walkPosition * 0.6662f) * 0.7f * state.walkSpeed, 0.0f, 0.0f)
            leftLeg.rotation(cos(state.walkPosition * 0.6662f + PI_F) * 0.7f * state.walkSpeed, 0.0f, 0.0f)
        }
        when (armPose) {
            Pose.ATTACKING -> {
                if (mainHandEmpty) HumanoidAnimation.zombieArms(pose, true, true, state.swing)
                else weaponDownSwing(pose, state.mainArm, state.swing, state.age)
                HumanoidAnimation.bob(pose, Arms.RIGHT, state.age)
                HumanoidAnimation.bob(pose, Arms.LEFT, state.age)
            }

            Pose.SPELLCASTING -> {
                right.z = 0.0f; right.x = -5.0f
                left.z = 0.0f; left.x = 5.0f
                val pitch = cos(state.age * 0.6662f) * 0.25f
                right.rotation(pitch, 0.0f, 3.0f * PI_F / 4.0f)
                left.rotation(pitch, 0.0f, -3.0f * PI_F / 4.0f)
            }

            Pose.BOW_AND_ARROW -> {
                right.yaw = -0.1f + head.yaw
                right.pitch = -PI_F / 2.0f + head.pitch
                left.pitch = -0.9424779f + head.pitch
                left.yaw = head.yaw - 0.4f
                left.roll = PI_F / 2.0f
            }

            Pose.CROSSBOW_HOLD -> {
                val input = HumanoidAnimation.Input(rightArm = ArmPose.CROSSBOW_HOLD)
                HumanoidAnimation.apply(pose, state, input, Arms.RIGHT)
            }

            Pose.CROSSBOW_CHARGE -> {
                val input = HumanoidAnimation.Input(rightArm = ArmPose.CROSSBOW_CHARGE, crossbowCharge = crossbowCharge)
                HumanoidAnimation.apply(pose, state, input, Arms.RIGHT)
            }

            Pose.CELEBRATING -> {
                right.z = 0.0f; right.x = -5.0f
                left.z = 0.0f; left.x = 5.0f
                val pitch = cos(state.age * 0.6662f) * 0.05f
                right.rotation(pitch, 0.0f, 2.670354f)
                left.rotation(pitch, 0.0f, -3.0f * PI_F / 4.0f)
            }

            Pose.CROSSED, Pose.NEUTRAL -> Unit
        }
        val crossed = armPose == Pose.CROSSED
        pose["arms"].visible = crossed
        right.visible = !crossed
        left.visible = !crossed
    }
}

/** Behaviors 52 to 54: pillager, vindicator, evoker and illusioner. */
class IllagerRenderer<E : AbstractIllager>(renderer: EntitiesRenderer, entity: E, private val model: Textured, private val showHat: Boolean = false) : LivingModelRenderer<E>(renderer, entity) {
    private val pose = ModelPose(model.mesh)
    private val illusionPrev = Array(4) { Vec3f.EMPTY }
    private val illusionCurr = Array(4) { Vec3f.EMPTY }
    private var illusionTicks = 0
    private var copies: Array<Vec3f>? = null
    private var lastAge = -1
    private val random = Random()
    private val layers = Array(if (entity is Illusioner) 4 else 1) { WornHead.Layer(this) to HeldItems.Layer(this) }

    private fun culling(base: AABB?) = base?.let { if (entity is Illusioner) AABB(it.min.x - 3.0, it.min.y, it.min.z - 3.0, it.max.x + 3.0, it.max.y, it.max.z + 3.0) else it }

    override fun cullingBox(partial: Float): AABB? = culling(super.cullingBox(partial))

    override val usesCullingBox get() = entity is Illusioner

    private fun tickIllusions() {
        if (entity !is Illusioner || !entity.isInvisible) return
        if (illusionTicks > 0) illusionTicks--
        if (entity.hurtTime == 1 || entity.age % 1200 == 0) {
            illusionTicks = 3
            for (i in 0 until 4) {
                illusionPrev[i] = illusionCurr[i]
                val n1 = random.nextInt(13)
                val n2 = random.nextInt(6)
                val n3 = random.nextInt(13)
                illusionCurr[i] = Vec3f((-6 + n1) * 0.5f, max(0, n2 - 4).toFloat(), (-6 + n3) * 0.5f)
            }
        } else if (entity.hurtTime == org.libreblock.data.entities.entities.LivingEntity.HURT_DURATION - 1) {
            illusionTicks = 3
            for (i in 0 until 4) {
                illusionPrev[i] = illusionCurr[i]
                illusionCurr[i] = Vec3f.EMPTY
            }
        }
    }

    /** other/gaps-14 Edge case 7: a name tag for each copy of an invisible illusioner. */
    override val copyOffsets get() = copies ?: super.copyOffsets

    private fun armPose(): IllagerAnimation.Pose = when (entity) {
        is Pillager -> when {
            entity.isChargingCrossbow -> IllagerAnimation.Pose.CROSSBOW_CHARGE
            MobItems.mainHand(entity, MobItems.CROSSBOW) -> IllagerAnimation.Pose.CROSSBOW_HOLD
            entity.isAggressive -> IllagerAnimation.Pose.ATTACKING
            else -> IllagerAnimation.Pose.NEUTRAL
        }

        is Vindicator -> when {
            entity.isAggressive -> IllagerAnimation.Pose.ATTACKING
            entity.isCelebrating -> IllagerAnimation.Pose.CELEBRATING
            else -> IllagerAnimation.Pose.CROSSED
        }

        is SpellcasterIllager -> when {
            entity.spell != SpellcasterIllager.Spells.NONE -> IllagerAnimation.Pose.SPELLCASTING
            entity is Illusioner && entity.isAggressive -> IllagerAnimation.Pose.BOW_AND_ARROW
            entity.isCelebrating -> IllagerAnimation.Pose.CELEBRATING
            else -> IllagerAnimation.Pose.CROSSED
        }

        else -> IllagerAnimation.Pose.CROSSED
    }

    /** Behavior 42 gating: vindicator while aggressive, evoker while casting, illusioner while casting or aggressive, pillager always. */
    private fun drawsHeld() = when (entity) {
        is Vindicator -> entity.isAggressive
        is Illusioner -> entity.spell != SpellcasterIllager.Spells.NONE || entity.isAggressive
        is SpellcasterIllager -> entity.spell != SpellcasterIllager.Spells.NONE
        else -> true
    }

    private fun submitCopy(model: Textured, state: LivingRenderState, index: Int, base: MMat4f) {
        val (worn, held) = layers[index]
        worn.submit(base, pose, state.baby, state.walkPosition)
        if (drawsHeld()) held.submit(entity, state, base) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) } else held.hide()
        submit(model.name, model.mesh, pose, base, translucent = false)
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        if (entity is Illusioner && entity.age != lastAge) {
            lastAge = entity.age
            tickIllusions()
        }
        IllagerAnimation.animate(pose, state, armPose(), MobItems.mainHandEmpty(entity), HumanoidAnimation.crossbowCharge(entity), showHat)
        if (entity is Illusioner) {
            copies = null
            if (!state.invisible) {
                for (i in 1 until layers.size) {
                    layers[i].first.hide()
                    layers[i].second.hide()
                }
                submitCopy(model, state, 0, base)
            } else {
                val copies = Array(4) { Vec3f.EMPTY }
                val k = if (illusionTicks == 0) 0.0f else ((illusionTicks - state.partial) / 3.0f).coerceAtLeast(0.0f).pow(0.25f)
                for (i in 0 until 4) {
                    val ox = lerp(k, illusionCurr[i].x, illusionPrev[i].x) + cos(i + state.age * 0.5f) * 0.025f
                    val oy = lerp(k, illusionCurr[i].y, illusionPrev[i].y) + cos(i + state.age * 0.75f) * 0.0125f
                    val oz = lerp(k, illusionCurr[i].z, illusionPrev[i].z) + cos(i + state.age * 0.7f) * 0.025f
                    copies[i] = Vec3f(ox, oy, oz)
                    // Copy and tag share the entity frame, before the body's turn, scale and axis flips.
                    val shift = matrix.unsafe * Vec4f(ox, oy, oz, 0.0f)
                    val copy = MMat4f(base).apply {
                        this[0, 3] += shift.x
                        this[1, 3] += shift.y
                        this[2, 3] += shift.z
                    }
                    submitCopy(model, state, i, copy)
                }
                this.copies = copies
            }
            return
        }
        val (worn, held) = layers[0]
        worn.submit(base, pose, state.baby, state.walkPosition)
        if (drawsHeld()) held.submit(entity, state, base) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) } else held.hide()
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        private val MESH = HumanoidMeshes.illager()
        val PILLAGER_MODEL = Textured("illager", MESH, "illager/pillager")
        val VINDICATOR_MODEL = Textured("illager", MESH, "illager/vindicator")
        val EVOKER_MODEL = Textured("illager", MESH, "illager/evoker")
        val ILLUSIONER_MODEL = Textured("illager", MESH, "illager/illusioner")

        val PILLAGER = Factory<Pillager>(Pillager.identifier, { listOf(PILLAGER_MODEL) }) { r, e -> IllagerRenderer(r, e, PILLAGER_MODEL) }
        val VINDICATOR = Factory<Vindicator>(Vindicator.identifier, { listOf(VINDICATOR_MODEL) }) { r, e -> IllagerRenderer(r, e, VINDICATOR_MODEL) }
        val EVOKER = Factory<Evoker>(Evoker.identifier, { listOf(EVOKER_MODEL) }) { r, e -> IllagerRenderer(r, e, EVOKER_MODEL) }
        val ILLUSIONER = Factory<Illusioner>(Illusioner.identifier, { listOf(ILLUSIONER_MODEL) }) { r, e -> IllagerRenderer(r, e, ILLUSIONER_MODEL, showHat = true) }
    }
}
