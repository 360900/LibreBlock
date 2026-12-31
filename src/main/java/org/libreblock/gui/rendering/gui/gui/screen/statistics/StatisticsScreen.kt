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

package org.libreblock.gui.rendering.gui.gui.screen.statistics

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.language.LanguageUtil.translation
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.registries.statistics.StatisticFormatter
import org.libreblock.data.registries.statistics.StatisticsCounter
import org.libreblock.data.registries.statistics.StatisticsLists
import org.libreblock.data.registries.statistics.StatisticsLists.COLUMNS
import org.libreblock.data.registries.statistics.StatisticsLists.CUSTOM
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.gui.TickDrawn
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.SelectionList
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP

/** The statistics screen. */
class StatisticsScreen(guiRenderer: GUIRenderer) : Screen(guiRenderer), AbstractLayout<Element>, NarratableScreen, TickDrawn {
    private val session = context.requireSession()
    private val registries = session.registries
    private val counter = session.player.statistics ?: StatisticsCounter()
    private val done = ButtonElement(guiRenderer, translate("gui.done")) { guiRenderer.gui.pop() }
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null

    private val tabNames = listOf("stat.generalButton", "stat.itemsButton", "stat.mobsButton").map { translate(it) }
    private var initialized = false
    @Volatile
    private var received = false
    private enum class Focus { NONE, BAR, LIST, DONE }

    private var lists: List<StatisticsList>? = null
    private var tab = 0
    private var focus = Focus.NONE
        set(value) {
            if (field == value) return
            val was = field == Focus.DONE
            field = value
            if (was != (value == Focus.DONE)) {
                done.onFocusChange(value == Focus.DONE)
                cacheUpToDate = false
            }
        }
    private var mouse: Vec2f? = null
    /** The pointer where it can hover: nowhere under keyboard input. */
    private val pointer get() = mouse?.takeIf { !guiRenderer.widgetInput.inputType.isKeyboard }
    private var absolute = Vec2f.EMPTY
    private var tooltip: Popper? = null
    private var tooltipKey: Any? = null
    private val items: MutableMap<Item, RawItemElement?> = HashMap()

    init {
        done.parent = this
        done.size = Vec2f(200, 20)
    }

    private fun translate(key: String, vararg data: Any?) = session.language.forceTranslate(minecraft(key), *data)

    private val width get() = guiRenderer.scaledSize.x.toInt()
    private val height get() = guiRenderer.scaledSize.y.toInt()
    private val tabWidth get() = StatisticsLists.tabWidth(width)
    private val barX get() = StatisticsLists.tabBarX(width)
    private val rowLeft get() = StatisticsLists.rowLeft(width)
    private val doneX get() = ScreenSpec.frameX(width, 200)
    private val doneY get() = ScreenSpec.HeaderFooter(width, height).footerButtonY

    private fun applyInitialFocus() {
        focus = if (guiRenderer.widgetInput.inputType.isKeyboard) Focus.BAR else Focus.NONE
    }

    override fun onOpen() {
        super.onOpen()
        counter.listener = { received = true }
        applyInitialFocus()
        if (initialized) return
        initialized = true
        if (session.connection.active) session.connection.send(ClientActionC2SP(ClientActionC2SP.ClientActions.REQUEST_STATISTICS))
    }

    override fun onGuiResize() {
        lists?.forEach { it.scroll = it.scroll } // clamps
        applyInitialFocus()
    }

    override fun onClose() {
        super.onClose()
        hideTooltip()
        guiRenderer.releaseCursor(this)
        counter.listener = null
    }

    private fun load() {
        if (!received || lists != null) return
        lists = listOf(GeneralList(), ItemsList(), MobsList())
        tab = 0
        focus = Focus.BAR
    }

    private fun active(index: Int) = index == 0 || lists?.get(index)?.size?.let { it > 0 } == true

    override val narrationTitle get() = translate("gui.stats").plain

