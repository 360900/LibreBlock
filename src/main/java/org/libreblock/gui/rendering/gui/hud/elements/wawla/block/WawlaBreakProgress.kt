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

package org.libreblock.gui.rendering.gui.hud.elements.wawla.block

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.protocol.network.session.play.PlaySession

/** The bar below the texts: how much of the block is broken, all of it in red when it can not be */
data class WawlaBreakProgress(val progress: Float, val color: RGBAColor) {

    fun render(gui: GUIRenderer, offset: Vec2f, maxWidth: Float, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val width = (progress * (maxWidth - 1.0f)) + 1.0f // bar is always 1 pixel wide
        ColorElement(gui, Vec2f(width, HEIGHT), color).render(offset, consumer, options)
    }

    companion object {
        const val HEIGHT = 3.0f

        fun of(session: PlaySession): WawlaBreakProgress? {
            val breaking = session.camera.interactions.breaking
            if (!breaking.destroying) return null
            val state = session.world[breaking.position] ?: return null
            if (breaking.progress(state) <= 0.0f) return WawlaBreakProgress(1.0f, ChatColors.RED)

            val (speed, correct) = InteractionComponents.tool(session, session.player.items.inventory.getHotbarSlot(), state)
            val color = if (speed <= 1.0f || (state.block.base.toolRequired && !correct)) ChatColors.YELLOW else ChatColors.GREEN
            return WawlaBreakProgress(breaking.progress, color)
        }
    }
}
