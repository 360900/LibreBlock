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

package org.libreblock.gui.rendering.entities.renderer.living.animal

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.animal.CopperGolem
import org.libreblock.data.entities.entities.animation.AnimationState as TrackerState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.KeyframeAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureAnimations
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.QuadrupedAnimation
import kotlin.math.max
import kotlin.math.min

/** The standing copper golem mesh of rendering/entity-models behavior 125; the spec's root part is named `copper_golem_root`. */
object CopperGolemMesh {

    fun standing() = EntityMesh.mesh(64, 64) {
        part("copper_golem_root", 0, 24, 0) {
            part("body", 0, -5, 0) {
                box(0, 15, -4, -6, -3, 8, 6, 6)
                part("head", 0, -6, 0) {
                    box(0, 0, -4, -5, -5, 8, 5, 10, inflate = 0.015f)
                    box(56, 0, -1, -2, -6, 2, 3, 2)
                    box(37, 8, -1, -9, -1, 2, 4, 2, inflate = -0.015f)
                    box(37, 0, -2, -13, -2, 4, 4, 4, inflate = -0.015f)
                }
                part("right_arm", -4, -6, 0) { box(36, 16, -3, -1, -2, 3, 10, 4) }
                part("left_arm", 4, -6, 0) { box(50, 16, 0, -1, -2, 3, 10, 4) }
            }
            part("right_leg", 0, -5, 0) { box(0, 27, -4, 0, -2, 4, 5, 4) }
            part("left_leg", 0, -5, 0) { box(16, 27, 0, 0, -2, 4, 5, 4) }
        }
    }
}

/** Behaviors 125 and 149: copper golem animations. */
object CopperGolemAnimation {
    const val ARM_PITCH = -0.87266463f
    const val ARM_YAW = 0.1134464f
    const val ARM_ROLL = 0.064577185f

    val WALK = KeyframeAnimation.parse(0.8333f, true, CreatureAnimations.COPPER_GOLEM_WALK)
    val IDLE = KeyframeAnimation.parse(3.5f, false, CreatureAnimations.COPPER_GOLEM_IDLE)
    val WALK_ITEM = KeyframeAnimation.parse(0.8333f, true, CreatureAnimations.COPPER_GOLEM_WALK_ITEM)
    val ITEM_DROP = KeyframeAnimation.parse(3.0f, true, CreatureAnimations.COPPER_GOLEM_ITEM_DROP)
    val ITEM_NO_DROP = KeyframeAnimation.parse(3.0f, true, CreatureAnimations.COPPER_GOLEM_ITEM_NO_DROP)
    val NO_ITEM_GET = KeyframeAnimation.parse(3.0f, true, CreatureAnimations.COPPER_GOLEM_NO_ITEM_GET)
    val NO_ITEM_NO_GET = KeyframeAnimation.parse(3.0f, true, CreatureAnimations.COPPER_GOLEM_NO_ITEM_NO_GET)

    /** The state-driven animations of one copper golem, referencing the entity's trackers. */
    class States(
        val idle: TrackerState,
        val itemDrop: TrackerState,
        val itemNoDrop: TrackerState,
        val noItemGet: TrackerState,
        val noItemNoGet: TrackerState,
    )

    /** Head render angles, the walk (or walk with item and its arm clamps; maximum speed 2, scale factor 2.5), then idle and the chest interactions. */
    fun animate(pose: ModelPose, holding: Boolean, headYaw: Float, headPitch: Float, position: Float, speed: Float, age: Float, states: States) {
        QuadrupedAnimation.head(pose, headYaw, headPitch)
        if (holding) {
            WALK_ITEM.walk(pose, position, speed, 2.0f, 2.5f)
            clampArms(pose)
        } else {
            WALK.walk(pose, position, speed, 2.0f, 2.5f)
        }
        IDLE.apply(pose, states.idle, age)
        ITEM_DROP.apply(pose, states.itemDrop, age)
        ITEM_NO_DROP.apply(pose, states.itemNoDrop, age)
        NO_ITEM_GET.apply(pose, states.noItemGet, age)
        NO_ITEM_NO_GET.apply(pose, states.noItemNoGet, age)
    }

    fun clampArms(pose: ModelPose) {
        val right = pose["right_arm"]
        val left = pose["left_arm"]
        right.pitch = min(right.pitch, ARM_PITCH)
        left.pitch = min(left.pitch, ARM_PITCH)
        right.yaw = min(right.yaw, -ARM_YAW)
        left.yaw = max(left.yaw, ARM_YAW)
        right.roll = min(right.roll, -ARM_ROLL)
        left.roll = max(left.roll, ARM_ROLL)
    }
}

class CopperGolemRenderer(renderer: EntitiesRenderer, entity: CopperGolem) : LivingModelRenderer<CopperGolem>(renderer, entity) {
    private val pose = ModelPose(MESH)
    private val states = CopperGolemAnimation.States(entity.idle, entity.droppingItem, entity.droppingNoItem, entity.gettingItem, entity.gettingNoItem)
    private val held = HeldItems.Layer(this)
    private val antenna = BlockFeature(this, null).register()
    private val worn = WornHead.Layer(this)

    override fun submit(state: LivingRenderState, base: MMat4f) {
        pose.reset()
        val holding = HeldItems.hasLayers(this, entity.equipment[EquipmentSlots.MAIN_HAND], state.mainArm)
        CopperGolemAnimation.animate(pose, holding, state.headYaw, state.headPitch, state.walkPosition, state.walkSpeed, state.age, states)
        val oxidation = entity.oxidation
        val model = SKINS.getValue(oxidation)
        submitBase(model.name, MESH, pose, base)
        if (!state.invisible) submit(EYES.getValue(oxidation).name, MESH, pose, base, ChatColors.WHITE.rgb(), translucent = true, eyes = true)
        val idle = entity.state == CopperGolem.States.IDLE
        held.submit(entity, state, base) { matrix, arm -> HeldItems.copperGolem(matrix, pose, arm, idle) }
        val block = entity.equipment[EquipmentSlots.SADDLE]?.let { BlockStateForms.itemState(it, entity.session.registries) }
        antenna.state = block
        antenna.transform = if (block == null) null else MMat4f(base).apply {
            HeldItems.chain(this, pose, "head")
            translateAssign(Vec3f(0.5f, -0.75f, -0.5f))
            scaleAssign(-1.0f, -1.0f, 1.0f)
            if (block.block.identifier in FLOWER_BEDS) translateAssign(Vec3f(0.25f, 0.0f, 0.25f))
        }
        worn.submit(base, pose, state.baby, state.headWalkPosition)
    }

    companion object {
        const val SHADOW = 0.5f
        private val FLOWER_BEDS = setOf(minecraft("wildflowers"), minecraft("pink_petals"))
        val MESH = CopperGolemMesh.standing()
        private fun suffix(oxidation: CopperGolem.Oxidation) = if (oxidation == CopperGolem.Oxidation.UNAFFECTED) "" else "_${oxidation.name.lowercase()}"
        val SKINS = CopperGolem.Oxidation.entries.associateWith { Textured("copper_golem", MESH, "copper_golem/copper_golem${suffix(it)}") }
        val EYES = CopperGolem.Oxidation.entries.associateWith { Textured("copper_golem", MESH, "copper_golem/copper_golem_eyes${suffix(it)}") }
        val FACTORY = Factory<CopperGolem>(CopperGolem.identifier, { SKINS.values + EYES.values }) { r, e -> CopperGolemRenderer(r, e) }
    }
}
