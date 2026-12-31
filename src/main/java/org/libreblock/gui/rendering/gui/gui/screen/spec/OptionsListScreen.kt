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
import org.libreblock.config.options.GameOption
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec as VideoOptionsSpec
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.chat.ChatDelayQueue
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationSelector
import org.libreblock.gui.narrator.NarratorSync
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.ScrollArea

/** An option sub-screen (spec ui/screens statements 38 and 39): title header, scrolling options list whose rows are clipped to it (ui/widgets statement 73), Done footer. Keep class with the list resize step (spec ui/gaps A4, A5). */
abstract class OptionsListScreen(guiRenderer: GUIRenderer, private val title: ChatComponent) : SpecScreen(guiRenderer), NarratorSync {
    constructor(guiRenderer: GUIRenderer, titleKey: String) : this(guiRenderer, ScreenText.tr(guiRenderer.context, titleKey))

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
    private var rowTops = IntArray(0)
    private val rowSelector = NarrationSelector<Element>()
    private val pending = LinkedHashMap<String, Pair<Long, () -> Unit>>()
    private val rowRelabels = ArrayList<() -> Unit>()
    private val done = trButton("gui.done", 200) { guiRenderer.gui.pop() }
    private var scroll = 0.0
    private var narratorButton: ButtonElement? = null
    protected val options get() = GameOptionsManager.options
    override val keepsState get() = true

    override val narrationTitle get() = title.plain

    /** Lines under the title, spacing 2 apart, centred with it in the header. */
    protected open val headerLines get() = 0
    protected val titleY get() = ScreenSpec.HeaderFooter(width, height).headerY(ScreenSpec.FONT_HEIGHT + headerLines * (ScreenSpec.FONT_HEIGHT + 2))

    /** Registers a row label that is built again from the current language after a resource reload. */
    protected fun onRelabel(action: () -> Unit) {
        rowRelabels += action
    }

    override fun relabel() {
        super.relabel()
        for (action in rowRelabels) action()
    }

    protected fun header(key: String) {
        val element = HeaderElement(guiRenderer, tr(key))
        rows += Header(add(element))
        onRelabel {
            element.text = tr(key)
            element.forceSilentApply()
        }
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
        rowRelabels.clear()
        scroll = 0.0
        build()
        initialFocus()
    }

    protected fun toggleKey(key: String, get: () -> Boolean, set: (Boolean) -> Unit): ButtonElement = toggle({ tr(key).message }, get, set)

    protected fun toggle(caption: () -> String, get: () -> Boolean, set: (Boolean) -> Unit): ButtonElement {
        lateinit var button: ButtonElement
        button = ButtonElement(guiRenderer, OptionsSpec.onOff(caption(), get(), optionLabels)) {
            set(!get())
            button.textElement.text = OptionsSpec.onOff(caption(), get(), optionLabels)
        }
        button.cycle = { CycleNarration(caption(), onOff(get()), onOff(!get())) }
        onRelabel { button.textElement.text = OptionsSpec.onOff(caption(), get(), optionLabels) }
        return button
    }

    protected fun slider(caption: String, min: Double, max: Double, value: Double, format: (Double) -> String, set: (Double) -> Unit) = SliderElement(guiRenderer, caption, min, max, value, format, set)

    /** An on/off button on an `options.txt` entry. */
    protected fun toggleOption(key: String, option: GameOption<Boolean>) = toggleKey(key, { option.value }) { option.set(it) }

    /** A cycle button over [values]: pressing moves forward, Shift+press moves backward, wrapping around. */
    protected fun <T> cycleButton(caption: () -> String, values: List<T>, value: () -> T, set: (T) -> Unit, label: (T) -> String): ButtonElement {
        lateinit var button: ButtonElement
        fun move(delta: Int) {
            set(OptionsSpec.cycleValue(values, value(), delta))
            button.textElement.text = OptionsSpec.generic(caption(), label(value()), optionLabels)
        }
        fun next() = OptionsSpec.cycleValue(values, value(), 1)
        button = ButtonElement(guiRenderer, OptionsSpec.generic(caption(), label(value()), optionLabels)) { move(1) }
        button.previousStep = { move(-1) }
        button.cycle = { CycleNarration(caption(), label(value()), label(next())) }
        onRelabel { button.textElement.text = OptionsSpec.generic(caption(), label(value()), optionLabels) }
        return button
    }

    /** A cycle button on an `options.txt` entry. */
    protected fun <T> cycleOption(key: String, option: GameOption<T>, values: List<T>, label: (T) -> String): ButtonElement =
        cycleButton({ tr(key).message }, values, { option.value }, { option.set(it) }, label)

