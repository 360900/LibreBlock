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
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.ClientContainer
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerItems
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeSearch
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.creative.CreativeTooltip
import org.libreblock.data.container.creative.SavedHotbars
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.SlotNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.protocol.network.session.play.PlaySession

/** Creative inventory picker menu, window id 0 (spec inventory/containers, Creative inventory; contents and slot sync from ui/creative-inventory). */
class CreativeMenu(session: PlaySession, val playerInventory: PlayerInventory, private val operatorItemsTab: Boolean = false) : Container(session, PlayerInventory.TYPE, null, PlayerInventory.CONTAINER_ID), ClientContainer {
    val creative = session.player.items.creative
    val gridItems = ContainerItems(lock)
    var entries: List<ItemStack?> = emptyList()
    var tab: CreativeTabs = CreativeTabs.DEFAULT
        private set
    var scroll: Float = 0.0f
    var destroySlot: MenuSlot? = null
        private set
    var searchText = ""
    override var floating: ItemStack?
        get() = playerInventory.floating
        set(value) {
            playerInventory.floating = value
            playerInventory.picked = value
        }
    internal var searchResult: CreativeSearch.Result? = null
        private set

    /** The tab buttons as built on the last init (open or resize): a content rebuild leaves them until the next one (ui/creative-inventory rules 2 and 12). */
    var shownTabs: List<CreativeTabs> = emptyList()
        private set

    init {
        creative.update(operatorItemsTab)
        selectTab(creative.contents?.let { CreativeInventory.init(it) } ?: CreativeTabs.DEFAULT)
        shownTabs = contents.shown
    }

    val contents get() = creative.contents!!

    /** Resize or reload relayout (ui/gaps A2): rebuild the buttons and rerun the current query (rules 2 and 31). */
    fun initTabs() {
        shownTabs = contents.shown
        if (tab !in shownTabs) return selectTab(CreativeInventory.init(contents))
        // A pending tab rebuild reruns the query on tick; clamping now would lose the start row (rules 12, 31).
        if (tab == CreativeTabs.SEARCH && !creative.parameters(operatorItemsTab).matches(contents.parameters)) return
        refreshEntriesInPlace(if (tab == CreativeTabs.SEARCH) defaultItems(tab) else entries)
    }

    val canScroll: Boolean get() = tab.canScroll && entries.size > 45

    fun startRow(): Int {
        if (!canScroll) return 0
        if (scroll.isNaN()) return 0
        return ContainerFormulas.creativeStartRow(scroll, entries.size)
    }

    fun selectTab(next: CreativeTabs, items: List<ItemStack?> = defaultItems(next)) {
        if (next != CreativeTabs.SEARCH) searchResult = null
        tab = next
        CreativeInventory.selected = next
        entries = items
        scroll = 0.0f
        rebuildSlots()
        refreshGrid()
    }

    /** The selected tab's item list (ui/creative-inventory rules 4, 31 and 43). */
    fun defaultItems(tab: CreativeTabs): List<ItemStack?> = when (tab.type) {
        CreativeTabs.Types.CATEGORY -> contents[tab].items
        CreativeTabs.Types.SEARCH -> creative.search.query(searchText).also { searchResult = it }.entries
        CreativeTabs.Types.HOTBAR -> creative.hotbarEntries(SavedHotbars.DEFAULT, CreativeScreen.keyName(session, CreativeScreen.SAVE_ACTIVATOR), (0 until 9).map { CreativeScreen.keyName(session, CreativeScreen.hotbarKey(it)) })
        CreativeTabs.Types.INVENTORY -> emptyList()
    }

