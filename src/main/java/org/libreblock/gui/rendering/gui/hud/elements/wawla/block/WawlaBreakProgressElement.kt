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
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.input.interaction.InteractionComponents

class WawlaBreakProgressElement(block: BlockWawlaElement) : Element(block.guiRenderer) {
    private val session = context.requireSession()
    private val breaking = session.camera.interactions.breaking
    private val state = if (breaking.destroying) session.world[breaking.position] else null

    init {
        parent = block
        forceSilentApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val state = state ?: return
        val maxWidth = parent?.size?.x ?: 0.0f
        if (breaking.progress(state) <= 0.0f) {
            ColorElement(guiRenderer, Vec2f(maxWidth, size.y), color = ChatColors.RED).forceRender(offset, consumer, options)
            return
        }
        val width = (breaking.progress * (maxWidth - 1.0f)) + 1.0f // bar is always 1 pixel wide

        val (speed, correct) = InteractionComponents.tool(session, session.player.items.inventory.getHotbarSlot(), state)
        val color = if (speed <= 1.0f || (state.block.base.toolRequired && !correct)) ChatColors.YELLOW else ChatColors.GREEN

        ColorElement(guiRenderer, Vec2f(width, size.y), color).render(offset, consumer, options)
    }

    override fun forceSilentApply() {
        this.size = if (state == null) Vec2f.EMPTY else Vec2f(-1, 3)
    }
}
