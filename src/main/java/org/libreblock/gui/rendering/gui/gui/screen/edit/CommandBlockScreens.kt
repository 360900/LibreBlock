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

package org.libreblock.gui.rendering.gui.gui.screen.edit

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.commands.arguments.CommandBoxController
import org.libreblock.commands.arguments.CommandBoxSettings
import org.libreblock.commands.arguments.CommandInputStyler
import org.libreblock.commands.arguments.SuggestionItem
import org.libreblock.commands.arguments.SuggestionListState
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.entities.vehicle.CommandBlockMinecart
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec.Rect
import org.libreblock.gui.rendering.gui.gui.screen.spec.ChatSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.EditBoxModel
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.protocol.packets.c2s.play.block.CommandBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.CommandBlockC2SP.CommandBlockTypes
import org.libreblock.protocol.packets.c2s.play.block.MinecartCommandBlockC2SP

/** Shared command editor layout, command suggestions, submit and cancel (statements 25, 26 and 29). */
abstract class AbstractCommandScreen(guiRenderer: GUIRenderer, private val minecart: Boolean) : EditScreen(guiRenderer) {
    override val narratesOnResize get() = true

    protected val command = object : EditTextInput(
        guiRenderer, "", EditScreenSpec.COMMAND_LENGTH, PROPERTIES,
        onCursorMove = { if (!cycling) suggest(edit = false) },
        onChange = { if (!cycling) suggest() },
        narration = "advMode.command",
        scrolls = true,
    ) {
        /** Colours with the parse the suggestions are made from; a text no update has seen yet, as one put in by Tab cycling, is parsed now. */
        override fun formatText(value: String): ChatComponent {
            if (value.isEmpty()) return super.formatText(value)
            return CommandInputStyler.toComponent(value, controller.parse(value))
        }

        /** The preview follows the cursor in the scrolled view. */
        override fun renderSuggestion(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val preview = preview()?.takeIf { appendMode } ?: return
            HudCanvas(guiRenderer, offset, consumer, options).text(TextComponent(preview), cursorOffset.x - 1, cursorOffset.y, ChatSpec.PREVIEW)
        }
    }
    protected val previousOutput = EditTextInput(guiRenderer, "", EditScreenSpec.COMMAND_LENGTH, PROPERTIES.copy(fallbackColor = argb(EditBoxModel.UNEDITABLE_COLOR)), narration = "advMode.previousOutput").apply { editable = false }
    protected var trackOutput = true
    protected val buttons: MutableList<ButtonElement> = mutableListOf()
    private lateinit var outputBox: Widget
    private lateinit var track: EditCycleButton<Boolean>
    private val list = SuggestionListState(CommandBoxSettings.COMMAND_BLOCK) { guiRenderer.context.environment.profiles.gui.chat.autoSuggestions }
    private var suggestions: List<SuggestionItem> = emptyList()
    private var usage: List<ChatComponent> = emptyList()
    private var usageStart = 0

    /** Text and cursor of the last controller update: an edit reports both a change and a cursor move, which must ask the server once. */
    private var updated: Pair<String, Int>? = null
    private var tooltip: Pair<SuggestionItem, TextPopper>? = null
    private var current = 0
    private var offset = 0
    private var tabCycles = false
    private var cycling = false
    private var swallowEscape = false
    private var spoken = -1

    override fun narratables(): List<NarratableEntry> = super.narratables().map { entry ->
        if (entry.element !== command) return@map entry
        NarratableEntry(entry.element, entry.focused, entry.hovered, entry.rank) { output ->
            val suggestion = suggestionNarration()
            if (suggestion == null) return@NarratableEntry entry.narrate(output)
            entry.narrate(object : NarrationOutput by output {
                override fun add(type: NarrationElements, vararg text: String) {
                    if (type == NarrationElements.TITLE && text.size == 1) output.add(type, "${text[0]}\n$suggestion") else output.add(type, *text)
                }
            })
        }
    }

    private val controller: CommandBoxController by lazy {
        CommandBoxController(CommandBoxSettings.COMMAND_BLOCK, { session.commandDispatcher }, { session.createCommandContext() }, session.serverSuggestions, session.languageOrNull).apply {
            replyExecutor = { reply -> guiRenderer.context.queue += reply }
            editorState = { command.value to command._pointer.coerceIn(0, command.value.length) }
            onAsyncUpdate = { usage(); if (list.shown) show(suggestions); cacheUpToDate = false }
        }
    }

