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

package org.libreblock.gui.rendering.gui.gui.popper.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.item.items.DurableItem
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.MouseTrackedPopper
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

class ItemInfoPopper(
    guiRenderer: GUIRenderer,
    position: Vec2f,
    val stack: ItemStack,
    val lines: List<ChatComponent>? = null,
) : MouseTrackedPopper(guiRenderer, position) {
    private val textElement = TextElement(guiRenderer, "", background = null, parent = this)

    init {
        forceSilentApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)

        textElement.render(offset, consumer, options)
    }

    override fun forceSilentApply() {
        lines?.let { lines ->
            val text = BaseComponent()
            for ((index, line) in lines.withIndex()) {
                if (index > 0) text += "\n"
                text += line
            }
            textElement._chatComponent = text
            textElement.forceSilentApply()
            recalculateSize()
            super.forceSilentApply()
            return
        }
        val text = BaseComponent(
            stack.getDisplayName(context.requireSession().language),
        )
        stack.durability?.durability?.let {
            if (stack.item !is DurableItem) return@let
            val max = stack.item.maxDurability
            if (it in 0 until max) {
                text += TextComponent(" (${it}/${max})", color = ChatColors.DARK_GRAY)
            }
        }
        stack.display?.lore?.let {
            if (it.isEmpty()) return@let
            for (line in it) {
                text += "\n"
                text += line
            }
        }
        stack.enchanting.enchantments.takeIf { it.isNotEmpty() }?.let {
            text += "\n"
            val language = context.requireSession().language
            for ((enchantment, level) in it) {
                text += ChatComponent.of(enchantment, translator = language).apply { this.setFallbackColor(ChatColors.BLUE) }
                text += TextComponent(" $level", color = ChatColors.BLUE)
                text += ", "
            }
            if (text.parts.lastOrNull()?.message == ", ") {
                text.parts.removeAt(text.parts.size - 1)
            }
        }
        val advanced = context.environment.profiles.gui.hud.advancedItemTooltips
        if (advanced) {
            stack.durability?.durability?.let {
                if (stack.item !is DurableItem) return@let
                val max = stack.item.maxDurability
                if (it in 0 until max) {
                    text += "\n"
                    text += TextComponent("Durability: ${max - it} / $max", color = ChatColors.WHITE)
                }
            }
            text += "\n"
            text += TextComponent(stack.item.identifier, color = ChatColors.DARK_GRAY)
            val components = stack.toNbt(context.requireSession().version, context.requireSession().registries).size
            if (components > 0) {
                text += "\n"
                text += TextComponent("$components component(s)", color = ChatColors.DARK_GRAY)
            }
        }
        textElement._chatComponent = text
        textElement.forceSilentApply()
        recalculateSize()
        super.forceSilentApply()
    }

    override fun onChildChange(child: Element) {
        recalculateSize()
    }

    private fun recalculateSize() {
        size = textElement.size
    }
}