    fun rebuildSlots() {
        beforeSlotRebuild?.invoke()
        slots.clear()
        slotRebuilds++
        destroySlot = null
        if (tab == CreativeTabs.INVENTORY) {
            val inv = playerInventory.slots
            val armorPos = arrayOf(54 to 6, 54 to 33, 108 to 6, 108 to 33)
            for (i in 0 until 4) {
                val orig = inv[PlayerInventory.ARMOR_OFFSET + i]
                add(WrappedSlot(orig, armorPos[i].first, armorPos[i].second))
            }
            for (row in 0 until 3) for (col in 0 until 9) {
                val orig = inv[PlayerInventory.MAIN_SLOTS_START + col + row * 9]
                add(WrappedSlot(orig, 9 + col * 18, 54 + row * 18))
            }
            for (col in 0 until 9) {
                val orig = inv[PlayerInventory.HOTBAR_OFFSET + col]
                add(WrappedSlot(orig, 9 + col * 18, 112))
            }
            add(WrappedSlot(inv[PlayerInventory.OFFHAND_SLOT], 35, 20))
            destroySlot = add(object : MenuSlot(ContainerItems(lock), 0, 173, 112, SlotSection.DESTROY_ITEM) {
                override fun mayPlace(stack: ItemStack) = false
            })
        } else {
            for (row in 0 until 5) for (col in 0 until 9) {
                add(CreativeGridSlot(this, col + row * 9, 9 + col * 18, 18 + row * 18))
            }
            for (col in 0 until 9) {
                val orig = playerInventory.slots[PlayerInventory.HOTBAR_OFFSET + col]
                add(WrappedSlot(orig, 9 + col * 18, 112))
            }
        }
        changed()
    }

    fun refreshGrid() {
        if (tab == CreativeTabs.INVENTORY) return
        val row0 = startRow()
        for (i in 0 until 45) {
            gridItems[i] = entries.getOrNull(i + row0 * 9)
        }
        changed()
    }

    /** Refreshes [entries] keeping the current start row (Creative rule 10.7 and edge case). */
    fun refreshEntriesInPlace(next: List<ItemStack?>) {
        val oldStart = startRow()
        entries = next
        val rows = ContainerFormulas.creativeRows(entries.size)
        scroll = when {
            rows < 0 -> 0.0f
            rows == 0 -> if (oldStart == 0) Float.NaN else 1.0f
            else -> (oldStart.toFloat() / rows).coerceIn(0.0f, 1.0f)
        }
        refreshGrid()
    }

    /** Re-runs the search for [text]: the scroll resets to 0 (ui/creative-inventory rule 31). */
    fun search(text: String) {
        searchText = text
        selectTab(CreativeTabs.SEARCH)
    }

    /** A tab or search index rebuild refreshes the selected tab (rules 11–12, 37). */
    fun update(operatorItemsTab: Boolean) {
        val rebuilt = creative.update(operatorItemsTab)
        val searchChanged = tab == CreativeTabs.SEARCH && searchResult?.revision !== creative.search.revision
        if (!rebuilt && !searchChanged) return
        if (tab.type == CreativeTabs.Types.CATEGORY && !contents.isShown(tab)) return selectTab(CreativeTabs.DEFAULT)
        if (tab != CreativeTabs.INVENTORY) refreshEntriesInPlace(if (tab == CreativeTabs.SEARCH) defaultItems(tab) else contents[tab].items)
    }

    fun scrollWheel(amount: Double): Boolean {
        if (!canScroll) return false
        scroll = ContainerFormulas.creativeWheel(scroll.takeUnless { it.isNaN() } ?: 0.0f, amount, entries.size) ?: return false
        refreshGrid()
        return true
    }

    fun scrollStep(deltaRows: Int): Boolean {
        if (!canScroll) return false
        val rows = ContainerFormulas.creativeRows(entries.size)
        val cur = scroll.takeUnless { it.isNaN() } ?: 0.0f
        val next = (cur + deltaRows.toFloat() / rows).coerceIn(0.0f, 1.0f)
        if (next == cur) return false
        scroll = next
        refreshGrid()
        return true
    }

    override fun canDragTo(slot: MenuSlot) = slot !is CreativeGridSlot
    override fun canTakeForPickAll(slot: MenuSlot) = slot !is CreativeGridSlot

    override fun quickMove(index: Int): ItemStack? {
        if (tab == CreativeTabs.INVENTORY) return (slots[index] as? WrappedSlot)?.let { playerInventory.quickMove(it.wrapped.index) }
        if (index in 45 until 54) slots[index].stack = null
        return null
    }