    override fun layout(width: Int, height: Int, resize: Boolean) {
        clearWidgets()
        buttons.clear()
        val commandRect = EditScreenSpec.commandBox(width)
        val commandBox = add(command, commandRect, bordered = true)
        command.prefMaxSize = Vec2f(commandRect.width - 8, commandRect.height)
        outputBox = add(previousOutput, EditScreenSpec.previousOutputBox(width, minecart), focusable = false, bordered = true)
        track = toggle(EditScreenSpec.trackOutputButton(width, minecart), "advMode.trackOutput", BOOLEANS, trackOutput, { TextComponent(if (it) "O" else "X") }) { applyTrackOutput(it) }
        extraButtons(width)
        buttons.add(0, track)
        buttons.add(0, button(translate("gui.done"), EditScreenSpec.commandDone(width, height)) { done() }.element as ButtonElement)
        button(translate("gui.cancel"), EditScreenSpec.commandCancel(width, height)) { close() }
        focus(commandBox)
        updateButtons()
        suggest(true)
    }

    protected fun <T> toggle(rect: Rect, name: String, values: List<T>, initial: T, display: (T) -> ChatComponent, set: (T) -> Unit) = cycle(rect, name, values, initial, display = display) { set(it); updateButtons() }.second

    protected open fun extraButtons(width: Int) = Unit

    protected open fun updateButtons() {
        track.select(trackOutput)
        outputBox.visible = previousOutput.value.isNotEmpty()
        cacheUpToDate = false
    }

    protected fun applyTrackOutput(value: Boolean) {
        trackOutput = value
        writeTrackOutput(value)
        previousOutput.value = outputText(value)
        updateButtons()
    }

    protected abstract fun writeTrackOutput(value: Boolean)
    protected abstract fun outputText(trackOutput: Boolean): String
    protected abstract fun send()

    fun done() {
        send()
        close()
    }

    fun suggestionNarration(): String? {
        if (suggestions.isEmpty()) return null
        val item = suggestions[current]
        val tooltip = item.tooltip
        return if (tooltip != null) {
            translate("narration.suggestion.tooltip", current + 1, suggestions.size, item.text, tooltip.plain).plain
        } else {
            translate("narration.suggestion", current + 1, suggestions.size, item.text).plain
        }
    }

    fun usageNarration(): String? {
        if (suggestions.isEmpty()) return null
        return translate(if (tabCycles) "narration.suggestion.usage.cycle.hidable" else "narration.suggestion.usage.fill.hidable").plain
    }

    override fun narrationUsage(output: NarrationOutput): String? = usageNarration()

    private fun speakSuggestion() {
        if (suggestions.isEmpty() || current == spoken) return
        val item = suggestions[current]
        spoken = current
        val narrator = context.narrator
        narrator.say(NarratorChannels.SYSTEM_NOW, WidgetNarration.suggestion(narrator.translator, current, suggestions.size, item.text, item.tooltip?.plain))
    }

    /** The list appears on open and on edits while Command Suggestions is on (statement 26, command/arguments rule 31); a cursor move keeps it as it is. */
    private fun suggest(start: Boolean = false, edit: Boolean = true) {
        if (start) list.start() else if (edit) list.edit()
        val input = command.value
        val cursor = command._pointer.coerceIn(0, input.length)
        if (updated?.first != input || updated?.second != cursor) {
            updated = Pair(input, cursor)
            controller.update(input, cursor)
            usage()
        }
        show(if (list.shown) controller.suggestions else emptyList())
    }

    private fun usage() {
        usage = controller.usageLines
        usageStart = controller.usageStart
    }

    private fun preview(): String? {
        val item = suggestions.getOrNull(current) ?: return null
        val text = command.value
        if (command._pointer != text.length || item.start > text.length) return null
        return ChatSpec.preview(item.text, text.substring(item.start))
    }

    private fun show(items: List<SuggestionItem>) {
        suggestions = items
        current = 0
        offset = 0
        tabCycles = false
        spoken = -1
        hideTooltip()
        cacheUpToDate = false
    }

