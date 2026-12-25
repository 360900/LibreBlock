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


package org.libreblock.gui.rendering.gui.elements.layout

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.NarratableRow
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.FocusDirection
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.SelectionList
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import kotlin.math.floor

interface WidgetRow {
    val widgets: List<Element>
    fun widgetAt(position: Vec2f): Element?
    val rowKey: Any? get() = null
}

/**
 * Vertical list of [items] in rows of [rowHeight] with a scrollbar; menus give it the height left over via [fit].
 * With a [rowWidth] it is a selection list of ui/widgets statements 70 and 73: centred rows, the list background across the GUI width, separators and the bar at row right + 8.
 */
class ScrollListElement(guiRenderer: GUIRenderer, val rowHeight: Float, private val rowWidth: Int? = null) : Element(guiRenderer), AbstractLayout<Element>, MouseCapturing {
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null

    private val atlas get() = guiRenderer.atlas.getOrNull(ATLAS)
    private val bar = ScrollArea(0, 0, 0, 0)
    /** List height in GUI pixels; the list fills the height it is given (ui/widgets statement 73) */
    private var height = rowHeight.toInt() + 2 * PADDING
    private val rows get() = maxOf(1, (height - 2 * PADDING) / rowHeight.toInt())
    private var grab: Float? = null
    private var overBar = false
    private var mouse: Pair<Vec2f, Vec2f>? = null

    private val widgetRows get() = items.isNotEmpty() && items.all { it is WidgetRow }

    var items: List<Element> = emptyList()
        set(value) {
            onMouseLeave()
            val old = focusedWidget
            val oldRow = rowOf(old)
            val oldData = items.getOrNull(oldRow) as? WidgetRow
            val oldKey = oldData?.rowKey
            val oldColumn = oldData?.widgets?.indexOf(old) ?: -1
            val kept = old != null && value.any { it is WidgetRow && old in it.widgets }
            field = value
            for (item in value) item.parent = this
            if (old != null && !kept) {
                old.onFocusChange(false)
                focusedWidget = null
                if (focused && widgetRows) {
                    val row = if (oldKey != null) value.indexOfFirst { it is WidgetRow && it.rowKey == oldKey } else oldRow
                    val widgets = (value.getOrNull(row) as? WidgetRow)?.widgets
                    val column = if (oldColumn >= 0 && widgets != null) oldColumn.coerceAtMost(widgets.lastIndex) else -1
                    if (column >= 0) focusWidget(widgets?.getOrNull(column), reveal = false)
                }
            }
            scroll = scroll
            forceSilentApply()
        }

    /** Scroll amount in GUI pixels, ui/widgets statement 68 */
    private var scroll = 0.0
        set(value) {
            field = value.coerceIn(0.0, maxScroll.toDouble())
            cacheUpToDate = false
        }
    private val contentHeight get() = (items.size * rowHeight).toInt() + 2 * PADDING
    private val maxScroll get() = maxOf(0, contentHeight - height)
    private val inset = if (rowWidth == null) 0.0f else SCROLLBAR_WIDTH + BAR_GAP
    private val itemWidth get() = rowWidth?.toFloat() ?: maxOf(0.0f, size.x - SCROLLBAR_WIDTH - SCROLLBAR_MARGIN)

    override val isCapturingMouse get() = grab != null
    override val canFocus get() = items.isNotEmpty() && items.all { it is NarratableRow || it is WidgetRow }

    /** Selects a row or none; set by lists of selectable rows, which Up and Down then move through */
    var onSelect: ((Element?) -> Unit)? = null
    var focused = false
        private set

    var focusedWidget: Element? = null
        private set

    /** Never lower than [minimum], by default one row; a screen that fixes what is below the list passes 0. */
    fun fit(height: Float, minimum: Int = rowHeight.toInt() + 2 * PADDING) {
        this.height = maxOf(height.toInt(), minimum)
        scroll = scroll
        forceSilentApply()
    }

    /** Top of the row at [index] relative to the list top, ui/widgets statement 73 */
    fun entryTop(index: Int) = PADDING - scroll.toInt() + (index * rowHeight).toInt()

    /** Whether the row at [index] overlaps the list, edges included (ui/widgets statement 73) */
    fun isVisible(index: Int) = entryTop(index) + rowHeight >= 0 && entryTop(index) <= height

