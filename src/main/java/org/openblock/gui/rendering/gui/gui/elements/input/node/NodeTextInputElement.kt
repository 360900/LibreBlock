/*
 * OpenBlock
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

package org.openblock.gui.rendering.gui.gui.elements.input.node

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.openblock.commands.errors.ReaderError
import org.openblock.commands.nodes.CommandNode
import org.openblock.commands.stack.CommandStack
import org.openblock.commands.stack.print.PlayerPrintTarget
import org.openblock.commands.suggestion.Suggestion
import org.openblock.commands.suggestion.util.SuggestionUtil
import org.openblock.commands.util.CommandReader
import org.openblock.config.key.KeyCodes
import org.openblock.data.text.TextComponent
import org.openblock.data.text.formatting.color.ChatColors
import org.openblock.data.text.formatting.color.RGBAColor
import org.openblock.gui.rendering.RenderConstants
import org.openblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.openblock.gui.rendering.gui.GUIRenderer
import org.openblock.gui.rendering.gui.elements.Element
import org.openblock.gui.rendering.gui.elements.text.mark.TextCursorStyles
import org.openblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.openblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.openblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.openblock.gui.rendering.system.window.KeyChangeTypes
import org.openblock.util.logging.Log
import org.openblock.util.logging.LogLevels
import org.openblock.util.logging.LogMessageType

class NodeTextInputElement(
    guiRenderer: GUIRenderer,
    var node: CommandNode,
    value: String = "",
    maxLength: Int = Int.MAX_VALUE,
    cursorStyles: TextCursorStyles = TextCursorStyles.CLICKED,
    editable: Boolean = true,
    onChange: () -> Unit = {},
    background: RGBAColor? = RenderConstants.TEXT_BACKGROUND_COLOR,
    cutAtSize: Boolean = false,
    parent: Element? = null,
    properties: TextRenderProperties = TextRenderProperties.DEFAULT,
) : TextInputElement(guiRenderer, value, maxLength, cursorStyles, editable, onChange, background, properties, cutAtSize, parent) {
    private var showError = false
    private val errorElement = NodeErrorElement(guiRenderer, Vec2f.EMPTY)
    private val suggestions = NodeSuggestionsElement(guiRenderer, Vec2f.EMPTY, this)


    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)

        errorElement.position = offset
        suggestions.position = offset + Vec2f(cursorOffset.x, 0f)
    }


    private fun createStack(): CommandStack {
        return CommandStack(
            session = guiRenderer.session,
            print = PlayerPrintTarget(guiRenderer.session),
        )
    }

    override fun onChange() {
        val value = value
        try {
            suggestions.suggestions = node.getSuggestions(CommandReader(value), createStack()).toList()
            updateError(null)
        } catch (exception: Throwable) {
            if (exception !is ReaderError) {
                Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { exception }
            }
            updateError(exception)
        }
        super.onChange()
    }

    fun submit() {
        val stack = createStack()
        try {
            node.execute(CommandReader(value), stack)
        } catch (exception: Throwable) {
            exception.message?.let { stack.print.print(TextComponent(it).color(ChatColors.RED)) }
        }
        updateError(null)
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (suggestions.onKey(key, type)) {
            return true
        }
        return super.onKey(key, type)
    }


    private fun updateError(error: Throwable?) {
        errorElement.error = error
        showError = error != null
        cacheUpToDate = false
        if (error != null) {
            suggestions.suggestions = null
        }
    }

    override fun onClose() {
        super.onClose()
        showError = false
        suggestions.onClose()
        errorElement.onClose()
    }

    fun updateSuggestion(suggestion: Suggestion) {
        _set(SuggestionUtil.apply(value, suggestion))
        forceApply()
    }
}