    private fun applySuggestion(suggestion: SuggestionItem, keepOpen: Boolean) {
        speakSuggestion()
        val input = command.value
        val start = suggestion.start.coerceIn(0, input.length)
        val end = suggestion.end.coerceIn(start, input.length)
        val updated = input.substring(0, start) + suggestion.text + input.substring(end)
        cycling = keepOpen
        try {
            command.replace(updated, start + suggestion.text.length)
        } finally {
            cycling = false
        }
        if (keepOpen) {
            val newEnd = start + suggestion.text.length
            suggestions = suggestions.map { it.copy(end = newEnd) }
            tabCycles = true
        } else {
            suggestions = emptyList()
            tabCycles = false
            spoken = -1
        }
        cacheUpToDate = false
    }

    private fun cycle(delta: Int) {
        current = Math.floorMod(current + delta, suggestions.size)
        offset = EditScreenSpec.suggestionOffset(current, offset, suggestions.size)
        speakSuggestion()
        cacheUpToDate = false
    }

    private fun suggestionListRect(): Rect? {
        if (suggestions.isEmpty()) return null
        val maxWidth = suggestions.maxOf { textWidth(it.text) }
        val input = command.value
        val x = EditScreenSpec.clampSuggestionX(width, EditScreenSpec.suggestionX(width, suggestions[0].start, input) { textWidth(it) }, maxWidth)
        return EditScreenSpec.suggestionList(x, maxWidth, suggestions.size)
    }

    override fun onMouse(position: Vec2f, absolute: Vec2f) {
        val rect = suggestionListRect()
        val x = position.x.toInt()
        val y = position.y.toInt()
        if (rect == null || x < rect.x || x >= rect.x + rect.width || y < rect.y || y >= rect.y + rect.height) {
            guiRenderer.requestCursor(this, null)
            return hideTooltip()
        }
        guiRenderer.requestCursor(this, CursorShapes.HAND)
        val row = (y - rect.y) / EditScreenSpec.SUGGESTION_HEIGHT
        val index = offset + row
        if (index in suggestions.indices && index != current) {
            current = index
            speakSuggestion()
            cacheUpToDate = false
        }
        val item = suggestions.getOrNull(current)
        val text = item?.tooltip ?: return hideTooltip()
        val shown = tooltip
        if (shown != null && shown.first === item) {
            shown.second.position = absolute
            return
        }
        hideTooltip()
        tooltip = Pair(item, TextPopper(guiRenderer, absolute, text).apply { show() })
    }

    private fun hideTooltip() {
        tooltip?.second?.hide()
        tooltip = null
    }

    override fun onMouseLeave(): Boolean {
        guiRenderer.requestCursor(this, null)
        hideTooltip()
        return super.onMouseLeave()
    }

    override fun onClose() {
        guiRenderer.requestCursor(this, null)
        hideTooltip()
        super.onClose()
    }

    override fun clickBefore(x: Int, y: Int, button: MouseButtons): Boolean {
        if (button != MouseButtons.LEFT) return false
        val rect = suggestionListRect() ?: return false
        if (x < rect.x || x >= rect.x + rect.width || y < rect.y || y >= rect.y + rect.height) return false
        val index = offset + (y - rect.y) / EditScreenSpec.SUGGESTION_HEIGHT
        if (index in suggestions.indices) {
            current = index
            speakSuggestion()
            applySuggestion(suggestions[index], keepOpen = false)
            return true
        }
        return false
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val rect = suggestionListRect()
        if (rect != null) {
            val x = position.x.toInt()
            val y = position.y.toInt()
            if (x >= rect.x && x < rect.x + rect.width && y >= rect.y && y < rect.y + rect.height) {
                offset = EditScreenSpec.clamp(offset - scrollOffset.y.toInt(), 0, maxOf(suggestions.size - EditScreenSpec.SUGGESTION_ROWS, 0))
                cacheUpToDate = false
                return true
            }
        }
        return super.onScroll(position, scrollOffset)
    }

