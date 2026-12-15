/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate

/** Draws screen sprites (stretched or nine-sliced as ui/widgets statement 26), textures, fills, text and items at GUI pixel positions relative to (x, y). */
class ScreenCanvas(
    val gui: GUIRenderer,
    val offset: Vec2f,
    val consumer: GuiVertexConsumer,
    val options: GUIVertexOptions?,
) {
    val hud = HudCanvas(gui, offset, consumer, options)
    val width get() = hud.width
    val height get() = hud.height

    fun translate(x: Int, y: Int) = ScreenCanvas(gui, offset + Vec2f(x, y), consumer, options)

    fun translate(x: Float, y: Float) = ScreenCanvas(gui, offset + Vec2f(x, y), consumer, options)

    /** A canvas drawing only inside the rectangle (x, y) of size w by h. */
    fun clip(x: Int, y: Int, width: Int, height: Int) = ScreenCanvas(gui, offset, consumer.scissor(offset.x + x, offset.y + y, offset.x + x + width, offset.y + y + height), options)

    fun fill(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) = hud.fill(x0, y0, x1, y1, color)

    fun text(text: ChatComponent, x: Int, y: Int, color: Int = HudCanvas.WHITE, shadow: Boolean = true) = hud.text(text, x, y, color, shadow)

    fun width(text: ChatComponent) = hud.width(text)

    fun item(element: RawItemElement?, x: Int, y: Int) {
        element?.render(offset + Vec2f(x, y), consumer, options)
    }

    fun sprite(path: String, x: Int, y: Int, width: Int, height: Int, color: Int = HudCanvas.WHITE) {
        if (width <= 0 || height <= 0) return
        val sprite = ScreenSprites[gui, path] ?: return
        val slice = if (sprite.isMissing) null else ScreenSprites.scaling(path)
        if (slice == null || (width == slice.width && height == slice.height)) {
            region(sprite, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f, x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat(), color)
            return
        }
        val xs = segments(width, slice.width, minOf(slice.left, width / 2), minOf(slice.right, width / 2), slice.left, slice.right)
        val ys = segments(height, slice.height, minOf(slice.top, height / 2), minOf(slice.bottom, height / 2), slice.top, slice.bottom)
        for (row in ys) {
            for (column in xs) piece(sprite, slice, column[1], row[1], column[3], row[3], x + column[0], y + row[0], column[2], row[2], color)
        }
    }

    /** The cell of an animated sprite at animation step [step]: square cells from top to bottom, each shown for the sprite's frame time (rendering/textures rules 16 and 35). */
    fun animated(path: String, x: Int, y: Int, width: Int, height: Int, color: Int, step: Long) {
        val sprite = ScreenSprites[gui, path] ?: return
        val frametime = ScreenSprites.frametime(path)
        val cells = if (frametime == null) 1 else sprite.texture.size.let { maxOf(1, it.y / maxOf(1, it.x)) }
        val cell = if (frametime == null) 0 else (step / frametime % cells).toInt()
        region(sprite, 1.0f, cells.toFloat(), 0.0f, cell.toFloat(), 1.0f, cell + 1.0f, x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat(), color)
    }

    /** Segments of one axis as (target offset, source offset, target size, source size). */
    private fun segments(size: Int, source: Int, start: Int, end: Int, sourceStart: Int, sourceEnd: Int): List<IntArray> {
        if (size == source) return listOf(intArrayOf(0, 0, size, source))
        return listOf(intArrayOf(0, 0, start, start), intArrayOf(start, sourceStart, size - start - end, source - sourceStart - sourceEnd), intArrayOf(size - end, source - end, end, end))
    }

    private fun piece(sprite: AtlasElement, slice: ScreenSprites.NineSlice, sx: Int, sy: Int, sw: Int, sh: Int, x: Int, y: Int, width: Int, height: Int, color: Int) {
        if (width <= 0 || height <= 0 || sw <= 0 || sh <= 0) return
        val w = slice.width.toFloat()
        val h = slice.height.toFloat()
        if (slice.stretchInner || (width == sw && height == sh)) {
            region(sprite, w, h, sx.toFloat(), sy.toFloat(), (sx + sw).toFloat(), (sy + sh).toFloat(), x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat(), color)
            return
        }
        var ty = 0
        while (ty < height) {
            val th = minOf(sh, height - ty)
            var tx = 0
            while (tx < width) {
                val tw = minOf(sw, width - tx)
                region(sprite, w, h, sx.toFloat(), sy.toFloat(), (sx + tw).toFloat(), (sy + th).toFloat(), (x + tx).toFloat(), (y + ty).toFloat(), tw.toFloat(), th.toFloat(), color)
                tx += sw
            }
            ty += sh
        }
    }

    /** Draws the part (u0, v0)..(u1, v1) of a sprite of size (w, h) into the rectangle at (x, y). */
    private fun region(sprite: AtlasElement, w: Float, h: Float, u0: Float, v0: Float, u1: Float, v1: Float, x: Float, y: Float, width: Float, height: Float, color: Int) {
        val start = sprite.uvStart
        val size = sprite.uvEnd - start
        consumer.addQuad(
            offset.x + x, offset.y + y, offset.x + x + width, offset.y + y + height, sprite.texture,
            start.x + size.x * u0 / w, start.y + size.y * v0 / h, start.x + size.x * u1 / w, start.y + size.y * v1 / h,
            HudCanvas.argb(color), options,
        )
    }

    /** Draws a whole atlas texture of [ScreenSprites] at (x, y) with size w by h. */
    fun texture(path: String, x: Int, y: Int, width: Int, height: Int) {
        val sprite = ScreenSprites[gui, path] ?: return
        region(sprite, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f, 1.0f, x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat(), HudCanvas.WHITE)
    }

    /** Tiles a texture of size (tw, th) over (x0, y0)..(x1, y1) with tiles starting at the rectangle's corner. */
    fun tile(path: String, tw: Int, th: Int, x0: Int, y0: Int, x1: Int, y1: Int) {
        val sprite = ScreenSprites[gui, path] ?: return
        var y = y0
        while (y < y1) {
            val h = minOf(th, y1 - y)
            var x = x0
            while (x < x1) {
                val w = minOf(tw, x1 - x)
                region(sprite, tw.toFloat(), th.toFloat(), 0.0f, 0.0f, w.toFloat(), h.toFloat(), x.toFloat(), y.toFloat(), w.toFloat(), h.toFloat(), HudCanvas.WHITE)
                x += tw
            }
            y += th
        }
    }

    data class WrappedLine(val text: ChatComponent, val width: Float)

    companion object {
        fun item(gui: GUIRenderer, stack: ItemStack?) = stack?.let { RawItemElement(gui, Vec2f(17, 17), it, null) }

        /** A 16 by 16 item without decorations from an item stack template; null when the template is invalid. */
        fun item(gui: GUIRenderer, template: ItemStackTemplate?): RawItemElement? {
            val session = gui.context.session ?: return null
            val item = session.registries.item.getOrNull(template?.item ?: return null) ?: return null
            return item(gui, ItemStackUtil.of(item, 1, session, template.components))
        }

        /** Splits text into lines of at most [width] (rendering/text statement 42), each with its float width. */
        fun wrap(gui: GUIRenderer, text: ChatComponent, width: Int): List<WrappedLine> {
            val fonts = gui.context.font
            return TextLayout.split(text, width.toFloat(), fonts).map { WrappedLine(it.text, TextLayout.widthF(it.text, fonts)) }
        }
    }
}
