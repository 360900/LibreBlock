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

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.InputKey
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.KeyNames
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationSelector
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenRelayout
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import org.libreblock.gui.rendering.input.key.GlobalHotkeyGuard
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.input.controls.KeyBindTable
import org.libreblock.util.MonotonicClock

/**
 * The key binds screen (spec ui/screens statement 44, ui/controls statements 75 to 78): every binding grouped by category with a change and a reset button,
 * conflict marks, the waiting-for-key state, Reset Keys and Done. Keep class; a binding waiting for a key stays waiting across a resize (spec ui/gaps A4, A5).
 */
class KeyBindsScreen(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer), EscapeHandler {
    private val profile = guiRenderer.context.environment.profiles.controls
    private val options get() = GameOptionsManager.options
    val rows: List<Row> = KeyBindTable.sorted { tr(it).message }.groupBy { it.category }.flatMap { (category, entries) -> listOf<Row>(Row.Category(category)) + entries.map { Row.Key(it, KeyButton(), ResetButton()) } }
    private val keys = rows.filterIsInstance<Row.Key>()
    private val resetAll = button(tr("controls.resetAll")) { for (row in keys) set(row.entry.id, row.entry.default) }
    val done = button(tr("gui.done")) { guiRenderer.gui.pop() }
    private var scroll = 0.0
    private var lastCapture = 0L
    private var keymap = context.window.keymap

    /** The binding waiting for a key, if any. */
    var selected: Row.Key? = null
        private set(value) {
            field = value
            refresh()
        }

    override val keepsState get() = true
    override val narrationTitle get() = tr("controls.keybinds.title").plain

    sealed interface Row {
        class Category(val category: KeyBindTable.Category) : Row { lateinit var element: Element }
        class Key(val entry: KeyBindTable.Entry, val change: ButtonElement, val reset: ButtonElement) : Row
    }

    private val rowSelector = NarrationSelector<Element>()

    init {
        for (row in rows) when (row) {
            is Row.Category -> row.element = add(OptionsListScreen.HeaderElement(guiRenderer, TextComponent(tr(row.category.translationKey).message).bold().underline()))
            is Row.Key -> {
                add(row.change)
                add(row.reset)
                val action = { output: NarrationOutput -> output.tr(row.entry.id) }
                row.change.narrationTitle = { RowNarration.keyBind(it, action(it), row.change.textElement.chatComponent.plain.takeUnless { InputKey.parse(key(row.entry.id)) == InputKey.UNKNOWN }, false, false) }
                row.change.tooltipNarration = { tooltip(row)?.plain }
                row.reset.narrationTitle = { it.tr("narrator.controls.reset", action(it)) }
            }
        }
        refresh()
    }

    /** The key list is one widget-row list candidate; category rows are focusable text widgets. */
    override fun narratables(): List<NarratableEntry> {
        val pointer = guiRenderer.currentMousePosition
        val rects = rows.indices.map { intArrayOf(OptionsSpec.keyRowLeft(width), rowTop(it), OptionsSpec.KEY_ROW_WIDTH, OptionsSpec.KEY_ROW_HEIGHT) }
        val hovered = WidgetNarration.hoveredRow(intArrayOf(0, listTop(), width, listBottom(height) - listTop()), rects, pointer.x.toDouble(), pointer.y.toDouble(), true, !guiRenderer.widgetInput.inputType.isKeyboard)
        val list = widgetRowList(rows, rows.map { if (it is Row.Key) listOf(it.change, it.reset) else listOf((it as Row.Category).element) }, hovered, rowSelector)
        val listed = rows.flatMap { row -> when (row) { is Row.Category -> listOf(row.element); is Row.Key -> listOf(row.change, row.reset) } }.toSet()
        return listOf(list) + super.narratables().filter { entry -> entry.element !in listed }
    }

