/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.gui.rendering.gui.gui.screen.container.recipe

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.protocol.network.session.play.PlaySession

/** Draws recipe book sprites, items, text and tooltips at GUI pixel positions, scaled by [scale] about the [offset]. */
class RecipeBookCanvas(val gui: GUIRenderer, val offset: Vec2f, val consumer: GuiVertexConsumer, val options: GUIVertexOptions?, val scale: Float = 1.0f) {
    val hud = HudCanvas(gui, offset, consumer, options, scale)

    fun sprite(path: String, x: Int, y: Int, width: Int, height: Int) = sprite(path, x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat())

    fun sprite(path: String, x: Float, y: Float, width: Float, height: Float, u0: Float = 0.0f, v0: Float = 0.0f, u1: Float = 1.0f, v1: Float = 1.0f) {
        val sprite = RecipeBookSprites[gui, path] ?: return
        val start = sprite.uvStart
        val size = sprite.uvEnd - start
        consumer.addQuad(
            offset.x + x * scale, offset.y + y * scale, offset.x + (x + width) * scale, offset.y + (y + height) * scale, sprite.texture,
            start.x + size.x * u0, start.y + size.y * v0, start.x + size.x * u1, start.y + size.y * v1, HudCanvas.argb(HudCanvas.WHITE), options,
        )
    }

    /** The part (u, v, w, h) of a [textureWidth] × [textureHeight] sprite at (x, y). */
    fun region(path: String, textureWidth: Int, textureHeight: Int, u: Int, v: Int, x: Int, y: Int, width: Int, height: Int) {
        sprite(path, x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat(), u.toFloat() / textureWidth, v.toFloat() / textureHeight, (u + width).toFloat() / textureWidth, (v + height).toFloat() / textureHeight)
    }

    /** A nine-slice sprite of [size] with [border] pixels per edge, stretched to width × height. */
    fun nineSlice(path: String, size: Int, border: Int, x: Int, y: Int, width: Int, height: Int) {
        val xs = intArrayOf(0, border, width - border, width)
        val ys = intArrayOf(0, border, height - border, height)
        val us = intArrayOf(0, border, size - border, size)
        for (row in 0 until 3) for (column in 0 until 3) {
            val w = xs[column + 1] - xs[column]
            val h = ys[row + 1] - ys[row]
            if (w <= 0 || h <= 0) continue
            sprite(path, (x + xs[column]).toFloat(), (y + ys[row]).toFloat(), w.toFloat(), h.toFloat(), us[column].toFloat() / size, us[row].toFloat() / size, us[column + 1].toFloat() / size, us[row + 1].toFloat() / size)
        }
    }

    fun fill(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) = hud.fill(x0, y0, x1, y1, color)

    fun text(text: ChatComponent, x: Int, y: Int, color: Int = HudCanvas.WHITE, shadow: Boolean = true) = hud.text(text, x, y, color, shadow)

    fun width(text: ChatComponent) = hud.width(text)

    /** A 16 × 16 item at (x, y), scaled by [itemScale] from its top-left corner and vertically by [heightScale]. */
    fun item(stack: ItemStack?, x: Float, y: Float, itemScale: Float = 1.0f, count: Boolean = false, holder: Boolean = true, decorations: Boolean = true, heightScale: Float = 1.0f) {
        if (stack == null) return
        val shown = if (count || stack.count == 1) stack else stack.with(count = 1) ?: return
        val size = RawItemElement.DEFAULT_SIZE * (itemScale * scale)
        val element = RawItemElement(gui, Vec2f(size.x, size.y * heightScale), shown, null, decorations, holder)
        element.render(Vec2f(offset.x + x * scale, offset.y + y * scale), consumer, options)
    }

    /** The count and durability decorations of [stack] drawn at (x, y). */
    fun decorations(stack: ItemStack?, x: Int, y: Int) {
        if (stack == null) return
        val element = RawItemElement(gui, RawItemElement.DEFAULT_SIZE * scale, stack, null, holder = false)
        element.renderDecorations(Vec2f(offset.x + x * scale, offset.y + y * scale), consumer, options, cooldown = false)
    }

    fun item(stack: ItemStack?, x: Int, y: Int, count: Boolean = false) = item(stack, x.toFloat(), y.toFloat(), 1.0f, count)

    /** A tooltip box next to the pointer. */
    fun tooltip(lines: List<ChatComponent>, mouseX: Int, mouseY: Int) {
        if (lines.isEmpty()) return
        val width = lines.maxOf { width(it) }
        val height = if (lines.size == 1) 8 else 10 + (lines.size - 1) * 10 - 2
        var x = mouseX + 12
        var y = mouseY - 12
        if (x + width > hud.width - 4) x = maxOf(4, mouseX - 16 - width)
        if (y + height + 3 > hud.height) y = hud.height - height - 3
        y = maxOf(4, y)
        fill(x - 3, y - 4, x + width + 3, y + height + 4, BACKGROUND)
        fill(x - 4, y - 3, x + width + 4, y + height + 3, BACKGROUND)
        fill(x - 3, y - 3, x + width + 3, y + height + 3, BORDER)
        fill(x - 2, y - 2, x + width + 2, y + height + 2, BACKGROUND)
        for ((index, line) in lines.withIndex()) text(line, x, y + index * 10 + if (index > 0) 2 else 0)
    }

    companion object {
        private const val BACKGROUND = 0xF0100010.toInt()
        private const val BORDER = 0x505000FF

        /** Tooltip lines as a recipe shows them: no player, no advanced lines. */
        fun lines(stack: ItemStack, session: PlaySession): List<ChatComponent> =
            ItemTooltipGenerator.generate(stack, ContainerTooltips.tooltipContext(session).copy(hasPlayer = false))
    }
}
