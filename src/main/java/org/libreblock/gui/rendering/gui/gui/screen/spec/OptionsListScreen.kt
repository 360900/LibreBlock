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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec as VideoOptionsSpec
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** An option sub-screen (spec ui/screens statements 38 and 39): title header, scrolling options list, Done footer. Keep class with the list resize step (spec ui/gaps A4, A5). */
abstract class OptionsListScreen(guiRenderer: GUIRenderer, private val title: ChatComponent) : SpecScreen(guiRenderer) {
    sealed interface Row {
        val elements: List<Element>
    }
    class Header(val element: HeaderElement) : Row {
        override val elements get() = listOf(element)
    }
    class Big(val element: Element) : Row {
        override val elements get() = listOf(element)
    }
    class Small(val left: Element, val right: Element?) : Row {
        override val elements get() = listOfNotNull(left, right)
    }

    private val rows = ArrayList<Row>()
    private val pending = LinkedHashMap<String, Pair<Long, () -> Unit>>()
    private val done = button(tr("gui.done"), 200) { guiRenderer.gui.pop() }
    private var scroll = 0.0
    override val keepsState get() = true

    override val narrationTitle get() = title.message

    protected fun header(text: ChatComponent) {
        rows += Header(add(HeaderElement(guiRenderer, text)))
    }

    protected fun big(element: Element) {
        rows += Big(add(sized(element, OptionsSpec.ROW_WIDTH)))
    }

    /** Adds small options two per row; an odd last option sits alone on the left. */
    protected fun small(vararg elements: Element) {
        for (pair in elements.toList().chunked(2)) rows += Small(add(sized(pair[0], ScreenSpec.BUTTON_WIDTH)), pair.getOrNull(1)?.let { add(sized(it, ScreenSpec.BUTTON_WIDTH)) })
    }

    private fun sized(element: Element, width: Int): Element {
        element.size = Vec2f(width, ScreenSpec.BUTTON_HEIGHT)
        return element
    }

    /** Replaces the list by a new one at scroll 0 built by [build] (spec ui/gaps A4, Video Settings). */
    protected fun rebuildList(build: () -> Unit) {
        for (row in rows) for (element in row.elements) remove(element)
        rows.clear()
        scroll = 0.0
        build()
        initialFocus()
    }

    protected fun toggle(caption: String, get: () -> Boolean, set: (Boolean) -> Unit): ButtonElement {
        lateinit var button: ButtonElement
        button = ButtonElement(guiRenderer, OptionsSpec.onOff(caption, get())) {
            set(!get())
            button.textElement.text = OptionsSpec.onOff(caption, get())
        }
        return button
    }

    protected fun slider(caption: String, min: Float, max: Float, value: Float, format: (Float) -> String, set: (Float) -> Unit) = SliderElement(guiRenderer, caption, min, max, value, format, set)

    /** An integer slider over `[min, max]` using the integer slider mapping of ui/options-video. */
    protected fun intSlider(caption: String, min: Int, max: Int, initial: Int, format: (Int) -> String, apply: (Int) -> Unit): SliderElement {
        fun value(position: Float) = VideoOptionsSpec.sliderValue(((position - min) / (max - min)).toDouble(), min, max)
        val start = min + VideoOptionsSpec.sliderPosition(initial.coerceIn(min, max), min, max).toFloat() * (max - min)
        return SliderElement(guiRenderer, caption, min.toFloat(), max.toFloat(), start, { format(value(it)) }) { apply(value(it)) }
    }

    protected fun delayed(key: String, apply: () -> Unit) {
        pending[key] = Pair(System.currentTimeMillis(), apply)
    }

    protected fun flush(now: Long = Long.MAX_VALUE) {
        val iterator = pending.values.iterator()
        while (iterator.hasNext()) {
            val (time, apply) = iterator.next()
            if (now - time < VideoOptionsSpec.SLIDER_DELAY_MS) continue
            iterator.remove()
            apply()
        }
    }

    override fun tick() {
        super.tick()
        flush(System.currentTimeMillis())
    }

    override fun onHide() {
        super.onHide()
        GameOptionsManager.save()
    }

    override fun onClose() {
        super.onClose()
        flush()
        GameOptionsManager.save()
    }

    private fun heights() = rows.mapIndexed { index, row -> if (row is Header) OptionsSpec.headerHeight(index == 0) else OptionsSpec.ROW_HEIGHT }

    private fun before(index: Int) = heights().subList(0, index).sum()

