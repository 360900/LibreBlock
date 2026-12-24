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

package org.libreblock.gui.rendering.entities.renderer.living.monster

import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.data.entities.entities.animal.hoglin.Hoglin
import org.libreblock.data.entities.entities.monster.Zoglin
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.code.cos
import org.libreblock.gui.rendering.entities.model.code.sin
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.AgedSkin
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PoseCache
import kotlin.math.PI
import kotlin.math.abs

/** Behavior 80: hoglin and zoglin adult and baby meshes and animation. */
object HoglinModel {
    private const val PI_F = PI.toFloat()
    private const val TWO_NINTHS_PI = (2.0 * PI / 9.0).toFloat()

    fun adult(): BlockEntityModel = EntityMesh.mesh(128, 64) {
        part("body", 0, 7, 0) {
            box(1, 1, -8, -7, -13, 16, 14, 26)
            part("mane", 0, -14, -7) { box(90, 33, 0, 0, -9, 0, 10, 19, 0.001f) }
        }
        part("head", 0, 2, -12, pitch = 0.87266463f) {
            box(61, 1, -7, -3, -19, 14, 6, 19)
            part("right_ear", -6, -2, -3, roll = -TWO_NINTHS_PI) { box(1, 1, -6, -1, -2, 6, 1, 4) }
            part("left_ear", 6, -2, -3, roll = TWO_NINTHS_PI) { box(1, 6, 0, -1, -2, 6, 1, 4) }
            part("right_horn", -7, 2, -12) { box(10, 13, -1, -11, -1, 2, 11, 2) }
            part("left_horn", 7, 2, -12) { box(1, 13, -1, -11, -1, 2, 11, 2) }
        }
        part("right_front_leg", -4, 10, -8.5f) { box(66, 42, -3, 0, -3, 6, 14, 6) }
        part("left_front_leg", 4, 10, -8.5f) { box(41, 42, -3, 0, -3, 6, 14, 6) }
        part("right_hind_leg", -5, 13, 10) { box(21, 45, -2.5f, 0, -2.5f, 5, 11, 5) }
        part("left_hind_leg", 5, 13, 10) { box(0, 45, -2.5f, 0, -2.5f, 5, 11, 5) }
    }

    fun baby(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body", 0, 24, 0) {
            box(0, 16, -4, -14, -7, 8, 8, 14, 0.02f)
            box(24, 39, 0, -18, -8, 0, 6, 11, 0.02f)
        }
        part("head", 0, 13, -7, pitch = 0.8727f) {
            box(0, 0, -5, -2.2605f, -10.547f, 10, 4, 12)
            box(44, 29, -7, -4.0981f, -8.4879f, 2, 5, 2)
            box(52, 29, 5, -4.0981f, -8.4879f, 2, 5, 2)
            part("right_ear", -5, -1, -1.5f, roll = -0.8727f) { box(32, 5, -5.1f, -0.5f, -2, 6, 1, 4) }
            part("left_ear", 5, -1, -1.5f, roll = 0.8727f) { box(32, 0, -0.9f, -0.5f, -2, 6, 1, 4, mirror = true) }
        }
        part("right_hind_leg", -2.5f, 18, 4.5f) { box(0, 47, -1.5f, 0, -1.5f, 3, 6, 3) }
        part("left_hind_leg", 2.5f, 18, 4.5f) { box(12, 47, -1.5f, 0, -1.5f, 3, 6, 3) }
        part("right_front_leg", -2.5f, 18, -4.5f) { box(0, 38, -1.5f, 0, -1.5f, 3, 6, 3) }
        part("left_front_leg", 2.5f, 18, -4.5f) { box(12, 38, -1.5f, 0, -1.5f, 3, 6, 3) }
    }

    fun animate(pose: ModelPose, baby: Boolean, headYaw: Float, position: Float, speed: Float, attackTicks: Float) {
        pose["right_ear"].roll = -TWO_NINTHS_PI - speed * sin(position)
        pose["left_ear"].roll = TWO_NINTHS_PI + speed * sin(position)
        pose["head"].yaw = rad(headYaw)
        val factor = 1.0f - abs(10.0f - 2.0f * attackTicks) / 10.0f
        pose["head"].pitch = 0.87266463f + factor * (-PI_F / 9.0f - 0.87266463f)
        if (baby) pose["head"].y += 2.5f * factor
        val rightFront = cos(position) * 1.2f * speed
        val leftFront = cos(position + PI_F) * 1.2f * speed
        pose["right_front_leg"].pitch = rightFront
        pose["left_front_leg"].pitch = leftFront
        pose["right_hind_leg"].pitch = leftFront
        pose["left_hind_leg"].pitch = rightFront
    }
}

/** Behavior 80: hoglin renderer. */
class HoglinRenderer(renderer: EntitiesRenderer, entity: Hoglin) : LivingModelRenderer<Hoglin>(renderer, entity) {
    private val poses = PoseCache()

    override fun isShaking() = super.isShaking() || entity.isShaking

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[state.baby]
        val pose = poses[model]
        HoglinModel.animate(pose, state.baby, state.headYaw, state.walkPosition, state.walkSpeed, entity.attackTicks.toFloat())
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        val ADULT = HoglinModel.adult()
        val BABY = HoglinModel.baby()
        val SKIN = AgedSkin(Textured("hoglin", ADULT, "hoglin/hoglin"), Textured("baby_hoglin", BABY, "hoglin/hoglin_baby"))
        val FACTORY = Factory<Hoglin>(Hoglin.identifier, { SKIN.models }) { r, e -> HoglinRenderer(r, e) }
    }
}

/** Behavior 80: zoglin renderer. */
class ZoglinRenderer(renderer: EntitiesRenderer, entity: Zoglin) : LivingModelRenderer<Zoglin>(renderer, entity) {
    private val poses = PoseCache()

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = SKIN[entity.isBaby]
        val pose = poses[model]
        HoglinModel.animate(pose, entity.isBaby, state.headYaw, state.walkPosition, state.walkSpeed, entity.attackTicks.toFloat())
        submitBase(model.name, model.mesh, pose, base)
    }

    companion object {
        val SKIN = AgedSkin(Textured("zoglin", HoglinRenderer.ADULT, "hoglin/zoglin"), Textured("baby_zoglin", HoglinRenderer.BABY, "hoglin/zoglin_baby"))
        val FACTORY = Factory<Zoglin>(Zoglin.identifier, { SKIN.models }) { r, e -> ZoglinRenderer(r, e) }
    }
}
