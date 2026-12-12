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

package org.libreblock.gui.rendering.gui.gui.elements.input.node

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.array.ArrayUtil
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

class NodeSuggestionsElement(guiRenderer: GUIRenderer, position: Vec2f, val inputElement: NodeTextInputElement) : Popper(guiRenderer, position) {
    private var suggestionText = Array(MAX_SUGGESTIONS) { TextElement(guiRenderer, ChatComponent.EMPTY).apply { prefMaxSize = Vec2f(300.0f, TextRenderProperties.DEFAULT.lineHeight) } }
    private var textCount = 0
    private var offset = 0
    private var first = 0
    private var tooltip: Pair<Suggestion, TextPopper>? = null
    var suggestions: List<Suggestion>? = null
        set(value) {
            if (field == value) {
                return
            }
            visible = !value.isNullOrEmpty()
            if (visible && value != null) {
                updateSuggestions(value)
            }
            field = value
        }

    var visible: Boolean = false
        set(value) {
            if (field == value) {
                return
            }
            if (value) {
                guiRenderer.popper.add(this)
            } else {
                guiRenderer.popper.remove(this)
            }
            field = value
        }

    override fun place(window: Vec2f) = above(window)

    val activeSuggestion: Suggestion?
        get() {
            val suggestions = suggestions ?: return null
            if (suggestions.isEmpty()) {
                return null
            }
            return suggestions[offset]
        }


    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        for ((index, suggestion) in suggestionText.withIndex()) {
            if (index >= textCount) {
                break
            }

            suggestion.render(offset + Vec2f(0.0f, index * TextRenderProperties.DEFAULT.lineHeight), consumer, options)
        }
    }

    private fun updateSuggestions(suggestions: List<Suggestion>) {
        val size = MVec2f()
        var textCount = 0
        val offset = offset

        val last = maxOf(0, suggestions.size - MAX_SUGGESTIONS)
        val startCutAt = (if (offset < first) offset else if (offset >= first + MAX_SUGGESTIONS) offset - MAX_SUGGESTIONS + 1 else first).coerceIn(0, last)
        first = startCutAt
        val endCutAt = minOf(startCutAt + MAX_SUGGESTIONS, suggestions.size)
        for ((index, suggestion) in suggestions.withIndex()) {
            if (index < startCutAt) {
                continue
            }
            if (index >= endCutAt) {
                break
            }
            val text = suggestionText[index - startCutAt]
            val textComponent = suggestion.name.copy()
            if (index == offset) {
                textComponent.setFallbackColor(ChatColors.YELLOW)
                textComponent.underline()
            }
            text.text = textComponent
            size.x = maxOf(size.x, text.size.x)
            size.y += TextRenderProperties.DEFAULT.lineHeight
            textCount++
        }
        this.textCount = textCount
        this._size = size.unsafe
        forceSilentApply()
    }

    fun modifyOffset(modify: Int) {
        if (modify == 0) {
            return
        }
        val suggestions = suggestions ?: return
        offset = ArrayUtil.modifyArrayIndex(offset + modify, suggestions.size)
        updateSuggestions(suggestions)
    }


    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (suggestions.isNullOrEmpty()) {
            return super.onKey(key, type)
        }
        if (type == KeyChangeTypes.RELEASE) {
            return super.onKey(key, type)
        }
        if (key == KeyCodes.KEY_RIGHT || key == KeyCodes.KEY_TAB) {
            return applySuggestion()
        }
        val offset = when (key) {
            KeyCodes.KEY_UP -> -1
            KeyCodes.KEY_PAGE_UP -> -5
            KeyCodes.KEY_DOWN -> 1
            KeyCodes.KEY_PAGE_DOWN -> 5
            else -> 0
        }
        modifyOffset(offset)
        return offset != 0
    }

    /** Hovering a row selects it and shows its tooltip (ui/screens statement 57). */
    private fun hover(position: Vec2f, absolute: Vec2f): Boolean {
        val suggestions = suggestions ?: return false
        val local = position - layoutOffset
        val row = (local.y / TextRenderProperties.DEFAULT.lineHeight).toInt()
        if (local.x < 0.0f || local.y < 0.0f || local.x >= size.x || row >= textCount) return hideTooltip()
        val index = first + row
        if (index != offset) {
            offset = index
            updateSuggestions(suggestions)
        }
        val active = suggestions[offset]
        if (tooltip?.first == active) return true
        hideTooltip()
        active.tooltip?.let { tooltip = Pair(active, TextPopper(guiRenderer, absolute, it).apply { show() }) }
        return true
    }

    private fun hideTooltip(): Boolean {
        tooltip?.second?.hide()
        tooltip = null
        return false
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = hover(position, absolute)
    override fun onMouseMove(position: Vec2f, absolute: Vec2f) = hover(position, absolute)

    override fun onMouseLeave() = hideTooltip()

    override fun onClose() {
        hideTooltip()
        reset()
    }

    fun reset() {
        hideTooltip()
        suggestions = null
        offset = 0
        first = 0
    }

    fun applySuggestion(): Boolean {
        inputElement.updateSuggestion(activeSuggestion ?: return false)
        offset = 0
        return true
    }

    private companion object {
        const val MAX_SUGGESTIONS = 10
    }
}
