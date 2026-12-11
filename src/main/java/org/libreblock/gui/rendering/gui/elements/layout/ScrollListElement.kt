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
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** Vertical list of [items] in rows of [rowHeight] with a scrollbar; menus give it the height left over via [fit] */
class ScrollListElement(guiRenderer: GUIRenderer, val rowHeight: Float) : Element(guiRenderer), AbstractLayout<Element>, MouseCapturing {
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null

    private val atlas get() = guiRenderer.atlas.getOrNull(ATLAS)
    private val bar = ScrollArea(0, 0, 0, 0)
    private var rows = 1
    private var grab: Float? = null
    private var overBar = false
    private var mouse: Pair<Vec2f, Vec2f>? = null

    var items: List<Element> = emptyList()
        set(value) {
            onMouseLeave()
            field = value
            for (item in value) item.parent = this
            scroll = scroll
            forceSilentApply()
        }

    private var scroll = 0.0f
        set(value) {
            field = value.coerceIn(0.0f, maxOffset.toFloat())
            cacheUpToDate = false
        }
    val offset get() = scroll.toInt()
    private val maxOffset get() = maxOf(0, items.size - rows)
    private val itemWidth get() = maxOf(0.0f, size.x - SCROLLBAR_WIDTH - SCROLLBAR_MARGIN)

    override val isCapturingMouse get() = grab != null

    fun fit(height: Float) {
        rows = (height / rowHeight).toInt().coerceAtLeast(1)
        scroll = scroll
        forceSilentApply()
    }

    /** Whether the row at [index] overlaps the viewport, edges included. */
    fun isVisible(index: Int) = index in offset - 1..offset + rows

    fun scrollTo(item: Element) {
        val index = items.indexOf(item).takeIf { it >= 0 } ?: return
        scroll = (index - rows / 2).toFloat()
    }

    override var size: Vec2f
        get() = super.size
        set(value) {
            super.size = Vec2f(value.x, rows * rowHeight)
            forceSilentApply()
        }

    override fun forceSilentApply() {
        _size = Vec2f(_size.x, rows * rowHeight)
        for (item in items) item.size = Vec2f(itemWidth, item.size.y)
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val first = this.offset
        for (index in first until minOf(first + rows, items.size)) {
            items[index].render(offset + Vec2f(0.0f, (index - first) * rowHeight), consumer, options)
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
        bar.height = size.y.toInt()
        bar.barX = (size.x - SCROLLBAR_WIDTH).toInt()
        bar.contentHeight = (items.size * rowHeight).toInt()
        bar.amount = (offset * rowHeight).toDouble()
        return bar
    }

    private fun updateCursor(position: Vec2f?) {
        val over = position != null && syncBar().isOverBar(position.x.toDouble(), position.y.toDouble())
        if (over == overBar && grab == null) return
        overBar = over
        guiRenderer.requestCursor(bar.cursor(position?.x?.toDouble() ?: -1.0, position?.y?.toDouble() ?: -1.0) ?: CursorShapes.ARROW)
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        if (position.x < 0.0f || position.x >= itemWidth || position.y < 0.0f) return null
        val row = (position.y / rowHeight).toInt()
        if (row >= rows) return null
        val item = items.getOrNull(offset + row) ?: return null
        val y = position.y - row * rowHeight
        return if (y < item.size.y && position.x < item.size.x) Pair(item, Vec2f(position.x, y)) else null
    }

    private fun drag(y: Float) {
        val bar = syncBar()
        bar.amount = exact.toDouble()
        bar.drag(y.toDouble(), (y - grab!!).toDouble())
        grab = y
        exact = bar.amount.toFloat()
        scroll = exact / rowHeight
    }

    private var exact = 0.0f

    private fun scrollBy(rows: Float) {
        scroll -= rows
        val (position, absolute) = mouse ?: return
        super<AbstractLayout>.onMouseMove(position, absolute) // content moved below the cursor
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS && maxOffset > 0 && position.x >= size.x - SCROLLBAR_WIDTH) {
            grab = position.y
            exact = scroll * rowHeight
            syncBar().press(position.x.toDouble(), position.y.toDouble(), 1)
            updateCursor(position)
            return true
        }
        return super<AbstractLayout>.onMouseAction(position, button, action, count)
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
        scrollBy(scrollOffset.y)
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE) when (key) {
            KeyCodes.KEY_UP -> scrollBy(1.0f)
            KeyCodes.KEY_DOWN -> scrollBy(-1.0f)
            KeyCodes.KEY_PAGE_UP -> scrollBy(rows.toFloat())
            KeyCodes.KEY_PAGE_DOWN -> scrollBy(-rows.toFloat())
            else -> return super<AbstractLayout>.onKey(key, type)
        } else return super<AbstractLayout>.onKey(key, type)
        return true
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
        private val TRACK_COLOR = RGBAColor(0, 0, 0, 180)
        private val THUMB_COLOR = RGBAColor(128, 128, 128, 255)
    }
}
