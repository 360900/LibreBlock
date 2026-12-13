/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.feature.text.score

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextMeshBuilder
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class EntityScoreFeature(renderer: PlayerRenderer<*>) : BillboardTextFeature(renderer, null) {
    private var delta = Duration.ZERO
    private val manager = renderer.renderer.features.score


    override fun update(delta: Duration) {
        this.delta += delta
        if (this.delta >= UPDATE_INTERVAL) {
            updateScore()
            updateNameOffset()
            this.delta = Duration.ZERO
        }
        super.update(delta)
    }

    private fun updateNameOffset() {
        val ears = (renderer.unsafeCast<PlayerRenderer<*>>().model?.mask ?: 0) and PlayerModelMeshBuilder.EARS_BIT != 0
        renderer.name.offset = (if (this.text != null) NAME_OFFSET else DEFAULT_OFFSET) + if (ears) EARS_OFFSET else 0.0f
    }

    private fun updateScore() {
        if (!renderScore()) {
            this.text = null
            return
        }
        // TODO: cache score (just update every x time, listen for events, ...)
        this.text = getScore()
    }

    private fun renderScore(): Boolean {
        if (!isInRenderDistance()) return false
        val renderer = renderer.renderer
        val profile = renderer.profile.features.score
        if (!profile.enabled) return false
        if (this.renderer.entity === renderer.session.camera.entity && (!renderer.context.camera.view.view.renderSelf || !profile.local)) return false

        return this.renderer.name.text != null
    }

    /** rendering/entity-models 7: the below-name distance attribute. */
    override fun isInRenderDistance(): Boolean {
        val distance = renderer.entity.unsafeCast<LivingEntity>().attributes[MinecraftAttributes.BELOW_NAME_DISTANCE]
        return renderer.distance2 <= distance * distance
    }

    private fun getScore(): ChatComponent? {
        val objective = manager.belowName ?: return null
        val score = objective.scores[renderer.entity.unsafeCast<PlayerEntity>().additional.name] ?: return null // TODO: cache
        val text = BaseComponent()
        text += TextComponent(score.value)
        text += " "
        text += objective.displayName

        return text
    }

    companion object {
        val UPDATE_INTERVAL = 500.milliseconds
        val NAME_OFFSET = DEFAULT_OFFSET + org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.NAME_TAG_STEP
        const val EARS_OFFSET = 10 * BillboardTextMeshBuilder.SCALE
    }
}
