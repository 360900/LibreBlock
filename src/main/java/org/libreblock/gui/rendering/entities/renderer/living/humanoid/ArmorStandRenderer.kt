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
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.monster.Giant
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation.ArmPose
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import kotlin.math.PI
import kotlin.math.sin

/** Armor stand pose and wiggle animation. */
object ArmorStandAnimation {

    /** Wiggle Y offset in degrees when [wiggle] is between 0 (inclusive) and 5 (exclusive). */
    fun wiggleDegrees(wiggle: Float) = if (wiggle >= 0.0f && wiggle < 5.0f) sin((wiggle / 1.5f) * PI.toFloat()) * 3.0f else 0.0f

    fun animate(
        pose: ModelPose,
        state: LivingRenderState,
        head: Vec3f,
        body: Vec3f,
        leftArm: Vec3f,
        rightArm: Vec3f,
        leftLeg: Vec3f,
        rightLeg: Vec3f,
        showArms: Boolean,
        showBasePlate: Boolean,
        entityYaw: Float,
    ) {
        HumanoidAnimation.setup(pose, state)
        pose["hat"].visible = false
        pose["head"].rotation(rad(head.x), rad(head.y), rad(head.z))
        val bx = rad(body.x); val by = rad(body.y); val bz = rad(body.z)
        pose["body"].rotation(bx, by, bz)
        pose["right_body_stick"].rotation(bx, by, bz)
        pose["left_body_stick"].rotation(bx, by, bz)
        pose["shoulder_stick"].rotation(bx, by, bz)
        pose["left_arm"].apply { rotation(rad(leftArm.x), rad(leftArm.y), rad(leftArm.z)); visible = showArms }
        pose["right_arm"].apply { rotation(rad(rightArm.x), rad(rightArm.y), rad(rightArm.z)); visible = showArms }
        pose["left_leg"].rotation(rad(leftLeg.x), rad(leftLeg.y), rad(leftLeg.z))
        pose["right_leg"].rotation(rad(rightLeg.x), rad(rightLeg.y), rad(rightLeg.z))
        pose["base_plate"].apply { rotation(0.0f, -rad(entityYaw), 0.0f); visible = showBasePlate }
    }
}

/** Armor stand renderer (adult and small). */
class ArmorStandRenderer(renderer: EntitiesRenderer, entity: ArmorStand) : LivingModelRenderer<ArmorStand>(renderer, entity) {
    private val adult = ModelPose(ADULT.mesh)
    private val small = ModelPose(SMALL.mesh)
    private val armor = HumanoidArmor.Layer(HumanoidArmor.ARMOR_STAND)
    private val wings = Wings.Layer()
    private val held = HeldItems.Layer(this)
    private val worn = WornHead.Layer(this)

    override val writesOutline get() = !entity.isMarker

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        matrix.rotateYAssign(rad(180.0f - placement.bodyRotation))
        val wiggle = (entity.session.world.time.age - entity.lastHit).toFloat() + state.partial
        matrix.rotateYAssign(rad(ArmorStandAnimation.wiggleDegrees(wiggle)))
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        if (entity.isMarker && state.invisible && !state.ghost) return
        val isSmall = entity.isSmall
        val model = if (isSmall) SMALL else ADULT
        val pose = if (isSmall) small else adult
        ArmorStandAnimation.animate(
            pose, state,
            entity.headRotation, entity.bodyRotation,
            entity.leftArmRotation, entity.rightArmRotation,
            entity.leftLegRotation, entity.rightLegRotation,
            entity.hasArms, !entity.hasNoBasePlate, state.bodyRotation,
        )
        submitBase(model.name, model.mesh, pose, base)
        armor.submit(this, base, pose, isSmall)
        held.submit(entity, state, base, false) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }
        wings.submit(this, base, isSmall, state.partial, state.crouching)
        worn.submit(base, pose, false, state.headWalkPosition)
    }

    companion object {
        private val ADULT_MESH = HumanoidMeshes.armorStand()
        private val SMALL_MESH = HumanoidMeshes.small(ADULT_MESH, headCubes = true)
        val ADULT = Textured("armor_stand", ADULT_MESH, "armorstand/armorstand")
        val SMALL = Textured("armor_stand_small", SMALL_MESH, "armorstand/armorstand")

        val ARMOR_STAND = Factory<ArmorStand>(ArmorStand.identifier, { listOf(ADULT, SMALL) }, { HumanoidArmor.register(it, HumanoidArmor.ARMOR_STAND) }) { r, e -> ArmorStandRenderer(r, e) }
    }
}

/** Behavior 58: giant (humanoid mesh at mesh scale 6, non-aggressive zombie arm animation, shadow 3). */
class GiantRenderer(renderer: EntitiesRenderer, entity: Giant) : LivingModelRenderer<Giant>(renderer, entity) {
    private val pose = ModelPose(MODEL.mesh)
    private val input = HumanoidAnimation.Input()
    private val held = HeldItems.Layer(this)
    private val armor = HumanoidArmor.Layer(HumanoidArmor.GIANT)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        MobItems.poses(entity, input, state.mainArm)
        HumanoidAnimation.setup(pose, state, input, bob = false)
        if (input.rightArm != ArmPose.SPEAR && input.leftArm != ArmPose.SPEAR) {
            HumanoidAnimation.zombieArms(pose, false, true, state.swing, input.rightArm, input.leftArm)
        }
        HumanoidAnimation.bob(pose, Arms.RIGHT, state.age)
        HumanoidAnimation.bob(pose, Arms.LEFT, state.age)
        submitBase(MODEL.name, MODEL.mesh, pose, base)
        held.submit(entity, state, base) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm) }
        armor.submit(this, base, pose, state.baby)
    }

    companion object {
        val MODEL = Textured("giant", HumanoidMeshes.humanoid(scale = 6.0f), "zombie/zombie")
        val GIANT = Factory<Giant>(Giant.identifier, { listOf(MODEL) }, { HumanoidArmor.register(it, HumanoidArmor.GIANT) }) { r, e -> GiantRenderer(r, e) }
    }
}
