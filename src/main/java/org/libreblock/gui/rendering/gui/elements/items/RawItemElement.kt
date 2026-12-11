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
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions.Companion.glint
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel
import org.libreblock.gui.rendering.models.item.ItemStackDrawer

class RawItemElement(
    guiRenderer: GUIRenderer,
    size: Vec2f = DEFAULT_SIZE,
    stack: ItemStack?,
    parent: Element?,
) : Element(guiRenderer) {
    private var drawn: List<Any?>? = null
    private var cooldown = 0.0f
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

        val session = guiRenderer.context.requireSession()
        val models = context.models.item.models
        if (models.loaded) {
            val state = resolve(stack)
            drawn = state.identity
            ItemStackDrawer.gui(context, state, stack, offset, textureSize, consumer, options)
        } else {
            val model = stack.item.getModel(session)
            if (model != null) {
                val tints = context.tints.getItemTint(stack, session.player)
                model.render(guiRenderer, offset, consumer, options.glint(model.glint(stack)), textureSize, stack, tints)
            } else {
                ColorElement(guiRenderer, textureSize, ChatColors.WHITE).render(offset, consumer, options)
            }
        }

        val bar = ItemBarCalculator.evaluate(stack, session.registries)
        if (bar != null) {
            for (rect in HudSpec.itemBar(0, 0, bar.width, bar.color)) {
                val w = (rect[2] - rect[0]).toFloat()
                val h = (rect[3] - rect[1]).toFloat()
                if (w > 0.0f && h > 0.0f) {
                    ColorElement(guiRenderer, Vec2f(w, h), argb(rect[4])).render(offset + Vec2f(rect[0], rect[1]), consumer, options)
                }
            }
        }
        val cooldown = session.player.items.cooldown.fraction(stack, session.world.environment.partial)
        this.cooldown = cooldown
        HudSpec.cooldownOverlay(0, cooldown)?.let { (top, bottom) -> ColorElement(guiRenderer, Vec2f(16, bottom - top), argb(COOLDOWN_COLOR)).render(offset + Vec2f(0, top), consumer, options) }

        val countSize = countText.size
        countText.render(offset + Vec2f(HorizontalAlignments.RIGHT.getOffset(size.x, countSize.x), VerticalAlignments.BOTTOM.getOffset(size.y, countSize.y)), consumer, options)
    }

    private fun resolve(stack: ItemStack) = context.models.item.models.resolve(stack, DisplayContext.GUI, context.session?.player, 0)

    override fun tick() {
        val stack = stack ?: return
        if (!context.models.item.models.loaded) return
        val cooldown = context.session?.player?.items?.cooldown?.fraction(stack, 0.0f) ?: 0.0f
        if (cooldown != 0.0f || this.cooldown != 0.0f || resolve(stack).identity != drawn) cacheUpToDate = false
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
        private const val COOLDOWN_COLOR = 0x7FFFFFFF

        val DEFAULT_SIZE = Vec2f(17, 17) // 16x16 for the item and 1px for the count offset

        private fun argb(color: Int) = RGBAColor((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF, color ushr 24)
    }
}
