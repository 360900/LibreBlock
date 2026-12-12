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

/** An option sub-screen (spec ui/screens statements 38 and 39): title header, scrolling options list, Done footer. */
abstract class OptionsListScreen(guiRenderer: GUIRenderer, private val title: ChatComponent) : SpecScreen(guiRenderer) {
    sealed interface Row
    class Header(val text: ChatComponent) : Row
    class Big(val element: Element) : Row
    class Small(val left: Element, val right: Element?) : Row

    private val rows = ArrayList<Row>()
    private val headers = ArrayList<Pair<ChatComponent, Int>>()
    private val pending = LinkedHashMap<String, Pair<Long, () -> Unit>>()
    private val done = button(tr("gui.done"), 200) { guiRenderer.gui.pop() }
    private var scroll = 0
    private var contentHeight = 0

    override val narrationTitle get() = title.message

    protected fun header(text: ChatComponent) {
        rows += Header(text)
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

    private fun flush(now: Long = Long.MAX_VALUE) {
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

    override fun onClose() {
        super.onClose()
        flush()
        GameOptionsManager.save()
    }

    override fun layout(width: Int, height: Int) {
        val top = ScreenSpec.HEADER
        val bottom = height - ScreenSpec.FOOTER
        var y = OptionsSpec.firstRowTop(top) - scroll
        headers.clear()
        for ((index, row) in rows.withIndex()) {
            when (row) {
                is Header -> {
                    val extra = OptionsSpec.headerHeight(index == 0) - 18
                    headers += Pair(row.text, y + extra + 5)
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
        contentHeight = y + scroll - OptionsSpec.firstRowTop(top)
        val layout = ScreenSpec.HeaderFooter(width, height)
        move(done, layout.centerX(200), layout.footerButtonY)
    }

    private fun place(element: Element, x: Int, y: Int, top: Int, bottom: Int) = move(element, x, y, y >= top && y + ScreenSpec.BUTTON_HEIGHT <= bottom)

    override fun drawForeground(canvas: HudCanvas) {
        canvas.text(title, ScreenSpec.centeredLeft(width / 2, canvas.width(title)), ScreenSpec.HeaderFooter(width, height).titleY)
        for ((text, y) in headers) {
            if (y < ScreenSpec.HEADER || y + ScreenSpec.FONT_HEIGHT > height - ScreenSpec.FOOTER) continue
            canvas.text(text, ScreenSpec.centeredLeft(width / 2, canvas.width(text)), y)
        }
    }

    private fun maxScroll() = maxOf(0, contentHeight + 4 - OptionsSpec.listHeight(height))

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        scroll = (scroll - (scrollOffset.y * OptionsSpec.WHEEL_STEP).toInt()).coerceIn(0, maxScroll())
        forceSilentApply()
        return true
    }

    /** List rows, scrolled out or not, come before the footer. */
    override fun focusOrder(): List<Placed> {
        val listed = rows.flatMap { when (it) { is Header -> emptyList(); is Big -> listOf(it.element); is Small -> listOfNotNull(it.left, it.right) } }.toSet()
        return placed.filter { it.element in listed } + placed.filter { it.visible && it.element !in listed }
    }

    /** A row focused by keyboard is scrolled into view (ui/widgets statement 75). */
    override fun onNavigated(element: Element) {
        if (element === done) return
        val entry = placed.find { it.element === element } ?: return
        var top = entry.y - 2
        var scroll = scroll
        val above = top - ScreenSpec.HEADER - 2
        if (above < 0) {
            scroll += above
            top -= above
        }
        val below = height - ScreenSpec.FOOTER - (top + OptionsSpec.ROW_HEIGHT) - 2
        if (below < 0) scroll -= below
        this.scroll = scroll.coerceIn(0, maxScroll())
        forceSilentApply()
    }
}