    /** The tab bar, the current list and the footer Done button at rank 1 (ui/narration 11, 23, 44). */
    override fun narratables(): List<NarratableEntry> {
        val mouse = pointer
        val hoveredTab = mouse?.let { tabAt(it.x, it.y) }
        val barFocused = focus == Focus.BAR
        val entries = ArrayList<NarratableEntry>()
        entries += NarratableEntry(tabNames, barFocused, hoveredTab != null) { output ->
            val index = WidgetNarration.narratedRow(output.trigger, hoveredTab, tab) ?: return@NarratableEntry
            WidgetNarration.tab(output, tabNames[index].plain, if (lists == null) output.tr("multiplayer.downloadingStats") else "", if (lists != null && !active(index)) output.tr("gui.stats.none_found") else null, index, tabNames.size, null, barFocused, PlatformInfo.OS == OSTypes.MAC)
        }
        lists?.get(tab)?.let { list ->
            val hovered = mouse?.let { list.indexAt(it.x, it.y) }
            entries += NarratableEntry(list, focus == Focus.LIST, hovered != null) { output ->
                val index = WidgetNarration.narratedRow(output.trigger, hovered, list.selected.takeIf { it >= 0 }) ?: return@NarratableEntry
                list.narrate(output, index, output.trigger != NarrationTriggers.KEYBOARD && hovered != null)
            }
        }
        val doneHovered = mouse != null && mouse.x >= doneX && mouse.y >= doneY && mouse.x < doneX + done.size.x && mouse.y < doneY + done.size.y
        entries += NarratableEntry.widget(done, focus == Focus.DONE, doneHovered, 1)
        return entries
    }

    private fun <T> AbstractRegistry<T>.indexed() = (0 until size).mapNotNull { id -> getOrNull(id)?.let { id to it } }

