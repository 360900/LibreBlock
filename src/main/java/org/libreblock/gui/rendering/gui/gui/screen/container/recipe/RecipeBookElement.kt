/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
package org.libreblock.gui.rendering.gui.gui.screen.container.recipe

import org.libreblock.gui.rendering.gui.widgets.Composition
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerEditBox
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerInput
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.EditBoxModel
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.protocol.buffers.play.FurnaceRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapedRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.SlotDisplay
import org.libreblock.recipes.book.GhostRecipePlacement
import org.libreblock.recipes.book.RecipeBookEntry
import org.libreblock.recipes.book.RecipeBookLayout
import org.libreblock.recipes.book.RecipeBookWidget
import org.libreblock.recipes.book.RecipeCollection
import org.libreblock.recipes.book.SlotDisplayResolver
import java.util.IdentityHashMap

/** Draws a [RecipeBookWidget] and feeds it the screen's input. */
class RecipeBookElement(val gui: GUIRenderer, val widget: RecipeBookWidget, private val largeResult: Boolean) {
    private val session = widget.session
    private val resolver = SlotDisplayResolver(session)
    private val resolved = IdentityHashMap<SlotDisplay, List<ItemStack?>>()
    var clock: () -> Long = System::nanoTime
        set(value) {
            field = value
            lastFrame = value()
        }
    private var lastFrame = clock()
    private var swallowChar = false
    val searchBox = ContainerEditBox(81, 14, RecipeBookWidget.MAX_SEARCH, GlyphWidths { gui.context.font.default[it]?.advance ?: 0.0f }).apply {
        model.bordered = true
        model.listener = { widget.setSearch(it) }
        model.compositions = gui.preedit
    }
    private var ignoringText = false
    var gridHighlighted: Int? = null
        private set

    private val type get() = widget.type
    private val shift get() = gui.isKeyDown(ModifierKeys.SHIFT)

    data class Focus(
        val tabs: Boolean = false,
        val filter: Boolean = false,
        val prev: Boolean = false,
        val next: Boolean = false,
        val grid: Boolean = false,
        val gridIndex: Int = 0,
        val overlay: Boolean = false,
        val keyboard: Boolean = false,
    )

    private fun syncSearch() {
        val focused = widget.visible && !widget.spectator && widget.searchFocused
        if (searchBox.model.focused != focused) searchBox.model.setFocused(focused)
    }

    fun resolve(display: SlotDisplay) = resolved.getOrPut(display) { resolver.resolve(display) }

    private fun results(entry: RecipeBookEntry) = resolve(entry.display.result)

    /** Per frame: cycle clock (game ticks at the level's tick rate), squeezes and refreshes. */
    fun frame() {
        val now = clock()
        val ticks = ((now - lastFrame).toDouble() / session.world.ticks.nanosPerTick).toFloat()
        lastFrame = now
        widget.poll()
        syncSearch()
        widget.frame(ticks, gui.isKeyDown(ModifierKeys.CONTROL))
    }

    private val panelX get() = widget.panelX
    private val panelY get() = widget.panelY
    private val gridX get() = RecipeBookLayout.gridX(panelX)
    private val gridY get() = RecipeBookLayout.gridY(panelY)

    private fun inside(x: Int, y: Int, left: Int, top: Int, width: Int, height: Int) = x >= left && y >= top && x < left + width && y < top + height

    fun tabAt(x: Int, y: Int): Int {
        for (shown in widget.tabs.indices) {
            if (inside(x, y, RecipeBookLayout.tabX(panelX), RecipeBookLayout.tabY(panelY, shown), 35, 27)) return shown
        }
        return -1
    }

    fun buttonAt(x: Int, y: Int) = widget.buttonAt(x, y)

    private fun buttonX(position: Int) = widget.buttonX(position)
    private fun buttonY(position: Int) = widget.buttonY(position)

    private val previousShown get() = widget.page > 0
    private val nextShown get() = widget.page < widget.pages - 1

    fun toggleHovered(x: Int, y: Int) = inside(x, y, widget.toggleX, widget.toggleY, 20, 18)

    /** Whether (x, y) is on the search box. */
    fun searchHovered(x: Int, y: Int) = inside(x, y, panelX + 25, panelY + 13, 81, 14)