    override fun keyBefore(key: KeyCodes): Boolean {
        if (!EditScreenSpec.suggestionsConsume(suggestions.isNotEmpty(), key)) return false
        when (key) {
            KeyCodes.KEY_UP -> cycle(-1)
            KeyCodes.KEY_DOWN -> cycle(1)
            KeyCodes.KEY_TAB -> {
                val shift = guiRenderer.isKeyDown(ModifierKeys.SHIFT)
                if (tabCycles) cycle(if (shift) -1 else 1) else if (shift) cycle(-1)
                applySuggestion(suggestions[current], keepOpen = true)
            }

            KeyCodes.KEY_ESCAPE -> {
                list.hide()
                suggestions = emptyList()
                tabCycles = false
                spoken = -1
                swallowEscape = true
                canPop = false
                cacheUpToDate = false
            }

            else -> return false
        }
        return true
    }

    override fun onKeyRelease(key: KeyCodes) {
        if (key == KeyCodes.KEY_ESCAPE && swallowEscape) {
            swallowEscape = false
            guiRenderer.context.queue += { canPop = true }
        }
    }

    override fun keyAfter(key: KeyCodes): Boolean {
        if (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_KP_ENTER) return false
        done()
        return true
    }

    override fun drawForeground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        drawCentered(translate("advMode.setCommand"), width / 2, 20, EditScreenSpec.TITLE_COLOR, consumer, options, offset)
        drawText(translate("advMode.command"), width / 2 - 149, 40, EditScreenSpec.LABEL_COLOR, consumer, options, offset, shadow = true)
        if (outputBox.visible) drawText(translate("advMode.previousOutput"), width / 2 - 149, outputBox.rect.y - 10, EditScreenSpec.LABEL_COLOR, consumer, options, offset, shadow = true)
        drawSuggestions(offset, consumer, options)
    }

    private fun drawSuggestions(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val list = suggestionListRect() ?: return drawUsage(offset, consumer, options)
        val above = this.offset > 0
        val below = this.offset + EditScreenSpec.SUGGESTION_ROWS < suggestions.size
        if (above || below) {
            fill(list.x, list.y - 1, list.width, 1, EditScreenSpec.SUGGESTION_FILL, consumer, options, offset)
            fill(list.x, list.y + list.height, list.width, 1, EditScreenSpec.SUGGESTION_FILL, consumer, options, offset)
            if (above) for (x in ChatSpec.stripDots(list.x, list.width)) fill(x, list.y - 1, 1, 1, -1, consumer, options, offset)
            if (below) for (x in ChatSpec.stripDots(list.x, list.width)) fill(x, list.y + list.height, 1, 1, -1, consumer, options, offset)
        }
        fill(list.x, list.y, list.width, list.height, EditScreenSpec.SUGGESTION_FILL, consumer, options, offset)
        for (row in 0 until minOf(suggestions.size - this.offset, EditScreenSpec.SUGGESTION_ROWS)) {
            val index = this.offset + row
            drawText(suggestions[index].text, list.x + 1, list.y + 2 + row * EditScreenSpec.SUGGESTION_HEIGHT, if (index == current) ChatSpec.SELECTED else ChatSpec.OTHER, consumer, options, offset, shadow = true)
        }
    }

    private fun drawUsage(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (usage.isEmpty()) return
        val widest = usage.maxOf { textWidth(it) }
        val x = EditScreenSpec.clampSuggestionX(width, EditScreenSpec.suggestionX(width, usageStart, command.value) { textWidth(it) }, widest)
        for ((index, line) in usage.withIndex()) {
            val y = EditScreenSpec.usageLineY(index)
            fill(x - 1, y, widest + 2, EditScreenSpec.SUGGESTION_HEIGHT, EditScreenSpec.SUGGESTION_FILL, consumer, options, offset)
            drawText(line, x, y + 2, ChatSpec.ERROR, consumer, options, offset, shadow = true)
        }
    }

    companion object {
        val PROPERTIES = TextRenderProperties(allowNewLine = false, charSpacing = COMPACT_SPACING, fallbackColor = argb(EditBoxModel.EDITABLE_COLOR))
    }
}

