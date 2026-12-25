/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.RecipeBookNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookCanvas
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookElement
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.recipes.book.RecipeBookLayout
import org.libreblock.recipes.book.RecipeBookMenu
import org.libreblock.recipes.book.RecipeBookWidget

/** Hosts a screen's recipe book (spec ui/recipe-book) in a container screen: layout, Tab stops, toggle, ghost slots and input (spec inventory/containers, Recipe book). */
class RecipeBookPanel(
    private val screen: ContainerScreen<*>,
    anchor: RecipeBookWidget.ToggleAnchor,
    private val playerInventory: Boolean,
) {
    private val session get() = screen.session
    val widget = RecipeBookWidget(session, screen.container, RecipeBookMenu.of(screen.container)!!, anchor, screen.imageWidth) { click() }
    val element = RecipeBookElement(screen.guiRenderer, widget, !playerInventory)

    private var gridFocus = 0
    private val gridPosition get() = gridFocus.coerceIn(0, maxOf(0, widget.buttons.lastIndex))

    val visible get() = widget.visible
    val overlayOpen get() = widget.overlay != null
    val toggleX get() = widget.toggleX
    val toggleY get() = widget.toggleY
    private val toggleShown get() = !visible || widget.wide

    fun updateLayout(width: Int, height: Int) {
        if (width != widget.width || height != widget.height) widget.layout(width, height)
    }

    fun addTabStops(tabOrder: TabOrder, isPlayerInventory: Boolean) {
        tabOrder.add(STOP_TABS, 0) { if (visible) STOP_TABS else null }
        tabOrder.add(STOP_SEARCH, 0) { if (visible) STOP_SEARCH else null }
        tabOrder.add(STOP_FILTER, 0) { if (visible) STOP_FILTER else null }
        tabOrder.add(STOP_OVERLAY, 0) { if (visible && overlayOpen) STOP_OVERLAY else null }
        tabOrder.add(STOP_GRID, 0) { if (visible && !overlayOpen && widget.buttons.isNotEmpty()) STOP_GRID else null }
        tabOrder.add(STOP_PREV, 0) { if (visible && widget.page > 0) STOP_PREV else null }
        tabOrder.add(STOP_NEXT, 0) { if (visible && widget.page < widget.pages - 1) STOP_NEXT else null }
        tabOrder.add(STOP_TOGGLE, if (isPlayerInventory) 9 else 0) { if (toggleShown) STOP_TOGGLE else null }
    }

    fun onFocusChanged(prev: Any?, next: Any?) {
        if (prev === STOP_OVERLAY && next !== STOP_OVERLAY) widget.closeOverlay()
        if (next === STOP_SEARCH && prev !== STOP_SEARCH) widget.searchFocused = true
        else if (prev === STOP_SEARCH && next !== STOP_SEARCH) widget.searchFocused = false
        val focused = if (widget.searchFocused) STOP_SEARCH else next
        if (screen.tabOrder.focused !== focused) screen.tabOrder.focus(focused)
        if (focused === STOP_GRID) gridFocus = if (prev === STOP_GRID) gridPosition else 0
    }

    /** The toggle button; on the player inventory the press still reaches the slots, so its release is swallowed. */
    fun toggle() {
        widget.pressToggle()
        if (!visible) widget.searchFocused = false
        if (playerInventory) screen.input.swallowRelease = true
    }

    private val shift get() = screen.guiRenderer.isKeyDown(ModifierKeys.SHIFT)
    private fun controlDown() = screen.guiRenderer.isKeyDown(if (PlatformInfo.OS == OSTypes.MAC) ModifierKeys.SUPER else ModifierKeys.CONTROL)

    /** Keyboard activation of a recipe book stop; a spectator's keys are ignored. */
    fun activateFocused(id: Any?): Boolean {
        if (screen.container.spectator) return false
        when (id) {
            STOP_TOGGLE -> {
                if (!toggleShown) return true
                toggle()
            }
            STOP_FILTER -> widget.pressFilter()
            STOP_PREV -> {
                widget.changePage(-1)
                if (screen.keyboardInput && widget.page == 0) screen.tabOrder.focus(STOP_NEXT)
            }
            STOP_NEXT -> {
                widget.changePage(1)
                if (screen.keyboardInput && widget.page == widget.pages - 1) screen.tabOrder.focus(STOP_PREV)
            }
            STOP_GRID -> {
                val position = gridPosition
                val collection = widget.buttons.getOrNull(position) ?: return false
                if (controlDown()) {
                    if (widget.shown(collection).size > 1) {
                        widget.openOverlay(position, widget.buttonX(position), widget.buttonY(position))
                        widget.overlay?.let { focusOverlay(it, position) }
                    }
                } else {
                    widget.pressButton(position, shift)
                }
            }
            STOP_OVERLAY -> {
                val overlay = widget.overlay ?: return false
                if (overlay.focus in overlay.entries.indices) widget.pressOverlay(overlay.focus, shift)
            }
            else -> return false
        }
        return true
    }

    private fun focusOverlay(overlay: RecipeBookWidget.Overlay, opener: Int) {
        gridFocus = opener
        overlay.focus = 0
        screen.tabOrder.focus(STOP_OVERLAY)
    }

    fun closeOverlay() = widget.closeOverlay()

    /** The repeat-recipe-or-trade key bound to a mouse button and pressed anywhere on the screen. */
    fun repeatPressed(code: KeyCodes): Boolean {
        if (!visible || screen.container.spectator) return false
        return OptionKeys.matches(screen.guiRenderer.context.environment.profiles.controls, "key.repeatRecipeOrTrade", code) && widget.pressRepeat(shift)
    }

    /** The absolute top-left of one of the panel's stops, or null when [id] is not one. */
    fun position(id: Any): Pair<Int, Int>? = when (id) {
        STOP_TOGGLE -> Pair(toggleX, toggleY)
        STOP_TABS -> widget.tabs.indexOf(widget.type.tabs.getOrNull(widget.selected)).takeIf { it >= 0 }?.let { Pair(RecipeBookLayout.tabX(widget.panelX) - 2, RecipeBookLayout.tabY(widget.panelY, it)) }
        STOP_SEARCH -> Pair(widget.panelX + 25, widget.panelY + 13)
        STOP_FILTER -> Pair(widget.panelX + 110, widget.panelY + 12)
        STOP_GRID -> Pair(widget.buttonX(gridPosition), widget.buttonY(gridPosition))
        STOP_OVERLAY -> widget.overlay?.let { Pair(it.buttonX(it.focus), it.buttonY(it.focus)) }
        STOP_PREV -> Pair(widget.panelX + 38, widget.panelY + 137)
        STOP_NEXT -> Pair(widget.panelX + 93, widget.panelY + 137)
        else -> null
    }

    /** The absolute rectangle of one of the panel's stops, or null when [id] is not one. */
    fun bounds(id: Any): Rect? {
        val (x, y) = position(id) ?: return null
        val (width, height) = when (id) {
            STOP_TOGGLE -> Pair(20, 18)
            STOP_TABS -> Pair(35, 27)
            STOP_SEARCH -> Pair(81, 14)
            STOP_FILTER -> Pair(26, 16)
            STOP_GRID -> Pair(RecipeBookLayout.BUTTON, RecipeBookLayout.BUTTON)
            STOP_OVERLAY -> Pair(24, 24)
            else -> Pair(12, 17)
        }
        return Rect(x, y, width, height)
    }

    /** Escape on this screen: true when the book took it (overlay closed or narrow book hidden). */
    fun escape(): Boolean {
        val overlay = widget.overlay
        val consumed = widget.escape()
        if (overlay != null && widget.overlay == null) {
            gridFocus = overlay.opener
            screen.tabOrder.focus(STOP_GRID)
        }
        if (!visible) widget.searchFocused = false
        return consumed
    }

    /** A click on menu slot [slot]: a crafting slot forgets the last placed recipe and the ghost. */
    fun slotClicked(slot: Int) = widget.slotClicked(slot)

    fun tick() = widget.tick()

    fun overTabs(x: Double, y: Double): Boolean {
        val left = RecipeBookLayout.tabX(widget.panelX)
        val top = RecipeBookLayout.tabY(widget.panelY, 0)
        return x >= left && x < left + 35 && y >= top && y < top + widget.tabs.size * RecipeBookLayout.TAB_PITCH
    }

    private fun toggleHovered(x: Int, y: Int) = element.toggleHovered(x, y)

    /**
     * The narration candidate of one of the panel's stops, or null when [id] is not one. Hover uses the hit tests of the mouse input; an open overlay
     * takes every press, so nothing behind it is hovered. The search box is focused while it has edit focus, whatever the last input.
     */
    fun narratable(id: Any, rank: Int, focused: Boolean, keyboard: Boolean, mouseX: Int, mouseY: Int): NarratableEntry? {
        val language = session.language
        fun tabName(shown: Int): String = widget.tabs.getOrNull(shown)?.let { language.tr(it.translationKey) }?.plain ?: language.tr("gui.recipebook.tab.all").plain
        val pointer = !keyboard && !overlayOpen
        return when (id) {
            STOP_TOGGLE -> NarratableEntry(id, focused, pointer && toggleShown && toggleHovered(mouseX, mouseY), rank) { RecipeBookNarration.toggle(it, visible, true, focused, language.tr(TOGGLE_TOOLTIP).plain) }
            STOP_PREV, STOP_NEXT -> NarratableEntry(id, focused, pointer && element.pageHovered(id === STOP_NEXT, mouseX, mouseY), rank) { RecipeBookNarration.page(it, id === STOP_NEXT, widget.page, widget.pages, focused) }
            STOP_SEARCH -> NarratableEntry(id, searchFocused, pointer && element.searchHovered(mouseX, mouseY), rank) { WidgetNarration.editBox(it, it.tr("gui.recipebook.search_box"), widget.search) }
            STOP_FILTER -> NarratableEntry(id, focused, pointer && element.filterHovered(mouseX, mouseY), rank) {
                RecipeBookNarration.filter(it, it.tr(RecipeBookWidget.filterTooltip(widget.type, widget.filterButton)), it.tr(RecipeBookWidget.filterTooltip(widget.type, !widget.filterButton)), focused)
            }
            STOP_TABS -> {
                val hovered = if (!pointer) null else element.tabAt(mouseX, mouseY).takeIf { it >= 0 }
                val selected = if (widget.selected in widget.type.tabs.indices) widget.tabs.indexOf(widget.type.tabs[widget.selected]).takeIf { it >= 0 } else null
                if (hovered == null && selected == null) return null
                NarratableEntry(id, focused, hovered != null, rank) { output ->
                    val shown = WidgetNarration.narratedRow(output.trigger, hovered, selected) ?: return@NarratableEntry
                    WidgetNarration.tab(output, tabName(shown), "", null, shown, widget.tabs.size, null, focused)
                }
            }
            STOP_GRID -> {
                val hovered = if (!pointer) null else element.buttonAt(mouseX, mouseY).takeIf { it in widget.buttons.indices }
                NarratableEntry(id, focused, hovered != null, rank) { output ->
                    val focusedIndex = if (focused && widget.buttons.isNotEmpty()) gridPosition else null
                    val child = WidgetNarration.narratedRow(output.trigger, hovered, focusedIndex) ?: return@NarratableEntry
                    val collection = widget.buttons[child]
                    val stack = element.displayed(collection)
                    val name = stack?.let { ContainerTooltips.hoverName(session, it).plain } ?: ""
                    val hint = stack?.let { RecipeBookNarration.hint(element.gridHighlighted == child, RecipeBookCanvas.lines(it, session).map { line -> line.plain }) }
                    val childFocused = focused && child == focusedIndex
                    WidgetNarration.group(output, { RecipeBookNarration.recipe(it, name, widget.shown(collection).size, true, childFocused, hint) }, WidgetNarration.gridPosition(output, 5, widget.buttons.size, child), WidgetNarration.groupUsage(output, "narration.group_navigation.usage.recipe", WidgetNarration.Directions.ANY, widget.buttons.size), focused)
                }
            }
            STOP_OVERLAY -> {
                val overlay = widget.overlay
                val hovered = if (keyboard || overlay == null) null else overlay.at(mouseX, mouseY).takeIf { it >= 0 }
                NarratableEntry(id, focused, hovered != null, rank) { output ->
                    val current = widget.overlay ?: return@NarratableEntry
                    val focusedIndex = if (focused && current.entries.isNotEmpty()) current.focus.coerceIn(current.entries.indices) else null
                    val child = WidgetNarration.narratedRow(output.trigger, hovered, focusedIndex) ?: return@NarratableEntry
                    val entry = current.entries[child]
                    val stack = element.resolve(entry.display.result).firstOrNull { it != null }
                    val name = stack?.let { ContainerTooltips.hoverName(session, it).plain } ?: ""
                    val childFocused = focused && child == focusedIndex
                    RecipeBookNarration.recipe(output.nest(), name, 1, true, childFocused, null)
                    WidgetNarration.gridPosition(output, current.columns, current.entries.size, child)?.let { output.add(NarrationElements.POSITION, it) }
                    if (focused) RecipeBookNarration.overlayUsage(output, current.entries.size)
                }
            }
            else -> null
        }
    }

    fun drawToggle(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int, focused: Any?) {
        val sprite = if (if (screen.keyboardInput) focused === STOP_TOGGLE else toggleHovered(mouseX, mouseY)) "recipe_book/button_highlighted" else "recipe_book/button"
        canvas.sprite(sprite, toggleX, toggleY, 20, 18)
    }

    fun frame() = element.frame()

    /** Whether a tab or a button is squeezed, which eases back in every frame. */
    val moving get() = visible && widget.squeezed

    private fun focus(): RecipeBookElement.Focus {
        val keyboard = screen.keyboardInput && visible
        val focused = screen.tabOrder.focused
        return RecipeBookElement.Focus(
            tabs = keyboard && focused === STOP_TABS,
            filter = keyboard && focused === STOP_FILTER,
            prev = keyboard && focused === STOP_PREV,
            next = keyboard && focused === STOP_NEXT,
            grid = keyboard && focused === STOP_GRID,
            gridIndex = gridPosition,
            overlay = keyboard && focused === STOP_OVERLAY,
            keyboard = keyboard,
        )
    }

    fun draw(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        val pointer = !screen.keyboardInput
        element.draw(canvas.hud.offset, canvas.hud.consumer, canvas.hud.options, if (pointer) mouseX else Int.MIN_VALUE, if (pointer) mouseY else Int.MIN_VALUE, focus())
    }

    fun drawGhost(canvas: ContainerSprites.Canvas, left: Int, top: Int) {
        val slots = screen.container.slots
        element.drawGhost(RecipeBookCanvas(screen.guiRenderer, canvas.hud.offset, canvas.hud.consumer, canvas.hud.options)) { slot -> slots.getOrNull(slot)?.let { Pair(left + it.x, top + it.y) } }
    }

    fun ghostStackFor(slot: MenuSlot): ItemStack? = element.ghostStack(slot.index)

    fun drawTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int, drawItem: (ContainerSprites.Canvas, ItemStack, Int, Int) -> Unit): Boolean {
        val keyboard = screen.keyboardInput
        val id = if (keyboard) screen.tabOrder.focused else HOVER_STOPS.firstOrNull { hovered(it, mouseX, mouseY) }
        if (id === STOP_TOGGLE) {
            if (!toggleShown) return false
            ContainerTooltips.drawButton(canvas, listOf(session.language.tr(TOGGLE_TOOLTIP)), mouseX, mouseY, bounds(id)!!, keyboard)
            return true
        }
        if (!visible || overlayOpen) return false
        if (id === STOP_GRID) {
            val position = if (keyboard) gridPosition else widget.buttonAt(mouseX, mouseY)
            val (stack, more) = element.card(widget.buttons.getOrNull(position) ?: return false, !keyboard) ?: return false
            val cell = if (keyboard) ContainerTooltips.cell(Rect(widget.buttonX(position), widget.buttonY(position), RecipeBookLayout.BUTTON, RecipeBookLayout.BUTTON)) else null
            ContainerTooltips.drawItemTooltip(canvas, session, stack, mouseX, mouseY, cell, advanced = ContainerGUIManager.advancedTooltips, trailingLines = more) { s, x, y -> drawItem(canvas, s, x, y) }
            return true
        }
        if (id === STOP_TABS) {
            val tab = if (keyboard) widget.tabs.indexOf(widget.type.tabs.getOrNull(widget.selected)) else element.tabAt(mouseX, mouseY)
            if (tab < 0) return false
            val bounds = Rect(RecipeBookLayout.tabX(widget.panelX), RecipeBookLayout.tabY(widget.panelY, tab), 35, 27)
            ContainerTooltips.drawButton(canvas, listOf(element.tabTooltip(tab)), mouseX, mouseY, bounds, keyboard)
            return true
        }
        if ((id === STOP_PREV || id === STOP_NEXT) && !element.pageShown(id === STOP_NEXT)) return false
        val key = when (id) {
            STOP_FILTER -> RecipeBookWidget.filterTooltip(widget.type, widget.filterButton)
            STOP_PREV -> "gui.recipebook.previous_page"
            STOP_NEXT -> "gui.recipebook.next_page"
            else -> return false
        }
        ContainerTooltips.drawButton(canvas, listOf(session.language.tr(key)), mouseX, mouseY, bounds(id)!!, keyboard)
        return true
    }

    private fun hovered(id: Any, x: Int, y: Int) = when (id) {
        STOP_TOGGLE -> toggleHovered(x, y)
        STOP_TABS -> element.tabAt(x, y) >= 0
        STOP_FILTER -> element.filterHovered(x, y)
        STOP_PREV, STOP_NEXT -> element.pageHovered(id === STOP_NEXT, x, y)
        STOP_GRID -> widget.buttonAt(x, y) >= 0
        else -> false
    }

    fun cursor(x: Int, y: Int): CursorShapes? {
        if (screen.guiRenderer.widgetInput.inputType != InputType.MOUSE) return null
        if (toggleShown && toggleHovered(x, y)) return CursorShapes.HAND
        if (!visible) return null
        val overlay = widget.overlay
        if (overlay != null) return if (overlay.at(x, y) >= 0) CursorShapes.HAND else null
        if (element.searchHovered(x, y)) return CursorShapes.IBEAM
        if (element.filterHovered(x, y)) return CursorShapes.HAND
        val tab = element.tabAt(x, y)
        if (tab >= 0) return if (widget.tabs[tab] == widget.type.tabs.getOrNull(widget.selected)) null else CursorShapes.HAND
        if (element.pageHovered(false, x, y) || element.pageHovered(true, x, y)) return CursorShapes.HAND
        if (widget.buttonAt(x, y) >= 0) return CursorShapes.HAND
        return null
    }

    fun onMousePress(x: Double, y: Double, button: Int, count: Int = 1): Boolean {
        if (screen.container.spectator) return false
        val mouseX = x.toInt()
        val mouseY = y.toInt()
        if (button == 0 && !overlayOpen && toggleHovered(mouseX, mouseY) && toggleShown) {
            toggle()
            // The toggle press still continues into slot handling with the image already moved.
            return false
        }
        val previous = widget.overlay?.opener
        val pressed = if (visible) HOVER_STOPS.firstOrNull { it !== STOP_TOGGLE && hovered(it, mouseX, mouseY) } else null
        val taken = element.press(mouseX, mouseY, BUTTONS.getOrNull(button) ?: if (overlayOpen) MouseButtons.LAST else return false, count)
        val overlay = widget.overlay
        if (previous == null && overlay != null) {
            focusOverlay(overlay, overlay.opener)
        } else if (previous != null && overlay == null) {
            gridFocus = previous
            screen.tabOrder.focus(STOP_GRID)
        } else if (taken && overlay == null && visible && !widget.searchFocused) {
            // Without a widget of the panel under it the press leaves the focus before the panel, the first stop
            if (screen.tabOrder.available().any { it.first === pressed }) screen.tabOrder.focus(pressed) else screen.tabOrder.clearFocus()
            val position = widget.buttonAt(mouseX, mouseY)
            if (position >= 0) gridFocus = position
        }
        onFocusChanged(screen.tabOrder.focused, screen.tabOrder.focused)
        return taken
    }

    fun onScroll(x: Double, y: Double, dy: Double): Boolean {
        if (!visible || overlayOpen || widget.pages <= 1) return false
        if (x < widget.panelX || x >= widget.panelX + RecipeBookLayout.WIDTH || y < widget.panelY || y >= widget.panelY + RecipeBookLayout.HEIGHT) return false
        widget.changePage(if (dy < 0) 1 else -1, click = false)
        return true
    }

    val searchFocused get() = visible && widget.searchFocused

    fun onKey(key: KeyCodes, repeat: Boolean): Boolean {
        val type = if (repeat) KeyChangeTypes.REPEAT else KeyChangeTypes.PRESS
        if (!visible || screen.container.spectator) return element.key(key, type)
        val focused = screen.tabOrder.focused
        if (!widget.searchFocused && focused === STOP_TABS) {
            if (controlDown()) {
                if (key == KeyCodes.KEY_TAB) {
                    widget.cycleShownTab(if (shift) -1 else 1)
                    return true
                }
                val digit = when (key) {
                    in KeyCodes.KEY_0..KeyCodes.KEY_9 -> key.ordinal - KeyCodes.KEY_0.ordinal
                    in KeyCodes.KEY_KP_0..KeyCodes.KEY_KP_9 -> key.ordinal - KeyCodes.KEY_KP_0.ordinal
                    else -> null
                }
                if (digit != null) {
                    if (widget.tabs.isNotEmpty()) widget.selectShownTab(minOf(Math.floorMod(digit - 1, 10), widget.tabs.size - 1))
                    return true
                }
            } else if ((key == KeyCodes.KEY_UP || key == KeyCodes.KEY_DOWN) && widget.moveShownTab(if (key == KeyCodes.KEY_UP) -1 else 1)) {
                return true
            }
        }
        if (!widget.searchFocused && focused === STOP_OVERLAY && widget.overlay != null) {
            val overlay = widget.overlay!!
            val column = overlay.focus % overlay.columns
            val moved = when (key) {
                KeyCodes.KEY_LEFT -> (overlay.focus - 1).takeIf { column > 0 }
                KeyCodes.KEY_RIGHT -> (overlay.focus + 1).takeIf { column < overlay.columns - 1 && overlay.focus + 1 < overlay.entries.size }
                KeyCodes.KEY_UP -> (overlay.focus - overlay.columns).takeIf { it >= 0 }
                KeyCodes.KEY_DOWN -> (overlay.focus + overlay.columns).takeIf { it < overlay.entries.size }
                else -> null
            }
            if (moved != null) overlay.focus = moved
            if (key == KeyCodes.KEY_LEFT || key == KeyCodes.KEY_RIGHT || key == KeyCodes.KEY_UP || key == KeyCodes.KEY_DOWN) return true
        }
        val handled = element.key(key, type)
        if (handled) onFocusChanged(focused, screen.tabOrder.focused)
        return handled
    }

    fun onChar(char: Int): Boolean = element.char(char)

    fun onComposition(composition: Composition?): Boolean = element.compose(composition)

    fun onKeyEvent() = element.keyEvent()

    private fun click() {
        if (screen.guiRenderer.environment.profiles.audio.gui.button) session.world.audio?.play2D(BUTTON_CLICK)
    }

    companion object {
        private val STOP_TABS = Any()
        private val STOP_SEARCH = Any()
        private val STOP_FILTER = Any()
        private val STOP_OVERLAY = Any()
        private val STOP_GRID = Any()
        private val STOP_PREV = Any()
        private val STOP_NEXT = Any()
        private val STOP_TOGGLE = Any()
        private val HOVER_STOPS = listOf(STOP_TOGGLE, STOP_TABS, STOP_FILTER, STOP_PREV, STOP_NEXT, STOP_GRID)
        private val BUTTONS = listOf(MouseButtons.LEFT, MouseButtons.RIGHT, MouseButtons.MIDDLE)
        const val TOGGLE_TOOLTIP = "gui.recipebook.tooltip"
        val BUTTON_CLICK = minecraft("ui.button.click")
    }
}