    /** Whether (x, y) is on the next ([next]) or previous page button while it is shown. */
    fun pageHovered(next: Boolean, x: Int, y: Int) = (if (next) nextShown else previousShown) && inside(x, y, panelX + if (next) 93 else 38, panelY + 137, 12, 17)

    /** The toggle button. */
    fun drawToggle(canvas: RecipeBookCanvas, mouseX: Int, mouseY: Int) {
        canvas.sprite(if (toggleHovered(mouseX, mouseY)) "recipe_book/button_highlighted" else "recipe_book/button", widget.toggleX, widget.toggleY, 20, 18)
    }

    fun draw(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, mouseX: Int, mouseY: Int, focus: Focus = Focus()) {
        val canvas = RecipeBookCanvas(gui, offset, consumer, options)
        gridHighlighted = null
        val overlay = widget.overlay
        val hoverX = if (overlay != null) Int.MIN_VALUE else mouseX
        val hoverY = if (overlay != null) Int.MIN_VALUE else mouseY
        canvas.region(RecipeBookSprites.PANEL, 256, 256, 1, 1, panelX, panelY, RecipeBookLayout.WIDTH, RecipeBookLayout.HEIGHT)
        drawTabs(offset, consumer, options, canvas, hoverX, hoverY)
        drawSearch(canvas, hoverX, hoverY, focus.keyboard)
        drawFilter(canvas, hoverX, hoverY, focus.filter)
        drawPage(offset, consumer, options, canvas, hoverX, hoverY, focus)
        if (overlay != null) drawOverlay(canvas, overlay, mouseX, mouseY, focus)
    }

    private fun drawTabs(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, canvas: RecipeBookCanvas, mouseX: Int, mouseY: Int) {
        for ((shown, category) in widget.tabs.withIndex()) {
            val index = type.tabs.indexOf(category)
            val x = RecipeBookLayout.tabX(panelX)
            val y = RecipeBookLayout.tabY(panelY, shown)
            val selected = index == widget.selected
            val squeeze = widget.tabSqueeze[index]
            val scale = if (squeeze > 0.0f) RecipeBookLayout.squeeze(squeeze) else 1.0f
            val top = y + 13.5f - 13.5f * scale
            val shift = if (selected) -2 else 0
            canvas.sprite(if (selected) "recipe_book/tab_selected" else "recipe_book/tab", (x + shift).toFloat(), top, 35.0f, 27.0f * scale)
            val icons = category?.icons?.toList() ?: listOf("compass")
            for ((number, icon) in icons.withIndex()) {
                val item = session.registries.item[minecraft(icon)] ?: continue
                val iconX = x + shift + if (icons.size == 1) 9 else 3 + 11 * number
                canvas.item(ItemStack(item), iconX.toFloat(), y + 13.5f + (5 - 13.5f) * scale, heightScale = scale)
            }
        }
    }

    private fun drawSearch(canvas: RecipeBookCanvas, mouseX: Int, mouseY: Int, keyboard: Boolean) {
        val x = panelX + 25
        val y = panelY + 13
        syncSearch()
        val sprite = searchBox.model.sprite(!keyboard && inside(mouseX, mouseY, x, y, 81, 14)).path
        if (ScreenSprites[gui, sprite] != null) {
            ScreenCanvas(gui, canvas.offset, canvas.consumer, canvas.options).sprite(sprite, x, y, 81, 14)
        } else {
            canvas.fill(x - 1, y - 1, x + 82, y + 15, if (sprite == EditBoxModel.TEXT_FIELD_HIGHLIGHTED.path) 0xFFFFFFFF.toInt() else 0xFFA0A0A0.toInt())
            canvas.fill(x, y, x + 81, y + 14, 0xFF000000.toInt())
        }
        if (widget.search.isEmpty() && !searchBox.model.editing) canvas.text(session.language.forceTranslate(SEARCH_HINT).apply { setFallbackColor(ChatColors.GRAY) }.italic(), x + 4, y + 3, 0xFFA0A0A0.toInt())
        searchBox.draw(canvas.hud, x, y, 0xFFFFFFFF.toInt())
    }

    fun filterHovered(x: Int, y: Int) = inside(x, y, panelX + 110, panelY + 12, 26, 16)

