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
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.SpearAnimation
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.EntityItemOwner
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import kotlin.math.PI

/** Held-item layer transforms, including the stab and spear use item transforms. */
object HeldItems {
    private const val PI_F = PI.toFloat()

    fun side(arm: Arms) = if (arm == Arms.RIGHT) 1.0f else -1.0f

    fun arm(arm: Arms) = if (arm == Arms.RIGHT) "right_arm" else "left_arm"

    /** The item of [arm]: the main hand on the main arm, otherwise the off hand. */
    fun item(entity: LivingEntity, mainArm: Arms, arm: Arms): ItemStack? = entity.equipment[if (arm == mainArm) EquipmentSlots.MAIN_HAND else EquipmentSlots.OFF_HAND]

    /** A part transform: translate by the pivot (X moved by [dx] pixels) / 16, rotate Z, Y, X unless all are 0, scale unless 1. */
    fun part(matrix: MMat4f, part: ModelPose.Part, dx: Float = 0.0f, pitch: Float = part.pitch) {
        matrix.translateAssign(Vec3f((part.x + dx) / 16.0f, part.y / 16.0f, part.z / 16.0f))
        if (pitch != 0.0f || part.yaw != 0.0f || part.roll != 0.0f) {
            matrix.rotateZAssign(part.roll)
            matrix.rotateYAssign(part.yaw)
            matrix.rotateXAssign(pitch)
        }
        if (part.sx != 1.0f || part.sy != 1.0f || part.sz != 1.0f) matrix.scaleAssign(Vec3f(part.sx, part.sy, part.sz))
    }

    /** The part transforms from the model root down to [name]; [dx] applies to [name] only. */
    fun chain(matrix: MMat4f, pose: ModelPose, name: String, dx: Float = 0.0f) {
        val path = pose[name].path.split('.')
        for ((index, name) in path.withIndex()) part(matrix, pose[name], if (index == path.lastIndex) dx else 0.0f)
    }

    /** Humanoid models and illagers: root then arm; [shift] pixels inward for the skeleton family (1) or a slim player (0.5). */
    fun humanoid(matrix: MMat4f, pose: ModelPose, arm: Arms, shift: Float = 0.0f) = chain(matrix, pose, arm(arm), side(arm) * shift)

    fun allay(matrix: MMat4f, pose: ModelPose) {
        chain(matrix, pose, "body")
        matrix.translateAssign(Vec3f(0.0f, 1.0f / 16.0f, 3.0f / 16.0f))
        matrix.rotateXAssign(pose["right_arm"].pitch)
        matrix.scaleAssign(Vec3f(0.7f))
        matrix.translateAssign(Vec3f(1.0f / 16.0f, 0.0f, 0.0f))
    }

    fun vex(matrix: MMat4f, pose: ModelPose, arm: Arms) {
        chain(matrix, pose, arm(arm))
        matrix.scaleAssign(Vec3f(0.55f))
        matrix.translateAssign(Vec3f(side(arm) * 0.046875f, -0.15625f, 0.078125f))
    }

    fun copperGolem(matrix: MMat4f, pose: ModelPose, arm: Arms, idle: Boolean) {
        chain(matrix, pose, arm(arm))
        if (idle) {
            matrix.rotateYAssign(rad(-side(arm) * 90.0f))
            matrix.translateAssign(Vec3f(0.0f, 0.0f, 0.125f))
        } else {
            matrix.scaleAssign(Vec3f(0.55f))
            matrix.translateAssign(Vec3f(-0.125f, 0.3125f, -0.1875f))
        }
    }

    /** Steps 2 and 3: turn −90 degrees around X and 180 around Y, then the hand offset in pixels. */
    fun hold(matrix: MMat4f, arm: Arms, baby: Boolean) {
        matrix.rotateXAssign(-PI_F / 2.0f)
        matrix.rotateYAssign(PI_F)
        matrix.translateAssign(if (baby) Vec3f(0.0f, 1.0f / 16.0f, -4.5f / 16.0f) else Vec3f(side(arm) / 16.0f, 2.0f / 16.0f, -10.0f / 16.0f))
    }

    /** Behavior 50: the crossed-arms item of villagers and the wandering trader, from the model root through the arms part. */
    fun crossedArms(matrix: MMat4f, pose: ModelPose) {
        chain(matrix, pose, "arms")
        matrix.rotateXAssign(0.75f)
        matrix.scaleAssign(Vec3f(1.07f))
        matrix.translateAssign(Vec3f(0.0f, 0.13f, -0.34f))
        matrix.rotateXAssign(PI_F)
    }

    /** A witch's potion, drawn from the nose. */
    fun witchPotion(matrix: MMat4f, pose: ModelPose) {
        chain(matrix, pose, "nose")
        matrix.translateAssign(Vec3f(0.0625f, 0.25f, 0.0f))
        matrix.rotateZAssign(PI_F)
        matrix.rotateXAssign(rad(140.0f))
        matrix.rotateZAssign(rad(10.0f))
        matrix.rotateXAssign(PI_F)
    }

