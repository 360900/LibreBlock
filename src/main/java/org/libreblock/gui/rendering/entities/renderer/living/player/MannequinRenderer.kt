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

package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.Mannequin
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead

/** Behaviors 1, 11 and 30 to 36: mannequin rendered with the wide or slim avatar mesh. */
class MannequinRenderer(renderer: EntitiesRenderer, entity: Mannequin) : LivingModelRenderer<Mannequin>(renderer, entity) {
    private val wide = ModelPose(WIDE.mesh)
    private val slim = ModelPose(SLIM.mesh)
    private val held = HeldItems.Layer(this)
    private val worn = WornHead.Layer(this)
    private val armor = HumanoidArmor.Layer(HumanoidArmor.PLAYER, visibility = true)

    override fun scale(matrix: MMat4f) = matrix.scaleAssign(Vec3f(PlayerRenderer.SCALE))

    override fun offset(state: LivingRenderState, matrix: MMat4f) {
        if (state.crouching) matrix.translateAssign(Vec3f(0.0f, PlayerMeshes.crouchOffset(state.scale), 0.0f))
    }

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val isSlim = entity.profile?.get("model")?.toString().equals("slim", ignoreCase = true)
        val model = if (isSlim) SLIM else WIDE
        val pose = if (isSlim) slim else wide
        HumanoidAnimation.setup(pose, state)
        val parts = entity.skinParts
        pose["hat"].visible = SkinParts.HAT in parts
        pose["jacket"].visible = SkinParts.JACKET in parts
        pose["left_sleeve"].visible = SkinParts.LEFT_SLEEVE in parts
        pose["right_sleeve"].visible = SkinParts.RIGHT_SLEEVE in parts
        pose["left_pants"].visible = SkinParts.LEFT_PANTS in parts
        pose["right_pants"].visible = SkinParts.RIGHT_PANTS in parts
        submitBase(model.name, model.mesh, pose, base, translucent = true)
        armor.submit(this, base, pose, state.baby)
        held.submit(entity, state.mainArm, base, state.baby) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm, if (isSlim) 0.5f else 0.0f) }
        worn.submit(base, pose, state.baby, state.walkPosition)
    }

    companion object {
        val WIDE = Textured("mannequin_wide", PlayerMeshes.WIDE, "player/wide/steve")
        val SLIM = Textured("mannequin_slim", PlayerMeshes.SLIM, "player/slim/alex")

        val MANNEQUIN = Factory<Mannequin>(Mannequin.identifier, { listOf(WIDE, SLIM) }, { HumanoidArmor.register(it, HumanoidArmor.PLAYER) }) { renderer, entity -> MannequinRenderer(renderer, entity) }
    }
}