/** Command block editor (statement 27). */
class CommandBlockScreen(guiRenderer: GUIRenderer, val entity: CommandBlockEntity, private val editor: CommandBlockEditor) : AbstractCommandScreen(guiRenderer, false) {
    private var mode = CommandBlockTypes.REDSTONE
    private var conditional = false
    private var automatic = false
    private var enabled = false
    private lateinit var modeButton: EditCycleButton<CommandBlockTypes>
    private lateinit var conditionalButton: EditCycleButton<Boolean>
    private lateinit var automaticButton: EditCycleButton<Boolean>

    init {
        trackOutput = editor.trackOutput
        previousOutput.value = editor.previousOutput
    }

    override fun layout(width: Int, height: Int, resize: Boolean) {
        val text = command.value
        super.layout(width, height, resize)
        if (resize) {
            command.replace(text)
            enabled = true
        }
        updateButtons()
    }

    override fun extraButtons(width: Int) {
        modeButton = toggle(EditScreenSpec.commandModeButton(width), "advMode.mode", CommandBlockTypes.VALUES.toList(), mode, { translate(MODES[it.ordinal]) }) { mode = it }
        conditionalButton = toggle(EditScreenSpec.conditionalButton(width), "advMode.type", BOOLEANS, conditional, { translate(if (it) "advMode.mode.conditional" else "advMode.mode.unconditional") }) { conditional = it }
        automaticButton = toggle(EditScreenSpec.automaticButton(width), "advMode.triggering", BOOLEANS, automatic, { translate(if (it) "advMode.mode.autoexec.bat" else "advMode.mode.redstoneTriggered") }) { automatic = it }
        buttons += listOf(modeButton, conditionalButton, automaticButton)
    }

    override fun updateButtons() {
        super.updateButtons()
        if (!::automaticButton.isInitialized) return
        modeButton.select(mode)
        conditionalButton.select(conditional)
        automaticButton.select(automatic)
        for (button in buttons) button.disabled = !enabled
    }

    private fun refresh() {
        command.replace(editor.command)
        trackOutput = editor.trackOutput
        previousOutput.value = editor.previousOutput
        mode = when (editor.mode) {
            CommandBlockEntity.Mode.CHAIN -> CommandBlockTypes.SEQUENCE
            CommandBlockEntity.Mode.REPEAT -> CommandBlockTypes.AUTO
            CommandBlockEntity.Mode.IMPULSE -> CommandBlockTypes.REDSTONE
        }
        conditional = editor.conditional
        automatic = editor.automatic
        enabled = true
        updateButtons()
    }

    override fun writeTrackOutput(value: Boolean) {
        entity.trackOutput = value
    }

    override fun outputText(trackOutput: Boolean) = if (trackOutput) entity.lastOutput?.message ?: "" else "-"

    override fun send() {
        session.connection.send(CommandBlockC2SP(entity.position, command.value, mode, trackOutput, conditional, automatic))
        editor.command = command.value
        editor.trackOutput = trackOutput
        editor.done()
    }

    override fun tick() {
        if (editor.consumeRefresh()) refresh()
        if (session.world.getBlockEntityOrNull(entity.position) !== entity) close()
        super.tick()
    }

    override fun onClose() {
        super.onClose()
        editor.close()
    }

    private companion object {
        val MODES = arrayOf("advMode.mode.sequence", "advMode.mode.auto", "advMode.mode.redstone")
    }
}

/** Command block minecart editor (statement 28). */
class CommandMinecartScreen(guiRenderer: GUIRenderer, val minecart: CommandBlockMinecart) : AbstractCommandScreen(guiRenderer, true) {

    init {
        command.value = minecart.command
        trackOutput = minecart.trackOutput
        previousOutput.value = outputText(trackOutput)
    }

    override fun layout(width: Int, height: Int, resize: Boolean) {
        val text = command.value
        super.layout(width, height, resize)
        command.replace(text)
    }

    override fun writeTrackOutput(value: Boolean) {
        minecart.trackOutput = value
    }

    override fun outputText(trackOutput: Boolean) = if (trackOutput) minecart.lastOutput.message else "-"

    override fun send() {
        val id = session.world.entities.getId(minecart) ?: return
        session.connection.send(MinecartCommandBlockC2SP(id, command.value, trackOutput))
        if (!trackOutput) minecart.clearLastOutput()
    }

    override fun tick() {
        if (session.world.entities.getId(minecart) == null) close()
        super.tick()
    }
}
