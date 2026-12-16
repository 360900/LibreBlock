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
import org.libreblock.commands.arguments.CommandBoxSettings
import org.libreblock.commands.arguments.SuggestionListState
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.stack.print.PlayerPrintTarget
import org.libreblock.commands.util.CommandReader
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.entities.vehicle.CommandBlockMinecart
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec.Rect
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.protocol.packets.c2s.play.block.CommandBlockC2SP
import org.libreblock.protocol.packets.c2s.play.block.CommandBlockC2SP.CommandBlockTypes
import org.libreblock.protocol.packets.c2s.play.block.MinecartCommandBlockC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CommandSuggestionsC2SP
import org.libreblock.protocol.packets.s2c.play.chat.CommandSuggestionsS2CP

/** Shared command editor layout, command suggestions, submit and cancel (statements 25, 26 and 29). */
abstract class AbstractCommandScreen(guiRenderer: GUIRenderer, private val minecart: Boolean) : EditScreen(guiRenderer) {
    override val narratesOnResize get() = true
    private data class SuggestionItem(val start: Int, val end: Int, val text: String, val tooltip: ChatComponent? = null)

    protected val command = EditTextInput(
        guiRenderer, "", EditScreenSpec.COMMAND_LENGTH, PROPERTIES,
        onCursorMove = { if (!cycling) suggest(edit = false) },
        onChange = { if (!cycling) suggest() },
        narration = "advMode.command",
    )
    protected val previousOutput = EditTextInput(guiRenderer, "", EditScreenSpec.COMMAND_LENGTH, PROPERTIES, narration = "advMode.previousOutput").apply { editable = false }
    protected var trackOutput = true
    protected val buttons: MutableList<ButtonElement> = mutableListOf()
    private lateinit var commandBox: Widget
    private lateinit var outputBox: Widget
    private lateinit var track: ButtonElement
    private val list = SuggestionListState(CommandBoxSettings.COMMAND_BLOCK) { guiRenderer.context.environment.profiles.gui.chat.autoSuggestions }
    private var suggestions: List<SuggestionItem> = emptyList()
    private var current = 0
    private var offset = 0
    private var tabCycles = false
    private var cycling = false
    private var swallowEscape = false
    private var transactionId = 0

    override fun layout(width: Int, height: Int, resize: Boolean) {
        clearWidgets()
        buttons.clear()
        commandBox = add(command, EditScreenSpec.commandBox(width), bordered = true)
        outputBox = add(previousOutput, EditScreenSpec.previousOutputBox(width, minecart), focusable = false, bordered = true)
        track = toggle(EditScreenSpec.trackOutputButton(width, minecart)) { applyTrackOutput(!trackOutput) }
        extraButtons(width)
        buttons.add(0, track)
        buttons.add(0, button(translate("gui.done"), EditScreenSpec.commandDone(width, height)) { done() }.element as ButtonElement)
        button(translate("gui.cancel"), EditScreenSpec.commandCancel(width, height)) { close() }
        focus(commandBox)
        updateButtons()
        suggest(true)
    }

    protected fun toggle(rect: Rect, action: () -> Unit) = button("", rect) { action(); updateButtons() }.element as ButtonElement

    protected open fun extraButtons(width: Int) = Unit

    protected open fun updateButtons() {
        track.textElement.text = if (trackOutput) "O" else "X"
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

    /** The list appears on open and on edits while Command Suggestions is on (statement 26, command/arguments rule 31); a cursor move keeps it as it is. */
    private fun suggest(start: Boolean = false, edit: Boolean = true) {
        if (start) list.start() else if (edit) list.edit()
        val input = command.value
        val cursor = command._pointer.coerceIn(0, input.length)
        suggestions = emptyList()
        current = 0
        offset = 0
        tabCycles = false
        if (!list.shown || !EditScreenSpec.computesSuggestions(input, cursor)) {
            cacheUpToDate = false
            return
        }
        val root = session.commands
        if (root != null) {
            val reader = CommandReader(input.substring(0, cursor))
            reader.pointer = EditScreenSpec.suggestionStart(input)
            val local = runCatching { root.getSuggestions(reader, CommandStack(session, PlayerPrintTarget(session))).toList() }.getOrDefault(emptyList())
            if (local.isNotEmpty()) {
                suggestions = local.map { SuggestionItem(it.offset.coerceIn(0, cursor), cursor, it.text) }
            } else if (cursor > EditScreenSpec.suggestionStart(input) && ' ' in input.substring(EditScreenSpec.suggestionStart(input), cursor)) {
                val id = ++transactionId
                session.connection.send(CommandSuggestionsC2SP(id, input.substring(0, cursor)))
            }
        }
        cacheUpToDate = false
    }

    fun onServerSuggestions(id: Int, start: Int, length: Int, matches: Array<CommandSuggestionsS2CP.Match>) {
        if (id != transactionId || matches.isEmpty() || !list.shown) return
        val input = command.value
        val cursor = command._pointer.coerceIn(0, input.length)
        if (!EditScreenSpec.computesSuggestions(input, cursor)) return
        val s = start.coerceIn(0, input.length)
        val e = (s + length).coerceIn(s, input.length)
        suggestions = matches.map { SuggestionItem(s, e, it.match, it.tooltip) }
        current = 0
        offset = 0
        tabCycles = false
        cacheUpToDate = false
    }

    private fun applySuggestion(suggestion: SuggestionItem, keepOpen: Boolean) {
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
        }
        cacheUpToDate = false
    }

