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

package org.libreblock.gui.rendering.gui.elements.text.mark

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.SelectionHighlight
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.elements.text.background.TextBackground
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.util.system.SystemUtil

class MarkTextElement(
    guiRenderer: GUIRenderer,
    text: Any,
    background: TextBackground? = TextBackground.DEFAULT,
    parent: Element? = null,
    properties: TextRenderProperties = TextRenderProperties.DEFAULT,
) : TextElement(guiRenderer, text, background, parent, properties) {
    var markStartPosition = 0
    var markEndPosition = 0

    /** Whether the mark is drawn here, off for owners that draw it themselves. */
    var highlight = true

    val marked: Boolean
        get() = markStartPosition >= 0

    val markedText: String
        get() {
            if (!marked) {
                return ""
            }
            return chatComponent.message.substring(markStartPosition, markEndPosition)
        }

    override fun show(component: ChatComponent, raw: String?) {
        super.show(component, raw)
        unmark()
    }

    fun mark(start: Int, end: Int) {
        markStartPosition = minOf(start, end)
        markEndPosition = maxOf(start, end)
        forceSilentApply()
    }

    fun unmark() {
        if (!marked) {
            return
        }
        markStartPosition = -1
        markEndPosition = -1
        forceSilentApply()
    }

    /** The selection is highlighted on each wrapped line from its start to its end on that line (ui/widgets statement 66). */
    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        if (!highlight || markStartPosition < 0) return
        val lines = info.lines.map { it.text.message }
        for ((line, from, to) in spans(chatComponent.message, lines, markStartPosition, markEndPosition)) {
            val x = width(lines[line].substring(0, from))
            SelectionHighlight.render(context.textures.whiteTexture, offset + Vec2f(x, line * properties.lineHeight), Vec2f(width(lines[line].substring(0, to)) - x, properties.lineHeight), consumer, options)
        }
    }

    /** The width of [text] on one line, also past the window. */
    private fun width(text: String): Float {
        if (text.isEmpty()) return 0.0f
        val element = TextElement(guiRenderer, text, background = null, parent = _parent, properties = properties.copy(wordWrap = false))
        element.keepsSize = true
        element.forceSilentApply()
        return element.info.lines.firstOrNull()?.width ?: 0.0f
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        val controlDown = guiRenderer.isKeyDown(ModifierKeys.shortcut()) && !guiRenderer.isKeyDown(ModifierKeys.SHIFT) && !guiRenderer.isKeyDown(ModifierKeys.ALT)

        when (guiRenderer.context.window.layoutKey(key)) {
            KeyCodes.KEY_A -> {
                if (!controlDown) return false
                mark(0, chatComponent.message.length)
            }

            KeyCodes.KEY_C -> {
                if (!controlDown) return false
                copy()
            }

            KeyCodes.KEY_ESCAPE -> unmark()
            else -> return super.onKey(key, type)
        }
        return true
    }

    fun copy() {
        val markedText = markedText
        if (markedText.isEmpty()) {
            return
        }
        SystemUtil.api?.setClipboard(markedText)
    }

    companion object {
        /** The selected part of each wrapped line of [message] as (line, from, to) offsets in that line; a break between lines drops one line feed or space. */
        fun spans(message: String, lines: List<String>, start: Int, end: Int): List<Triple<Int, Int, Int>> {
            val spans = ArrayList<Triple<Int, Int, Int>>()
            var begin = 0
            for ((index, text) in lines.withIndex()) {
                val from = maxOf(start, begin) - begin
                val to = minOf(end, begin + text.length) - begin
                if (from < to) spans += Triple(index, from, to)
                begin += text.length
                if (begin < message.length && (message[begin] == '\n' || message[begin] == ' ')) begin++
            }
            return spans
        }
    }
}