    /** Scrolls [item] into view in keyboard mode or when its content box is cut off */
    fun reveal(item: Element, keyboard: Boolean = guiRenderer.widgetInput.inputType.isKeyboard) {
        val index = items.indexOf(item).takeIf { it >= 0 } ?: return
        SelectionList.reveal({ entryTop(index) }, { entryTop(index) + rowHeight.toInt() }, 0, height, keyboard) { scroll += it }
    }

    private fun select(item: Element?) {
        onSelect?.invoke(item)
        item?.let { reveal(it, true) }
    }

    private val selectedIndex get() = items.indexOfFirst { (it as? NarratableRow)?.rowSelected == true }.takeIf { it >= 0 }

    override val dropsFocusOnArrowExit get() = onSelect != null

    override fun onFocusChange(focused: Boolean) {
        this.focused = focused
        if (widgetRows && !focused) focusWidget(null)
        for (item in items) item.cacheUpToDate = false
        cacheUpToDate = false
    }

    /** Entering with no selection picks the first row, or the last when moving up or back; a kept selection is scrolled into view. */
    override fun onFocusNavigation(event: FocusNavigationEvent) {
        if (onSelect != null) {
            selectedIndex?.let { return reveal(items[it], true) }
            select(items[SelectionList.entered(event, items.size)])
            return
        }
        if (!widgetRows) return
        val (row, last) = when (event) {
            is FocusNavigationEvent.Tab -> if (event.forward) 0 to false else items.lastIndex to true
            is FocusNavigationEvent.Arrow -> when (event.direction) {
                FocusDirection.UP -> items.lastIndex to true
                FocusDirection.DOWN -> 0 to false
                FocusDirection.LEFT -> 0 to true
                FocusDirection.RIGHT -> 0 to false
            }
            FocusNavigationEvent.Initial -> 0 to false
        }
        focusWidget(defaultWidget(row, last))
    }

    private fun rowOf(widget: Element?): Int = if (widget == null) -1 else items.indexOfFirst { it is WidgetRow && widget in it.widgets }

    private fun defaultWidget(row: Int, last: Boolean): Element? {
        val widgets = (items.getOrNull(row) as? WidgetRow)?.widgets ?: return null
        val active = widgets.filter { it.canFocus }
        return if (last) active.lastOrNull() else active.firstOrNull()
    }

    private fun focusWidget(widget: Element?, reveal: Boolean = true) {
        if (focusedWidget === widget) return
        focusedWidget?.onFocusChange(false)
        focusedWidget = widget
        widget?.onFocusChange(true)
        if (reveal) rowOf(widget).takeIf { it >= 0 }?.let { this.reveal(items[it], true) }
    }

    fun scrollToTop() {
        scroll = 0.0
    }

    fun scrollTo(item: Element) {
        val index = items.indexOf(item).takeIf { it >= 0 } ?: return
        scroll = ((index - rows / 2) * rowHeight).toDouble()
    }

    override var size: Vec2f
        get() = super.size
        set(value) {
            super.size = Vec2f(rowWidth?.let { it + 2 * inset } ?: value.x, height.toFloat())
            forceSilentApply()
        }

    override fun forceSilentApply() {
        _size = Vec2f(rowWidth?.let { it + 2 * inset } ?: _size.x, height.toFloat())
        for (item in items) item.size = Vec2f(itemWidth, item.size.y)
        cacheUpToDate = false
    }

    /** The row under the pointer in mouse mode while no overlay is shown, recomputed each frame the pointer is over the list. */
    var hovered: Element? = null
        private set