    private inner class KeyButton : ButtonElement(guiRenderer, "", onSubmit = {}) {
        private var popper: TextPopper? = null
        private var entered: Pair<Vec2f, Vec2f>? = null
        var tooltip: ChatComponent? = null
            set(value) {
                if (field?.message == value?.message) return
                field = value
                hide()
                show()
            }

        init {
            size = Vec2f(OptionsSpec.KEY_BUTTON, ScreenSpec.BUTTON_HEIGHT)
            onSubmit = { selected = keys.find { it.change === this } }
        }

        /** Shown while hovered or keyboard-focused, also when the tooltip appears later (ui/widgets statement 94). */
        private fun show() {
            val tooltip = tooltip ?: return
            val (position, absolute) = entered ?: return
            if (popper == null) popper = TextPopper(guiRenderer, absolute, tooltip, widget = Popper.widget(this, position, absolute)).apply { show() }
        }

        private fun hide() {
            popper?.let { guiRenderer.popper -= it }
            popper = null
        }

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            entered = Pair(position, absolute)
            show()
            return super.onMouseEnter(position, absolute)
        }

        override fun onMouseLeave(): Boolean {
            entered = null
            hide()
            return super.onMouseLeave()
        }
    }

    private inner class ResetButton : ButtonElement(guiRenderer, tr("controls.reset"), onSubmit = {}) {
        init {
            size = Vec2f(OptionsSpec.RESET_BUTTON, ScreenSpec.BUTTON_HEIGHT)
            onSubmit = { keys.find { it.reset === this }?.let { set(it.entry.id, it.entry.default) } }
        }
    }

    /** The saved name of the key a binding is on: its live binding when it has one, else its options file line. */
    fun key(id: String): String {
        OptionKeys.BINDINGS[id]?.let { name -> profile.bindings[name]?.let { return OptionKeys.name(it) } }
        return options.keys[id]?.value ?: KeyBindTable.ENTRIES.first { it.id == id }.default
    }

    /** Binds [id] to the saved key [key]: its options file line and, when it has one, its live binding follow (ui/controls statement 78). */
    fun set(id: String, key: String) {
        options.setBinding(id, key)
        val name = OptionKeys.BINDINGS[id]
        val binding = name?.let { profile.bindings[it] }
        if (name != null && binding != null) {
            val next = KeyBinding(binding)
            if (OptionKeys.rebind(next, key)) {
                profile.bindings[name] = next
                profile.storage?.invalidate()
            }
        }
        refresh()
    }

    private fun capture(key: String, keyboard: Boolean = true) {
        val row = selected ?: return
        if (keyboard) {
            lastCapture = MonotonicClock.millis
            context.input.lastKeybindSelectionMs = lastCapture
        }
        set(row.entry.id, key)
        selected = null
    }

    private fun refresh() {
        val keys = this.keys.associate { it.entry.id to key(it.entry.id) }
        val conflicts = KeyBindTable.conflicts(keys)
        for (row in this.keys) {
            val id = row.entry.id
            val others = conflicts[id]
            val waiting = row === selected
            val name = TextComponent(KeyDisplayNames.of(context, InputKey.parse(keys[id]!!)), color = ChatColors.WHITE).let { if (waiting) it.underline() else it }
            var label: ChatComponent = if (others == null) name else BaseComponent(yellow("[ "), name, yellow(" ]"))
            if (waiting) label = BaseComponent(yellow("> "), label, yellow(" <"))
            row.change.textElement.text = label
            (row.change as KeyButton).tooltip = others?.let { tr("controls.keybinds.duplicateKeybinds", it.joinToString(", ") { other -> tr(other).message }) }
            row.reset.disabled = keys[id] == row.entry.default
        }
        resetAll.disabled = this.keys.all { keys[it.entry.id] == it.entry.default }
        cacheUpToDate = false
    }

    /** The conflict tooltip of a row, null when it is not marked (statement 77). */
    fun tooltip(row: Row.Key) = (row.change as KeyButton).tooltip

    private fun yellow(text: String) = TextComponent(text, color = ChatColors.YELLOW)

    /** A global key (statement 56) pressed while waiting is handled globally and not captured, except while F3 is held or within 20 ms of a keyboard capture. */
    private fun global(code: KeyCodes, mouse: Boolean): Boolean {
        val name = InputKey.of(code).name
        if (DefaultKeyBindings.GLOBAL.none { key(it) == name }) return false
        if (context.input.isDebugModifierDown()) return false
        return mouse || MonotonicClock.millis - lastCapture >= GlobalHotkeyGuard.KEYBIND_GRACE_MS
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (selected == null) return super.onKey(key, type)
        if (type == KeyChangeTypes.RELEASE || key == KeyCodes.KEY_ESCAPE) return true
        val input = InputKey.of(key)
        if (input.isUnbound || global(key, false)) return true
        capture(input.name)
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (selected == null || action != MouseActions.PRESS) return super.onMouseAction(position, button, action, count)
        val code = MOUSE_KEYS[button] ?: return true
        if (!global(code, true)) capture(InputKey.of(code).name, keyboard = false)
        return true
    }

    /** Escape unbinds the waiting binding (statement 76), else closes the screen. */
    override fun onEscape() {
        if (selected != null) return capture(KeyNames.UNKNOWN)
        guiRenderer.gui.pop()
    }

    override fun onHide() {
        super.onHide()
        GameOptionsManager.save()
    }

    override fun onClose() {
        super.onClose()
        GameOptionsManager.save()
    }

    /** A keyboard layout change refreshes the displayed key names (ui/controls statement 78). */
    override fun tick() {
        super.tick()
        val keymap = context.window.keymap
        if (keymap == this.keymap) return
        this.keymap = keymap
        refresh()
    }

    private fun listTop() = ScreenSpec.HEADER
    private fun listBottom(height: Int) = height - ScreenSpec.FOOTER
    private fun heights() = List(rows.size) { OptionsSpec.KEY_ROW_HEIGHT }
    private fun maxScroll() = ScreenRelayout.maxScroll(rows.size * OptionsSpec.KEY_ROW_HEIGHT, listBottom(height) - listTop())
    private fun rowTop(index: Int) = listTop() + ScreenRelayout.FIRST_OFFSET - scroll.toInt() + index * OptionsSpec.KEY_ROW_HEIGHT

    override fun layout(width: Int, height: Int) {
        val top = listTop()
        val bottom = listBottom(height)
        val clip = Rect(0, top, width, bottom - top)
        for ((index, row) in rows.withIndex()) {
            val y = rowTop(index)
            val visible = OptionsSpec.entryDrawn(y, ScreenSpec.BUTTON_HEIGHT, top, bottom)
            when (row) {
                is Row.Category -> {
                    val textTop = y + OptionsSpec.KEY_ROW_HEIGHT - 2 - ScreenSpec.FONT_HEIGHT
                    move(row.element, ScreenSpec.centeredLeft(width / 2, row.element.size.x.toInt()), textTop - OptionsListScreen.HeaderElement.PADDING, visible, clip)
                }
                is Row.Key -> {
                    move(row.change, OptionsSpec.keyButtonX(width), y, visible, clip)
                    move(row.reset, OptionsSpec.resetButtonX(width), y, visible, clip)
                }
            }
        }
        val footer = ScreenSpec.HeaderFooter(width, height).footerY(ScreenSpec.BUTTON_HEIGHT)
        move(resetAll, width / 2 - ScreenSpec.BUTTON_WIDTH - FOOTER_GAP / 2, footer)
        move(done, width / 2 + FOOTER_GAP / 2, footer)
    }

    override fun drawBackground(canvas: HudCanvas) {
        super.drawBackground(canvas)
        val inWorld = context.session != null
        val listHeight = listBottom(height) - listTop()
        ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.LIST_IN_WORLD else LanguageSettingsMenu.LIST, 0, listTop(), width, listHeight, ScreenSpec.MENU_TILE, 0, -(scroll.toInt() % ScreenSpec.MENU_TILE))
    }

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr("controls.keybinds.title")
        canvas.text(title, ScreenSpec.alignX(width, canvas.width(title)), ScreenSpec.HeaderFooter(width, height).headerY(ScreenSpec.FONT_HEIGHT))
        val top = listTop()
        val bottom = listBottom(height)
        val list = ScreenCanvas(guiRenderer, canvas.offset, canvas.consumer, canvas.options).clip(0, top, width, bottom - top)
        for ((index, row) in rows.withIndex()) {
            if (row !is Row.Key) continue
            val y = rowTop(index)
            if (!OptionsSpec.entryDrawn(y, ScreenSpec.BUTTON_HEIGHT, top, bottom)) continue
            list.text(tr(row.entry.id), OptionsSpec.keyNameX(width), OptionsSpec.keyNameY(y))
            if ((row.change as KeyButton).tooltip != null) list.fill(OptionsSpec.keyConflictStripeX(width), y + 1, OptionsSpec.keyConflictStripeX(width) + 3, y + OptionsSpec.KEY_ROW_HEIGHT - 2, CONFLICT)
        }
        val inWorld = context.session != null
        ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.HEADER_IN_WORLD else ScreenSprites.HEADER_SEPARATOR, 0, top - 2, width, 2, ScreenSpec.MENU_TILE)
        ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.FOOTER_IN_WORLD else ScreenSprites.FOOTER_SEPARATOR, 0, bottom, width, 2, ScreenSpec.MENU_TILE)
        listBar.draw(canvas)
    }

    override val listBar = ListScrollBar(guiRenderer, ::area, ::scrollTo)
    private fun area() = ScrollArea(0, listTop(), width, listBottom(height) - listTop(), rows.size * OptionsSpec.KEY_ROW_HEIGHT + ScreenRelayout.PADDING, barX = OptionsSpec.keyRowLeft(width) + OptionsSpec.KEY_ROW_WIDTH + 8).also { it.amount = scroll }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (position.y < listTop() || position.y >= listBottom(height)) return super.onScroll(position, scrollOffset)
        scrollTo(scroll - scrollOffset.y * (OptionsSpec.KEY_ROW_HEIGHT / 2))
        return true
    }

    private fun scrollTo(value: Double) {
        scroll = value.coerceIn(0.0, maxScroll().toDouble())
        forceSilentApply()
        refreshHover()
    }

    private fun rowOf(element: Element?) = element?.let { focused -> rows.indexOfFirst { row -> when (row) { is Row.Category -> row.element === focused; is Row.Key -> row.change === focused || row.reset === focused } }.takeIf { it >= 0 } }

    override val focusRows get() = rows.map { if (it is Row.Key) listOf(it.change, it.reset) else listOf((it as Row.Category).element) }

    /** List rows, scrolled out or not, come before the footer. */
    override fun focusOrder(): List<Placed> {
        val listed = rows.flatMap { row -> when (row) { is Row.Category -> listOf(row.element); is Row.Key -> listOf(row.change, row.reset) } }.toSet()
        return placed.filter { it.element in listed } + placed.filter { it.element === resetAll || it.element === done }
    }

    override fun onNavigated(element: Element) {
        val index = rowOf(element) ?: return
        scroll = ScreenRelayout.scrollIntoView(scroll, listTop(), listBottom(height), index * OptionsSpec.KEY_ROW_HEIGHT, OptionsSpec.KEY_ROW_HEIGHT, maxScroll())
        forceSilentApply()
    }

    /** The list resize step (spec ui/gaps A5); the waiting binding stays selected. */
    override fun relayoutKeep() {
        super.relayoutKeep()
        scroll = ScreenRelayout.resize(scroll, listTop(), listBottom(height) - listTop(), heights(), rowOf(focusedElement))
        forceSilentApply()
    }

    companion object {
        private const val FOOTER_GAP = 8
        private const val CONFLICT = 0xFFFFFF00.toInt()
        private val MOUSE_KEYS = mapOf(
            MouseButtons.LEFT to KeyCodes.MOUSE_BUTTON_LEFT,
            MouseButtons.RIGHT to KeyCodes.MOUSE_BUTTON_RIGHT,
            MouseButtons.MIDDLE to KeyCodes.MOUSE_BUTTON_MIDDLE,
            MouseButtons.BUTTON_1 to KeyCodes.MOUSE_BUTTON_1,
            MouseButtons.BUTTON_2 to KeyCodes.MOUSE_BUTTON_2,
            MouseButtons.BUTTON_3 to KeyCodes.MOUSE_BUTTON_3,
            MouseButtons.BUTTON_4 to KeyCodes.MOUSE_BUTTON_4,
            MouseButtons.BUTTON_5 to KeyCodes.MOUSE_BUTTON_5,
            MouseButtons.BUTTON_6 to KeyCodes.MOUSE_BUTTON_6,
            MouseButtons.BUTTON_7 to KeyCodes.MOUSE_BUTTON_7,
            MouseButtons.BUTTON_8 to KeyCodes.MOUSE_BUTTON_8,
            MouseButtons.LAST to KeyCodes.MOUSE_BUTTON_LAST,
        )
    }
}