    private fun drawFilter(canvas: RecipeBookCanvas, mouseX: Int, mouseY: Int, focused: Boolean) {
        canvas.sprite(RecipeBookWidget.filterSprite(type, widget.filterButton, filterHovered(mouseX, mouseY) || focused), panelX + 110, panelY + 12, 26, 16)
    }

    private fun drawPage(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, canvas: RecipeBookCanvas, mouseX: Int, mouseY: Int, focus: Focus) {
        if (widget.pages >= 2) {
            val text = session.language.forceTranslate(PAGE, data = arrayOf(widget.page + 1, widget.pages))
            canvas.text(text, RecipeBookLayout.pageNumberX(gridX, canvas.width(text)), gridY + 110)
        }
        val focused = if (focus.grid) focus.gridIndex else -1
        for ((position, collection) in widget.buttons.withIndex()) {
            drawButton(offset, consumer, options, position, collection, inside(mouseX, mouseY, buttonX(position), buttonY(position), 25, 25) || position == focused)
        }
        if (previousShown) canvas.sprite(RecipeBookWidget.pageSprite(false, focus.prev || pageHovered(false, mouseX, mouseY)), panelX + 38, panelY + 137, 12, 17)
        if (nextShown) canvas.sprite(RecipeBookWidget.pageSprite(true, focus.next || pageHovered(true, mouseX, mouseY)), panelX + 93, panelY + 137, 12, 17)
    }

    /** The displayed stack of a button. */
    fun displayed(collection: RecipeCollection): ItemStack? = widget.displayed(collection) { results(it) }

    private fun drawButton(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, position: Int, collection: RecipeCollection, highlighted: Boolean) {
        val x = buttonX(position)
        val y = buttonY(position)
        val squeeze = widget.buttonSqueeze[position]
        val scale = if (squeeze > 0.0f) RecipeBookLayout.squeeze(squeeze) else 1.0f
        val pivot = Vec2f(x + 8, y + 12)
        val canvas = RecipeBookCanvas(gui, offset + pivot * (1.0f - scale), consumer, options, scale)
        val shown = widget.shown(collection)
        val many = shown.size > 1
        val sprite = when {
            collection.hasCraftable && many -> "recipe_book/slot_many_craftable"
            collection.hasCraftable -> "recipe_book/slot_craftable"
            many -> "recipe_book/slot_many_uncraftable"
            else -> "recipe_book/slot_uncraftable"
        }
        canvas.sprite(sprite, x, y, 25, 25)
        if (highlighted) {
            gridHighlighted = position
            canvas.sprite("recipe_book/slot_highlight_back", x, y, 25, 25)
        }
        val stack = displayed(collection)
        val all = shown.flatMap { results(it) }
        val copy = many && all.isNotEmpty() && all.all { it != null && all[0] != null && it.item == all[0]!!.item && it.components == all[0]!!.components }
        if (copy) {
            canvas.item(stack, (x + 5).toFloat(), (y + 5).toFloat(), holder = true, decorations = false)
            canvas.item(stack, (x + 3).toFloat(), (y + 3).toFloat(), holder = false, decorations = false)
        } else {
            canvas.item(stack, (x + 4).toFloat(), (y + 4).toFloat(), holder = false, decorations = false)
        }
        if (highlighted) canvas.sprite("recipe_book/slot_highlight_front", x, y, 25, 25)
    }

    private fun drawOverlay(canvas: RecipeBookCanvas, overlay: RecipeBookWidget.Overlay, mouseX: Int, mouseY: Int, focus: Focus) {
        canvas.nineSlice("recipe_book/overlay_recipe", 24, 6, overlay.x, overlay.y, overlay.width, overlay.height)
        for ((index, entry) in overlay.entries.withIndex()) {
            val x = overlay.buttonX(index)
            val y = overlay.buttonY(index)
            val craftable = overlay.isCraftable(entry)
            val highlighted = inside(mouseX, mouseY, x, y, 24, 24) || (focus.overlay && index == overlay.focus)
            canvas.sprite(RecipeBookWidget.overlaySprite(type, craftable, highlighted), x, y, 24, 24)
            for ((cell, display) in miniature(entry)) {
                val stacks = resolve(display)
                if (stacks.isEmpty()) continue
                val stack = stacks[widget.cycle % stacks.size]
                val (centerX, centerY) = RecipeBookLayout.miniature(cell)
                canvas.item(stack, x + centerX - 3.0f, y + centerY - 3.0f, 0.375f)
            }
        }
    }

