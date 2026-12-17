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
import org.libreblock.data.entities.entities.monster.Enderman
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import java.util.Random

/** Behaviors 48 and 68, with the carried-block layer. */
class EndermanRenderer(renderer: EntitiesRenderer, entity: Enderman) : LivingModelRenderer<Enderman>(renderer, entity) {
    private val pose = ModelPose(BODY.mesh)
    private val random = Random()
    private val block = BlockFeature(this, null).register()

    override var renderOffset = Vec3f.EMPTY
        private set

    override fun rotations(matrix: MMat4f, placement: EntityRenderLogic.Placement) {
        val jitter = if (entity.isScreaming) Vec3f(random.nextGaussian().toFloat() * JITTER, 0.0f, random.nextGaussian().toFloat() * JITTER) else Vec3f.EMPTY
        matrix.translateAssign(jitter)
        renderOffset = jitter * placement.scale
        super.rotations(matrix, placement)
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        EndermanAnimation.animate(pose, state, entity.carriedBlock != null, entity.isScreaming)
        submitBase(BODY.name, BODY.mesh, pose, base)
        submit(EYES.name, EYES.mesh, pose, base, tint = ChatColors.WHITE.rgb(), translucent = false, light = LightLevel.MAX, order = 1)
        val carried = entity.carriedBlock
        block.state = carried
        if (carried != null) block.transform = MMat4f(base).apply { EndermanAnimation.carried(this) }
    }

    companion object {
        /** The creepy offset of 0.02 blocks times the entity scale, applied after the entity scale. */
        private const val JITTER = 0.02f
        private val MESH = HumanoidMeshes.enderman()
        val BODY = Textured("enderman", MESH, "enderman/enderman")
        val EYES = Textured("enderman", MESH, "enderman/enderman_eyes")

        val ENDERMAN = Factory<Enderman>(Enderman.identifier, { listOf(BODY, EYES) }) { renderer, entity -> EndermanRenderer(renderer, entity) }
    }
}

/** Behavior 48: the enderman animation. */
object EndermanAnimation {

    fun animate(pose: ModelPose, state: LivingRenderState, carrying: Boolean, creepy: Boolean) {
        HumanoidAnimation.setup(pose, state)
        val head = pose["head"]
        head.visible = true
        for (name in LIMBS) pose[name].apply { pitch = (pitch * 0.5f).coerceIn(-0.4f, 0.4f) }
        if (carrying) {
            val right = pose["right_arm"]
            val left = pose["left_arm"]
            right.pitch = -0.5f
            left.pitch = -0.5f
            right.roll = 0.05f
            left.roll = -0.05f
        }
        if (creepy) {
            head.y -= 5.0f
            pose["hat"].y += 5.0f
        }
    }

    /** The carried-block layer transform of the block model spanning 0 to 1. */
    fun carried(matrix: MMat4f) {
        matrix.translateAssign(Vec3f(0.0f, 0.6875f, -0.75f))
        matrix.rotateXAssign(rad(20.0f))
        matrix.rotateYAssign(rad(45.0f))
        matrix.translateAssign(Vec3f(0.25f, 0.1875f, 0.25f))
        matrix.scaleAssign(Vec3f(-0.5f, -0.5f, 0.5f))
        matrix.rotateYAssign(rad(90.0f))
    }

    private val LIMBS = arrayOf("right_arm", "left_arm", "right_leg", "left_leg")
}
