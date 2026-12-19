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
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Factory
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

/** rendering/entity-models behaviors 1, 11 and 30 to 36 and rendering/skins-capes behavior 14: a mannequin drawn with the skin of its resolvable profile. */
class MannequinRenderer(renderer: EntitiesRenderer, entity: Mannequin) : AvatarRenderer<Mannequin>(renderer, entity) {
    private val skins = renderer.context.textures.skins
    private var active: PlayerSkin? = skins.default[ResolvableProfile.NIL]
    private var lookup: CompletableFuture<PlayerSkin?>? = null
    private var profileRevision = -1L
    private var lookupAge = entity.age
    private var appliedAge = entity.age
    private val held = HeldItems.Layer(this)
    private val worn = WornHead.Layer(this)
    private val armor = HumanoidArmor.Layer(HumanoidArmor.PLAYER, visibility = true)

    override fun update(time: ValueTimeMark, delta: Duration) {
        if (entity.profileRevision != profileRevision) {
            profileRevision = entity.profileRevision
            startLookup()
        }
        if (entity.age != appliedAge) {
            appliedAge = entity.age
            applySkin()
        }
        super.update(time, delta)
    }

    private fun startLookup() {
        lookup?.cancel(true)
        lookupAge = entity.age
        val profile = entity.profile ?: run {
            lookup = null
            return
        }
        val shared = skins.lookup(ResolvableProfile.of(profile), entity.session.tabList)
        val result = CompletableFuture<PlayerSkin?>()
        shared.whenComplete { value, error -> if (error == null) result.complete(value) else result.completeExceptionally(error) }
        lookup = result
    }

    private fun applySkin() {
        val lookup = this.lookup ?: return
        if (lookupAge == entity.age || !lookup.isDone) return
        this.lookup = null
        if (!lookup.isCancelled && !lookup.isCompletedExceptionally) lookup.join()?.let { active = it }
    }

    override fun querySkin(): PlayerSkin? = active

    override fun submit(state: LivingRenderState, base: MMat4f) {
        val model = this.model ?: return
        val pose = this.pose ?: return
        HumanoidAnimation.setup(pose, state)
        submitAvatar(state, base, pose, spectator = false, ears = false)
        armor.submit(this, base, pose, state.baby)
        held.submit(entity, state, base) { matrix, arm -> HeldItems.humanoid(matrix, pose, arm, if (model.type == SkinModel.SLIM) 0.5f else 0.0f) }
        submitArrows(base, pose)
        worn.submit(base, pose, state.baby, state.headWalkPosition)
        submitStingers(base, pose)
    }

    companion object {
        val MANNEQUIN = Factory<Mannequin>(Mannequin.identifier, extra = { HumanoidArmor.register(it, HumanoidArmor.PLAYER); registerStuck(it) }) { renderer, entity -> MannequinRenderer(renderer, entity) }
    }
}
