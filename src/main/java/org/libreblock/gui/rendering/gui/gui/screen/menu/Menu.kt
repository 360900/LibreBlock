/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu

import org.libreblock.gui.narrator.NarrationPriorities
import org.libreblock.gui.narrator.NarrationSelector
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.elements.layout.WidgetRow
import org.libreblock.gui.rendering.gui.widgets.Composition
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.gui.narrator.NarratableRow
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.narrator.Narratable
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.gui.ElementFocusNode
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.navigateFocus
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.FocusDirection
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import kotlin.math.floor
import kotlin.math.truncate

abstract class Menu(
    guiRenderer: GUIRenderer,
    val preferredElementWidth: Float = 150.0f,
    private val columnMargin: Float = COLUMN_MARGIN,
    private val buttonYMargin: Float = BUTTON_Y_MARGIN,
) : Screen(guiRenderer), AbstractLayout<Element>, NarratableScreen {
    private val rows: MutableList<List<Element>> = mutableListOf()
    private val elements: List<Element> get() = rows.flatten()

    private var maxElementWidth = -1.0f
    private var totalHeight = -1.0f

    override var activeElement: Element? = null
    override var activeDragElement: Element? = null
    private var focused: Element? = null
        set(value) {
            if (field === value) {
                if (value is TextInputElement || value is TextBoxElement) value.onFocusChange(true)
                return
            }
            field?.onFocusChange(false)
            field = value
            value?.onFocusChange(true)
        }
    private var capturingElement: MouseCapturing? = null
    private var capturingElementOffset: Vec2f = Vec2f.EMPTY

    override fun forceSilentApply() {
        val placed = placeRows(size.x.toInt(), size.y.toInt()) != null
        fun width(available: Float) = if (placed) preferredElementWidth else maxOf(minOf(preferredElementWidth, available - 2 * buttonYMargin), 0.0f)
        val fitting = width(size.x)
        val fixed = width(maxOf(size.x, SMALLEST_WIDTH))
        var maxElementWidth = fitting
        val listRows = rows.filter { row -> row.any { it is ScrollListElement } }
        if (listRows.isNotEmpty()) {
            val others = rows.filter { row -> row.none { it is ScrollListElement } }.sumOf { it.height.toDouble() }.toFloat() + (rows.size - 1) * buttonYMargin + 2 * SCREEN_MARGIN
            val height = (size.y - others) / listRows.size
            for (row in listRows) {
                for (list in row.filterIsInstance<ScrollListElement>()) list.fit(height)
            }
        }

        var totalHeight = 0.0f
        for (row in rows) {
            val width = elementWidth(row) ?: (((if (row.any { it.keepsSize }) fixed else fitting) - (row.size - 1) * columnMargin) / row.size)
            var height = 0.0f
            for (element in row) {
                element.size = Vec2f(width, if (placed && element is AbstractButtonElement) ScreenSpec.BUTTON_HEIGHT.toFloat() else element.size.y)
                height = maxOf(height, element.size.y)
            }
            maxElementWidth = maxOf(maxElementWidth, row.sumOf { it.size.x.toDouble() }.toFloat() + (row.size - 1) * columnMargin) // width may not be changeable
            totalHeight += height
        }
        this.maxElementWidth = maxElementWidth
        totalHeight += maxOf(0.0f, (rows.size - 1) * buttonYMargin)
        this.totalHeight = totalHeight
        super.forceSilentApply()
        cacheUpToDate = false
    }

    /** The width of each element of [row]; null shares the preferred width in equal columns */
    protected open fun elementWidth(row: List<Element>): Float? = null

    /** Adds a row; several elements share it in equal columns */
    fun add(vararg row: Element) {
        for (element in row) element.parent = this
        rows += row.toList()
        forceSilentApply()
    }

    private val List<Element>.width get() = sumOf { it.size.x.toDouble() }.toFloat() + (size - 1) * columnMargin
    private val List<Element>.height get() = maxOf { it.size.y }

    operator fun plusAssign(element: Element) = add(element)

    /** Left edge and top of every row in GUI pixels where the screen's spec fixes them, a text row's top being its glyph top and a centred text row centred on the screen, buttons then 20 high (ui/widgets); null stacks the rows centred on the screen. */
    protected open fun placeRows(width: Int, height: Int): List<ScreenSpec.Point>? = null

    private val List<Element>.text get() = singleOrNull() as? TextElement
    private val List<Element>.textTop get() = text?.properties?.let { it.charSpacing.top * it.scale } ?: 0.0f

    private fun origins(): List<Vec2f> {
        val size = size
        placeRows(size.x.toInt(), size.y.toInt())?.let { placed ->
            return rows.mapIndexed { index, row ->
                val x = if (row.text?.properties?.alignment == HorizontalAlignments.CENTER) ScreenSpec.alignX(size.x.toInt(), row.width.toInt()) else placed[index].x
                Vec2f(x.toFloat(), placed[index].y - row.textTop)
            }
        }
        val origins: MutableList<Vec2f> = mutableListOf()
        var y = truncate((size.y - totalHeight) / 2)
        for (row in rows) {
            origins += Vec2f(truncate((size.x - row.width) / 2), floor(y))
            y += row.height + buttonYMargin
        }
        return origins
    }

    /** Left edges of the row's elements, on whole GUI pixels: an edge between two would sample the texel beside its sprite. */
    private fun List<Element>.lefts(origin: Vec2f): List<Float> {
        var x = origin.x
        return map { element -> floor(x).also { x += element.size.x + columnMargin } }
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        for ((row, origin) in rows.zip(origins())) {
            for ((element, x) in row.zip(row.lefts(origin))) {
                element.render(offset + Vec2f(x, origin.y), consumer, options)
            }
        }
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        if (!guiRenderer.widgetInput.inputType.isKeyboard) super<AbstractLayout>.onMouseEnter(position, absolute)
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        // Check if an element is capturing mouse
        val capturing = capturingElement
        if (capturing != null && capturing.isCapturingMouse) {
            capturing.onMouseMoveOutside(position - capturingElementOffset)
            return true
        }
        if (capturing != null && !capturing.isCapturingMouse) {
            capturingElement = null
        }

        if (!guiRenderer.widgetInput.inputType.isKeyboard) super<AbstractLayout>.onMouseMove(position, absolute)
        return true
    }

    override fun onMouseLeave(): Boolean {
        super<Screen>.onMouseLeave()
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        val capturing = capturingElement
        if (capturing != null && capturing.isCapturingMouse) {
            if (capturing.onMouseActionOutside(position - capturingElementOffset, button, action)) {
                if (!capturing.isCapturingMouse) {
                    capturingElement = null
                }
                return true
            }
        }
        
        val (element, delta) = getAt(position) ?: return action != MouseActions.PRESS
        val handled = element.onMouseAction(delta, button, action, count)
        if (handled && action == MouseActions.PRESS && button == MouseButtons.LEFT && element.canFocus && element in elements) focused = element
        
        // Track elements that start capturing mouse
        if (element is MouseCapturing && element.isCapturingMouse) {
            capturingElement = element
            capturingElementOffset = Vec2f(position.x - delta.x, position.y - delta.y)
        }

        return handled || action != MouseActions.PRESS
    }

    override fun onChildChange(child: Element) {
        forceSilentApply()
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        for ((row, origin) in rows.zip(origins())) {
            val y = position.y - origin.y
            if (y < 0 || y >= row.height) continue
            for ((element, left) in row.zip(row.lefts(origin))) {
                val x = position.x - left
                if (x < 0) return null
                if (x < element.size.x) return if (y < element.size.y) Pair(element, Vec2f(x, y)) else null
            }
            return null
        }
        return null
    }

    override fun tick() {
        for (element in elements) {
            element.tick()
        }
        super.tick()
    }

    protected val focusedElement get() = focused
    protected val contentSize get() = Vec2f(maxElementWidth, totalHeight)

    /** Top-left corner of [element] in GUI pixels, null when it is not on this menu. */
    fun position(element: Element): Vec2f? = layoutRects().find { it.element === element }?.let { Vec2f(it.rect.x, it.rect.y) }

    /** Whether a focused text box takes key input. */
    val typing get() = focused is TextBoxElement || focused is TextInputElement

    override val narrationTitle get() = (rows.firstOrNull()?.singleOrNull() as? TextElement)?.chatComponent?.plain ?: ""

    override fun narratables(): List<NarratableEntry> = elements.flatMap { narratables(it) }

    protected open fun narratables(element: Element): List<NarratableEntry> = when {
        element is ScrollListElement && element.items.isNotEmpty() && element.items.all { it is NarratableRow } -> {
            val rows = element.items.map { it as NarratableRow }
            val focusedRow = if (element === focused) rows.firstOrNull { it.rowSelected } else null
            listOf(NarratableRow.list(element, rows, focusedRow, rows.firstOrNull { it.rowHovered && !guiRenderer.widgetInput.inputType.isKeyboard }))
        }
        element is ScrollListElement && element.items.isNotEmpty() && element.items.all { it is WidgetRow } -> listOf(widgetRows(element))
        element is ScrollListElement -> element.items.filterIsInstance<Narratable>().map { it.narratable() }
        element.canFocus -> listOf(NarratableEntry.widget(element, element === focused, element === activeElement && !guiRenderer.widgetInput.inputType.isKeyboard))
        else -> emptyList()
    }

    /** The row of [list] under the current pointer while the last input was the mouse, with the pointer's position in that row. */
    private fun pointedRow(list: ScrollListElement): Pair<Element, Vec2f>? {
        if (guiRenderer.widgetInput.inputType.isKeyboard) return null
        val origin = position(list) ?: return null
        return list.getAt(guiRenderer.currentMousePosition - layoutOffset - origin)
    }

    private val rowSelectors: MutableMap<ScrollListElement, NarrationSelector<Element>> = mutableMapOf()

    /** A list of widget rows is one candidate: the hovered row's widget, or only the list position where no widget is under the pointer. */
    private fun widgetRows(list: ScrollListElement): NarratableEntry {
        val rows = list.items.map { it as WidgetRow }
        val pointed = pointedRow(list)
        val hoveredRow = pointed?.let { list.items.indexOf(it.first) }?.takeIf { it >= 0 }
        val focusedWidget = list.focusedWidget
        val focusedRow = focusedWidget?.let { widget -> rows.indexOfFirst { widget in it.widgets } }?.takeIf { it >= 0 }
        return NarratableEntry(list, focusedRow != null, hoveredRow != null) { output ->
            val index = WidgetNarration.narratedRow(output.trigger, hoveredRow, focusedRow) ?: return@NarratableEntry
            val widgets = rows[index].widgets
            val hoveredWidget = pointed?.takeIf { index == hoveredRow }?.let { rows[index].widgetAt(it.second) }
            val pick = rowSelectors.getOrPut(list) { NarrationSelector() }.select(widgets, output.trigger) { NarrationPriorities.of(it === focusedWidget, it === hoveredWidget, output.trigger) }?.entry
            val narration = pick?.let { NarratableEntry.widget(it, it === focusedWidget, it === hoveredWidget) }
            WidgetNarration.widgetRow(output, narration?.narrate, widgets.indexOf(pick), widgets.size, index, rows.size)
        }
    }

    override fun onKeyboardInput() = focus(focused)

    /** In mouse mode the hover stays with the pointer; [editing] puts a text field into edit mode. */
    fun focus(element: Element?, editing: Boolean = false) {
        if (!guiRenderer.widgetInput.inputType.isKeyboard) {
            focused = element
            return
        }
        activeElement?.onMouseLeave()
        activeElement = element
        focused = element
        if (editing) element?.startEditing()
        val node = layoutRects().find { it.element === element } ?: return
        node.element.onMouseEnter(Vec2f.EMPTY, layoutOffset + Vec2f(node.rect.x, node.rect.y))
    }

    private fun layoutRects(): List<ElementFocusNode<Element>> {
        val nodes: MutableList<ElementFocusNode<Element>> = mutableListOf()
        for ((row, origin) in rows.zip(origins())) {
            var x = origin.x
            for (element in row) {
                nodes += ElementFocusNode(element, element, Rect(x.toInt(), origin.y.toInt(), element.size.x.toInt(), element.size.y.toInt()))
                x += element.size.x + columnMargin
            }
        }
        return nodes
    }

    private fun navigate(event: FocusNavigationEvent) {
        navigateFocus(Rect(0, 0, size.x.toInt(), size.y.toInt()), layoutRects(), focused, focused, event) { focus(it) }
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (focused?.onKey(key, type) == true) return true
        if (type == KeyChangeTypes.RELEASE) return false
        // navigation goes by the key the layout puts there
        val event = when (context.window.layoutKey(key)) {
            KeyCodes.KEY_TAB -> FocusNavigationEvent.Tab(!guiRenderer.isKeyDown(ModifierKeys.SHIFT))
            KeyCodes.KEY_RIGHT -> FocusNavigationEvent.Arrow(FocusDirection.RIGHT)
            KeyCodes.KEY_LEFT -> FocusNavigationEvent.Arrow(FocusDirection.LEFT)
            KeyCodes.KEY_DOWN -> FocusNavigationEvent.Arrow(FocusDirection.DOWN)
            KeyCodes.KEY_UP -> FocusNavigationEvent.Arrow(FocusDirection.UP)
            else -> return false
        }
        navigate(event)
        return true
    }

    override fun onCharPress(char: Int): Boolean {
        focused?.onCharPress(char)
        return true
    }

    override fun onComposition(composition: Composition?) {
        focused?.onComposition(composition)
    }

    override val capturesTextInput: Boolean get() = focused?.capturesTextInput == true

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val (element, delta) = getAt(position) ?: return true
        element.onScroll(delta, scrollOffset)
        return true
    }

    private fun reset() {
        for (element in elements) {
            element.onClose()
        }
        activeElement?.onMouseLeave()
        activeElement = null
        focused = null
    }

    /** The element focused in every input mode when the screen opens or is rebuilt after a resize; null focuses the first stop, in keyboard mode only. */
    protected open val initialFocus: Element? get() = null

    private fun applyInitialFocus() {
        initialFocus?.let { return focus(it, editing = true) }
        if (guiRenderer.widgetInput.inputType.isKeyboard) navigate(FocusNavigationEvent.Tab(true))
    }

    /** Keep class of spec ui/gaps A2: a return keeps the widgets' state and focus and applies no initial focus. */
    protected open val keepsState: Boolean get() = false
    private var opened = false

    override fun onOpen() {
        super.onOpen()
        if (opened && keepsState) {
            if (guiRenderer.widgetInput.inputType.isKeyboard) focused?.let { focus(it) }
            return
        }
        opened = true
        reset()
        applyInitialFocus()
    }

    /** Another screen opened over this one: only a widget capturing text input loses focus. */
    override fun onHide() {
        super.onHide()
        activeElement?.onMouseLeave()
        activeElement = null
        if (focused?.capturesTextInput == true) focused = null
    }

    override fun onGuiResize() {
        if (!opened) return
        if (keepsState) {
            if (guiRenderer.widgetInput.inputType.isKeyboard) focused?.let { focus(it) }
            return
        }
        reset()
        applyInitialFocus()
    }

    override fun onClose() {
        super.onClose()
        reset()
    }

    private companion object {
        const val BUTTON_Y_MARGIN = 5.0f
        const val COLUMN_MARGIN = 10.0f
        const val SCREEN_MARGIN = 10.0f

        /** Buttons, sliders and text boxes get no narrower than on a GUI this wide; a smaller one cuts them off on both sides */
        const val SMALLEST_WIDTH = 320.0f
    }

    @Deprecated("i18n")
    protected fun translate(key: String): String {
        return IntegratedLanguage.LANGUAGE.forceTranslate(key.i18n().translationKey).message
    }

    @Deprecated("i18n")
    protected fun formatEnabled(key: String, enabled: Boolean): String {
        return "${translate(key)}: ${ScreenText.tr(context, if (enabled) "options.on" else "options.off").message}"
    }
}