    /** A used spyglass at the head display context: root, head with its pitch clamped to −π/6..π/2, head item turn, then the eye offset. */
    fun spyglass(matrix: MMat4f, pose: ModelPose, arm: Arms) {
        val path = pose["head"].path.split('.')
        for ((index, name) in path.withIndex()) {
            val current = pose[name]
            part(matrix, current, pitch = if (index == path.lastIndex) current.pitch.coerceIn(-PI_F / 6.0f, PI_F / 2.0f) else current.pitch)
        }
        matrix.translateAssign(Vec3f(0.0f, -0.25f, 0.0f))
        matrix.rotateYAssign(PI_F)
        matrix.scaleAssign(Vec3f(0.625f, -0.625f, -0.625f))
        matrix.translateAssign(Vec3f(side(arm) * 2.5f / 16.0f, -1.0f / 16.0f, 0.0f))
    }

    /** The stab item transform of a stab swing on [arm]; [mainHand] supplies the kinetic forward movement. */
    fun stab(matrix: MMat4f, state: LivingRenderState, arm: Arms, mainHand: ItemStack?) {
        if (state.swingType != SwingTypes.STAB || arm != state.swingArm || state.swing <= 0.0f) return
        val forward = ItemData.kineticWeaponData(mainHand)?.forward ?: 0.0f
        SpearAnimation.stabItem(matrix, state.swing, forward)
    }

    /** The spear use item transform applied to the held item of [arm] when the spear use rule selects it. */
    fun useItem(matrix: MMat4f, state: LivingRenderState, arm: Arms) {
        if (state.usingTicks == 0 || (state.usingArm != null && state.usingArm != arm)) return
        val kinetic = ItemData.kineticWeaponData(state.hand(arm)) ?: return
        SpearAnimation.useItem(matrix, SpearAnimation.kinetic(kinetic), state.usingTicks.toFloat(), side(arm), state.swing, state.sinceKineticHit)
    }

    /** The full item matrix of a hand: [hand] applies the model's hand transform, then steps 2 and 3. */
    fun matrix(base: MMat4f, arm: Arms, baby: Boolean, hand: (MMat4f, Arms) -> Unit) = MMat4f(base).apply {
        hand(this, arm)
        hold(this, arm, baby)
    }

    /** One renderer's held-item layer: the right hand item, then the left, at the third-person display contexts. */
    class Layer(renderer: EntityRenderer<*>) {
        private val right = ItemFeature(renderer, null, DisplayPositions.THIRD_PERSON_RIGHT_HAND, many = false)
        private val left = ItemFeature(renderer, null, DisplayPositions.THIRD_PERSON_LEFT_HAND, many = false)

        init {
            renderer.features += right
            renderer.features += left
        }

        fun hide() {
            right.stack = null
            left.stack = null
        }

        private fun feature(arm: Arms) = if (arm == Arms.RIGHT) right else left

        /** Draws both hands; [baby] selects the baby hand offset (never for an armor stand). */
        fun submit(entity: LivingEntity, state: LivingRenderState, base: MMat4f, baby: Boolean = state.baby, hand: (MMat4f, Arms) -> Unit) {
            for (arm in ARMS) {
                val feature = feature(arm)
                val stack = item(entity, state.mainArm, arm)
                feature.stack = stack
                feature.display = context(arm)
                if (stack != null) feature.transform = matrix(base, arm, baby, hand).apply {
                    stab(this, state, arm, entity.equipment[EquipmentSlots.MAIN_HAND])
                    useItem(this, state, arm)
                }
            }
        }

        /** Draws [stack] in [arm] at the head display context with the given transform. */
        fun head(arm: Arms, stack: ItemStack, matrix: MMat4f) {
            val feature = feature(arm)
            feature.stack = stack
            feature.display = DisplayPositions.HEAD
            feature.transform = matrix
        }
    }

    /** Behavior 50: the main-hand item at the ground display context on the crossed arms. */
    class CrossedArms(renderer: EntityRenderer<*>) {
        private val feature = ItemFeature(renderer, null, DisplayPositions.GROUND, many = false).also { renderer.features += it }

        fun submit(entity: LivingEntity, base: MMat4f, pose: ModelPose, transform: (MMat4f) -> Unit = { crossedArms(it, pose) }) {
            val stack = entity.equipment[EquipmentSlots.MAIN_HAND]
            feature.stack = stack
            if (stack != null) feature.transform = MMat4f(base).apply(transform)
        }
    }

    private val ARMS = arrayOf(Arms.RIGHT, Arms.LEFT)

    /** Whether the item model of [stack], held in [arm], has layers. */
    fun hasLayers(renderer: EntityRenderer<*>, stack: ItemStack?, arm: Arms): Boolean {
        if (stack == null) return false
        val models = renderer.renderer.context.models.item.models
        if (!models.loaded) return true
        val context = DisplayContext.fromPosition(context(arm))
        return !models.resolve(stack, context, EntityItemOwner(renderer.entity), ItemFeature.seed(renderer.entity.id, true, context)).empty
    }

    fun context(arm: Arms) = if (arm == Arms.RIGHT) DisplayPositions.THIRD_PERSON_RIGHT_HAND else DisplayPositions.THIRD_PERSON_LEFT_HAND
}