    override fun drop(stack: ItemStack) {
        creative.sync.drop(stack)
    }

    /** A click from the screen's press, release and drag model (click rules 4 to 6 and 14 to 16) on menu index [index], −999 outside. */
    fun creativeClick(index: Int, button: Int, mode: Int) = creativeClick(slots.getOrNull(index), button, mode, index == OUTSIDE)

    /** Handles a creative click (Creative rules 6 and 7; ui/creative-inventory rules 49 to 53) without sending ContainerClickC2SP. */
    fun creativeClick(slot: MenuSlot?, button: Int, mode: Int, outside: Boolean) {
        val sync = creative.sync
        if (mode == QUICK_CRAFT) {
            super.click(slot?.index ?: OUTSIDE, button, mode)
            if (button and 3 == 2) sync.broadcast()
            return
        }
        val extra = (mode == PICKUP || mode == QUICK_MOVE) && button != 0 && button != 1
        if (outside) {
            if (extra) return
            val carried = floating ?: return
            val dropAll = tab == CreativeTabs.INVENTORY || button == 0
            if (!sync.drop(if (dropAll) carried else carried.with(count = 1)!!)) return
            floating = if (dropAll) null else carried.with(count = carried.count - 1)
            changed()
            return
        }
        if (slot == null) return

        if (slot === destroySlot) {
            if (mode == QUICK_MOVE) sync.destroyAll() else floating = null
            changed()
            return
        }

        if (slot is CreativeGridSlot) {
            if (extra || !slot.mayPickup()) return
            val stack = slot.stack
            val carried = floating
            when (mode) {
                SWAP -> {
                    if (stack == null) return
                    val target = if (button == OFFHAND_BUTTON) PlayerInventory.OFFHAND_SLOT else if (button in 0 until 9) PlayerInventory.HOTBAR_OFFSET + button else return
                    playerInventory.slots[target].stack = stack.with(count = ItemRules.maxStackSize(stack))
                    sync.broadcast()
                }
                CLONE -> if (carried == null && stack != null) floating = stack.with(count = ItemRules.maxStackSize(stack))
                THROW -> if (stack != null && (button == 0 || button == 1)) sync.drop(stack.with(count = if (button == 0) 1 else ItemRules.maxStackSize(stack))!!)
                QUICK_MOVE -> when {
                    carried == null -> if (stack != null) floating = stack.with(count = ItemRules.maxStackSize(stack))
                    stack != null && ItemRules.same(carried, stack) -> floating = carried.with(count = ItemRules.maxStackSize(carried))
                    else -> floating = if (button == 0) null else carried.with(count = carried.count - 1)
                }
                PICKUP -> when {
                    carried == null -> if (stack != null) floating = stack.with(count = stack.count)
                    stack != null && ItemRules.same(carried, stack) -> floating = if (button == 0) carried.with(count = minOf(carried.count + 1, ItemRules.maxStackSize(carried))) else carried.with(count = carried.count - 1)
                    else -> floating = if (button == 0) null else carried.with(count = carried.count - 1)
                }
            }
            changed()
            return
        }

        if (mode == THROW && slot is WrappedSlot) return throwWrapped(slot, button)
        super.click(slot.index, button, mode)
        sync.broadcast()
    }

    /** The drop key on a wrapped slot (ui/creative-inventory rules 52 and 53). */
    private fun throwWrapped(slot: WrappedSlot, button: Int) {
        if (button != 0 && button != 1) return
        val stack = slot.stack ?: return
        val inventoryTab = tab == CreativeTabs.INVENTORY
        val count = if (button == 0) 1 else if (inventoryTab) minOf(stack.count, ItemRules.maxStackSize(stack)) else stack.count
        val sync = creative.sync
        if (!sync.drop(stack.with(count = count)!!)) return
        val rest = stack.with(count = stack.count - count)
        slot.stack = rest
        if (inventoryTab) sync.send(slot.wrapped.index, rest) else sync.broadcast()
        changed()
    }

