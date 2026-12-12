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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.commands.arguments.CommandBoxController
import org.libreblock.commands.arguments.CommandBoxSettings
import org.libreblock.commands.arguments.CommandInputStyler
import org.libreblock.commands.arguments.SuggestionItem
import org.libreblock.commands.errors.ReaderError
import org.libreblock.commands.nodes.ChatNode
import org.libreblock.commands.nodes.CommandNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.stack.print.PlayerPrintTarget
import org.libreblock.commands.suggestion.Suggestion
import org.libreblock.commands.suggestion.util.SuggestionUtil
import org.libreblock.commands.util.CommandReader
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.mark.TextCursorStyles
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.terminal.cli.CLI
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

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
    private var currentSuggestionItems: List<SuggestionItem> = emptyList()
    private var cachedController: CommandBoxController? = null

    private fun getBoxController(): CommandBoxController? {
        cachedController?.let { return it }
        val session = guiRenderer.context.session ?: return null
        return CommandBoxController(
            settings = CommandBoxSettings.CHAT_SCREEN,
            dispatcherProvider = { session.commandDispatcher },
            contextProvider = { session.createCommandContext() },
            serverSuggestions = session.serverSuggestions,
            translator = try { session.language } catch (_: Throwable) { null },
        ).also {
            it.onAsyncUpdate = { guiRenderer.context.queue += { applyController(it) } }
            cachedController = it
        }
    }

    private fun applyController(controller: CommandBoxController) {
        currentSuggestionItems = controller.suggestions
        suggestions.suggestions = controller.suggestions.map { Suggestion(it.start, it.text, tooltip = it.tooltip) }
        errorElement.usageLines = controller.usageLines
        showError = controller.usageLines.isNotEmpty()
        cacheUpToDate = false
    }

    val isSubmissionBlocked: Boolean
        get() = cachedController?.submissionBlocked == true

    private fun usesCommandEngine(text: String): Boolean {
        val currentNode = node as? ChatNode ?: return false
        if (currentNode.allowCLI && text.startsWith(CLI.CLI_PREFIX)) return false
        return guiRenderer.context.session != null
    }

    override fun formatText(value: String): ChatComponent {
        val parse = if (value.startsWith("/") && !draft) cachedController?.currentParse else null
        if (parse != null) {
            return CommandInputStyler.toComponent(value, parse)
        }
        return super.formatText(value)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)

        errorElement.position = offset
        suggestions.position = offset + Vec2f(cursorOffset.x, if (errorElement.visible) -errorElement.size.y else 0f)
    }

    private fun createStack(): CommandStack {
        return CommandStack(
            session = guiRenderer.context.requireSession(),
            print = PlayerPrintTarget(guiRenderer.context.requireSession()),
        )
    }

    override fun onChange() {
        val text = value
        if (usesCommandEngine(text)) {
            val controller = getBoxController()
            if (controller != null) {
                controller.update(text, _pointer)
                applyController(controller)
                super.onChange()
                return
            }
        }
        currentSuggestionItems = emptyList()
        try {
            suggestions.suggestions = node.getSuggestions(CommandReader(text), createStack()).toList()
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
        val text = value
        if (usesCommandEngine(text) && text.startsWith("/")) {
            val session = guiRenderer.context.requireSession()
            if (cachedController?.submissionBlocked == true) return
            try {
                session.util.sendCommand(text, createStack())
            } catch (exception: Throwable) {
                exception.message?.let { createStack().print.print(TextComponent(it).color(ChatColors.RED)) }
            }
            errorElement.usageLines = emptyList()
            updateError(null)
            return
        }
        val stack = createStack()
        try {
            node.execute(CommandReader(text), stack)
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
        currentSuggestionItems = emptyList()
        errorElement.usageLines = emptyList()
        suggestions.onClose()
        errorElement.onClose()
    }

    fun updateSuggestion(suggestion: Suggestion) {
        val item = currentSuggestionItems.firstOrNull { it.start == suggestion.offset && it.text == suggestion.text }
        if (item != null) {
            val current = value
            val start = item.start.coerceIn(0, current.length)
            val end = item.end.coerceIn(start, current.length)
            val replaced = current.substring(0, start) + item.text + current.substring(end)
            _set(replaced)
            forceApply()
            return
        }
        _set(SuggestionUtil.apply(value, suggestion))
        forceApply()
    }
}