    /** A 0 to 1 slider on an `options.txt` entry; [format] gets the caption and the value. */
    protected fun unitOption(key: String, option: GameOption<Double>, format: (String, Double) -> String = { caption, value -> OptionsSpec.percentOrOff(caption, value, optionLabels) }): SliderElement {
        val control = slider(tr(key).message, 0.0, 1.0, option.value, { format(tr(key).message, it) }) { option.set(it) }
        control.onRelease = { control.value = option.value }
        return control
    }

    /** A slider over the integer steps `[min, max]` of an `options.txt` entry holding step / [divisor]. */
    protected fun steppedOption(option: GameOption<Double>, min: Int, max: Int, divisor: Double, format: (Double) -> String): SliderElement =
        intSlider("", min, max, Math.round(option.value * divisor).toInt(), { format(it / divisor) }, { Math.round(option.value * divisor).toInt() }) { option.set(it / divisor) }

    /** An integer slider over `[min, max]` using the integer slider mapping of ui/options-video; it follows a later [SliderElement.range]. */
    protected fun intSlider(caption: String, min: Int, max: Int, initial: Int, format: (Int) -> String, stored: (() -> Int)? = null, apply: (Int) -> Unit): SliderElement {
        var slider: SliderElement? = null
        fun low() = slider?.min?.toInt() ?: min
        fun high() = slider?.max?.toInt() ?: max
        fun value(position: Double) = VideoOptionsSpec.sliderValue((position - low()) / (high() - low()), low(), high())
        fun raw(stored: Int) = low() + VideoOptionsSpec.sliderPosition(stored.coerceIn(low(), high()), low(), high()) * (high() - low())
        val created = SliderElement(guiRenderer, caption, min.toDouble(), max.toDouble(), raw(initial), { format(value(it)) }) { apply(value(it)) }
        slider = created
        created.discreteStep = { position, forward -> OptionsSpec.stepInteger(position, low(), high(), forward) }
        stored?.let { getter -> created.onRelease = { created.value = raw(getter()) } }
        return created
    }

    /** An integer slider on an `options.txt` entry that reads OFF at 0 (Menu Background Blur). */
    protected fun intOption(key: String, option: GameOption<Int>, min: Int, max: Int) =
        intSlider(tr(key).message, min, max, option.value, { if (it == 0) OptionsSpec.off(tr(key).message, optionLabels) else OptionsSpec.generic(tr(key).message, it, optionLabels) }, { option.value }) { option.set(it) }

    protected fun percent(caption: String, value: Double) = OptionsSpec.percent(caption, value, optionLabels)
    protected fun chatOpacityOption() = unitOption("options.chat.opacity", options.chatOpacity) { caption, value -> OptionsSpec.percent(caption, 0.9 * value + 0.1, optionLabels) }
    protected fun lineSpacingOption() = unitOption("options.chat.line_spacing", options.chatLineSpacing, ::percent)
    protected fun textBackgroundOpacityOption() = unitOption("options.accessibility.text_background_opacity", options.textBackgroundOpacity, ::percent)

    /** Chat Delay: the whole label comes from the delay keys, without a caption (ui/chat test vectors). */
    protected fun chatDelayOption() = steppedOption(options.chatDelay, 0, 60, 10.0) { seconds -> ChatDelayQueue.label(seconds).let { (key, argument) -> tr(key, *listOfNotNull(argument).toTypedArray()).message } }

    /** The narrator cycle button; [syncNarrator] keeps it in step with Ctrl+B. */
    protected fun narratorOption(): ButtonElement {
        val narrator = context.narrator
        fun label(mode: NarratorModes) = OptionsSpec.narrator(mode, narrator.backend.active) { tr(it).message }
        return cycleButton({ tr("options.narrator").message }, NarratorModes.VALUES.toList(), { narrator.mode }, { narrator.change(it) }) { label(it) }.also {
            narratorButton = it
            syncNarrator()
        }
    }

    private fun onOff(on: Boolean) = tr(if (on) "options.on" else "options.off").message

    override fun syncNarrator() {
        val narrator = context.narrator
        narratorButton?.textElement?.text = OptionsSpec.generic(tr("options.narrator").message, OptionsSpec.narrator(narrator.mode, narrator.backend.active) { tr(it).message }, optionLabels)
    }

    protected fun delayed(key: String, apply: () -> Unit) {
        pending[key] = Pair(System.currentTimeMillis(), apply)
    }

