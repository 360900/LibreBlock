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

package org.libreblock.gui.rendering.gui.elements.items

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.item.behavior.ItemBarCalculator
import org.libreblock.data.registries.item.stack.StackableItem
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments.Companion.getOffset
import org.libreblock.gui.rendering.gui.elements.VerticalAlignments
import org.libreblock.gui.rendering.gui.elements.VerticalAlignments.Companion.getOffset
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.primitive.ImageElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel

class RawItemElement(
    guiRenderer: GUIRenderer,
    size: Vec2f = DEFAULT_SIZE,
    stack: ItemStack?,
    parent: Element?,
) : Element(guiRenderer) {
    private val countText = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL))

    var _stack: ItemStack? = null
        set(value) {
            if (field === value) {
                return
            }
            field = value
            forceSilentApply()
        }
    var stack: ItemStack?
        get() = _stack
        set(value) {
            if (_stack === value) {
                return
            }
            _stack = value
            parent?.onChildChange(this)
        }

    init {
        this._parent = parent
        _size = size
        this._stack = stack
        forceApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val stack = stack ?: return
        val size = size
        val textureSize = size - 1

        val item = stack.item
        val model = item.getModel(guiRenderer.context.requireSession())

        if (stack.enchanting.enchantments.isNotEmpty()) {
            ImageElement(guiRenderer, context.textures.whiteTexture.texture, size = this.size, tint = ENCHANTED_COLOR).forceRender(offset, consumer, options)
        }

        if (model != null) {
            val tints = context.tints.getItemTint(stack)
            model.render(guiRenderer, offset, consumer, options, textureSize, stack, tints)
        } else {
            ColorElement(guiRenderer, textureSize, ChatColors.WHITE).render(offset, consumer, options)
        }

        val session = guiRenderer.context.requireSession()
        val bar = ItemBarCalculator.evaluate(stack, session.registries)
        if (bar != null) {
            for (rect in HudSpec.itemBar(0, 0, bar.width, bar.color)) {
                val w = (rect[2] - rect[0]).toFloat()
                val h = (rect[3] - rect[1]).toFloat()
                if (w > 0.0f && h > 0.0f) {
                    ColorElement(guiRenderer, Vec2f(w, h), RGBAColor(rect[4])).render(offset + Vec2f(rect[0], rect[1]), consumer, options)
                }
            }
        }

        val countSize = countText.size
        countText.render(offset + Vec2f(HorizontalAlignments.RIGHT.getOffset(size.x, countSize.x), VerticalAlignments.BOTTOM.getOffset(size.y, countSize.y)), consumer, options)
    }

    override fun forceSilentApply() {
        val item = _stack?.item
        val count = _stack?.count
        countText.text = when {
            count == null || count == 1 -> ChatComponent.EMPTY
            count > 99 -> INFINITE_TEXT
            count > if (item is StackableItem) item.maxStackSize else 1 -> TextComponent(count, color = ChatColors.RED)
            else -> TextComponent(count)
        }

        cacheUpToDate = false
    }

    override fun toString(): String {
        return stack.toString()
    }

    companion object {
        private val INFINITE_TEXT = TextComponent("∞").color(ChatColors.RED)
        private val ENCHANTED_COLOR = ChatColors.AQUA.with(alpha = 0.3f)

        val DEFAULT_SIZE = Vec2f(17, 17) // 16x16 for the item and 1px for the count offset
    }
}