    private fun cycle(delta: Int) {
        current = Math.floorMod(current + delta, suggestions.size)
        offset = EditScreenSpec.suggestionOffset(current, offset, suggestions.size)
        cacheUpToDate = false
    }

    private fun suggestionListRect(): Rect? {
        if (suggestions.isEmpty()) return null
        val maxWidth = suggestions.maxOf { textWidth(it.text) }
        val input = command.value
        val x = EditScreenSpec.clampSuggestionX(width, EditScreenSpec.suggestionX(width, suggestions[0].start, input) { textWidth(it) }, maxWidth)
        return EditScreenSpec.suggestionList(x, maxWidth, suggestions.size)
    }

    override fun onMouse(position: Vec2f) {
        val rect = suggestionListRect() ?: return
        val x = position.x.toInt()
        val y = position.y.toInt()
        if (x < rect.x || x >= rect.x + rect.width || y < rect.y || y >= rect.y + rect.height) return
        val row = (y - rect.y) / EditScreenSpec.SUGGESTION_HEIGHT
        val index = offset + row
        if (index in suggestions.indices && index != current) {
            current = index
            cacheUpToDate = false
        }
    }

    override fun clickBefore(x: Int, y: Int, button: MouseButtons): Boolean {
        if (button != MouseButtons.LEFT) return false
        val rect = suggestionListRect() ?: return false
        if (x < rect.x || x >= rect.x + rect.width || y < rect.y || y >= rect.y + rect.height) return false
        val index = offset + (y - rect.y) / EditScreenSpec.SUGGESTION_HEIGHT
        if (index in suggestions.indices) {
            current = index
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
        if (focused !== commandBox || !EditScreenSpec.suggestionsConsume(suggestions.isNotEmpty(), key)) return false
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
        val list = suggestionListRect() ?: return
        fill(list.x, list.y, list.width, list.height, EditScreenSpec.SUGGESTION_FILL, consumer, options, offset)
        for (row in 0 until minOf(suggestions.size - this.offset, EditScreenSpec.SUGGESTION_ROWS)) {
            val index = this.offset + row
            val name: ChatComponent = TextComponent(suggestions[index].text).color(if (index == current) ChatColors.YELLOW else ChatColors.GRAY)
            drawText(name, list.x + 1, list.y + 2 + row * EditScreenSpec.SUGGESTION_HEIGHT, -1, consumer, options, offset, shadow = true)
        }
    }

    companion object {
        val PROPERTIES = TextRenderProperties(allowNewLine = false, charSpacing = COMPACT_SPACING)
    }
}

/** Command block editor (statement 27). */
class CommandBlockScreen(guiRenderer: GUIRenderer, val entity: CommandBlockEntity, private val editor: CommandBlockEditor) : AbstractCommandScreen(guiRenderer, false) {
    private var mode = CommandBlockTypes.REDSTONE
    private var conditional = false
    private var automatic = false
    private var enabled = false
    private lateinit var modeButton: ButtonElement
    private lateinit var conditionalButton: ButtonElement
    private lateinit var automaticButton: ButtonElement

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
        modeButton = toggle(EditScreenSpec.commandModeButton(width)) { mode = CommandBlockTypes.VALUES[(mode.ordinal + 1) % CommandBlockTypes.VALUES.size] }
        conditionalButton = toggle(EditScreenSpec.conditionalButton(width)) { conditional = !conditional }
        automaticButton = toggle(EditScreenSpec.automaticButton(width)) { automatic = !automatic }
        buttons += listOf(modeButton, conditionalButton, automaticButton)
    }

    override fun updateButtons() {
        super.updateButtons()
        if (!::automaticButton.isInitialized) return
        modeButton.textElement.text = translate(MODES[mode.ordinal])
        conditionalButton.textElement.text = translate(if (conditional) "advMode.mode.conditional" else "advMode.mode.unconditional")
        automaticButton.textElement.text = translate(if (automatic) "advMode.mode.autoexec.bat" else "advMode.mode.redstoneTriggered")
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