    private fun updateHovered() {
        val position = mouse?.first
        if (position != null) GuiAnimation.mark()
        val row = if (position == null || guiRenderer.widgetInput.inputType.isKeyboard || guiRenderer.overlay != null) null else getAt(Vec2f(floor(position.x), floor(position.y)))?.first
        if (row === hovered) return
        hovered?.cacheUpToDate = false
        row?.cacheUpToDate = false
        hovered = row
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        updateHovered()
        val screen = guiRenderer.scaledSize
        val clipped = consumer.scissor(maxOf(offset.x, 0.0f), maxOf(offset.y, 0.0f), minOf(offset.x + size.x, screen.x), minOf(offset.y + height, screen.y))
        val canvas = if (rowWidth == null) null else HudCanvas(guiRenderer, offset, consumer, options)
        val left = -offset.x.toInt()
        val inWorld = context.inWorld
        if (canvas != null) ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.LIST_IN_WORLD else LanguageSettingsMenu.LIST, left, 0, screen.x.toInt(), height, ScreenSpec.MENU_TILE, 0, -(scroll.toInt() % ScreenSpec.MENU_TILE))
        for (index in items.indices) {
            if (isVisible(index)) items[index].render(offset + Vec2f(inset, entryTop(index).toFloat()), clipped, options)
        }
        if (canvas != null) {
            ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.HEADER_IN_WORLD else ScreenSprites.HEADER_SEPARATOR, left, -2, screen.x.toInt(), 2, ScreenSpec.MENU_TILE)
            ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.FOOTER_IN_WORLD else ScreenSprites.FOOTER_SEPARATOR, left, height, screen.x.toInt(), 2, ScreenSpec.MENU_TILE)
        }
        val bar = syncBar()
        if (!bar.canScroll) return
        val x = size.x - SCROLLBAR_WIDTH
        val atlas = atlas
        val background = atlas?.get("background")
        if (background != null) AtlasImageElement(guiRenderer, background, Vec2f(SCROLLBAR_WIDTH, size.y)).render(offset + Vec2f(x, 0.0f), consumer, options)
        else ColorElement(guiRenderer, Vec2f(SCROLLBAR_WIDTH, size.y), TRACK_COLOR).render(offset + Vec2f(x, 0.0f), consumer, options)
        val handle = Vec2f(SCROLLBAR_WIDTH, bar.handleHeight.toFloat())
        val scroller = atlas?.get("scroller")
        if (scroller != null) AtlasImageElement(guiRenderer, scroller, handle).render(offset + Vec2f(x, bar.handleTop.toFloat()), consumer, options)
        else ColorElement(guiRenderer, handle, THUMB_COLOR).render(offset + Vec2f(x, bar.handleTop.toFloat()), consumer, options)
    }

    private fun syncBar(): ScrollArea {
        bar.width = size.x.toInt()
        bar.height = height
        bar.barX = (size.x - SCROLLBAR_WIDTH).toInt()
        bar.contentHeight = contentHeight
        bar.step = (rowHeight.toInt() / 2).toDouble()
        bar.amount = scroll
        return bar
    }

    private fun updateCursor(position: Vec2f?) {
        val over = position != null && syncBar().isOverBar(position.x.toDouble(), position.y.toDouble())
        if (over == overBar && grab == null) return
        overBar = over
        guiRenderer.requestCursor(this, bar.cursor(position?.x?.toDouble() ?: -1.0, position?.y?.toDouble() ?: -1.0))
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val x = position.x - inset
        if (x < 0.0f || x >= itemWidth || position.y < 0.0f || position.y >= height) return null
        val index = floor((position.y - entryTop(0)) / rowHeight).toInt()
        val item = items.getOrNull(index) ?: return null
        val y = position.y - entryTop(index)
        return if (y < item.size.y && x < item.size.x) Pair(item, Vec2f(x, y)) else null
    }

    private fun drag(y: Float) {
        if (guiRenderer.widgetInput.releaseMissed) {
            grab = null
            return bar.release()
        }
        val last = grab!!
        grab = y
        if (!guiRenderer.pointerDrags) return
        val bar = syncBar()
        bar.drag(y.toDouble(), (y - last).toDouble())
        scroll = bar.amount
    }

    private fun scrollBy(pixels: Double) {
        scroll -= pixels
        val (position, absolute) = mouse ?: return
        super<AbstractLayout>.onMouseMove(position, absolute) // content moved below the cursor
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS && maxScroll > 0 && position.x >= size.x - SCROLLBAR_WIDTH) {
            grab = position.y
            syncBar().press(position.x.toDouble(), position.y.toDouble(), 1)
            updateCursor(position)
            return true
        }
        val row = if (widgetRows) getAt(position) else null
        val target = row?.let { (item, local) -> (item as? WidgetRow)?.widgetAt(local) }
        val focusable = target?.canFocus == true
        val handled = super<AbstractLayout>.onMouseAction(position, button, action, count)
        if (handled && button == MouseButtons.LEFT && action == MouseActions.PRESS && focusable) focusWidget(target)
        return handled
    }

    override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions): Boolean {
        if (grab == null) return false
        if (button == MouseButtons.LEFT && action == MouseActions.RELEASE) {
            grab = null
            bar.release()
            updateCursor(mouse?.first)
        }
        return true
    }

    override fun onMouseMoveOutside(position: Vec2f): Boolean {
        if (grab == null) return false
        drag(position.y)
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        mouse = Pair(position, absolute)
        updateCursor(position)
        return super<AbstractLayout>.onMouseEnter(position, absolute)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        mouse = Pair(position, absolute)
        updateCursor(position)
        return super<AbstractLayout>.onMouseMove(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        mouse = null
        if (grab == null) updateCursor(null)
        return super<AbstractLayout>.onMouseLeave()
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        scrollBy(scrollOffset.y * syncBar().step)
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (onSelect != null && type != KeyChangeTypes.RELEASE) selectionKey(key)?.let { return it }
        if (widgetRows && type != KeyChangeTypes.RELEASE) {
            if (focusedWidget?.onKey(key, type) == true) return true
            widgetKey(key)?.let { return it }
        }
        if (type != KeyChangeTypes.RELEASE) when (key) {
            KeyCodes.KEY_UP -> scrollBy(rowHeight.toDouble())
            KeyCodes.KEY_DOWN -> scrollBy(-rowHeight.toDouble())
            KeyCodes.KEY_PAGE_UP -> scrollBy(height.toDouble())
            KeyCodes.KEY_PAGE_DOWN -> scrollBy(-height.toDouble())
            else -> return super<AbstractLayout>.onKey(key, type)
        } else return super<AbstractLayout>.onKey(key, type)
        return true
    }

    /** Null when [key] is no arrow; false past the first or last row, where the screen moves focus on. */
    private fun widgetKey(key: KeyCodes): Boolean? {
        val rowIndex = rowOf(focusedWidget)
        if (rowIndex < 0) {
            if (key != KeyCodes.KEY_UP && key != KeyCodes.KEY_DOWN && key != KeyCodes.KEY_LEFT && key != KeyCodes.KEY_RIGHT) return null
            focusWidget(defaultWidget(0, false))
            return true
        }
        val widgets = (items[rowIndex] as WidgetRow).widgets
        val column = widgets.indexOf(focusedWidget)
        when (key) {
            KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> {
                val step = if (key == KeyCodes.KEY_RIGHT) 1 else -1
                var index = column + step
                while (index in widgets.indices) {
                    if (widgets[index].canFocus) {
                        focusWidget(widgets[index])
                        break
                    }
                    index += step
                }
                return true
            }
            KeyCodes.KEY_UP, KeyCodes.KEY_DOWN -> {
                val step = if (key == KeyCodes.KEY_DOWN) 1 else -1
                var index = rowIndex + step
                while (index in items.indices) {
                    val row = items[index] as? WidgetRow
                    val candidate = row?.let { it.widgets.getOrNull(column) ?: it.widgets.lastOrNull() }
                    if (candidate != null && candidate.canFocus) {
                        focusWidget(candidate)
                        return true
                    }
                    index += step
                }
                return false
            }
            else -> return null
        }
    }

    /** Up and Down select the neighbouring row; past either end and on Left or Right the selection drops and the screen moves focus on. */
    private fun selectionKey(key: KeyCodes): Boolean? {
        val next = when (key) {
            KeyCodes.KEY_DOWN -> (selectedIndex ?: -1) + 1
            KeyCodes.KEY_UP -> (selectedIndex ?: items.size) - 1
            KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> -1
            else -> return null
        }
        select(items.getOrNull(next))
        return next in items.indices
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    override fun tick() {
        for (item in items) item.tick()
    }

    override fun onClose() {
        grab = null
        onMouseLeave()
        for (item in items) item.onClose()
    }

    companion object {
        val ATLAS = minecraft("elements/scroller")
        private const val SCROLLBAR_WIDTH = ScrollArea.BAR_WIDTH.toFloat()
        private const val SCROLLBAR_MARGIN = 4.0f
        private const val BAR_GAP = 8.0f
        const val PADDING = 2
        private val TRACK_COLOR = RGBAColor(0, 0, 0, 180)
        private val THUMB_COLOR = RGBAColor(128, 128, 128, 255)
    }
}
