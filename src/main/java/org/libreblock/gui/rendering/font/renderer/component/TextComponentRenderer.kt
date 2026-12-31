/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.bidi.VisualTextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.TextColors
import org.libreblock.data.text.formatting.TextColors.argbToRGBA
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.CodePointAddResult
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer.Companion.addWhiteRectangle
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.LAYER_EFFECT
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties.LAYER_MAIN
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.protocol.protocol.ProtocolDefinition

object TextComponentRenderer : ChatComponentRenderer<TextComponent> {
    const val REPLACEMENT = 0xFFFD
    const val STRIKETHROUGH_TOP = 3.5f
    const val UNDERLINE_TOP = 8.0f
    const val EFFECT_EXTENSION = 1.0f
    private const val EFFECT_SIZE = 4

    fun getFont(properties: TextRenderProperties, text: TextComponent, fontManager: FontManager): FontType {
        return properties.font ?: fontManager.resolve(text.font)
    }

    fun getColor(properties: TextRenderProperties, text: TextComponent): RGBAColor {
        return properties.forcedColor ?: TextColors.text(properties.fallbackColor.argb, text.color?.rgb).argbToRGBA()
    }

    fun getShadowColor(properties: TextRenderProperties, text: TextComponent, color: RGBAColor): RGBAColor? {
        val shadow = TextColors.shadow(color.argb, text.shadowColor, properties.shadow)
        return if (shadow == 0) null else shadow.argbToRGBA()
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

    private fun CharVertexConsumer.renderEffects(effects: FloatArray, count: Int, properties: TextRenderProperties, strikethrough: Boolean, underlined: Boolean, color: RGBAColor, shadow: RGBAColor?, white: TextureGlyph?, options: GUIVertexOptions?) {
        val scale = properties.scale
        var index = 0
        while (index < count) {
            val start = effects[index]
            val end = effects[index + 1]
            val y = effects[index + 2] + properties.charSpacing.top * scale
            val shadowOffset = effects[index + 3] * scale
            if (strikethrough) addEffect(start, end, y + STRIKETHROUGH_TOP * scale, scale, shadowOffset, color, shadow, white, options)
            if (underlined) addEffect(start, end, y + UNDERLINE_TOP * scale, scale, shadowOffset, color, shadow, white, options)
            index += EFFECT_SIZE
        }
    }

    private fun CharVertexConsumer.addEffect(start: Float, end: Float, top: Float, scale: Float, shadowOffset: Float, color: RGBAColor, shadow: RGBAColor?, white: TextureGlyph?, options: GUIVertexOptions?) {
        if (shadow != null) {
            layer(LAYER_EFFECT)
            addWhiteRectangle(Vec2f(start + shadowOffset, top + shadowOffset), Vec2f(end + shadowOffset, top + scale + shadowOffset), shadow, white, options)
        }
        layer(if (shadow != null) LAYER_EFFECT + LAYER_MAIN else LAYER_EFFECT)
        addWhiteRectangle(Vec2f(start, top), Vec2f(end, top + scale), color, white, options)
    }

    override fun render(offset: TextOffset, fontManager: FontManager, properties: TextRenderProperties, info: TextRenderInfo, consumer: CharVertexConsumer?, options: GUIVertexOptions?, text: TextComponent): TextRenderResults {
        val message = TextLayout.glyphs(text)
        if (message.isEmpty()) return TextRenderResults.OK

        if (consumer != null && info.lineIndex == 0 && info.lines.isNotEmpty() && offset.offset.x == offset.initial.x) {
            // switched to consumer mode but offset was not updated yet
            offset.align(properties.alignment, info.lines.first().width, info.size.unsafe)
        }

        val font = getFont(properties, text, fontManager)
        val color = getColor(properties, text)
        val shadow = getShadowColor(properties, text, color)
        val formatting = text.formatting
        val bold = FormattingCodes.BOLD in formatting
        val italic = FormattingCodes.ITALIC in formatting
        val obfuscated = FormattingCodes.OBFUSCATED in formatting
        val strikethrough = FormattingCodes.STRIKETHROUGH in formatting
        val underlined = FormattingCodes.UNDERLINED in formatting
        val draw = consumer != null && properties.fallbackColor.alpha != 0
        val rightToLeft = text is VisualTextComponent && text.rightToLeft
        val indexed = text is VisualTextComponent || fontManager.language().let { it != null && !it.preReload } || text.raw.let { it == null || it.isNotEmpty() && it[0] != ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX }
        val scale = properties.scale

        val outline = properties.outline
        val effects = if (draw && outline == null && (strikethrough || underlined)) FloatArray(message.length * EFFECT_SIZE) else null
        var effectCount = 0

        val line = StringBuilder(message.length)
        var filled = false
        var pieceStart = 0
        var index = 0

        while (index < message.length) {
            val start = index
            val char = message[index]
            val codePoint = when {
                char.isHighSurrogate() && index + 1 < message.length && message[index + 1].isLowSurrogate() -> Character.toCodePoint(char, message[index + 1])
                char.isSurrogate() -> REPLACEMENT
                else -> char.code
            }
            index += if (codePoint > 0xFFFF) 2 else 1

            if (codePoint == '\n'.code && properties.allowNewLine) {
                val lineIndex = info.lineIndex
                filled = renderNewline(properties, offset, info, consumer != null)
                if (line.isNotEmpty()) {
                    if (consumer == null) info.lines[lineIndex].push(text, line) else line.clear()
                }
                pieceStart = index
                if (filled) break else continue
            }

            val glyph = fontManager.glyph(text, codePoint, font)
            val prepare = properties.hitTest || consumer != null && !properties.measure
            val drawn = if (obfuscated && prepare) fontManager.obfuscate(text, font, codePoint, glyph) else glyph
            val width = drawn.getAdvance(bold) * scale

            val lineIndex = info.lineIndex
            when (offset.canAdd(properties, info, width, offset.getNextLineHeight(properties), consumer != null)) {
                CodePointAddResult.FINE -> Unit
                CodePointAddResult.NEW_LINE -> {
                    info.size.y += offset.getNextLineHeight(properties)
                    pieceStart = start
                }
                CodePointAddResult.BREAK -> {
                    filled = true
                    break
                }
            }
            if (lineIndex != info.lineIndex && line.isNotEmpty()) {
                if (consumer == null) info.lines[lineIndex].push(text, line) else line.clear()
            }

            if (consumer == null) {
                val reach = if (obfuscated && text !is ObjectComponent && codePoint != ' '.code) fontManager.obfuscatedReach(font, glyph, bold, shadow != null)
                else TextLayout.reach(glyph, bold, shadow != null)
                info.update(offset, properties, width, 0.0f, false).extend(reach)
            } else if (draw) {
                val x = offset.offset.x
                val position = if (outline == null) offset.offset.unsafe else offset.offset.unsafe + outline * (drawn.shadowOffset * scale)
                drawn.render(position, properties, color, shadow, bold, italic, scale, consumer, options)
                effects?.let {
                    it[effectCount++] = if (if (rightToLeft) index == message.length else indexed && start == pieceStart) x - EFFECT_EXTENSION * scale else x
                    it[effectCount++] = x + width
                    it[effectCount++] = offset.offset.y
                    it[effectCount++] = drawn.shadowOffset
                }
            }
            offset.offset.x += width
            line.append(message, start, index)
        }

        if (line.isNotEmpty() && consumer == null) {
            info.lines[info.lineIndex].push(text, line)
        }
        if (effects != null) {
            val count = effectCount
            val render = { consumer!!.renderEffects(effects, count, properties, strikethrough, underlined, color, shadow, fontManager.whiteGlyph, options) }
            info.effects?.add(render) ?: render()
        }

        return if (filled) TextRenderResults.CUT_OFF else TextRenderResults.OK
    }

    override fun calculatePrimitiveCount(text: TextComponent): Int {
        val length = TextLayout.glyphs(text).length
        var count = length
        if (FormattingCodes.BOLD in text.formatting) count += length
        if (FormattingCodes.UNDERLINED in text.formatting) count += length
        if (FormattingCodes.STRIKETHROUGH in text.formatting) count += length

        return count * 2
    }
}
