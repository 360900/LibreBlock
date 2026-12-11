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

package org.libreblock.gui.rendering.font.renderer.component

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextCodePoints
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.TextColors
import org.libreblock.data.text.formatting.TextColors.argbToRGBA
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.CodePointAddResult
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.LineRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer

object TextComponentRenderer : ChatComponentRenderer<TextComponent> {
    private val MISSING = EmptyCodeRenderer(5)

    private fun getRenderer(codePoint: Int, properties: TextRenderProperties, textFont: FontType?, fontManager: FontManager): CodePointRenderer? {
        return properties.font?.get(codePoint) ?: textFont?.get(codePoint) ?: fontManager.default[codePoint]
    }

    private fun getColor(properties: TextRenderProperties, text: TextComponent): RGBAColor {
        return properties.forcedColor ?: TextColors.text(properties.fallbackColor.argb, text.color?.rgb).argbToRGBA()
    }

    private fun getShadow(properties: TextRenderProperties, text: TextComponent, color: RGBAColor): RGBAColor? {
        val shadow = TextColors.shadow(color.argb, text.shadowColor, properties.shadow)
        return if (shadow == 0) null else shadow.argbToRGBA()
    }

    private fun obfuscate(codePoint: Int, renderer: CodePointRenderer, properties: TextRenderProperties, textFont: FontType?, fontManager: FontManager): CodePointRenderer {
        return fontManager.obfuscator.replace(properties.font ?: textFont ?: fontManager.default, codePoint, renderer) ?: MISSING
    }

    private fun renderNewline(properties: TextRenderProperties, offset: TextOffset, info: TextRenderInfo, consuming: Boolean): Boolean {
        val height = offset.getNextLineHeight(properties)
        if (!offset.addLine(properties, info, properties.lineHeight, height, consuming)) {
            info.cutOff = true
            return true
        }

        if (!consuming) {
            info.size.y += height
        }


        return false
    }

    private fun renderStrikethrough(offset: Vec2f, width: Float, italic: Boolean, color: RGBAColor, properties: TextRenderProperties, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        val y = offset.y + properties.charSpacing.top + properties.charBaseHeight / 2.0f - 1.0f

        // TODO: italic
        consumer.addQuad(Vec2f(offset.x, y), Vec2f(offset.x + width, y + 1.0f), color, options)
    }

    private fun renderUnderline(offset: Vec2f, width: Float, italic: Boolean, color: RGBAColor, properties: TextRenderProperties, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        val y = offset.y + properties.charSpacing.top + properties.charBaseHeight

        // TODO: italic
        consumer.addQuad(Vec2f(offset.x, y), Vec2f(offset.x + width, y + 1.0f), color, options)
    }

    private fun renderFormatting(offset: Vec2f, text: TextComponent, width: Float, color: RGBAColor, properties: TextRenderProperties, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
        if (width <= 0.0f) return
        val italic = FormattingCodes.ITALIC in text.formatting
        if (FormattingCodes.UNDERLINED in text.formatting) {
            renderUnderline(offset, width, italic, color, properties, consumer, options)
        }
        if (FormattingCodes.STRIKETHROUGH in text.formatting) {
            renderStrikethrough(offset, width, italic, color, properties, consumer, options)
        }
    }


    private fun LineRenderInfo.pushAndRender(offset: Vec2f, text: TextComponent, line: StringBuilder, width: Float, color: RGBAColor, properties: TextRenderProperties, consumer: CharVertexConsumer?, options: GUIVertexOptions?) {
        if (consumer == null) {
            push(text, line)
        } else {
            renderFormatting(offset, text, width, color, properties, consumer, options)
        }
    }


    override fun render(offset: TextOffset, fontManager: FontManager, properties: TextRenderProperties, info: TextRenderInfo, consumer: CharVertexConsumer?, options: GUIVertexOptions?, text: TextComponent): TextRenderResults {
        if (text.message.isEmpty() && text !is ObjectComponent) return TextRenderResults.OK


        if (consumer != null && info.lineIndex == 0 && info.lines.isNotEmpty() && offset.offset.x == offset.initial.x) {
            // switched to consumer mode but offset was not updated yet
            offset.align(properties.alignment, info.lines.first().width, info.size.unsafe)
        }

        val textFont = fontManager[text.font]
        val color = getColor(properties, text)
        val shadow = getShadow(properties, text, color)
        val formatting = text.formatting
        val sprite = (text as? ObjectComponent)?.let { fontManager.getObject(it.sprite) }
        val obfuscated = consumer != null && sprite == null && FormattingCodes.OBFUSCATED in formatting
        var skipWhitespaces = false

        val line = StringBuilder(text.message.length)
        var update = false
        var filled = false
        val lineStart = MVec2f(offset.offset)


        for (codePoint in if (sprite != null) intArrayOf(ObjectComponent.PLACEHOLDER.code) else TextCodePoints.of(text.message)) {
            if (codePoint == '\n'.code) {
                if (!properties.allowNewLine) continue
                val lineIndex = info.lineIndex
                val width = offset.offset.x - lineStart.x
                filled = renderNewline(properties, offset, info, consumer != null)
                if (line.isNotEmpty()) {
                    info.lines[lineIndex].pushAndRender(lineStart.unsafe, text, line, width, color, properties, consumer, options)
                }
                lineStart.put(offset.offset)
                skipWhitespaces = true
                update = false
                if (filled) break else continue
            }
            if (skipWhitespaces && Character.isWhitespace(codePoint)) {
                continue
            }

            var renderer = sprite ?: getRenderer(codePoint, properties, textFont, fontManager)
            if (renderer == null || renderer.calculateWidth(properties.scale, properties.shadow) <= 0.0f) {
                update = true
                continue
            }
            skipWhitespaces = false
            update = false

            val lineIndex = info.lineIndex

            val width = offset.offset.x - lineStart.x

            if (obfuscated) renderer = obfuscate(codePoint, renderer, properties, textFont, fontManager)
            val lineInfo = renderer.render(offset, color, shadow, properties, info, formatting, codePoint, consumer, options)
            if (lineIndex != info.lineIndex && info.lines.isNotEmpty() && consumer != null) {
                renderFormatting(lineStart.unsafe, text, width, color, properties, consumer, options)
                lineStart.put(offset.offset)
            }
            if (lineInfo == CodePointAddResult.BREAK) {
                filled = true
                break
            }

            if (lineIndex != info.lineIndex) {
                // new line started
                if (consumer == null) {
                    info.lines[lineIndex].push(text, line) // previous line
                } else {
                    line.clear()
                }
            }
            line.appendCodePoint(codePoint)
        }

        if (update && consumer == null) {
            info.update(offset, properties, 0.0f, 0.0f, true)
        }
        if (line.isNotEmpty()) {
            info.lines[info.lineIndex].pushAndRender(lineStart.unsafe, text, line, offset.offset.x - lineStart.x, color, properties, consumer, options)
        }

        return if (filled) TextRenderResults.CUT_OFF else TextRenderResults.OK
    }

    override fun calculatePrimitiveCount(text: TextComponent): Int {
        if (text is ObjectComponent) return 4
        val length = text.message.length
        var count = length
        if (text.formatting.contains(FormattingCodes.BOLD)) {
            count += length
        }
        if (text.formatting.contains(FormattingCodes.UNDERLINED)) {
            count += length
        }
        if (text.formatting.contains(FormattingCodes.STRIKETHROUGH)) {
            count += length
        }

        return count
    }
}
