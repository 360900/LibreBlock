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
import org.libreblock.data.entities.entities.monster.Drowned
import org.libreblock.data.entities.entities.monster.Frostbite
import org.libreblock.data.entities.entities.monster.Husk
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rotlerp
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.ArmPose
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.sin
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidMeshes.babyZombie
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidMeshes.humanoid
import kotlin.math.PI

/** Zombie, husk, drowned and frostbite (rendering/entity-models behaviors 43 to 45 and 127). */
class ZombieRenderer<E : Zombie>(renderer: EntitiesRenderer, entity: E, private val skin: Skin) : LivingModelRenderer<E>(renderer, entity) {
    private val adult = ModelPose(skin.adult.mesh)
    private val baby = ModelPose(skin.baby.mesh)
    private val input = HumanoidAnimation.Input()
    private val worn = WornHead.Layer(this, WornHead.ZOMBIE)
    private val held = HeldItems.Layer(this)
    private val armor = HumanoidArmor.Layer(skin.armor)
    private val wings = Wings.Layer()

    override fun isShaking() = super.isShaking() || entity.isConvertingToDrowned || entity.isConvertingToFrostbite

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        super.rotations(matrix, placement)
        if (entity is Drowned && state.swimAmount > 0.0f) {
            val pivot = state.height * 0.5f / state.scale
            matrix.translateAssign(Vec3f(0.0f, pivot, 0.0f))
            matrix.rotateXAssign(rad(state.swimAmount * (-10.0f - state.headPitch)))
            matrix.translateAssign(Vec3f(0.0f, -pivot, 0.0f))
        }
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val pose = if (state.baby) baby else adult
        val model = if (state.baby) skin.baby else skin.adult
        animate(pose, state)
        submitBase(model.name, model.mesh, pose, base)
        worn.submit(base, pose, state.baby, state.headWalkPosition)
        wings.submit(this, base, state.baby, state.partial, state.crouching)
        held.submit(entity, state, base) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }
        armor.submit(this, base, pose, state.baby)
        val outer = (if (state.baby) skin.babyOuter else skin.outer) ?: return
        if (!state.invisible) submit(outer.name, outer.mesh, pose, base, order = 1)
    }

    private fun animate(pose: ModelPose, state: LivingRenderState) {
        val main = entity.equipment[EquipmentSlots.MAIN_HAND]
        MobItems.poses(entity, input, state.mainArm)
        if (entity is Drowned && entity.isAggressive && main?.item?.identifier == TRIDENT) {
            if (state.mainArm == Arms.RIGHT) input.rightArm = ArmPose.THROW_TRIDENT else input.leftArm = ArmPose.THROW_TRIDENT
        }
        zombie(pose, state, input, entity.isAggressive, !state.baby || main == null)
        if (entity is Drowned && state.swimAmount > 0.0f) drownedSwim(pose, state, input)
    }

    /** The adult and baby models of one zombie type, with the optional outer layers. */
    class Skin(val adult: Textured, val baby: Textured, val outer: Textured? = null, val babyOuter: Textured? = null, val armor: HumanoidArmor.Meshes = HumanoidArmor.HUMANOID) {
        val models get() = listOfNotNull(adult, baby, outer, babyOuter)
    }

    companion object {
        private val TRIDENT = minecraft("trident")
        private val ADULT = humanoid()
        private val CUSTOM = humanoid(customLeft = true)
        private val CUSTOM_OUTER = humanoid(g = 0.25f, customLeft = true)
        private val BABY = babyZombie()
        private val BABY_OUTER = babyZombie(0.25f)

        val ZOMBIE_SKIN = Skin(Textured("humanoid", ADULT, "zombie/zombie"), Textured("baby_zombie", BABY, "zombie/zombie_baby"))
        val HUSK_SKIN = Skin(Textured("husk", humanoid(scale = 1.0625f), "zombie/husk"), Textured("baby_zombie", BABY, "zombie/husk_baby"), armor = HumanoidArmor.HUSK)
        val DROWNED_SKIN = Skin(
            Textured("humanoid_custom", CUSTOM, "zombie/drowned"), Textured("baby_zombie", BABY, "zombie/drowned_baby"),
            Textured("humanoid_custom_outer", CUSTOM_OUTER, "zombie/drowned_outer_layer"), Textured("baby_zombie_outer", BABY_OUTER, "zombie/drowned_outer_layer_baby"),
        )
        val FROSTBITE_SKIN = Skin(
            Textured("humanoid_custom", CUSTOM, "zombie/frostbite"), Textured("baby_zombie", BABY, "zombie/frostbite_baby"),
            Textured("humanoid_custom_outer", CUSTOM_OUTER, "zombie/frostbite_outer_layer"),
        )

        val ZOMBIE = Factory<Zombie>(Zombie.identifier, { ZOMBIE_SKIN.models }, { HumanoidArmor.register(it, ZOMBIE_SKIN.armor) }) { renderer, entity -> ZombieRenderer(renderer, entity, ZOMBIE_SKIN) }
        val HUSK = Factory<Husk>(Husk.identifier, { HUSK_SKIN.models }, { HumanoidArmor.register(it, HUSK_SKIN.armor) }) { renderer, entity -> ZombieRenderer(renderer, entity, HUSK_SKIN) }
        val DROWNED = Factory<Drowned>(Drowned.identifier, { DROWNED_SKIN.models }, { HumanoidArmor.register(it, DROWNED_SKIN.armor) }) { renderer, entity -> ZombieRenderer(renderer, entity, DROWNED_SKIN) }
        val FROSTBITE = Factory<Frostbite>(Frostbite.identifier, { FROSTBITE_SKIN.models }, { HumanoidArmor.register(it, FROSTBITE_SKIN.armor) }) { renderer, entity -> ZombieRenderer(renderer, entity, FROSTBITE_SKIN) }

        /** Behaviors 44 and 45: the humanoid animation, the zombie arms unless an arm takes the spear pose, then the arm bob. */
        fun zombie(pose: ModelPose, state: LivingRenderState, input: HumanoidAnimation.Input, aggressive: Boolean, raised: Boolean) {
            HumanoidAnimation.setup(pose, state, input, bob = false)
            if (input.rightArm != ArmPose.SPEAR && input.leftArm != ArmPose.SPEAR) HumanoidAnimation.zombieArms(pose, aggressive, raised, state.swing, input.rightArm, input.leftArm)
            HumanoidAnimation.bob(pose, Arms.RIGHT, state.age)
            HumanoidAnimation.bob(pose, Arms.LEFT, state.age)
        }

        /** Drowned swimming arm, leg and head animation; spear-pose, swinging and used arms keep their poses. */
        fun drownedSwim(pose: ModelPose, state: LivingRenderState, input: HumanoidAnimation.Input) {
            val pi = PI.toFloat()
            val swimAmount = state.swimAmount
            val wave = sin(0.1f * state.age)
            val rightArm = pose["right_arm"]
            val leftArm = pose["left_arm"]
            val swinging = if (state.swing > 0.0f) state.swingArm else null
            if (state.usingArm == null) {
                if (input.rightArm != ArmPose.SPEAR && swinging != Arms.RIGHT) {
                    rightArm.pitch = rotlerp(swimAmount, rightArm.pitch, -0.8f * pi) + swimAmount * 0.35f * wave
                    rightArm.roll = rotlerp(swimAmount, rightArm.roll, -0.15f)
                }
                if (input.leftArm != ArmPose.SPEAR && swinging != Arms.LEFT) {
                    leftArm.pitch = rotlerp(swimAmount, leftArm.pitch, -0.8f * pi) - swimAmount * 0.35f * wave
                    leftArm.roll = rotlerp(swimAmount, leftArm.roll, 0.15f)
                }
            }
            pose["left_leg"].pitch -= swimAmount * 0.55f * wave
            pose["right_leg"].pitch += swimAmount * 0.55f * wave
            pose["head"].pitch = 0.0f
        }
    }
}
