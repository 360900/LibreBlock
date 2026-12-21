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
import org.libreblock.commands.util.CommandReader
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.mark.TextCursorStyles
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ChatSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.terminal.cli.CLI
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** A command input with its suggestion list and usage hints; [auto] is the Command Suggestions option. */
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
    private val auto: () -> Boolean = { true },
) : TextInputElement(guiRenderer, value, maxLength, cursorStyles, editable, onChange, background, properties, cutAtSize, parent, scrolls = true) {
    val suggestions = ChatSpec.Suggestions<SuggestionItem>()
    private var usage: List<ChatComponent> = emptyList()
    private var restrictions: List<ChatComponent> = emptyList()
    private var usageStart = 0
    private var base = ""
    private var kept: String? = null
    private var caret: Int? = null
    private var widest = -1
    private var cachedController: CommandBoxController? = null

    /** The chat box gets no focus requests: it takes typed text whenever it is editable, for as long as the chat is open. */
    override val capturesTextInput: Boolean get() = editable

    /** Set while a text is put in that must not bring up the list on its own. */
    var suppressed = false

    init {
        suggestions.onChoose = { narrate(it) }
    }

    /** Speaks a chosen suggestion at once. */
    private fun narrate(index: Int) {
        val item = suggestions.items[index]
        val narrator = guiRenderer.context.narrator
        narrator.say(NarratorChannels.SYSTEM_NOW, WidgetNarration.suggestion(narrator.translator, index, suggestions.items.size, item.text, item.tooltip?.plain))
    }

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
            it.replyExecutor = { reply -> guiRenderer.context.queue += reply }
            it.editorState = { value to (caret ?: _pointer) }
            it.onAsyncUpdate = { applyController(it, false); forceApply() }
            cachedController = it
        }
    }

    /** Takes the controller's result; a list kept after an insertion stays as it is, and only a text change lets suggestions appear on their own. */
    private fun applyController(controller: CommandBoxController, changed: Boolean) {
        usage = controller.usageLines
        restrictions = controller.restrictionLines
        usageStart = controller.usageStart
        if (value != kept) show(controller.suggestions, if (changed) !suppressed && ChatSpec.isCommand(value) && auto() else null)
        cacheUpToDate = false
    }

    /** Suggestions follow the cursor position even when the text does not change. */
    override fun moveTo(target: Int, extend: Boolean) {
        super.moveTo(target, extend)
        val text = value
        if (!usesCommandEngine(text)) return
        kept = null
        updateController(text, _pointer, changed = false)
    }

    /** Updates the command controller for [text] at [cursor]; returns whether the command engine handled it. */
    private fun updateController(text: String, cursor: Int, changed: Boolean): Boolean {
        if (!usesCommandEngine(text)) return false
        val controller = getBoxController() ?: return false
        controller.update(text, cursor)
        applyController(controller, changed)
        return true
    }

    /** New suggestions for the current text; [auto] is null for ones that arrive later. */
    private fun show(items: List<SuggestionItem>, auto: Boolean?) {
        base = value
        widest = -1
        if (auto == null) suggestions.update(items) else suggestions.set(items, auto)
    }

    val isSubmissionBlocked: Boolean
        get() = cachedController?.submissionBlocked == true

    /** Whether the command [text] has a message argument, reusing the parse of the typed text. */
    fun needsMessages(text: String) = getBoxController()?.needsMessages(text) == true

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

    /** The selected suggestion's remaining text, shown after the cursor while it is at the end. */
    private fun preview(): String? {
        val active = suggestions.active ?: return null
        val text = value
        if (_pointer != text.length || active.start > text.length) return null
        return ChatSpec.preview(active.text, text.substring(active.start))
    }

    override fun renderSuggestion(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val preview = preview()?.takeIf { appendMode } ?: return
        HudCanvas(guiRenderer, offset, consumer, options).text(TextComponent(preview), cursorOffset.x - 1, cursorOffset.y, ChatSpec.PREVIEW)
    }

    /** The list geometry on a screen whose input starts at x [left], null while no list is shown. */
    fun list(left: Int): ChatSpec.SuggestionList? {
        if (!suggestions.shown) return null
        val items = suggestions.items
        val start = left + screenX(items.first().start.coerceIn(0, base.length))
        if (widest < 0) widest = items.maxOf { HudCanvas.width(guiRenderer, TextComponent(it.text)) }
        return ChatSpec.suggestions(guiRenderer.scaledSize.x.toInt(), guiRenderer.scaledSize.y.toInt(), start, widest, items.size)
    }

    /** The visible row under [position], null outside the list. */
    fun rowAt(position: Vec2f, left: Int): Int? {
        val list = list(left) ?: return null
        if (position.x < list.left || position.x >= list.left + list.width || position.y < list.top || position.y >= list.bottom) return null
        return ((position.y.toInt() - list.top) / ChatSpec.ROW_HEIGHT).coerceIn(0, list.rows - 1)
    }

    /** The lines drawn below the input while no list is shown: usage and parse hints only when there is nothing to suggest, the not-allowed lines always. */
    private val visibleUsage: List<ChatComponent>
        get() = if (suggestions.items.isEmpty()) usage else restrictions

    /** Draws the suggestion list, or the usage hints when none is shown, in screen coordinates. */
    fun renderSuggestions(canvas: HudCanvas, left: Int) {
        val list = list(left) ?: return renderUsage(canvas, left)
        val (above, below) = ChatSpec.hiddenRows(suggestions.offset, suggestions.items.size)
        if (above || below) {
            canvas.fill(list.left, list.top - 1, list.left + list.width, list.top, ChatSpec.FILL)
            canvas.fill(list.left, list.bottom, list.left + list.width, list.bottom + 1, ChatSpec.FILL)
            if (above) for (x in ChatSpec.stripDots(list.left, list.width)) canvas.fill(x, list.top - 1, x + 1, list.top, HudCanvas.WHITE)
            if (below) for (x in ChatSpec.stripDots(list.left, list.width)) canvas.fill(x, list.bottom, x + 1, list.bottom + 1, HudCanvas.WHITE)
        }
        for (row in 0 until list.rows) {
            val index = suggestions.offset + row
            canvas.fill(list.left, list.rowTop(row), list.left + list.width, list.rowTop(row) + ChatSpec.ROW_HEIGHT, ChatSpec.FILL)
            canvas.text(TextComponent(suggestions.items[index].text), list.textX(), list.textY(row), if (index == suggestions.selected) ChatSpec.SELECTED else ChatSpec.OTHER)
        }
    }

    private fun renderUsage(canvas: HudCanvas, left: Int) {
        val usage = visibleUsage
        if (usage.isEmpty()) return
        val widest = usage.maxOf { canvas.width(it) }
        val text = value
        val start = if (ChatSpec.isCommand(text)) left + screenX(usageStart) else 0
        val position = start.coerceIn(0, maxOf(canvas.width - widest, 0))
        val (x0, x1) = ChatSpec.usageBox(position, widest)
        for ((index, line) in usage.withIndex()) {
            val y = ChatSpec.usageY(canvas.height, index)
            canvas.fill(x0, y, x1, y + ChatSpec.ROW_HEIGHT, ChatSpec.FILL)
            canvas.text(line, position.toFloat(), y + 2.0f, ChatSpec.ERROR, wrap = false)
        }
    }

    private fun createStack(): CommandStack {
        return CommandStack(
            session = guiRenderer.context.requireSession(),
            print = PlayerPrintTarget(guiRenderer.context.requireSession()),
        )
    }

    override fun onChange() {
        val text = value
        if (text != kept) kept = null
        if (!updateController(text, caret ?: _pointer, changed = true)) {
            updateLocal(text)
        }
        super.onChange()
    }

    /** Computes suggestions for [text] without the command engine. */
    private fun updateLocal(text: String) {
        usageStart = 0
        restrictions = emptyList()
        try {
            val items = node.getSuggestions(CommandReader(text), createStack()).map { SuggestionItem(it.offset.coerceIn(0, text.length), text.length, it.text, it.tooltip) }
            if (text != kept) show(items, !suppressed && auto())
            usage = emptyList()
        } catch (exception: Throwable) {
            if (exception !is ReaderError) {
                Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { exception }
            }
            show(emptyList(), false)
            usage = listOfNotNull(exception.message?.let { TextComponent(it).color(ChatColors.RED) })
        }
        cacheUpToDate = false
    }

    fun submit() {
        val text = value
        clear()
        if (usesCommandEngine(text) && text.startsWith("/")) {
            val session = guiRenderer.context.requireSession()
            val controller = getBoxController()
            if (controller?.blocksCommand(text) == true) return
            try {
                session.util.sendCommand(text, createStack(), controller?.parse(text))
            } catch (exception: Throwable) {
                exception.message?.let { createStack().print.print(TextComponent(it).color(ChatColors.RED)) }
            }
            return
        }
        val stack = createStack()
        try {
            node.execute(CommandReader(text), stack)
        } catch (exception: Throwable) {
            exception.message?.let { stack.print.print(TextComponent(it).color(ChatColors.RED)) }
        }
    }

    /** Escape hides the list; returns whether one was shown. */
    fun hideSuggestions() = suggestions.hide().also { if (it) cacheUpToDate = false }

    /** Puts [item] in place of its range of the text the suggestions were made for, keeping the list. */
    fun insertSuggestion(item: SuggestionItem) {
        val start = item.start.coerceIn(0, base.length)
        val text = base.substring(0, start) + item.text + base.substring(item.end.coerceIn(start, base.length))
        kept = text
        caret = start + item.text.length
        try {
            _set(text)
        } finally {
            _pointer = minOf(caret!!, _value.length)
            follow()
            caret = null
        }
        forceApply()
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE) {
            when (key) {
                KeyCodes.KEY_TAB -> {
                    suggestions.tab(guiRenderer.isKeyDown(ModifierKeys.SHIFT))?.let { insertSuggestion(it) }
                    cacheUpToDate = false
                    return true
                }

                KeyCodes.KEY_UP, KeyCodes.KEY_DOWN -> if (suggestions.shown) {
                    suggestions.move(if (key == KeyCodes.KEY_UP) -1 else 1)
                    cacheUpToDate = false
                    return true
                }

                else -> Unit
            }
        }
        return super.onKey(key, type)
    }

    private fun clear() {
        show(emptyList(), false)
        usage = emptyList()
        restrictions = emptyList()
        kept = null
    }

    override fun onClose() {
        super.onClose()
        clear()
    }
}
