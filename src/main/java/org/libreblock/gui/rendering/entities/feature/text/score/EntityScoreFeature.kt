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

import org.libreblock.data.entities.entities.Mannequin
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.scoreboard.ScoreboardPositions
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.NameTagLogic
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer

class EntityScoreFeature(renderer: EntityRenderer<*>) : BillboardTextFeature(renderer, null) {
    init {
        renderer.name.below = this
    }

    fun extract(admitted: Boolean) {
        if (admitted) updateScore() else text = null
        updateNameOffset()
    }

    override fun isVisible() = renderer.name.isVisible() && text != null && super.isVisible()

    /** other/gaps-14 statement 15: the name goes one step above a shown score line. */
    private fun updateNameOffset() {
        renderer.name.offset = if (this.text != null) NAME_OFFSET else DEFAULT_OFFSET
    }

    override fun compute() = Unit

    /** Submitted by the name, right before it (other/gaps-14 statement 10). */
    override fun collect(drawer: EntityDrawer) = Unit

    private fun updateScore() {
        val view = renderer.renderer
        val profile = view.profile.features.score
        text = when {
            !profile.enabled || !isInRenderDistance() -> null
            renderer.entity === view.session.player && (!view.context.camera.view.view.renderSelf || !profile.local) -> null
            renderer.entity is Mannequin -> renderer.entity.description
            else -> getScore()
        }
    }

    /** rendering/entity-models 7: below the below-name distance attribute. */
    override fun isInRenderDistance(): Boolean {
        val distance = renderer.nameAttributes?.get(MinecraftAttributes.BELOW_NAME_DISTANCE) ?: 10.0
        return NameTagLogic.within(renderer.nameDistance2, distance)
    }

    private fun getScore(): ChatComponent? {
        val entity = renderer.entity
        val objective = entity.session.scoreboard.positions[ScoreboardPositions.BELOW_NAME] ?: return null
        val key = if (entity is PlayerEntity) entity.profile.name else entity.uuid?.toString() ?: return null
        val score = objective.scores[key] ?: return null
        val value = (score.format ?: objective.format)?.format(score.value) ?: TextComponent(score.value)
        return BaseComponent(value, " ", objective.displayName)
    }

    companion object {
        const val NAME_OFFSET = NameTagLogic.STEP
    }
}