    /** Whether the slider [key] holds a value still waiting to be written; it is not re-synced until then (ui/widgets statement 40). */
    protected fun isPending(key: String) = key in pending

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
        val clip = Rect(0, top, width, bottom - top)
        var y = OptionsSpec.firstRowTop(top) - scroll.toInt()
        rowTops = IntArray(rows.size)
        for ((index, row) in rows.withIndex()) {
            rowTops[index] = y
            val rowHeight = if (row is Header) OptionsSpec.headerHeight(index == 0) else OptionsSpec.ROW_HEIGHT
            val visible = OptionsSpec.entryDrawn(y, rowHeight, top, bottom)
            when (row) {
                is Header -> move(row.element, width / 2 - row.element.size.x.toInt() / 2, y + rowHeight - 18 + 1, visible, clip)
                is Big -> move(row.element, OptionsSpec.rowLeft(width), y + 2, visible, clip)
                is Small -> {
                    move(row.left, OptionsSpec.rowLeft(width), y + 2, visible, clip)
                    row.right?.let { move(it, OptionsSpec.rightColumn(width), y + 2, visible, clip) }
                }
            }
            y += rowHeight
        }
        val layout = ScreenSpec.HeaderFooter(width, height)
        move(done, layout.centerX(200), layout.footerButtonY)
    }

    /** The list background of ui/widgets statement 73. */
    override fun drawBackground(canvas: HudCanvas) {
        super.drawBackground(canvas)
        val list = if (context.session != null) LanguageSettingsMenu.LIST_IN_WORLD else LanguageSettingsMenu.LIST
        ScreenBackground.tile(canvas, list, 0, ScreenSpec.HEADER, width, OptionsSpec.listHeight(height), ScreenSpec.MENU_TILE, 0, -(scroll.toInt() % ScreenSpec.MENU_TILE))
    }

    /** The title, then the list separators and scroll bar of ui/widgets statements 70 and 73. */
    override fun drawForeground(canvas: HudCanvas) {
        canvas.text(title, ScreenSpec.frameX(width, canvas.width(title)), titleY)
        val top = ScreenSpec.HEADER
        val bottom = height - ScreenSpec.FOOTER
        val inWorld = context.session != null
        ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.HEADER_IN_WORLD else ScreenSprites.HEADER_SEPARATOR, 0, top - 2, width, 2, ScreenSpec.MENU_TILE)
        ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.FOOTER_IN_WORLD else ScreenSprites.FOOTER_SEPARATOR, 0, bottom, width, 2, ScreenSpec.MENU_TILE)
        listBar.draw(canvas)
    }

    override val listBar = ListScrollBar(guiRenderer, ::area, ::scrollTo)
    private fun area() = ScrollArea(0, ScreenSpec.HEADER, width, OptionsSpec.listHeight(height), heights().sum() + ScreenRelayout.PADDING, barX = OptionsSpec.scrollBarX(width)).also { it.amount = scroll }

    private fun maxScroll() = ScreenRelayout.maxScroll(heights().sum(), OptionsSpec.listHeight(height))

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (position.y < ScreenSpec.HEADER || position.y >= height - ScreenSpec.FOOTER) return super.onScroll(position, scrollOffset)
        scrollTo(scroll - scrollOffset.y * OptionsSpec.WHEEL_STEP)
        return true
    }

    protected fun scrollTo(value: Double) {
        scroll = value.coerceIn(0.0, maxScroll().toDouble())
        forceSilentApply()
        refreshHover()
    }

    /** The entry holding the focused widget (spec ui/gaps A5). */
    val selectedRow: Int? get() = focusedElement?.let { focused -> rows.indexOfFirst { focused in it.elements }.takeIf { it >= 0 } }

    override val focusRows get() = rows.map { it.elements }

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

    /** The row under the pointer (ui/narration 21, 22). */
    private fun hoveredRow(): Int? {
        val pointer = guiRenderer.currentMousePosition
        val heights = heights()
        val rects = rows.indices.map { intArrayOf(OptionsSpec.rowLeft(width), rowTops.getOrElse(it) { 0 }, OptionsSpec.ROW_WIDTH, heights[it]) }
        return WidgetNarration.hoveredRow(intArrayOf(0, ScreenSpec.HEADER, width, OptionsSpec.listHeight(height)), rects, pointer.x.toDouble(), pointer.y.toDouble(), true, !guiRenderer.widgetInput.inputType.isKeyboard)
    }

    /** The options list is one widget-row list candidate, before the footer (ui/narration 22). */
    override fun narratables(): List<NarratableEntry> {
        val listed = rows.flatMap { it.elements }.toSet()
        return listOf(widgetRowList(rows, rows.map { it.elements }, hoveredRow(), rowSelector)) + super.narratables().filter { it.element !in listed }
    }

    /** A section header: a focusable text widget, filled black and outlined white only while focused (ui/widgets statements 78 and 90). */
    class HeaderElement(guiRenderer: GUIRenderer, var text: ChatComponent) : Element(guiRenderer), NarratableWidget {
        private var focused = false
        override val canFocus get() = true

        override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.text(output, text.plain)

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