    override fun layout(width: Int, height: Int) {
        val top = ScreenSpec.HEADER
        val bottom = height - ScreenSpec.FOOTER
        var y = OptionsSpec.firstRowTop(top) - scroll.toInt()
        for ((index, row) in rows.withIndex()) {
            when (row) {
                is Header -> {
                    val extra = OptionsSpec.headerHeight(index == 0) - 18
                    val element = row.element
                    val elementY = y + extra + 1
                    move(element, width / 2 - element.size.x.toInt() / 2, elementY, elementY + HeaderElement.PADDING >= top && elementY + HeaderElement.PADDING + ScreenSpec.FONT_HEIGHT <= bottom)
                    y += OptionsSpec.headerHeight(index == 0)
                }

                is Big -> {
                    place(row.element, OptionsSpec.rowLeft(width), y + 2, top, bottom)
                    y += OptionsSpec.ROW_HEIGHT
                }

                is Small -> {
                    place(row.left, OptionsSpec.rowLeft(width), y + 2, top, bottom)
                    row.right?.let { place(it, OptionsSpec.rightColumn(width), y + 2, top, bottom) }
                    y += OptionsSpec.ROW_HEIGHT
                }
            }
        }
        val layout = ScreenSpec.HeaderFooter(width, height)
        move(done, layout.centerX(200), layout.footerButtonY)
    }

    private fun place(element: Element, x: Int, y: Int, top: Int, bottom: Int) = move(element, x, y, y >= top && y + ScreenSpec.BUTTON_HEIGHT <= bottom)

    override fun drawForeground(canvas: HudCanvas) {
        canvas.text(title, ScreenSpec.centeredLeft(width / 2, canvas.width(title)), ScreenSpec.HeaderFooter(width, height).titleY)
    }

    private fun maxScroll() = ScreenRelayout.maxScroll(heights().sum(), OptionsSpec.listHeight(height))

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        scrollTo(scroll - scrollOffset.y * OptionsSpec.WHEEL_STEP)
        return true
    }

    protected fun scrollTo(value: Double) {
        scroll = value.coerceIn(0.0, maxScroll().toDouble())
        forceSilentApply()
    }

    /** The entry holding the focused widget (spec ui/gaps A5). */
    val selectedRow: Int? get() = focusedElement?.let { focused -> rows.indexOfFirst { focused in it.elements }.takeIf { it >= 0 } }

    /** List rows, scrolled out or not, come before the footer. */
    override fun focusOrder(): List<Placed> {
        val listed = rows.flatMap { it.elements }.toSet()
        return placed.filter { it.element in listed } + placed.filter { it.visible && it.element !in listed }
    }

    /** A row focused by keyboard is scrolled into view (ui/widgets statement 75, spec ui/gaps A5a). */
    override fun onNavigated(element: Element) {
        val index = rows.indexOfFirst { element in it.elements }.takeIf { it >= 0 } ?: return
        scroll = ScreenRelayout.scrollIntoView(scroll, ScreenSpec.HEADER, height - ScreenSpec.FOOTER, before(index), heights()[index], maxScroll())
        forceSilentApply()
    }

    /** The list resize step (spec ui/gaps A5): re-place from the current scroll, scroll the selected entry into view, clamp. */
    override fun relayoutKeep() {
        super.relayoutKeep()
        scroll = ScreenRelayout.resize(scroll, ScreenSpec.HEADER, OptionsSpec.listHeight(height), heights(), selectedRow)
        forceSilentApply()
    }

    /** A section header: a focusable text widget, filled black and outlined white only while focused (ui/widgets statements 78 and 90). */
    class HeaderElement(guiRenderer: GUIRenderer, val text: ChatComponent) : Element(guiRenderer) {
        private var focused = false
        override val canFocus get() = true

        init {
            _size = Vec2f(HudCanvas.width(guiRenderer, text) + 2 * PADDING, ScreenSpec.FONT_HEIGHT + 2 * PADDING)
        }

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }

        override fun forceSilentApply() {
            _size = Vec2f(HudCanvas.width(guiRenderer, text) + 2 * PADDING, ScreenSpec.FONT_HEIGHT + 2 * PADDING)
            cacheUpToDate = false
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            val width = size.x.toInt()
            val height = size.y.toInt()
            if (focused) {
                canvas.fill(1, 0, width, height, 0xFF000000.toInt())
                canvas.fill(0, 0, width, 1, HudCanvas.WHITE)
                canvas.fill(0, height - 1, width, height, HudCanvas.WHITE)
                canvas.fill(0, 0, 1, height, HudCanvas.WHITE)
                canvas.fill(width - 1, 0, width, height, HudCanvas.WHITE)
            }
            canvas.text(text, PADDING, PADDING)
        }

        companion object {
            const val PADDING = 4
        }
    }
}