    private fun <T> AbstractRegistry<T>.ordered() = indexed().map { it.second }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        load()
        (consumer as? GuiMeshCache)?.framebuffer = Vec2f(context.window.size)
        val canvas = ScreenCanvas(guiRenderer, offset, consumer, options)
        canvas.tile(ScreenSprites.TAB_HEADER_BACKGROUND, 16, 16, 0, 0, width, 24)
        canvas.tile(ScreenSprites.IN_WORLD_MENU_BACKGROUND, 32, 32, 0, 24, width, height)
        canvas.tile(ScreenSprites.HEADER_SEPARATOR, 32, 2, 0, 22, barX, 24)
        canvas.tile(ScreenSprites.HEADER_SEPARATOR, 32, 2, barX + 3 * tabWidth, 22, width, 24)
        canvas.tile(ScreenSprites.FOOTER_SEPARATOR, 32, 2, 0, height - 33, width, height - 31)
        val lists = lists
        if (lists == null) loading(canvas) else lists[tab].draw(canvas)
        for (index in tabNames.indices) drawTab(canvas, index)
        done.render(offset + Vec2f(doneX, doneY), consumer, options)
    }

    private fun loading(canvas: ScreenCanvas) {
        GuiAnimation.mark()
        val top = 24 + (height - 33 - 24 - 28) / 2
        val message = translate("multiplayer.downloadingStats")
        canvas.text(message, (width - canvas.width(message)) / 2, top + 2)
        val dots = ChatComponent.of(StatisticsLists.loadingDots(System.nanoTime() / 1_000_000L))
        canvas.text(dots, (width - canvas.width(dots)) / 2, top + 28 - 11, StatisticsLists.NONE)
    }

    private fun tabRect(index: Int) = Rect(barX + index * tabWidth, 0, tabWidth, 24)

    private fun tabAt(x: Float, y: Float) = tabNames.indices.firstOrNull { tabRect(it).contains(x.toDouble(), y.toDouble()) }

    /** [rect] in window coordinates. */
    private fun widget(rect: Rect): Rect {
        val origin = absolute - (mouse ?: absolute)
        return Rect(rect.x + origin.x.toInt(), rect.y + origin.y.toInt(), rect.width, rect.height)
    }

    /** The hovered tab under mouse input, the selected tab of the focused bar under keyboard input. */
    private fun highlighted(index: Int) = guiRenderer.widgetInput.isHighlighted(mouse?.let { tabAt(it.x, it.y) } == index, focus == Focus.BAR && index == tab)

    private fun drawTab(canvas: ScreenCanvas, index: Int) {
        val x = barX + index * tabWidth
        val selected = index == tab
        val hovered = highlighted(index)
        canvas.sprite("widget/tab" + (if (selected) "_selected" else "") + (if (hovered) "_highlighted" else ""), x, 0, tabWidth, 24)
        if (selected) canvas.tile(ScreenSprites.MENU_BACKGROUND, 32, 32, x + 2, 2, x + tabWidth - 2, 24)
        val name = tabNames[index]
        val color = if (active(index)) HudCanvas.WHITE else INACTIVE
        val textWidth = canvas.label(name, x + 1, x + tabWidth - 1, if (selected) 0 else 3, 24, color, x + tabWidth / 2)
        if (selected) {
            val underline = minOf(textWidth, tabWidth - 4)
            val left = x + (tabWidth - underline) / 2
            canvas.fill(left, 22, left + underline, 23, color)
        }
    }

    private fun item(item: Item) = items.getOrPut(item) { ScreenCanvas.item(guiRenderer, ItemStackUtil.of(item, 1, session)) }

    private val blockItems: Map<Block, Item> by lazy {
        val map: MutableMap<Block, Item> = HashMap()
        for (block in registries.block.ordered()) {
            val item = BlockFlags[block.identifier]?.let { it.item ?: continue } ?: block.identifier
            registries.item[item]?.let { map[block] = it }
        }
        map
    }

    private val itemBlocks: Map<Item, Block> by lazy {
        val map: MutableMap<Item, Block> = HashMap()
        for ((block, item) in blockItems) if (block.identifier == item.identifier) map[item] = block
        for (block in registries.block.ordered()) blockItems[block]?.let { map.putIfAbsent(it, block) }
        map
    }

    /** One tab's list. */
    private abstract inner class StatisticsList(val entryHeight: Int, val selectable: Boolean) {
        abstract val size: Int
        var scroll = 0.0
            set(value) {
                field = value.coerceIn(0.0, max.toDouble())
            }
        var selected = -1
        val focused get() = focus == Focus.LIST
        var dragging = false
        val top = 24
        val bottom get() = height - 33
        val max get() = maxOf(0, size * entryHeight + 4 - (bottom - top))
        val barX get() = rowLeft + StatisticsLists.ROW_WIDTH + 8
        val handle get() = (((bottom - top) * (bottom - top)) / (size * entryHeight + 4)).coerceIn(32, maxOf(bottom - top - 8, 32))

        fun entryTop(index: Int) = top + 2 - scroll.toInt() + index * entryHeight

        fun indexAt(x: Float, y: Float): Int? {
            if (y < top || y >= bottom || x < rowLeft || x >= rowLeft + StatisticsLists.ROW_WIDTH) return null
            val index = Math.floorDiv(y.toInt() - entryTop(0), entryHeight)
            return index.takeIf { it in 0 until size }
        }

        fun draw(canvas: ScreenCanvas) {
            val clipped = canvas.clip(0, top, width, bottom - top)
            val hovered = pointer?.let { indexAt(it.x, it.y) }
            for (index in 0 until size) {
                val y = entryTop(index)
                if (y + entryHeight < top || y > bottom) continue
                if (selectable && (index == selected || index == hovered)) {
                    clipped.fill(rowLeft, y, rowLeft + StatisticsLists.ROW_WIDTH, y + entryHeight, if (index == selected && focused) HudCanvas.WHITE else StatisticsLists.NONE)
                    clipped.fill(rowLeft + 1, y + 1, rowLeft + StatisticsLists.ROW_WIDTH - 1, y + entryHeight - 1, BLACK)
                }
                val cy = y + 2
                drawEntry(clipped, index, rowLeft + 2, cy, rowLeft + StatisticsLists.ROW_WIDTH - 2, cy + (entryHeight - 4) / 2)
            }
            if (max <= 0) return
            canvas.sprite("widget/scroller_background", barX, top, 6, bottom - top)
            val handle = handle
            canvas.sprite("widget/scroller", barX, maxOf(top, top + scroll.toInt() * (bottom - top - handle) / max), 6, handle)
        }

        abstract fun drawEntry(canvas: ScreenCanvas, index: Int, cx: Int, cy: Int, cr: Int, cm: Int)

        open fun press(x: Float, y: Float): Boolean {
            if (max > 0 && x >= barX && x <= barX + 6 && y >= top && y < bottom) {
                dragging = true
                return true
            }
            val index = indexAt(x, y)
            if (index == null) {
                if (focus == Focus.LIST) focus = Focus.NONE
                return false
            }
            if (selectable) {
                focus = Focus.LIST
                select(index, guiRenderer.widgetInput.inputType.isKeyboard)
            } else {
                focus = Focus.NONE
            }
            return true
        }

        fun drag(y: Float, dy: Float) {
            if (!dragging) return
            scroll = when {
                y < top -> 0.0
                y > bottom -> max.toDouble()
                else -> scroll + dy * maxOf(1, max) / maxOf(1, bottom - top - handle)
            }
        }

        fun wheel(amount: Float) {
            scroll -= amount * (entryHeight / 2)
        }

        open fun tooltip(x: Float, y: Float): Pair<Any, () -> Popper>? = null

        open fun focusedTooltip(): Pair<Any, () -> Popper>? = null

        /** Selects row [index], scrolling it into view when [keyboard] or its content box is cut off. */
        protected fun select(index: Int, keyboard: Boolean) {
            selected = index
            SelectionList.reveal({ entryTop(index) }, { entryTop(index) + entryHeight }, top, bottom, keyboard) { scroll += it }
        }

        /** Focus entered downward or forward, else upward or backward: a kept selection stays, otherwise the first or last row is picked. */
        open fun enter(down: Boolean) {
            if (size > 0) select(if (selected in 0 until size) selected else if (down) 0 else size - 1, true)
        }

        /** Up and Down select the neighbouring row; past either end and on Left or Right selection and focus drop and navigation goes on. */
        open fun key(key: KeyCodes): Boolean {
            val (next, exit) = when (key) {
                KeyCodes.KEY_UP -> Pair((if (selected < 0) size else selected) - 1, Focus.BAR)
                KeyCodes.KEY_DOWN -> Pair(selected + 1, Focus.DONE)
                KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> Pair(-1, Focus.NONE)
                else -> return false
            }
            if (next in 0 until size) {
                select(next, true)
            } else {
                selected = -1
                focus = exit
            }
            return true
        }

        open fun rowTitle(output: NarrationOutput, index: Int): String? = null

        /** Narrates row [index], the hovered row when [pointed], else the selected one. */
        open fun narrate(output: NarrationOutput, index: Int, pointed: Boolean) = WidgetNarration.selectionList(output, rowTitle(output, index), index, size, focused)
    }

    private inner class GeneralList : StatisticsList(14, true) {
        private val entries = StatisticsLists.general(registries.customStatistic.indexed().map { (id, statistic) -> Triple(id, translate(StatisticsLists.customKey(statistic.namespace, statistic.path)), StatisticFormatter.of(statistic)) }) { it.second.message }
        override val size get() = entries.size

        override fun rowTitle(output: NarrationOutput, index: Int) = entries[index].let { (id, name, formatter) -> RowNarration.generalStat(output, name.plain, ChatComponent.of(formatter.format(counter[CUSTOM, id])).plain) }

        override fun drawEntry(canvas: ScreenCanvas, index: Int, cx: Int, cy: Int, cr: Int, cm: Int) {
            val (id, name, formatter) = entries[index]
            val color = StatisticsLists.rowColor(index)
            canvas.text(name, cx + 2, cm - 4, color)
            val value = ChatComponent.of(formatter.format(counter[CUSTOM, id]))
            canvas.text(value, cr - canvas.width(value) - 4, cm - 4, color)
        }
    }

    private inner class ItemsList : StatisticsList(22, false) {
        private val sort = StatisticsLists.Sort()
        private var rows = StatisticsLists.items(registries.item.ordered(), registries.block.ordered(), counter::get, blockItems::get, registries.item[minecraft("air")])
        private val shownTooltips = HashSet<Item>()
        private var column = 0
        private val focusedColumn get() = column.takeIf { focused && selected == 0 }
        override val size get() = if (rows.isEmpty()) 0 else rows.size + 1

        private fun tooltipHint(item: Item): String? {
            val stack = ItemStackUtil.of(item, 1, session) ?: return null
            return ContainerTooltips.buildLines(session, stack, ContainerGUIManager.advancedTooltips).drop(1).joinToString("\n") { it.plain }.takeIf { it.isNotEmpty() }
        }

        /** A widget-row list: the header's column button under the pointer when the header is the hovered row, else its focused one; or the item of a row, only over its slot when [pointed]. */
        override fun narrate(output: NarrationOutput, index: Int, pointed: Boolean) {
            val column = if (index != 0) null else if (pointed) mouse?.let { buttonAt(it.x, it.y) } else focusedColumn
            val widget: ((NarrationOutput) -> Unit)? = when {
                index > 0 && pointed && mouse?.let { slotAt(it.x, it.y) } == null -> null
                index > 0 -> { it ->
                    val item = rows[index - 1]
                    WidgetNarration.item(it, session.language.forceTranslate(item.translationKey).plain, if (item in shownTooltips) tooltipHint(item) else null)
                }
                column != null -> { it -> RowNarration.statColumn(it, columnName(column).plain, column == focusedColumn) }
                else -> null
            }
            WidgetNarration.widgetRow(output, widget, column ?: 0, if (index == 0) COLUMNS.size else 1, index, size)
        }

        private fun columnName(column: Int) = translate("stat_type.${COLUMNS[column].first.namespace}.${COLUMNS[column].first.path}")

        private fun button(column: Int) = Rect(rowLeft + 2 + StatisticsLists.columnX(column) - 18, entryTop(0) + 3, 18, 18)

        private fun buttonAt(x: Float, y: Float): Int? {
            if (y < this.top || y >= bottom) return null
            return COLUMNS.indices.firstOrNull { button(it).contains(x.toDouble(), y.toDouble()) }
        }

        private fun slot(index: Int) = Rect(rowLeft + 2, entryTop(index) + 2, 18, 18)

        private fun slotAt(x: Float, y: Float): Item? {
            val index = indexAt(x, y)?.takeIf { it > 0 } ?: return null
            if (!slot(index).contains(x.toDouble(), y.toDouble())) return null
            return rows[index - 1]
        }

        override fun drawEntry(canvas: ScreenCanvas, index: Int, cx: Int, cy: Int, cr: Int, cm: Int) {
            if (index == 0) return header(canvas, cx, cy)
            val item = rows[index - 1]
            val hovered = pointer?.let { slotAt(it.x, it.y) }
            if (hovered == item || (focused && selected == index)) shownTooltips += item
            canvas.sprite("container/slot", cx, cy, 18, 18)
            canvas.item(item(item), cx + 1, cy + 1)
            val color = StatisticsLists.rowColor(index)
            for (column in COLUMNS.indices) {
                val text = ChatComponent.of(if (column == 0) itemBlocks[item]?.let { StatisticFormatter.DEFAULT.format(counter[StatisticsLists.MINED, it]) } ?: translate("stats.none").message else StatisticFormatter.DEFAULT.format(counter[COLUMNS[column].first, item]))
                canvas.text(text, cx + StatisticsLists.columnX(column) - canvas.width(text), cm - 4, color)
            }
        }

        private fun header(canvas: ScreenCanvas, cx: Int, cy: Int) {
            val hovered = pointer?.let { buttonAt(it.x, it.y) }
            for ((column, entry) in COLUMNS.withIndex()) {
                val x = cx + StatisticsLists.columnX(column) - 18
                canvas.sprite(if (column == hovered || column == focusedColumn) "container/slot" else "statistics/header", x, cy + 1, 18, 18)
                canvas.sprite(entry.second, x, cy + 1, 18, 18)
            }
            val column = sort.column ?: return
            canvas.sprite(if (sort.direction > 0) "statistics/sort_up" else "statistics/sort_down", cx + StatisticsLists.columnX(column) - 36, cy + 1, 18, 18)
        }

        override fun press(x: Float, y: Float): Boolean {
            val column = buttonAt(x, y) ?: return super.press(x, y)
            focus = Focus.LIST
            selected = 0
            this.column = column
            sortBy(column)
            return true
        }

        private fun sortBy(column: Int) {
            WidgetSound.playClick(guiRenderer)
            sort.click(column)
            rows = sort.sort(rows, { item, it -> StatisticsLists.itemKey(it, item, itemBlocks[item], counter::get) }, registries.item::getId)
        }

        /** Header buttons and item slots are widget rows: Up and Down keep the widget index, Left and Right stop at the row ends. */
        private fun focusRow(index: Int, column: Int) {
            select(index, true)
            this.column = minOf(column, if (index == 0) COLUMNS.size - 1 else 0)
        }

        override fun enter(down: Boolean) {
            if (size > 0) focusRow(if (down) 0 else size - 1, if (down) 0 else COLUMNS.size - 1)
        }

        override fun key(key: KeyCodes): Boolean {
            if (selected !in 0 until size) return false
            when (key) {
                KeyCodes.KEY_UP -> if (selected > 0) focusRow(selected - 1, column) else return false
                KeyCodes.KEY_DOWN -> if (selected < size - 1) focusRow(selected + 1, column) else focus = Focus.DONE
                KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> if (selected == 0) column = (column + if (key == KeyCodes.KEY_LEFT) -1 else 1).coerceIn(0, COLUMNS.size - 1)
                KeyCodes.KEY_ENTER, KeyCodes.KEY_SPACE, KeyCodes.KEY_KP_ENTER -> if (selected == 0) sortBy(column) else return false
                else -> return false
            }
            return true
        }

        override fun focusedTooltip(): Pair<Any, () -> Popper>? {
            if (!focused || selected !in 0 until size) return null
            if (selected == 0) return Pair(Focus.LIST to column, { TextPopper(guiRenderer, absolute, columnName(column), widget = widget(button(column))) })
            val stack = ItemStackUtil.of(rows[selected - 1], 1, session) ?: return null
            val slot = slot(selected)
            return Pair(Focus.LIST to stack.item, { ItemInfoPopper(guiRenderer, absolute, stack, widget = widget(slot)) })
        }

        override fun tooltip(x: Float, y: Float): Pair<Any, () -> Popper>? {
            buttonAt(x, y)?.let { column -> return Pair(column, { TextPopper(guiRenderer, absolute, columnName(column), widget = widget(button(column))) }) }
            val item = slotAt(x, y) ?: return null
            val stack = ItemStackUtil.of(item, 1, session) ?: return null
            return Pair(item, { ItemInfoPopper(guiRenderer, absolute, stack) })
        }
    }

    private inner class MobsList : StatisticsList(36, true) {
        private val rows = StatisticsLists.mobs(registries.entityType.ordered(), counter::get).map { row(it) }
        override val size get() = rows.size

        override fun rowTitle(output: NarrationOutput, index: Int) = RowNarration.mobStat(output, rows[index][1].first.plain, rows[index][2].first.plain)

        private fun row(type: EntityType): List<Pair<ChatComponent, Int>> {
            val name = session.language.forceTranslate(type.translationKey ?: type.identifier.translation("entity"))
            val kills = counter[StatisticsLists.KILLED, type]
            val killedBy = counter[StatisticsLists.KILLED_BY, type]
            val (killsKey, killsColor) = StatisticsLists.mobLine("killed", kills)
            val (killedByKey, killedByColor) = StatisticsLists.mobLine("killed_by", killedBy)
            return listOf(
                Pair(name, HudCanvas.WHITE),
                Pair(if (kills == 0) translate(killsKey, name) else translate(killsKey, kills, name), killsColor),
                Pair(if (killedBy == 0) translate(killedByKey, name) else translate(killedByKey, name, killedBy), killedByColor),
            )
        }

        override fun drawEntry(canvas: ScreenCanvas, index: Int, cx: Int, cy: Int, cr: Int, cm: Int) {
            val (name, kills, killedBy) = rows[index]
            canvas.text(name.first, cx + 2, cy + 1, name.second)
            canvas.text(kills.first, cx + 12, cy + 11, kills.second)
            canvas.text(killedBy.first, cx + 12, cy + 20, killedBy.second)
        }
    }

    private fun selectTab(index: Int) {
        if (index == tab || !active(index)) return
        WidgetSound.playClick(guiRenderer)
        tab = index
        if (focus == Focus.LIST) focus = Focus.NONE // the focused row left with its list
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes) = key(key, type).also { if (type != KeyChangeTypes.RELEASE) updateTooltip() }

    private fun key(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE && tabKey(key)) return true
        if (type == KeyChangeTypes.RELEASE) return super<AbstractLayout>.onKey(key, type)
        val list = lists?.get(tab)
        when (focus) {
            Focus.DONE -> {
                when (key) {
                    KeyCodes.KEY_UP -> {
                        focus = if (list != null) Focus.LIST else Focus.BAR
                        list?.enter(false)
                        return true
                    }
                    KeyCodes.KEY_TAB -> {
                        cycleFocus(guiRenderer.isKeyDown(ModifierKeys.SHIFT))
                        return true
                    }
                    else -> return done.onKey(key, type)
                }
            }
            Focus.BAR -> {
                when (key) {
                    KeyCodes.KEY_TAB -> {
                        cycleFocus(guiRenderer.isKeyDown(ModifierKeys.SHIFT))
                        return true
                    }
                    KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> {
                        val next = if (key == KeyCodes.KEY_LEFT) tab - 1 downTo 0 else tab + 1 until tabNames.size
                        next.firstOrNull { active(it) }?.let { selectTab(it) }
                        return true
                    }
                    KeyCodes.KEY_DOWN -> {
                        focus = if (list != null) Focus.LIST else Focus.DONE
                        list?.enter(true)
                        return true
                    }
                    KeyCodes.KEY_ENTER, KeyCodes.KEY_SPACE, KeyCodes.KEY_KP_ENTER -> {
                        selectTab(tab)
                        return true
                    }
                    else -> Unit
                }
            }
            Focus.LIST -> {
                if (list != null) {
                    if (list.key(key)) return true
                    if (key == KeyCodes.KEY_TAB) {
                        cycleFocus(guiRenderer.isKeyDown(ModifierKeys.SHIFT))
                        return true
                    }
                    if (key == KeyCodes.KEY_UP) {
                        focus = Focus.BAR
                        return true
                    }
                }
            }
            Focus.NONE -> when (key) {
                KeyCodes.KEY_TAB -> {
                    cycleFocus(guiRenderer.isKeyDown(ModifierKeys.SHIFT))
                    return true
                }
                KeyCodes.KEY_UP -> {
                    focus = Focus.DONE
                    return true
                }
                KeyCodes.KEY_DOWN, KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> {
                    focus = Focus.BAR
                    return true
                }
                else -> Unit
            }
        }
        return super<AbstractLayout>.onKey(key, type)
    }

    private fun cycleFocus(backwards: Boolean) {
        val order = if (lists != null) listOf(Focus.BAR, Focus.LIST, Focus.DONE) else listOf(Focus.BAR, Focus.DONE)
        val index = order.indexOf(focus)
        focus = if (index < 0) {
            if (backwards) order.last() else order.first()
        } else {
            order[Math.floorMod(index + if (backwards) -1 else 1, order.size)]
        }
        if (focus == Focus.LIST) lists?.get(tab)?.enter(!backwards)
    }

    /** Control with a digit selects that tab, Control with Tab the next active or, with Shift, the previous one. */
    private fun tabKey(key: KeyCodes): Boolean {
        if (!guiRenderer.isKeyDown(ModifierKeys.shortcut())) return false
        val count = tabNames.size
        if (key == KeyCodes.KEY_TAB) {
            val delta = if (guiRenderer.isKeyDown(ModifierKeys.SHIFT)) -1 else 1
            (1 until count).map { Math.floorMod(tab + delta * it, count) }.firstOrNull { active(it) }?.let { selectTab(it) }
            return true
        }
        val digit = when (key) {
            in KeyCodes.KEY_0..KeyCodes.KEY_9 -> key.ordinal - KeyCodes.KEY_0.ordinal
            in KeyCodes.KEY_KP_0..KeyCodes.KEY_KP_9 -> key.ordinal - KeyCodes.KEY_KP_0.ordinal
            else -> return false
        }
        selectTab(minOf(Math.floorMod(digit - 1, 10), count - 1))
        return true
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val x = position.x - doneX
        val y = position.y - doneY
        if (x < 0 || y < 0 || x >= done.size.x || y >= done.size.y) return null
        return Pair(done, Vec2f(x, y))
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        move(position, absolute)
        return super<AbstractLayout>.onMouseEnter(position, absolute)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        val previous = mouse
        move(position, absolute)
        if (guiRenderer.widgetInput.releaseMissed) lists?.get(tab)?.dragging = false
        if (previous != null && guiRenderer.pointerDrags) lists?.get(tab)?.drag(position.y, position.y - previous.y)
        updateTooltip()
        return super<AbstractLayout>.onMouseMove(position, absolute)
    }

    private fun move(position: Vec2f, absolute: Vec2f) {
        mouse = position
        this.absolute = absolute
        val tab = tabAt(position.x, position.y)
        guiRenderer.requestCursor(this, when {
            tab == null || tab == this.tab -> null
            active(tab) -> CursorShapes.HAND
            else -> CursorShapes.NOT_ALLOWED
        })
    }

    override fun onMouseLeave(): Boolean {
        mouse = null
        hideTooltip()
        guiRenderer.releaseCursor(this)
        return super<AbstractLayout>.onMouseLeave()
    }

    /** The focused widget's tooltip under keyboard input wins over the hovered one. */
    private fun updateTooltip() {
        val next = lists?.get(tab)?.takeIf { guiRenderer.widgetInput.inputType.isKeyboard }?.focusedTooltip() ?: hoverTooltip()
        if (next?.first == tooltipKey && (next == null) == (tooltip == null)) return
        hideTooltip()
        next ?: return
        tooltipKey = next.first
        tooltip = next.second().apply { show() }
    }

    private fun hoverTooltip(): Pair<Any, () -> Popper>? {
        val mouse = pointer ?: return null
        val tab = tabAt(mouse.x, mouse.y) ?: return lists?.get(this.tab)?.tooltip(mouse.x, mouse.y)
        return if (lists == null || active(tab)) null else Pair(tab, { TextPopper(guiRenderer, absolute, translate("gui.stats.none_found"), widget = widget(tabRect(tab))) })
    }

    private fun hideTooltip() {
        tooltip?.hide()
        tooltip = null
        tooltipKey = null
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        val list = lists?.get(tab)
        if (action == MouseActions.RELEASE) list?.dragging = false
        if (action == MouseActions.PRESS && button == MouseButtons.LEFT) {
            tabAt(position.x, position.y)?.let {
                focus = Focus.BAR
                selectTab(it)
                updateTooltip()
                return true
            }
            if (list?.press(position.x, position.y) == true) {
                if (focus == Focus.BAR || focus == Focus.DONE) focus = Focus.NONE
                updateTooltip()
                return true
            }
        }
        return super<AbstractLayout>.onMouseAction(position, button, action, count)
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        lists?.get(tab)?.wheel(scrollOffset.y)
        updateTooltip()
        return true
    }

    companion object {
        private const val BLACK = 0xFF000000.toInt()
        private const val INACTIVE = 0xFFA0A0A0.toInt()

        fun open(guiRenderer: GUIRenderer) = guiRenderer.gui.push(StatisticsScreen(guiRenderer))
    }
}
