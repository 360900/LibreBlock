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
import org.libreblock.data.entities.entities.monster.AbstractSkeleton
import org.libreblock.data.entities.entities.monster.Bogged
import org.libreblock.data.entities.entities.monster.Parched
import org.libreblock.data.entities.entities.monster.Skeleton
import org.libreblock.data.entities.entities.monster.Stray
import org.libreblock.data.entities.entities.monster.WitherSkeleton
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.ArmPose
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.sin

/** Behaviors 46 and 47: skeleton, stray, wither skeleton, bogged and parched. */
class SkeletonRenderer<E : AbstractSkeleton>(renderer: EntitiesRenderer, entity: E, private val skin: Skin) : LivingModelRenderer<E>(renderer, entity) {
    private val pose = ModelPose(skin.base.mesh)
    private val input = HumanoidAnimation.Input()
    private val worn = WornHead.Layer(this)
    private val held = HeldItems.Layer(this)
    private val armor = HumanoidArmor.Layer(skin.armor)
    private val wings = Wings.Layer()

    override fun isShaking() = if (entity is Skeleton) entity.isConverting else super.isShaking()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val aggressive = entity.isAggressive
        val bow = MobItems.mainHand(entity, MobItems.BOW)
        MobItems.poses(entity, input, state.mainArm)
        SkeletonAnimation.animate(pose, state, input, aggressive, bow)
        mushrooms(pose, entity is Bogged && entity.isSheared)
        submitBase(skin.base.name, skin.base.mesh, pose, base)
        worn.submit(base, pose, state.baby, state.walkPosition)
        wings.submit(this, base, state.baby, state.partial, state.crouching)
        held.submit(entity, state.mainArm, base, state.baby) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm, 1.0f) }
        armor.submit(this, base, pose, state.baby)
        val clothing = skin.clothing ?: return
        if (!state.invisible) submit(clothing.name, clothing.mesh, pose, base, order = 1)
    }

    /** The base model and the optional clothing layer of one skeleton type. */
    class Skin(val base: Textured, val clothing: Textured? = null, val armor: HumanoidArmor.Meshes = HumanoidArmor.HUMANOID) {
        val models get() = listOfNotNull(base, clothing)
    }

    companion object {
        /** Behavior 46: the bogged mushrooms show unless the bogged is sheared. */
        fun mushrooms(pose: ModelPose, sheared: Boolean) {
            if ("mushrooms" in pose) pose["mushrooms"].visible = !sheared
        }

        private val SKELETON_MESH = HumanoidMeshes.skeleton()
        private val CLOTHING_MESH = HumanoidMeshes.humanoid(64, 32, 0.25f)

        val SKELETON_SKIN = Skin(Textured("skeleton", SKELETON_MESH, "skeleton/skeleton"))
        val STRAY_SKIN = Skin(Textured("skeleton", SKELETON_MESH, "skeleton/stray"), Textured("stray_clothing", CLOTHING_MESH, "skeleton/stray_overlay"))
        val WITHER_SKELETON_SKIN = Skin(Textured("wither_skeleton", HumanoidMeshes.skeleton(1.2f), "skeleton/wither_skeleton"), armor = HumanoidArmor.WITHER_SKELETON)
        val BOGGED_SKIN = Skin(Textured("bogged", HumanoidMeshes.skeleton(mushrooms = true), "skeleton/bogged"), Textured("bogged_clothing", HumanoidMeshes.humanoid(64, 32, 0.2f), "skeleton/bogged_overlay"))
        val PARCHED_SKIN = Skin(Textured("parched", HumanoidMeshes.parched(), "skeleton/parched"))

        val SKELETON = Factory<Skeleton>(Skeleton.identifier, { SKELETON_SKIN.models }, { HumanoidArmor.register(it, SKELETON_SKIN.armor) }) { renderer, entity -> SkeletonRenderer(renderer, entity, SKELETON_SKIN) }
        val STRAY = Factory<Stray>(Stray.identifier, { STRAY_SKIN.models }, { HumanoidArmor.register(it, STRAY_SKIN.armor) }) { renderer, entity -> SkeletonRenderer(renderer, entity, STRAY_SKIN) }
        val WITHER_SKELETON = Factory<WitherSkeleton>(WitherSkeleton.identifier, { WITHER_SKELETON_SKIN.models }, { HumanoidArmor.register(it, WITHER_SKELETON_SKIN.armor) }) { renderer, entity -> SkeletonRenderer(renderer, entity, WITHER_SKELETON_SKIN) }
        val BOGGED = Factory<Bogged>(Bogged.identifier, { BOGGED_SKIN.models }, { HumanoidArmor.register(it, BOGGED_SKIN.armor) }) { renderer, entity -> SkeletonRenderer(renderer, entity, BOGGED_SKIN) }
        val PARCHED = Factory<Parched>(Parched.identifier, { PARCHED_SKIN.models }, { HumanoidArmor.register(it, PARCHED_SKIN.armor) }) { renderer, entity -> SkeletonRenderer(renderer, entity, PARCHED_SKIN) }
    }
}

/** Behaviors 46 and 47: the skeleton-family animation. */
object SkeletonAnimation {
    private const val PI_F = PI.toFloat()

    /** [input] carries the behavior 44 arm poses; the main arm takes the bow pose while aggressive with a bow. */
    fun animate(pose: ModelPose, state: LivingRenderState, input: HumanoidAnimation.Input = HumanoidAnimation.Input(), aggressive: Boolean, bow: Boolean) {
        if (aggressive && bow) {
            if (state.mainArm == Arms.RIGHT) input.rightArm = ArmPose.BOW_AND_ARROW else input.leftArm = ArmPose.BOW_AND_ARROW
        }
        val swinging = aggressive && !bow
        HumanoidAnimation.setup(pose, state, input, bob = !swinging)
        if (!swinging) return
        arms(pose, state.swing)
        HumanoidAnimation.bob(pose, Arms.RIGHT, state.age)
        HumanoidAnimation.bob(pose, Arms.LEFT, state.age)
    }

    /** Behavior 47, without the bob. */
    fun arms(pose: ModelPose, swing: Float) {
        val yawTerm = sin(swing * PI_F)
        val pitchTerm = sin((1.0f - (1.0f - swing) * (1.0f - swing)) * PI_F)
        val right = pose["right_arm"]
        val left = pose["left_arm"]
        right.roll = 0.0f
        left.roll = 0.0f
        val pitch = -PI_F / 2.0f - yawTerm * 1.2f + pitchTerm * 0.4f
        right.pitch = pitch
        left.pitch = pitch
        right.yaw = -(0.1f - yawTerm * 0.6f)
        left.yaw = 0.1f - yawTerm * 0.6f
    }
}
