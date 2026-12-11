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

package org.libreblock.gui.rendering.gui.gui.screen.container.creative

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.actions.types.DropFloatingContainerAction
import org.libreblock.data.container.actions.types.SlotCounts
import org.libreblock.data.container.creative.CreativeContents
import org.libreblock.data.container.creative.CreativeGrid
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeInventorySync
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.creative.CreativeTooltip
import org.libreblock.data.container.creative.SavedHotbars
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.stack.StackableItem
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasArea
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.dragged.Dragged
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.inventory.LocalInventoryScreen
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

/** The creative inventory screen (ui/creative-inventory; geometry from inventory/containers creative rules 1 to 10). */
class CreativeInventoryScreen(guiRenderer: GUIRenderer) : ContainerScreen<PlayerInventory>(guiRenderer, guiRenderer.context.requireSession().player.items.inventory, SLOTS) {
    private val session = context.requireSession()
    private val creative = session.player.items.creative
    private val operatorItemsTab = session.profiles.controls.interaction.operatorItemsTab
    private val atlas = guiRenderer.atlas[ATLAS]
    private val grid = CreativeGrid()
    private val cells = Array(CreativeGrid.COLUMNS * CreativeGrid.ROWS) { RawItemElement(guiRenderer, stack = null, parent = this) }
    private val highlight = ColorElement(guiRenderer, Vec2f(16, 16), RGBAColor(0xFF, 0xFF, 0xFF, 0x80))
    private val searchField = SearchField()
    private val title = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(shadow = false))
    private var shown: List<CreativeTabs> = emptyList()
    private var hovered = -1
    private var popper: ItemInfoPopper? = null
    private var scrolling = false
    private var suppressChar = false
    private var mouse = Vec2f.EMPTY
    private val selected get() = CreativeInventory.selected
    private val contents: CreativeContents get() = creative.contents!!
    override val customRenderer: Boolean get() = true

    init {
        creative.update(operatorItemsTab)
        containerElement.tooltip = { _, stack -> tooltip(stack, false) }
        searchField.parent = this
        highlight.parent = this
        title.parent = this
    }

    private val origin get() = Vec2f(((size.x - IMAGE.x) / 2).toInt().toFloat(), ((size.y - IMAGE.y) / 2).toInt().toFloat())

    override fun onOpen() {
        super.onOpen()
        if (!creative.infiniteMaterials) return switchToSurvival()
        creative.sync.attach()
        init()
    }

    override fun onClose() {
        creative.sync.detach()
        popper?.hide()
        super.onClose()
    }

    /** Rule 2: tab buttons are rebuilt from the shown tabs on every init. */
    private fun init() {
        shown = contents.shown
        select(CreativeInventory.init(contents), true)
    }

    /** A resize re-inits: tab buttons are rebuilt, the search text and start row are kept (rules 2 and 31). */
    override fun forceSilentApply() {
        super.forceSilentApply()
        cacheUpToDate = false
        if (!creative.sync.attached) return
        if (!creative.infiniteMaterials) return switchToSurvival()
        shown = contents.shown
        if (!contents.isShown(selected)) return select(CreativeTabs.DEFAULT)
        grid.refresh(entries(selected))
        updateCells()
    }

    private fun switchToSurvival() {
        context.queue += { guiRenderer.gui.open(LocalInventoryScreen) }
    }

    override fun tick() {
        super.tick()
        searchField.tick()
        if (!creative.infiniteMaterials) return switchToSurvival()
        if (!creative.update(operatorItemsTab)) return
        if (selected.type == CreativeTabs.Types.CATEGORY && !contents.isShown(selected)) return select(CreativeTabs.DEFAULT)
        grid.refresh(entries(selected, true))
        updateCells()
    }

    private fun entries(tab: CreativeTabs, refresh: Boolean = false): List<ItemStack?> = when (tab.type) {
        CreativeTabs.Types.CATEGORY -> contents[tab].items
        CreativeTabs.Types.SEARCH -> creative.search.search(searchField.value)
        CreativeTabs.Types.HOTBAR -> if (refresh) contents[tab].items else creative.hotbarEntries(SavedHotbars.DEFAULT, keyName(session, SAVE_ACTIVATOR), (0 until 9).map { keyName(session, hotbarKey(it)) })
        CreativeTabs.Types.INVENTORY -> emptyList()
    }

    private fun select(tab: CreativeTabs, init: Boolean = false) {
        val previous = selected
        CreativeInventory.selected = tab
        if (!init || previous != tab || tab != CreativeTabs.SEARCH) searchField.value = ""
        grid.set(entries(tab))
        containerElement.visible = if (tab == CreativeTabs.INVENTORY) ALL_SLOTS else HOTBAR_SLOTS
        updateCells()
    }

    private fun updateCells() {
        for (row in 0 until CreativeGrid.ROWS) for (column in 0 until CreativeGrid.COLUMNS) cells[column + row * CreativeGrid.COLUMNS].stack = grid[column, row]
        updatePopper()
        cacheUpToDate = false
    }

    private fun cell(index: Int) = if (index < 0 || selected == CreativeTabs.INVENTORY) null else grid[index % CreativeGrid.COLUMNS, index / CreativeGrid.COLUMNS]

    private fun tooltip(stack: ItemStack, gridCell: Boolean) = CreativeTooltip.extend(CreativeTooltip.base(stack, session), stack, selected, gridCell, contents, creative.search, session)

    private fun updatePopper() {
        popper?.hide()
        popper = null
        val stack = cell(hovered) ?: return
        popper = ItemInfoPopper(guiRenderer, mouse, stack, tooltip(stack, true)).apply { show() }
    }

    private fun tabPosition(tab: CreativeTabs) = Vec2f(
        if (tab.alignRight) IMAGE.x - TAB.x - (TAB_COLUMNS - 1 - tab.column) * (TAB.x + 1) else tab.column * (TAB.x + 1),
        if (tab.top) -28.0f else 132.0f,
    )

    private fun renderTab(tab: CreativeTabs, origin: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val position = origin + tabPosition(tab)
        val sprite = "tab_${if (tab.top) "top" else "bottom"}_${if (tab == selected) "selected" else "unselected"}_${(tab.column + 1).coerceIn(1, 7)}"
        AtlasImageElement(guiRenderer, atlas?.get(sprite)).render(position, consumer, options)
        val icon = session.registries.item[tab.icon] ?: return
        RawItemElement(guiRenderer, stack = ItemStack(icon), parent = null).render(position + Vec2f(5, if (tab.top) 9 else 7), consumer, options)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        background.render(Vec2f.EMPTY, consumer, options)
        val origin = offset + origin
        for (tab in shown) if (tab != selected) renderTab(tab, origin, consumer, options)
        val background = when (selected.type) {
            CreativeTabs.Types.SEARCH -> "tab_item_search"
            CreativeTabs.Types.INVENTORY -> "tab_inventory"
            else -> "tab_items"
        }
        AtlasImageElement(guiRenderer, atlas?.get(background)).render(origin, consumer, options)
        if (selected in shown) renderTab(selected, origin, consumer, options)
        if (selected.showTitle) {
            title.text = CreativeTooltip.translate(session, selected.translationKey).apply { setFallbackColor(ChatColors.DARK_GRAY) }
            title.render(origin + Vec2f(8, 6), consumer, options)
        }
        if (selected == CreativeTabs.SEARCH) searchField.render(origin + SEARCH, consumer, options)
        if (selected != CreativeTabs.INVENTORY) {
            for ((index, cell) in cells.withIndex()) {
                val position = origin + cellPosition(index)
                cell.render(position, consumer, options)
                if (index == hovered) highlight.render(position, consumer, options)
            }
        }
        if (selected.canScroll) {
            val sprite = if (grid.canScroll(selected)) "scroller" else "scroller_disabled"
            AtlasImageElement(guiRenderer, atlas?.get(sprite)).render(origin + Vec2f(175, 18 + (95 * grid.scroll).toInt()), consumer, options)
        }
        containerElement.render(origin, consumer, options)
    }

    private fun cellPosition(index: Int) = Vec2f(9 + (index % CreativeGrid.COLUMNS) * 18, 18 + (index / CreativeGrid.COLUMNS) * 18)

    private fun cellAt(local: Vec2f): Int {
        if (selected == CreativeTabs.INVENTORY) return -1
        val x = local.x - 9
        val y = local.y - 18
        if (x < 0 || y < 0 || x >= CreativeGrid.COLUMNS * 18 || y >= CreativeGrid.ROWS * 18) return -1
        return (x / 18).toInt() + (y / 18).toInt() * CreativeGrid.COLUMNS
    }

    private fun tabAt(local: Vec2f): CreativeTabs? = shown.firstOrNull { tab ->
        val position = tabPosition(tab)
        local.x >= position.x && local.y >= position.y && local.x < position.x + TAB.x && local.y < position.y + TAB.y
    }

    private fun inImage(local: Vec2f) = local.x >= 0 && local.y >= 0 && local.x < IMAGE.x && local.y < IMAGE.y
    private fun inBars(local: Vec2f) = local.x >= 0 && local.x < IMAGE.x && ((local.y >= -28 && local.y < 4) || (local.y >= 132 && local.y < 164))
    private fun inTrack(local: Vec2f) = selected.canScroll && local.x >= 175 && local.x < 189 && local.y >= 18 && local.y < 130
    private fun inDestroy(local: Vec2f) = selected == CreativeTabs.INVENTORY && local.x >= 173 && local.y >= 112 && local.x < 191 && local.y < 130

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val local = position - origin
        if (local.x < 0 || local.y < 0) return null
        return containerElement.getAt(local)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        mouse = absolute
        val local = position - origin
        if (scrolling) {
            grid.scroll = ((local.y - 18 - 7.5f) / 97.0f).coerceIn(0.0f, 1.0f)
            updateCells()
        }
        hover(cellAt(local))
        return super.onMouseMove(position, absolute)
    }

    override fun onDragMove(position: Vec2f, absolute: Vec2f, draggable: Dragged): Element? {
        mouse = absolute
        hover(cellAt(position - origin))
        super.onDragMove(position, absolute, draggable)
        return this
    }

    private fun hover(index: Int) {
        if (index == hovered) return
        hovered = index
        updatePopper()
        cacheUpToDate = false
    }

    override fun onMouseLeave(): Boolean {
        hover(-1)
        return super.onMouseLeave()
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        click(position, button, action) { super.onMouseAction(position, button, action, count) }
        return true
    }

    override fun onDragMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int, draggable: Dragged): Element? {
        click(position, button, action) { super.onDragMouseAction(position, button, action, count, draggable) }
        return this
    }

    private fun click(position: Vec2f, button: MouseButtons, action: MouseActions, fallback: () -> Unit) {
        val local = position - origin
        if (action == MouseActions.RELEASE) {
            if (button == MouseButtons.LEFT) {
                scrolling = false
                if (selected == CreativeTabs.SEARCH && (inImage(local) || inBars(local))) searchField.focused = true
            }
            return
        }
        if (action != MouseActions.PRESS) return
        tabAt(local)?.let { if (it != selected) select(it); return }
        if (button == MouseButtons.LEFT && inTrack(local)) {
            scrolling = grid.canScroll(selected)
            return
        }
        val cell = cellAt(local)
        if (cell >= 0) {
            clickCell(cell, button)
            if (selected == CreativeTabs.SEARCH) searchField.selectAll()
            return
        }
        if (inDestroy(local)) return destroy()
        if (selected == CreativeTabs.SEARCH && local.x >= SEARCH.x && local.y >= SEARCH.y && local.x < SEARCH.x + 80 && local.y < SEARCH.y + 9) {
            searchField.focused = true
            return
        }
        if (!inImage(local) && !inBars(local)) {
            if (container.floating == null) return
            val all = selected == CreativeTabs.INVENTORY || button == MouseButtons.LEFT
            container.execute(DropFloatingContainerAction(if (all) SlotCounts.ALL else SlotCounts.PART))
            return
        }
        fallback()
    }

    private fun maxStack(stack: ItemStack) = stack.components.maxStackSize ?: (stack.item as? StackableItem)?.maxStackSize ?: 1

    private fun locked(stack: ItemStack?) = stack != null && CreativeInventory.CREATIVE_SLOT_LOCK in stack.components.added

    /** Inventory/containers creative rules 6 and 7. */
    private fun clickCell(index: Int, button: MouseButtons) {
        val stack = cell(index)
        if (locked(stack)) return
        val carried = container.floating
        val shift = guiRenderer.isKeyDown(ModifierKeys.SHIFT)
        container.floating = when {
            button == MouseButtons.MIDDLE -> if (carried == null && stack != null) stack.copy(count = maxStack(stack)) else carried
            carried == null -> stack?.let { if (shift) it.copy(count = maxStack(it)) else it }
            stack != null && CreativeInventorySync.same(carried.copy(count = 1), stack.copy(count = 1)) -> when {
                shift -> carried.copy(count = maxStack(carried))
                button == MouseButtons.LEFT -> carried.copy(count = minOf(carried.count + 1, maxStack(carried)))
                else -> carried.with(count = carried.count - 1)
            }
            button == MouseButtons.LEFT -> null
            else -> carried.with(count = carried.count - 1)
        }
    }

    /** Rule 51. */
    private fun destroy() {
        if (!guiRenderer.isKeyDown(ModifierKeys.SHIFT)) {
            container.floating = null
            return
        }
        creative.sync.destroyAll()
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (!grid.canScroll(selected)) return false
        grid.scroll(scrollOffset.y)
        updateCells()
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.RELEASE) return true
        suppressChar = false
        val stack = cell(hovered)
        val typing = selected == CreativeTabs.SEARCH && searchField.focused
        val hotbar = HOTBAR_KEYS.indexOf(key)
        if (stack != null && !locked(stack) && (hotbar >= 0 || key == KeyCodes.KEY_F)) {
            container.items[if (hotbar >= 0) PlayerInventory.HOTBAR_OFFSET + hotbar else PlayerInventory.OFFHAND_SLOT] = stack.copy(count = maxStack(stack))
            creative.sync.broadcast()
            suppressChar = true
            return true
        }
        if (stack != null && !locked(stack) && key == KeyCodes.KEY_Q && !typing) {
            creative.sync.drop(stack.copy(count = if (guiRenderer.isKeyDown(ModifierKeys.CONTROL)) maxStack(stack) else 1))
            return true
        }
        if (typing) return searchField.onKey(key, type)
        if (key == KeyCodes.KEY_T && selected != CreativeTabs.SEARCH) {
            select(CreativeTabs.SEARCH)
            searchField.focused = true
            suppressChar = true
            return true
        }
        if (key == KeyCodes.KEY_E) {
            guiRenderer.gui.pop()
            return true
        }
        return super.onKey(key, type)
    }

    override fun onCharPress(char: Int): Boolean {
        if (suppressChar) {
            suppressChar = false
            return true
        }
        if (selected != CreativeTabs.SEARCH || !searchField.focused) return super.onCharPress(char)
        return searchField.onCharPress(char)
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    private fun search() {
        grid.set(entries(CreativeTabs.SEARCH))
        updateCells()
    }

    private inner class SearchField : TextInputElement(guiRenderer, maxLength = 50, background = null, onChangeCallback = {}) {
        var focused = true

        init {
            onChangeCallback = { search() }
            size = Vec2f(80, 9)
        }

        fun selectAll() {
            _pointer = value.length
            textElement.mark(0, value.length)
            forceApply()
        }
    }

    companion object {
        val ATLAS = minecraft("container/creative_inventory")
        private val IMAGE = Vec2f(195, 136)
        private val TAB = Vec2f(26, 32)
        private const val TAB_COLUMNS = 7
        private val SEARCH = Vec2f(82, 6)
        val SAVE_ACTIVATOR = libreblock("save_toolbar_activator")
        val LOAD_ACTIVATOR = libreblock("load_toolbar_activator")
        private val HOTBAR_KEYS = listOf(KeyCodes.KEY_1, KeyCodes.KEY_2, KeyCodes.KEY_3, KeyCodes.KEY_4, KeyCodes.KEY_5, KeyCodes.KEY_6, KeyCodes.KEY_7, KeyCodes.KEY_8, KeyCodes.KEY_9)
        private val ALL_SLOTS: (Int) -> Boolean = { true }
        private val HOTBAR_SLOTS: (Int) -> Boolean = { it in PlayerInventory.HOTBAR_OFFSET until PlayerInventory.HOTBAR_OFFSET + PlayerInventory.HOTBAR_SLOTS }

        /** Wrapped player inventory slots at their inventory tab positions (inventory/containers creative rule 6). */
        private val SLOTS = Int2ObjectOpenHashMap<AtlasArea>().apply {
            fun slot(id: Int, x: Int, y: Int) = put(id, AtlasArea(Vec2f(x, y), Vec2f(x + 17, y + 17)))
            slot(5, 54, 6); slot(6, 54, 33); slot(7, 108, 6); slot(8, 108, 33)
            slot(PlayerInventory.OFFHAND_SLOT, 35, 20)
            for (index in 0 until 27) slot(9 + index, 9 + (index % 9) * 18, 54 + (index / 9) * 18)
            for (index in 0 until 9) slot(PlayerInventory.HOTBAR_OFFSET + index, 9 + index * 18, 112)
        }

        fun hotbarKey(index: Int) = libreblock("hotbar_slot_${index + 1}")

        /** The display name of the first key of a binding, for example `C`. */
        fun keyName(session: PlaySession, binding: ResourceLocation): String {
            val code = session.profiles.controls.bindings[binding]?.action?.values?.flatten()?.firstOrNull() ?: return "?"
            return code.name.removePrefix("KEY_")
        }

        fun register(gui: GUIRenderer) {
            gui.atlas.load(ATLAS)
        }
    }
}
