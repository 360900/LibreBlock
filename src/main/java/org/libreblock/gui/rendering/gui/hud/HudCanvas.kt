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

package org.libreblock.gui.rendering.gui.hud

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.atlas.GuiAtlasSprites
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.SelectionHighlight
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions.Companion.copy
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.textures.atlas.GuiQuad
import org.libreblock.gui.rendering.textures.atlas.GuiScaling
import org.libreblock.gui.rendering.textures.atlas.GuiSprites
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

/** Draws HUD sprites, fills and text at absolute GUI pixel positions; colours are 0xAARRGGBB as in spec ui/hud. */
class HudCanvas(
    val gui: GUIRenderer,
    val offset: Vec2f,
    val consumer: GuiVertexConsumer,
    val options: GUIVertexOptions?,
    val scale: Float = 1.0f,
    val width: Int = gui.scaledSize.x.toInt(),
    val height: Int = gui.scaledSize.y.toInt(),
) {

    fun sprite(path: String, x: Int, y: Int, width: Int, height: Int, color: Int = WHITE) {
        val sprite = HudSprites[gui, path] ?: return
        for (quad in GuiSprites.quads(scaling(path), x, y, width, height)) quad(sprite, quad, color)
    }

    /** Draws the part of a [spriteWidth] by [spriteHeight] sprite from (u, v) with size w by h at (x, y). */
    fun sprite(path: String, spriteWidth: Int, spriteHeight: Int, u: Int, v: Int, x: Int, y: Int, width: Int, height: Int, color: Int = WHITE) {
        if (width <= 0 || height <= 0) return
        val sprite = HudSprites[gui, path] ?: return
        for (quad in GuiSprites.part(scaling(path), spriteWidth, spriteHeight, u, v, x, y, width, height)) quad(sprite, quad, color)
    }

    /** Draws the uv fraction ([u0], [v0]) to ([u1], [v1]) of [sprite] into the w by h rectangle at (x, y). */
    fun sprite(sprite: AtlasElement?, x: Float, y: Float, width: Float, height: Float, color: Int = WHITE, u0: Float = 0.0f, v0: Float = 0.0f, u1: Float = 1.0f, v1: Float = 1.0f) {
        if (sprite == null || width <= 0.0f || height <= 0.0f) return
        quad(sprite, x, y, x + width, y + height, u0, v0, u1, v1, color)
    }

    /** Draws the 18 by 18 icon of [effect] once its sprite is uploaded. */
    fun effectIcon(effect: ResourceLocation, x: Int, y: Int, color: Int = WHITE) {
        val id = ResourceLocation(effect.namespace, "mob_effect/${effect.path}")
        val sprite = GuiAtlasSprites[gui, id]?.takeIf { it.texture.uploaded } ?: return
        for (quad in GuiSprites.quads(scaling(id), x, y, 18, 18)) quad(sprite, quad, color)
    }

    private fun scaling(path: String) = scaling(minecraft(path))

    private fun scaling(id: ResourceLocation) = gui.context.textures.atlases?.get(TextureAtlasType.GUI)?.sprites?.get(id)?.metadata?.gui?.scaling ?: GuiScaling.Stretch

    private fun quad(sprite: AtlasElement, quad: GuiQuad, color: Int) = quad(sprite, quad.x0, quad.y0, quad.x1, quad.y1, quad.u0, quad.v0, quad.u1, quad.v1, color)

    /** Draws [texture] from uv (0, 0) to ([u], [v]) into the w by h rectangle at (x, y). */
    fun texture(texture: ShaderTexture, x: Int, y: Int, width: Int, height: Int, u: Float, v: Float, color: Int = WHITE) {
        consumer.addQuad(offset.x + x * scale, offset.y + y * scale, offset.x + (x + width) * scale, offset.y + (y + height) * scale, texture, 0.0f, 0.0f, u, v, argb(color), options)
    }

    private fun quad(sprite: AtlasElement, x0: Float, y0: Float, x1: Float, y1: Float, u0: Float, v0: Float, u1: Float, v1: Float, color: Int) {
        val start = sprite.uvStart
        val size = sprite.uvEnd - start
        consumer.addQuad(
            offset.x + x0 * scale, offset.y + y0 * scale, offset.x + x1 * scale, offset.y + y1 * scale, sprite.texture,
            start.x + size.x * u0, start.y + size.y * v0, start.x + size.x * u1, start.y + size.y * v1,
            argb(color), options,
        )
    }

    fun fill(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) = fill(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat(), color)

    fun fill(x0: Float, y0: Float, x1: Float, y1: Float, color: Int) {
        if (color ushr 24 == 0) return
        val white = gui.context.textures.whiteTexture
        consumer.addQuad(Vec2f(offset.x + minOf(x0, x1) * scale, offset.y + minOf(y0, y1) * scale), Vec2f(offset.x + maxOf(x0, x1) * scale, offset.y + maxOf(y0, y1) * scale), white, argb(color), options)
    }

    fun quad(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, color: Int) {
        if (color ushr 24 == 0) return
        val white = gui.context.textures.whiteTexture
        val uv = PackedUV(white.uvStart)
        val uvs = PackedUVArray(floatArrayOf(uv.raw, uv.raw, uv.raw, uv.raw))
        consumer.addQuad(
            floatArrayOf(
                offset.x + x0 * scale, offset.y + y0 * scale,
                offset.x + x1 * scale, offset.y + y1 * scale,
                offset.x + x2 * scale, offset.y + y2 * scale,
                offset.x + x3 * scale, offset.y + y3 * scale,
            ),
            uvs, white.texture, argb(color), options,
        )
    }

    fun triangle(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, color: Int) = quad(x0, y0, x1, y1, x2, y2, x2, y2, color)

    /** Draws [text]; it wraps at [maxWidth] GUI pixels, or at the GUI width when null, or stays on one unbounded line when [wrap] is false. */
    fun text(text: ChatComponent, x: Float, y: Float, color: Int = WHITE, shadow: Boolean = true, scale: Float = 1.0f, wrap: Boolean = true, maxWidth: Float? = null) {
        if (color ushr 24 == 0) return
        val properties = properties(shadow, scale * this.scale, color)
        val element = if (wrap) textElement(gui, text, properties.copy(allowNewLine = true), maxWidth?.let { it * this.scale }) else line(gui, text, properties)
        draw(element, x, y, color)
    }

    /** Draws [text] on one line, cut off at [maxWidth] GUI pixels, or at the GUI width when null. */
    fun boundedText(text: ChatComponent, x: Float, y: Float, color: Int = WHITE, shadow: Boolean = true) {
        if (color ushr 24 == 0) return
        val element = textElement(gui, text, properties(shadow, this.scale, color).copy(allowNewLine = false), null)
        draw(element, x, y, color)
    }

    private fun draw(element: Element, x: Float, y: Float, color: Int) {
        val alpha = (color ushr 24) / 255.0f
        element.render(Vec2f(offset.x + x * this.scale, offset.y + y * this.scale), consumer, if (alpha >= 1.0f) options else options.copy(alpha = alpha))
    }

    fun text(text: ChatComponent, x: Int, y: Int, color: Int = WHITE, shadow: Boolean = true, wrap: Boolean = true) = text(text, x.toFloat(), y.toFloat(), color, shadow, wrap = wrap)

    fun element(element: Element, x: Float, y: Float, alpha: Float = 1.0f) {
        if (alpha <= 0.0f) return
        element.render(Vec2f(offset.x + x * scale, offset.y + y * scale), consumer, if (alpha >= 1.0f) options else options.copy(alpha = alpha))
    }

    /** Text with backdrop (spec ui/hud statement 2a). */
    fun textWithBackdrop(text: ChatComponent, x: Int, y: Int, width: Int, color: Int, defaultOpacity: Float = 0.0f) {
        textBackdrop(x, y, width, color, defaultOpacity)
        text(text, x, y, color, wrap = false)
    }

    fun centredLineWithBackdrop(text: ChatComponent, y: Int, color: Int) {
        val line = line(gui, text, properties(true, scale, color))
        val width = (line.size.x / scale).toInt()
        val x = -width / 2
        textBackdrop(x, y, width, color, 0.0f)
        element(line, x.toFloat(), y.toFloat(), (color ushr 24) / 255.0f)
    }

    private fun textBackdrop(x: Int, y: Int, width: Int, color: Int, defaultOpacity: Float) {
        val backdrop = backdrop(gui, defaultOpacity)
        if (backdrop != 0) fill(x - 2, y - 2, x + width + 2, y + 11, HudSpec.textBackdrop(backdrop, color))
    }

    fun width(text: ChatComponent): Int = width(gui, text)

    /** Draws [text] on one unbounded line as a scrolling label in the box ([left], [top]) to ([right], [bottom]), centred on [centre]; returns the width it was laid out with. */
    fun label(text: ChatComponent, left: Int, right: Int, top: Int, bottom: Int, color: Int = WHITE, centre: Int = (left + right) / 2): Int {
        val element = line(gui, text, properties(true, scale, color))
        element.renderLabel(offset, left, right, top, bottom, consumer, options, centre)
        return element.size.x.toInt()
    }

    /** A text selection highlight over w by h at (x, y) (ui/widgets statement 57 step 10). */
    fun selection(x: Int, y: Int, width: Int, height: Int, invert: Boolean = true) {
        SelectionHighlight.render(gui.context.textures.whiteTexture, Vec2f(offset.x + x * scale, offset.y + y * scale), Vec2f(width * scale, height * scale), consumer, options, invert)
    }

    companion object {
        const val WHITE = 0xFFFFFFFF.toInt()

        fun argb(color: Int) = RGBAColor(color ushr 16 and 0xFF, color ushr 8 and 0xFF, color and 0xFF, color ushr 24 and 0xFF)

        fun alpha(alpha: Int, rgb: Int = 0xFFFFFF) = (alpha.coerceIn(0, 255) shl 24) or (rgb and 0xFFFFFF)

        /** The configured text background (statement 2a) for a caller's default opacity. */
        fun backdrop(gui: GUIRenderer, defaultOpacity: Float): Int {
            val chat = gui.environment.profiles.gui.chat
            return HudSpec.background(chat.backgroundForChatOnly, chat.textBackgroundOpacity, defaultOpacity)
        }

        private fun properties(shadow: Boolean, scale: Float, color: Int) = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = shadow, scale = scale, fallbackColor = argb(color or (0xFF shl 24)))

        /** A text element at most [maxWidth] wide; null limits it to the GUI width. */
        fun textElement(gui: GUIRenderer, text: ChatComponent, properties: TextRenderProperties, maxWidth: Float? = null) = TextElement(gui, text, background = null, properties = properties).apply {
            if (maxWidth != null) widen(maxWidth)
        }

        private fun TextElement.widen(maxWidth: Float) {
            prefMaxSize = Vec2f(maxWidth, -1.0f)
            forceSilentApply()
        }

        /** [text] laid out on one line at its natural width, also beyond the GUI width. */
        fun line(gui: GUIRenderer, text: ChatComponent, properties: TextRenderProperties) = textElement(gui, text, properties.copy(allowNewLine = false, wordWrap = false)).apply { widen(Float.MAX_VALUE) }

        /** The natural width of [text], also beyond the GUI width. */
        fun width(gui: GUIRenderer, text: ChatComponent): Int {
            val element = textElement(gui, text, TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false))
            if (element.info.lines.size > 1 || element.info.cutOff) element.widen(Float.MAX_VALUE)
            return element.size.x.toInt()
        }
    }
}
