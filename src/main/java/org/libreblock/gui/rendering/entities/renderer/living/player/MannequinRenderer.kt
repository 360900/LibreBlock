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
import org.libreblock.data.entities.entities.Mannequin
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin

/** rendering/entity-models behaviors 1, 11 and 30 to 36 and rendering/skins-capes behavior 14: a mannequin drawn with the skin of its resolvable profile. */
class MannequinRenderer(renderer: EntitiesRenderer, entity: Mannequin) : AvatarRenderer<Mannequin>(renderer, entity) {
    private val held = HeldItems.Layer(this)
    private val worn = WornHead.Layer(this)
    private val armor = HumanoidArmor.Layer(HumanoidArmor.PLAYER, visibility = true)

    init {
        entity.bindSkins(renderer.context.textures.skins)
    }

    override fun querySkin(): PlayerSkin? = entity.skin

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = this.model ?: return
        val pose = this.pose ?: return
        prepareInput(state)
        HumanoidAnimation.setup(pose, state, input)
        submitAvatar(state, base, pose, spectator = false, ears = false)
        armor.submit(this, base, pose, state.baby)
        held.submit(entity, state, base) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm, if (model.type == SkinModel.SLIM) 0.5f else 0.0f) }
        submitArrows(base, pose)
        worn.submit(base, pose, state.baby, state.headWalkPosition)
        submitSpyglass(state, base, pose, held)
        submitSpin(state, base)
        submitStingers(base, pose)
    }

    companion object {
        val MANNEQUIN = Factory<Mannequin>(Mannequin.identifier, extra = { HumanoidArmor.register(it, HumanoidArmor.PLAYER); registerStuck(it) }) { renderer, entity -> MannequinRenderer(renderer, entity) }
    }
}
