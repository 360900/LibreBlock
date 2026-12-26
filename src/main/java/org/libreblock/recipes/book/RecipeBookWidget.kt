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
package org.libreblock.recipes.book

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookCanvas
import org.libreblock.gui.rendering.reload.ResourceReloadManager
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.recipe.CraftingRecipeC2SP
import org.libreblock.protocol.packets.c2s.play.recipe.DisplayedRecipeC2SP
import org.libreblock.protocol.packets.c2s.play.recipe.RecipeBookC2SP
import java.util.Locale

/**
 * The state and behaviour of one screen's recipe book, without drawing.
 *
 * Positions are absolute GUI pixels.
 */
class RecipeBookWidget(
    val session: PlaySession,
    val container: Container,
    val menu: RecipeBookMenu,
    val toggle: ToggleAnchor,
    val imageWidth: Int = 176,
    val sound: () -> Unit = {},
) {
    val book = session.player.recipeBook
    val type get() = menu.type
    val items = AvailableItems()

    var visible = book.isOpen(menu.type)
        private set
    var width = 0
        private set
    var height = 0
        private set
    var wide = false
        private set
    var panelX = 0
        private set
    var panelY = 0
        private set

    /** Whether the container image sits beside the book; only changed by layout. */
    var shifted = false
        private set
    var imageLeft = 0
        private set
    var toggleX = 0
        private set
    var toggleY = 0
        private set

    var tabs: List<RecipeBookCategories?> = emptyList()
        private set
    var selected = -1
        private set
    val tabSqueeze = FloatArray(menu.type.tabs.size)

    var page = 0
        private set
    var pages = 0
        private set
    private var listed: List<RecipeCollection> = emptyList()
    var buttons: List<RecipeCollection> = emptyList()
        private set
    var listFiltering = false
        private set
    val buttonSqueeze = FloatArray(RecipeBookLayout.PER_PAGE)

    var search = ""
        private set
    private var lastSearch = ""
    var searchFocused = false
    var filterButton = book.isFiltering(menu.type)
        private set

    var clock = 0.0
    var lastPlaced: Int? = null
        private set
    var repeat: Pair<RecipeBookEntry, RecipeCollection>? = null
        private set
    var overlay: Overlay? = null
        private set

    private var revision = book.revision
    private var changes = -1
    private var index: Pair<Int, RecipeSearchIndex>? = null
    private var language = session.language
    private val searchIndexBuilder: (List<RecipeCollection>) -> RecipeSearchIndex = { collections ->
        val resolver = SlotDisplayResolver(session)
        RecipeSearchIndex(collections, { resolver.resolve(it.display.result) }, { stack -> RecipeBookCanvas.lines(stack, session).map { it.message } })
    }

    init {
        book.ghost = null
    }

    val ghost: GhostRecipe? get() = book.ghost?.takeIf { it.windowId == container.id }

    val spectator get() = session.player.gamemode == Gamemodes.SPECTATOR

    val cycle get() = (clock / 30.0).toInt()

    /** Lays the widget out for a screen of [width] × [height]. */
    fun layout(width: Int, height: Int) {
        this.width = width
        this.height = height
        wide = RecipeBookLayout.wide(width)
        panelX = RecipeBookLayout.panelX(width)
        panelY = RecipeBookLayout.panelY(height)
        shifted = visible && wide
        imageLeft = RecipeBookLayout.imageLeft(width, imageWidth, shifted)
        toggleX = imageLeft + toggle.x
        toggleY = height / 2 + toggle.y
        filterButton = book.isFiltering(type)
        if (visible) show()
    }

    private fun show() {
        filterButton = book.isFiltering(type)
        countItems()
        select()
        rebuildTabs()
        relist(false)
    }

    private fun setVisible(visible: Boolean) {
        this.visible = visible
        if (visible) show() else overlay = null
    }

    fun sendSettings() {
        session.connection.send(RecipeBookC2SP(RecipeBookC2SP.RecipeBooks.entries[type.ordinal], book.isOpen(type), book.isFiltering(type)))
    }

    /** The toggle button. */
    fun pressToggle() {
        sound()
        book.setOpen(type, !visible)
        visible = !visible
        if (!visible) overlay = null
        layout(width, height)
        sendSettings()
    }

    private fun hide() {
        book.setOpen(type, false)
        setVisible(false)
        sendSettings()
    }

    /** Once per client tick: the visibility check, the inventory counter and refreshes. */
    fun tick() {
        if (session.language !== language) {
            language = session.language
            invalidateSearch()
        }
        if (visible != book.isOpen(type)) {
            setVisible(book.isOpen(type))
            sendSettings()
        }
        if (visible && changes != session.player.items.inventory.changes) {
            countItems()
            select()
            if (revision == book.revision) relist(false)
        }
        poll()
    }

    /** Takes a refresh of the store. */
    fun poll() {
        val revision = book.revision
        if (revision == this.revision) return
        this.revision = revision
        select()
        if (!visible) return
        rebuildTabs()
        relist(false)
    }

    /** Rebuilds the available item counts. */
    fun countItems() {
        items.clear()
        val inventory = session.player.items.inventory
        changes = inventory.changes
        for (slot in PlayerInventory.MAIN_SLOTS_START until PlayerInventory.MAIN_SLOTS_START + PlayerInventory.MAIN_SLOTS) items.add(inventory.items[slot], true)
        if (type.furnace) {
            for (slot in 0..2) items.add(container[slot], false)
        } else {
            for (slot in 1..menu.width * menu.height) items.add(container[slot], true)
        }
    }

    /** Selection and craftability of this book's collections. */
    fun select() {
        for (category in type.categories) {
            for (collection in book.collections[category] ?: continue) collection.update(items, type, menu.width, menu.height)
        }
    }

    private fun collections(tab: Int) = book.collections(type, type.tabs[tab])

    private fun rebuildTabs() {
        val previous = selected.takeIf { it >= 0 }?.let { type.tabs[it] }
        tabs = type.tabs.filterIndexed { index, _ -> index == 0 || collections(index).any { it.hasSelected } }
        if (selected < 0 || previous !in tabs) {
            selected = 0
            relist(true)
        }
        val filtering = book.isFiltering(type)
        for ((index, category) in type.tabs.withIndex()) {
            if (category == null || category !in tabs) continue
            val highlighted = collections(index).any { collection -> collection.shown(filtering).any { book.isHighlighted(it.id) } }
            if (highlighted) tabSqueeze[index] = RecipeBookLayout.SQUEEZE
        }
    }

    /** Selects tab [index] of the book type's tabs. */
    fun selectTab(index: Int) {
        if (index == selected || type.tabs[index] !in tabs) return
        sound()
        selected = index
        relist(true)
    }

    private fun selectedShown() = tabs.indexOf(type.tabs.getOrNull(selected))

    /** Selects shown tab [index] of the current tab strip. */
    fun selectShownTab(index: Int) {
        if (index !in tabs.indices) return
        selectTab(type.tabs.indexOf(tabs[index]))
    }

    /** Moves the selection by [delta] shown tabs without wrapping; false when no tab lies there. */
    fun moveShownTab(delta: Int): Boolean {
        val index = selectedShown() + delta
        if (index !in tabs.indices) return false
        selectShownTab(index)
        return true
    }

    /** Moves the selection by [delta] shown tabs, wrapping. */
    fun cycleShownTab(delta: Int) {
        if (tabs.isNotEmpty()) selectShownTab(Math.floorMod(selectedShown() + delta, tabs.size))
    }

    /** Lists a page and marks shown highlights as seen. */
    fun relist(reset: Boolean, filtering: Boolean = book.isFiltering(type)) {
        if (selected < 0) return
        listFiltering = filtering
        val search = search
        val index = if (search.isEmpty()) null else searchIndex()
        listed = collections(selected).filter { collection ->
            collection.hasSelected && (index == null || index.matches(collection, search)) && (!filtering || collection.hasCraftable)
        }
        pages = RecipeBookLayout.pages(listed.size)
        if (reset || page >= pages) page = 0
        showPage()
    }

    private fun showPage() {
        buttons = listed.subList(minOf(page * RecipeBookLayout.PER_PAGE, listed.size), minOf((page + 1) * RecipeBookLayout.PER_PAGE, listed.size))
        for ((position, collection) in buttons.withIndex()) {
            for (entry in collection.shown(listFiltering)) {
                if (!book.unhighlight(entry.id)) continue
                session.connection.send(DisplayedRecipeC2SP(entry.id))
                buttonSqueeze[position] = RecipeBookLayout.SQUEEZE
            }
        }
    }

    fun changePage(delta: Int, click: Boolean = true) {
        val next = page + delta
        if (next < 0 || next >= pages) return
        if (click) sound()
        page = next
        showPage()
    }

    private fun searchIndex(): RecipeSearchIndex {
        index?.takeIf { it.first == book.revision }?.let { return it.second }
        return searchIndexBuilder(book.all).also { index = Pair(book.revision, it) }
    }

    /** Drops the search index so the next search rebuilds it. */
    fun invalidateSearch() {
        index = null
        if (visible && search.isNotEmpty() && selected >= 0) relist(false)
    }

    /** Typing in the search box. */
    fun setSearch(text: String) {
        search = text.take(MAX_SEARCH)
        val lower = search.lowercase(Locale.ROOT)
        ResourceReloadManager.applyPirateSpeak(session, lower)
        if (lower == lastSearch) return
        lastSearch = lower
        relist(false)
    }

    /** The filter button. */
    fun pressFilter() {
        sound()
        filterButton = !filterButton
        book.setFiltering(type, !book.isFiltering(type))
        sendSettings()
        relist(false, filterButton)
    }

    /** The entries a button shows and the one it currently displays. */
    fun shown(collection: RecipeCollection) = collection.shown(listFiltering)

    fun current(collection: RecipeCollection): RecipeBookEntry? {
        val shown = shown(collection)
        if (shown.isEmpty()) return null
        return shown[cycle % shown.size]
    }

    /** The stack a button displays from its current entry's [results]. */
    fun <T> displayed(collection: RecipeCollection, results: (RecipeBookEntry) -> List<T>): T? {
        val shown = shown(collection)
        if (shown.isEmpty()) return null
        val stacks = results(shown[cycle % shown.size])
        if (stacks.isEmpty()) return null
        return stacks[(cycle / shown.size) % stacks.size]
    }

    /** A button's tooltip stack and its trailing line key; null while the displayed stack is empty. */
    fun <T : Any> card(collection: RecipeCollection, hovered: Boolean, results: (RecipeBookEntry) -> List<T?>): Pair<T, String?>? {
        val stack = displayed(collection, results) ?: return null
        if (shown(collection).size <= 1) return Pair(stack, null)
        return Pair(stack, if (hovered) MORE_RECIPES else MORE_RECIPES_KEYBOARD)
    }

    /** The ghost stack shown in menu slot [slot] at the current cycle, or null. */
    fun ghostStack(slot: Int): ItemStack? {
        val stacks = ghost?.slots?.get(slot)?.takeIf { it.isNotEmpty() } ?: return null
        return stacks[cycle % stacks.size]
    }

    /** The ghost slots in draw order, from each slot's item position. */
    fun ghostDraws(largeResult: Boolean, position: (Int) -> Pair<Int, Int>?): List<GhostDraw> {
        val ghost = ghost ?: return emptyList()
        return ghost.slots.mapNotNull { (slot, stacks) ->
            if (stacks.isEmpty()) return@mapNotNull null
            val (x, y) = position(slot) ?: return@mapNotNull null
            val result = slot == ghost.result
            val under = if (result && largeResult) listOf(x - 4, y - 4, x + 20, y + 20) else listOf(x, y, x + 16, y + 16)
            GhostDraw(slot, x, y, under, stacks[cycle % stacks.size], result)
        }
    }

    /** A place request; [collection] judges craftability. */
    fun place(entry: RecipeBookEntry, collection: RecipeCollection, shift: Boolean) {
        if (!collection.isCraftable(entry) && lastPlaced == entry.id) return
        lastPlaced = entry.id
        repeat = Pair(entry, collection)
        book.ghost = null
        session.connection.send(CraftingRecipeC2SP(container.id, entry.id, shift))
        if (!wide) hide()
    }

    fun pressButton(position: Int, shift: Boolean) {
        val collection = buttons.getOrNull(position) ?: return
        val entry = current(collection) ?: return
        sound()
        place(entry, collection, shift)
    }

    fun openOverlay(position: Int, x: Int, y: Int) {
        if (overlay != null) return
        val collection = buttons.getOrNull(position) ?: return
        if (shown(collection).size <= 1) return
        val entries = collection.overlay(listFiltering)
        val placement = RecipeBookLayout.overlay(x, y, RecipeBookLayout.gridX(panelX), RecipeBookLayout.gridY(panelY), entries.size)
        overlay = Overlay(collection, entries, placement[0], placement[1], placement[2], placement[3], position)
        sound()
    }

    fun closeOverlay() {
        overlay = null
    }

    /** A press while the overlay is open: a left press on overlay button [index] places it, any other press closes the overlay. */
    fun pressOverlayAt(index: Int, left: Boolean, shift: Boolean) {
        val overlay = overlay ?: return
        if (left && index in overlay.entries.indices) pressOverlay(index, shift) else closeOverlay()
    }

    /** The page position of the recipe button under (x, y), or −1. */
    fun buttonAt(x: Int, y: Int): Int {
        for (position in buttons.indices) {
            val left = buttonX(position)
            val top = buttonY(position)
            if (x >= left && y >= top && x < left + RecipeBookLayout.BUTTON && y < top + RecipeBookLayout.BUTTON) return position
        }
        return -1
    }

    fun buttonX(position: Int) = RecipeBookLayout.gridX(panelX) + RecipeBookLayout.BUTTON * (position % 5)
    fun buttonY(position: Int) = RecipeBookLayout.gridY(panelY) + RecipeBookLayout.BUTTON * (position / 5)

    fun pressOverlay(index: Int, shift: Boolean) {
        val overlay = overlay ?: return
        val entry = overlay.entries.getOrNull(index) ?: return
        sound()
        place(entry, overlay.collection, shift)
    }

    /** The repeat-recipe key; false when there is nothing to repeat. */
    fun pressRepeat(shift: Boolean): Boolean {
        val (entry, collection) = repeat ?: return false
        sound()
        place(entry, collection, shift)
        return true
    }

    /** Escape: closes the overlay at any width, else hides a narrow book; true when consumed. */
    fun escape(): Boolean {
        if (!visible || spectator) return false
        if (overlay != null) {
            overlay = null
            return true
        }
        if (wide) return false
        hide()
        return true
    }

    /** A click on a menu slot. */
    fun slotClicked(slot: Int) {
        if (!menu.isCraftingSlot(slot)) return
        book.ghost = null
        lastPlaced = null
        if (!visible) return
        countItems()
        select()
        relist(false)
    }

    /** Advances the cycle clock and squeezes by [ticks] game ticks of one frame. */
    internal val squeezed get() = tabSqueeze.any { it > 0.0f } || buttonSqueeze.any { it > 0.0f }

    fun frame(ticks: Float, control: Boolean) {
        if (!visible) return
        if (!control) clock += ticks
        for (index in tabSqueeze.indices) tabSqueeze[index] = maxOf(0.0f, tabSqueeze[index] - ticks)
        for (index in buttonSqueeze.indices) buttonSqueeze[index] = maxOf(0.0f, buttonSqueeze[index] - ticks)
    }

    class Overlay(val collection: RecipeCollection, val entries: List<RecipeBookEntry>, val x: Int, val y: Int, val columns: Int, val rows: Int, val opener: Int) {
        val craftable: Set<Int> = entries.filter { collection.isCraftable(it) }.map { it.id }.toSet()
        var focus = 0
        val width get() = minOf(entries.size, columns) * RecipeBookLayout.BUTTON + 8
        val height get() = rows * RecipeBookLayout.BUTTON + 8

        fun isCraftable(entry: RecipeBookEntry) = entry.id in craftable

        fun buttonX(index: Int) = x + 4 + RecipeBookLayout.BUTTON * (index % columns)
        fun buttonY(index: Int) = y + 5 + RecipeBookLayout.BUTTON * (index / columns)

        /** The 24 × 24 overlay button under (x, y), or −1. */
        fun at(x: Int, y: Int) = entries.indices.firstOrNull { x >= buttonX(it) && y >= buttonY(it) && x < buttonX(it) + 24 && y < buttonY(it) + 24 } ?: -1
    }

    /** One ghost slot: the 0x30FF0000 fill [under] (x0, y0, x1, y1), [stack] at (x, y), the 0x30FFFFFF fill [over], then the count when [result]. */
    data class GhostDraw(val slot: Int, val x: Int, val y: Int, val under: List<Int>, val stack: ItemStack?, val result: Boolean) {
        val over: List<Int> get() = listOf(x, y, x + 16, y + 16)
    }

    /** Toggle button offsets: x from the image's left edge, y from the screen's vertical centre. */
    enum class ToggleAnchor(val x: Int, val y: Int) {
        INVENTORY(104, -22),
        CRAFTING(5, -49),
        FURNACE(20, -49),
        ;
    }

    companion object {
        const val MAX_SEARCH = 50
        const val MORE_RECIPES = "gui.recipebook.moreRecipes"
        const val MORE_RECIPES_KEYBOARD = "gui.recipebook.moreRecipes.keyboard"
        const val GHOST_UNDER = 0x30FF0000
        const val GHOST_OVER = 0x30FFFFFF

        /** The filter button tooltip. */
        fun filterTooltip(type: RecipeBookTypes, filtering: Boolean) = when {
            !filtering -> "gui.recipebook.toggleRecipes.all"
            type == RecipeBookTypes.CRAFTING -> "gui.recipebook.toggleRecipes.craftable"
            type == RecipeBookTypes.FURNACE -> "gui.recipebook.toggleRecipes.smeltable"
            type == RecipeBookTypes.BLAST_FURNACE -> "gui.recipebook.toggleRecipes.blastable"
            else -> "gui.recipebook.toggleRecipes.smokable"
        }

        /** The overlay button sprite. */
        fun overlaySprite(type: RecipeBookTypes, craftable: Boolean, highlighted: Boolean) = "recipe_book/${if (type.furnace) "furnace_overlay" else "crafting_overlay"}${if (craftable) "" else "_disabled"}${if (highlighted) "_highlighted" else ""}"

        /** The filter button sprite. */
        fun filterSprite(type: RecipeBookTypes, filtering: Boolean, highlighted: Boolean) = "recipe_book/${if (type.furnace) "furnace_filter" else "filter"}_${if (filtering) "enabled" else "disabled"}${if (highlighted) "_highlighted" else ""}"

        /** The page button sprite. */
        fun pageSprite(forward: Boolean, highlighted: Boolean) = "recipe_book/page_${if (forward) "forward" else "backward"}${if (highlighted) "_highlighted" else ""}"
    }
}