    /** Miniature cells (3 columns) of an overlay entry. */
    private fun miniature(entry: RecipeBookEntry): List<Pair<Int, SlotDisplay>> {
        val cells = ArrayList<Pair<Int, SlotDisplay>>()
        when (val display = entry.display) {
            is ShapedRecipeDisplay -> GhostRecipePlacement.shaped(3, 3, display.width, display.height, display.ingredients, Int.MAX_VALUE) { index, ingredient -> cells += Pair(index, ingredient) }
            is ShapelessRecipeDisplay -> display.ingredients.forEachIndexed { index, ingredient -> cells += Pair(index, ingredient) }
            is FurnaceRecipeDisplay -> cells += Pair(4, display.ingredient)
            else -> Unit
        }
        return cells
    }

    /** Ghost slots; [position] gives a menu slot's item position. */
    fun drawGhost(canvas: RecipeBookCanvas, position: (Int) -> Pair<Int, Int>?) {
        for (ghost in widget.ghostDraws(largeResult, position)) {
            canvas.fill(ghost.under[0], ghost.under[1], ghost.under[2], ghost.under[3], RecipeBookWidget.GHOST_UNDER)
            canvas.item(ghost.stack, ghost.x.toFloat(), ghost.y.toFloat(), holder = false, decorations = false)
            canvas.fill(ghost.over[0], ghost.over[1], ghost.over[2], ghost.over[3], RecipeBookWidget.GHOST_OVER)
            if (ghost.result) canvas.decorations(ghost.stack, ghost.x, ghost.y)
        }
    }

    /** The ghost stack shown in an empty [slot], for its tooltip. */
    fun ghostStack(slot: Int): ItemStack? = widget.ghostStack(slot)

    /** Tooltip lines for the pointer over the book, or null. */
    fun tooltip(mouseX: Int, mouseY: Int, focus: Focus = Focus()): List<ChatComponent>? {
        val language = session.language
        if (widget.overlay != null) return null
        if (focus.tabs) return listOf(language.forceTranslate(type.tabs.getOrNull(widget.selected)?.let { minecraft(it.translationKey) } ?: TAB_ALL))
        if (focus.filter) return listOf(language.forceTranslate(minecraft(RecipeBookWidget.filterTooltip(type, widget.filterButton))))
        if (focus.prev && previousShown) return listOf(language.forceTranslate(minecraft("gui.recipebook.previous_page")))
        if (focus.next && nextShown) return listOf(language.forceTranslate(minecraft("gui.recipebook.next_page")))
        val tab = tabAt(mouseX, mouseY)
        if (tab >= 0) return listOf(language.forceTranslate(widget.tabs[tab]?.let { minecraft(it.translationKey) } ?: TAB_ALL))
        if (filterHovered(mouseX, mouseY)) return listOf(language.forceTranslate(minecraft(RecipeBookWidget.filterTooltip(type, widget.filterButton))))
        if (pageHovered(false, mouseX, mouseY)) return listOf(language.forceTranslate(minecraft("gui.recipebook.previous_page")))
        if (pageHovered(true, mouseX, mouseY)) return listOf(language.forceTranslate(minecraft("gui.recipebook.next_page")))
        val (stack, more) = card(mouseX, mouseY) ?: return null
        return RecipeBookCanvas.lines(stack, session) + more
    }

    /** The displayed stack of the button under (x, y) and its trailing lines, or null. */
    fun card(x: Int, y: Int, hovered: Boolean = true): Pair<ItemStack, List<ChatComponent>>? {
        if (widget.overlay != null) return null
        val position = buttonAt(x, y)
        if (position < 0) return null
        return card(widget.buttons[position], hovered)
    }

    /** A button's tooltip: no tooltip while the displayed stack is empty; moreRecipes, or its keyboard form while only focused, with several entries. */
    fun card(collection: RecipeCollection, hovered: Boolean): Pair<ItemStack, List<ChatComponent>>? {
        val (stack, more) = widget.card(collection, hovered) { results(it) } ?: return null
        return Pair(stack, listOfNotNull(more?.let { session.language.forceTranslate(minecraft(it)).apply { setFallbackColor(ChatColors.WHITE) } }))
    }