    class CreativeGridSlot(private val menu: CreativeMenu, storage: Int, x: Int, y: Int) : MenuSlot(menu.gridItems, storage, x, y, SlotSection.CONTAINER) {
        override fun mayPlace(stack: ItemStack) = false
        override fun mayPickup(): Boolean {
            val s = stack ?: return true
            if (ItemRules.has(menu.session, s, ItemRules.CREATIVE_SLOT_LOCK)) return false
            return ItemRules.enabled(menu.session, s)
        }
    }

    class WrappedSlot(val wrapped: MenuSlot, x: Int, y: Int) : MenuSlot(wrapped.items, wrapped.storage, x, y, wrapped.section, wrapped.icon, wrapped.limit) {
        override val icon get() = wrapped.icon
        override val active get() = wrapped.active
        override fun mayPlace(stack: ItemStack) = wrapped.mayPlace(stack)
        override fun mayPickup() = wrapped.mayPickup()
        override fun maxStackSize(stack: ItemStack, most: Int) = wrapped.maxStackSize(stack, most)
    }
}

/** Creative inventory picker screen: 195 x 136, the shown tabs, search, scrollbar, active effects (spec Creative inventory). */
class CreativeScreen(gui: GUIRenderer, playerInventory: PlayerInventory) : ContainerScreen<CreativeMenu>(
    gui,
    run {
        val session = playerInventory.session
        CreativeMenu(session, playerInventory, session.profiles.controls.interaction.operatorItemsTab)
    },
    195,
    136,
) {
    override val drawInventoryLabel get() = false
    override val showEffects get() = true
    override val drawTitle get() = container.tab.showTitle

    private val operatorItemsTab = session.profiles.controls.interaction.operatorItemsTab
    private var searchFocused = false
        set(value) {
            field = value
            search.model.setFocused(value)
        }
    private val search = ContainerEditBox(80, 9, 50, GlyphWidths.of(gui.context)).apply { model.listener = { if (it != container.searchText) updateSearch(it) }; model.compositions = gui.preedit }
    private var draggingScrollbar = false
    override val editBoxes get() = listOf(search)

    val searchText get() = container.searchText

    override fun screenTitle(): ChatComponent = CreativeTooltip.translate(session, CreativeTabs.TITLE)
    override fun drawnTitle(): ChatComponent = CreativeTooltip.translate(session, container.tab.translationKey)
    override fun creativeTooltip(slot: MenuSlot?): Boolean = slot is CreativeMenu.CreativeGridSlot

    private fun visibleTabs(): List<CreativeTabs> = container.shownTabs

    override fun addExtraTabStops() {
        tabOrder.add(TOP_BAR_STOP, 0) { if (container.tab.top) container.tab else null }
        tabOrder.add(BOTTOM_BAR_STOP, 0) { if (!container.tab.top) container.tab else null }
        tabOrder.add(SEARCH_STOP, 0) { if (container.tab == CreativeTabs.SEARCH) SEARCH_STOP else null }
    }

    /** Another screen opened over this one: the search box capturing text input loses focus (spec ui/gaps A1). */
    override fun onHide() {
        super.onHide()
        if (!stale) container.creative.sync.detach()
        if (!searchFocused) return
        searchFocused = false
        if (tabOrder.focused === SEARCH_STOP) tabOrder.clearFocus()
    }

    override fun onOpen() {
        super.onOpen()
        if (stale) return
        container.creative.sync.attach()
        focusSearch()
    }

    /** The search box takes the focus on its tab, whatever the last input. */
    private fun focusSearch() {
        if (container.tab != CreativeTabs.SEARCH) return
        searchFocused = true
        tabOrder.focus(SEARCH_STOP)
    }

    override fun onFocusMoved(prev: Any?, next: Any?) {
        super.onFocusMoved(prev, next)
        searchFocused = next === SEARCH_STOP
    }

    override fun onClose() {
        if (!stale) container.creative.sync.detach()
        super.onClose()
    }

    override fun onResize() {
        if (toSurvival()) return
        container.initTabs()
        super.onResize()
        focusSearch()
    }

    override fun onTick() {
        if (toSurvival()) return
        container.update(operatorItemsTab)
    }

    /** Without infinite materials the survival inventory replaces this screen on init or tick. */
    private fun toSurvival(): Boolean {
        if (ContainerGUIManager.creative(session)) return false
        context.queue += { ContainerGUIManager.setContainer(guiRenderer) }
        return true
    }

    private fun selectTab(tab: CreativeTabs) {
        container.searchText = ""
        search.model.setValue("")
        searchFocused = tab == CreativeTabs.SEARCH
        container.selectTab(tab)
        rebuildTabOrder()
        if (searchFocused) tabOrder.focus(SEARCH_STOP)
    }

    private fun updateSearch(text: String) {
        container.search(text)
        rebuildTabOrder()
        if (searchFocused) tabOrder.focus(SEARCH_STOP)
    }

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        val tabs = visibleTabs()
        for (tab in tabs.sortedByDescending { it.top }) if (tab != container.tab) drawTab(canvas, tab, false)

        val bg = when (container.tab.type) {
            CreativeTabs.Types.SEARCH -> "creative_inventory/tab_item_search"
            CreativeTabs.Types.INVENTORY -> "creative_inventory/tab_inventory"
            else -> "creative_inventory/tab_items"
        }
        canvas.background(bg, left, top, 0, 0, imageWidth, imageHeight)
        drawPlan(canvas, scrollbarPlan(container, left, top))
        if (container.tab in tabs) drawTab(canvas, container.tab, true)
        modelRect(container.tab)?.let { drawEntity(canvas, session.player, it[0], it[1], it[2], it[3], 20.0f, 0.0625f, mouseX, mouseY) }
    }

    override fun drawWidgets(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        if (container.tab == CreativeTabs.SEARCH) {
            search.draw(canvas.hud, left + 82, top + 6, HudCanvas.WHITE)
        }
    }

    private fun drawTab(canvas: ContainerSprites.Canvas, tab: CreativeTabs, selected: Boolean) {
        val tx = left + tabX(tab)
        val ty = top + tabY(tab)
        canvas.sprite(tabSprite(tab, selected), tx, ty, 26, 32)
        val icon = session.registries.item[tab.icon]?.let { ItemStackUtil.of(it) } ?: return
        drawItem(canvas, icon, tx + 5, ty + if (tab.top) 9 else 7, decorations = false)
    }

    override val narratesOnResize get() = true

    /** The tab bar without the current tab is no Tab stop, but stays a candidate, in its bar order, while the pointer is over one of its tabs. */
    override fun narratables(): List<NarratableEntry> {
        val entries = super.narratables()
        val bar = if (keyboardInput) null else tabAt(mouseX, mouseY)?.let { if (it.top) TOP_BAR_STOP else BOTTOM_BAR_STOP }
        if (bar == null || entries.any { it.element === bar }) return entries
        val entry = stopNarratable(bar, 0) ?: return entries
        val other = entries.indexOfFirst { it.element === TOP_BAR_STOP || it.element === BOTTOM_BAR_STOP }
        val at = if (other < 0) 0 else if (bar === TOP_BAR_STOP) other else other + 1
        return entries.toMutableList().apply { add(at, entry) }
    }

    /** The two named tab bars and the search box (ui/narration 38). */
    override fun stopNarratable(id: Any, rank: Int): NarratableEntry? {
        if (id === SEARCH_STOP) return NarratableEntry(id, textFieldFocused, !keyboardInput && inSearch(mouseX, mouseY), rank) { WidgetNarration.editBox(it, it.tr("itemGroup.search"), container.searchText) }
        if (id !== TOP_BAR_STOP && id !== BOTTOM_BAR_STOP) return super.stopNarratable(id, rank)
        val top = id === TOP_BAR_STOP
        val tabs = visibleTabs().filter { it.top == top }
        val focused = tabOrder.focused === container.tab
        val hovered = if (keyboardInput) null else tabAt(mouseX, mouseY)?.takeIf { it in tabs }
        return NarratableEntry(id, focused, hovered != null, rank) { output ->
            val tab = WidgetNarration.narratedRow(output.trigger, hovered, container.tab.takeIf { it in tabs }) ?: return@NarratableEntry
            val bar = output.tr(if (top) "narration.tab_navigation.top" else "narration.tab_navigation.bottom")
            WidgetNarration.tab(output, CreativeTooltip.translate(session, tab.translationKey).plain, "", null, tabs.indexOf(tab), tabs.size, bar, focused)
        }
    }

    /** Picker cells, the destroy slot and the player slots a tab shows (ui/narration 28, 38). */
    override fun slotTitle(output: NarrationOutput, slot: MenuSlot, group: String, position: String?): String {
        val contents = slot.stack?.let { narrationStack(output, it).narration }
        return when {
            slot is CreativeMenu.CreativeGridSlot -> SlotNarration.creativeTitle(output, contents, CreativeTooltip.translate(session, container.tab.translationKey).plain, container.startRow(), slot.storage, container.entries.size)
            slot === container.destroySlot -> output.tr("inventory.binSlot")
            else -> SlotNarration.title(output, contents, ((slot as? CreativeMenu.WrappedSlot)?.wrapped ?: slot).narrationName?.let { output.tr(it) } ?: group, position)
        }
    }

    override fun slotUsage(output: NarrationOutput, slot: MenuSlot, focused: Boolean): String? {
        val carried = container.floating
        if (slot === container.destroySlot) return SlotNarration.destroyUsage(output, focused, carried?.let { narrationStack(output, it) })
        if (slot !is CreativeMenu.CreativeGridSlot) return super.slotUsage(output, slot, focused)
        val stack = slot.stack
        val same = carried != null && stack != null && carried.item == stack.item && carried.components == stack.components
        return SlotNarration.creativeUsage(output, focused, carried?.let { narrationStack(output, it) }, same, carried != null && carried.count < ItemRules.maxStackSize(carried)) { super.slotUsage(output, slot, focused) }
    }

    override fun slotHint(slot: MenuSlot) = if (slot === container.destroySlot) null else super.slotHint(slot)

    override fun emptySlotTooltip(slot: MenuSlot): List<ChatComponent>? {
        if (slot === container.destroySlot) return listOf(session.language.tr("inventory.binSlot"))
        return null
    }

    override fun extraSlotTooltipLines(slot: MenuSlot, stack: ItemStack): List<ChatComponent> = tooltipExtras(container, slot, stack)

    override fun drawExtraTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int): Boolean {
        val tab = tooltipButton(tabOrder.focused as? CreativeTabs, tabAt(mouseX.toDouble(), mouseY.toDouble())) ?: return false
        ContainerTooltips.drawButton(canvas, listOf(CreativeTooltip.translate(session, tab.translationKey)), mouseX, mouseY, bounds(tab, 26, 32), keyboardInput)
        return true
    }

    override fun widgetPosition(focused: Any) = when {
        focused is CreativeTabs -> Pair(left + tabX(focused), top + tabY(focused))
        focused === SEARCH_STOP -> Pair(left + 82, top + 6)
        else -> super.widgetPosition(focused)
    }

    override fun requestedCursor(): CursorShapes? = scrollbarCursor(container, draggingScrollbar, mouseX.toInt() - left, mouseY.toInt() - top)

    private fun inSearch(x: Double, y: Double) = x >= left + 82 && x < left + 162 && y >= top + 6 && y < top + 15

    private fun tabAt(x: Double, y: Double) = visibleTabs().firstOrNull { tab ->
        val tx = left + tabX(tab)
        val ty = top + tabY(tab)
        x >= tx && x < tx + 26 && y >= ty && y < ty + 32
    }

    override fun isOutside(x: Double, y: Double): Boolean {
        if (!super.isOutside(x, y)) return false
        val bars = x >= left && x < left + imageWidth && ((y >= top - 28 && y < top + 4) || (y >= top + 132 && y < top + 164))
        return !bars
    }

    override fun onScreenMousePress(x: Double, y: Double, button: Int, mods: ContainerInput.Modifiers): Boolean {
        tabAt(x, y)?.let {
            if (button == 0 && it != container.tab) selectTab(it)
            return true
        }
        if (button == 0 && scrollbarTrack(container, x - left, y - top)) {
            if (container.canScroll) draggingScrollbar = true
            return true
        }
        if (container.tab == CreativeTabs.SEARCH) {
            val inSearch = inSearch(x, y)
            if (inSearch) {
                focusSearch()
                search.press(x, mods.shift, pressCount)
                return true
            }
            if (slotAt(x, y) is CreativeMenu.CreativeGridSlot) search.selectAll()
        }
        return false
    }

    override fun onScreenMouseMove(x: Double, y: Double) {
        if (!draggingScrollbar || !guiRenderer.pointerDrags) return
        container.scroll = ContainerFormulas.creativeDrag(y, top)
        container.refreshGrid()
    }

    override fun onScreenMouseRelease(x: Double, y: Double, button: Int) {
        if (button != 0) return
        draggingScrollbar = false
        if (!isOutside(x, y)) focusSearch()
    }

    override fun onScreenScroll(x: Double, y: Double, dx: Double, dy: Double): Boolean = container.scrollWheel(dy)

    override fun sendClick(slot: Int, button: Int, mode: Int) = container.creativeClick(slot, button, mode)

    override val textFieldFocused get() = container.tab == CreativeTabs.SEARCH && searchFocused

    override fun onTextFieldKey(key: KeyCodes, repeat: Boolean, mods: ContainerInput.Modifiers): Boolean {
        if (container.tab != CreativeTabs.SEARCH || !searchFocused) return false
        val swap = ContainerGUIManager.swapButton(guiRenderer, key)
        if (swap != null && swap in 0 until 9 && container.floating == null) {
            val slot = hoveredSlot
            if (slot != null && (slot !is CreativeMenu.CreativeGridSlot || slot.stack != null)) {
                container.creativeClick(slot, swap, Container.SWAP, false)
                ignoringText = true
                suppressChar = true
                return true
            }
        }
        if (key == KeyCodes.KEY_TAB) {
            searchFocused = false
            return false
        }
        if (key == KeyCodes.KEY_ESCAPE) return false
        return search.key(key, repeat, mods, context.window.layoutKey(key), PlatformInfo.OS == OSTypes.MAC)
    }

    override fun onScreenKey(key: KeyCodes, repeat: Boolean, mods: ContainerInput.Modifiers): Boolean {
        if (ContainerGUIManager.bound(guiRenderer, ContainerGUIManager.CHAT, key) && container.tab != CreativeTabs.SEARCH) {
            selectTab(CreativeTabs.SEARCH)
            suppressChar = true
            ignoringText = true
            return true
        }
        return arrowScroll(container, focusedSlot, key)
    }

    private var suppressChar = false
    private var ignoringText = false

    override fun onKeyEvent() {
        ignoringText = false
        suppressChar = false
    }

    /** Statement 10.1 of spec other/gaps-8: only on the search tab and not while ignoring text input. */
    override fun onScreenComposition(composition: Composition?): Boolean {
        if (!composes(container.tab == CreativeTabs.SEARCH, ignoringText) || !searchFocused) return false
        search.model.preedit.receive(composition)
        return true
    }

    override fun onSlotKeyPress(key: KeyCodes, repeat: Boolean, focused: MenuSlot?, hovered: MenuSlot?, mods: ContainerInput.Modifiers, time: Long, selection: Boolean, swap: Int?, drop: Boolean, pickItem: Boolean) {
        val target = hovered ?: focused
        if (swap != null && container.floating == null && target != null) {
            container.creativeClick(target, swap, Container.SWAP, false)
            return
        }
        input.keyPress(key, repeat, focused, hovered, mods, time, selection, drop = drop, pickItem = pickItem)
    }

    override fun onScreenChar(char: Int): Boolean {
        if (suppressChar) {
            suppressChar = false
            return true
        }
        if (container.tab != CreativeTabs.SEARCH || !searchFocused) return false
        search.model.onChar(char)
        return true
    }

    companion object {
        private val TOP_BAR_STOP = Any()
        private val BOTTOM_BAR_STOP = Any()
        private val SEARCH_STOP = Any()
        private val MODEL_RECT = intArrayOf(73, 6, 105, 49)
        val SAVE_ACTIVATOR = libreblock("save_toolbar_activator")
        val LOAD_ACTIVATOR = libreblock("load_toolbar_activator")

        fun hotbarKey(index: Int) = libreblock("hotbar_slot_${index + 1}")

        /** Statement 10.1 of spec other/gaps-8: compositions pass only on the search tab while text input is not ignored. */
        fun composes(searchTab: Boolean, ignoring: Boolean) = searchTab && !ignoring

        /** The display name of the first key of a binding, for example `C`. */
        fun keyName(session: PlaySession, binding: ResourceLocation) = KeyDisplayNames.of(session, binding)

        /** Tab button position relative to the image (Creative rule 2). */
        fun tabX(tab: CreativeTabs) = if (!tab.alignRight) tab.column * 27 else 195 - 26 - (6 - tab.column) * 27
        fun tabY(tab: CreativeTabs) = if (tab.top) -28 else 132

        fun tabSprite(tab: CreativeTabs, selected: Boolean) = "container/creative_inventory/tab_${if (tab.top) "top" else "bottom"}_${if (selected) "selected" else "unselected"}_${(tab.column + 1).coerceIn(1, 7)}"

        /** The blue tab lines and dark purple tag lines inserted after the name (ui/creative-inventory rule 38). */
        fun tooltipExtras(menu: CreativeMenu, slot: MenuSlot, stack: ItemStack): List<ChatComponent> =
            CreativeTooltip.extend(listOf(ChatComponent.EMPTY), stack, menu.tab, slot is CreativeMenu.CreativeGridSlot, menu.contents, menu.searchResult?.visible.orEmpty(), menu.session).drop(1)

        /** Whether the image-relative point is in the scrollbar track 175 ≤ x < 189, 18 ≤ y < 130 on a tab that allows a scrollbar (creative rule 10.5). */
        fun scrollbarTrack(menu: CreativeMenu, x: Double, y: Double) = menu.tab.canScroll && x >= 175.0 && x < 189.0 && y >= 18.0 && y < 130.0

        /** The 12 × 15 thumb at (175, 18 + trunc(95 × s)), disabled when the grid cannot scroll; nothing on the inventory tab (creative rule 10.5). */
        fun scrollbarPlan(menu: CreativeMenu, left: Int, top: Int): List<Draw.Sprite> {
            if (!menu.tab.canScroll) return emptyList()
            val scroll = menu.scroll.takeUnless { it.isNaN() } ?: 0.0f
            val sprite = if (menu.canScroll) "container/creative_inventory/scroller" else "container/creative_inventory/scroller_disabled"
            return listOf(Draw.Sprite(sprite, left + 175, top + ContainerFormulas.creativeThumb(scroll), 12, 15))
        }

        /** The cursor the scrollbar requests for the whole-pixel image-relative mouse (creative rule 10.5). */
        fun scrollbarCursor(menu: CreativeMenu, dragging: Boolean, x: Int, y: Int): CursorShapes? {
            if (!scrollbarTrack(menu, x.toDouble(), y.toDouble())) return null
            return when {
                dragging -> CursorShapes.VERTICAL_RESIZE
                menu.canScroll -> CursorShapes.HAND
                else -> CursorShapes.NOT_ALLOWED
            }
        }

        /** The arrow keys on a focused grid cell: down in visible row 3 or 4 and up in row 0 or 1 scroll by one row; consumed only when s changed (creative rule 10.4). */
        fun arrowScroll(menu: CreativeMenu, focused: MenuSlot?, key: KeyCodes): Boolean {
            if (focused !is CreativeMenu.CreativeGridSlot || !menu.canScroll) return false
            val row = focused.index / 9
            if (key == KeyCodes.KEY_DOWN && row >= 3) return menu.scrollStep(1)
            if (key == KeyCodes.KEY_UP && row <= 1) return menu.scrollStep(-1)
            return false
        }

        /** The player model rectangle (73, 6) to (105, 49), only on the inventory tab (Screen chrome). */
        fun modelRect(tab: CreativeTabs): IntArray? = if (tab == CreativeTabs.INVENTORY) MODEL_RECT.copyOf() else null
    }
}