    fun toggleTooltip() = listOf(session.language.forceTranslate(minecraft("gui.recipebook.tooltip")))

    /** A mouse press; true when taken. */
    fun press(x: Int, y: Int, button: MouseButtons, count: Int = 1): Boolean {
        if (!widget.visible || widget.spectator) return false
        widget.overlay?.let {
            widget.pressOverlayAt(it.at(x, y), button == MouseButtons.LEFT, shift)
            return true
        }
        val left = button == MouseButtons.LEFT
        val search = searchHovered(x, y)
        if (left) widget.searchFocused = search || inside(x, y, panelX + 8, panelY + 13, 17, 14) else if (!search) widget.searchFocused = false
        if (left && widget.searchFocused) {
            searchBox.model.setFocused(true)
            if (search) searchBox.press(x.toDouble(), shift, count)
            return true
        }
        if (button == MouseButtons.LEFT) {
            if (filterHovered(x, y)) {
                widget.pressFilter()
                return true
            }
            val tab = tabAt(x, y)
            if (tab >= 0) {
                widget.selectTab(type.tabs.indexOf(widget.tabs[tab]))
                return true
            }
            if (pageHovered(false, x, y)) {
                widget.changePage(-1)
                return true
            }
            if (pageHovered(true, x, y)) {
                widget.changePage(1)
                return true
            }
        }
        val position = buttonAt(x, y)
        if (position >= 0) {
            when (button) {
                MouseButtons.LEFT -> widget.pressButton(position, shift)
                MouseButtons.RIGHT -> widget.openOverlay(position, buttonX(position), buttonY(position))
                else -> Unit
            }
            return true
        }
        return !widget.wide || inside(x, y, panelX, panelY, RecipeBookLayout.WIDTH, RecipeBookLayout.HEIGHT)
    }

    /** Keys on a recipe-book screen; true when taken. */
    fun key(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE || !widget.visible || widget.spectator) return false
        if (widget.searchFocused) {
            when (key) {
                KeyCodes.KEY_ESCAPE, KeyCodes.KEY_TAB -> return false
                KeyCodes.KEY_ENTER -> widget.searchFocused = false
                else -> {
                    syncSearch()
                    return searchBox.key(key, type == KeyChangeTypes.REPEAT, ContainerInput.Modifiers(shift, gui.isKeyDown(ModifierKeys.CONTROL), gui.isKeyDown(ModifierKeys.ALT), gui.isKeyDown(ModifierKeys.SUPER)), gui.context.window.layoutKey(key), PlatformInfo.OS == OSTypes.MAC)
                }
            }
            return true
        }
        if (type != KeyChangeTypes.PRESS) return false
        if (ContainerGUIManager.bound(gui, ContainerGUIManager.CHAT, key) && widget.overlay == null) {
            widget.searchFocused = true
            searchBox.model.setFocused(true)
            swallowChar = true
            ignoringText = true
            return true
        }
        if (OptionKeys.matches(gui.context.environment.profiles.controls, "key.repeatRecipeOrTrade", key)) return widget.pressRepeat(shift)
        return false
    }

    /** Statement 10.2 of spec other/gaps-8: only while visible, not spectating and not ignoring text input, to the focused search box. */
    fun compose(composition: Composition?): Boolean {
        if (!composes(widget.visible, widget.spectator, ignoringText) || !widget.searchFocused) return false
        syncSearch()
        searchBox.model.preedit.receive(composition)
        return true
    }

    fun keyEvent() {
        ignoringText = false
        swallowChar = false
    }

    fun char(char: Int): Boolean {
        if (!widget.visible || !widget.searchFocused) return false
        if (swallowChar) {
            swallowChar = false
            return true
        }
        syncSearch()
        searchBox.model.onChar(char)
        return true
    }

    companion object {
        /** Statement 10.2 of spec other/gaps-8. */
        fun composes(visible: Boolean, spectator: Boolean, ignoring: Boolean) = visible && !spectator && !ignoring

        private val SEARCH_HINT = minecraft("gui.recipebook.search_hint")
        private val PAGE = minecraft("gui.recipebook.page")
        private val TAB_ALL = minecraft("gui.recipebook.tab.all")
    }
}
