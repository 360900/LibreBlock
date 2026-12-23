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

package org.libreblock.gui.rendering.gui.gui.screen.menu.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationPriorities
import org.libreblock.gui.narrator.NarrationSelector
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.layout.WidgetRow
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import kotlin.math.roundToInt

/** Debug Options screen (F3+F6). */
class DebugOptionsScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val debug = guiRenderer.context.debug
    private val hud = guiRenderer.context.environment.profiles.gui.hud
    private val search: TextBoxElement
    private val list = ScrollListElement(guiRenderer, ROW_HEIGHT)
    private val scaleSlider: SliderElement
    private val rowSelector = NarrationSelector<Element>()
    /** Debug actions run with this screen open (F3 combinations) can change the entries; listened to while it is open. */
    private val onDebugActions: () -> Unit = { rebuild() }

    init {
        this += TextElement(guiRenderer, "Debug Options", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        guiRenderer.gui.narration.building(this)
        search = TextBoxElement(guiRenderer, placeholder = "Search...", onChangeCallback = { rebuild(); guiRenderer.gui.narration.changed(this) })
        this += search
        add(
            ButtonElement(guiRenderer, "Profile: Default") { debug.load("default"); rebuild() },
            ButtonElement(guiRenderer, "Profile: Performance") { debug.load("performance"); rebuild() },
        )
        val framebuffer = guiRenderer.context.window.size
        val maxScale = HudSpec.scale(framebuffer.x, framebuffer.y, forcedUnicode = guiRenderer.environment.profiles.gui.forceUnicodeFont).scale.coerceAtLeast(1)
        scaleSlider = SliderElement(guiRenderer, "Debug GUI Scale", -1.0, maxScale.toDouble(), hud.debugScale.toDouble(), { value -> scaleText(value.roundToInt()) }) { value ->
            hud.debugScale = value.roundToInt()
        }
        scaleSlider.discreteStep = { value, forward -> (value.roundToInt() + if (forward) 1 else -1).coerceIn(-1, maxScale).toDouble() }
        scaleSlider.onRelease = { scaleSlider.value = hud.debugScale.toDouble() }
        this += scaleSlider
        this += list
        this += ButtonElement(guiRenderer, "Done") { guiRenderer.gui.pop() }
        rebuild()
    }

    /** The HUD pass skips the debug overlay while this screen is open; the text columns blur with the menu background and the charts stay unblurred. */
    override fun drawBehindBlur() {
        guiRenderer.hud?.drawDebugPreview()
    }

    override fun drawAfterBlur() {
        guiRenderer.hud?.drawDebugCharts()
    }

    private fun scaleText(scale: Int): String {
        val label = when (scale) {
            -1 -> "Unchanged"
            0 -> "Auto"
            else -> scale.toString()
        }
        return "Debug GUI Scale: $label"
    }

    override fun onOpen() {
        super.onOpen()
        guiRenderer.context.input.addDebugActionsListener(onDebugActions)
        rebuild()
    }

    override fun onClose() {
        super.onClose()
        guiRenderer.context.input.removeDebugActionsListener(onDebugActions)
    }

    /** The row under the current pointer while the last input was the mouse, with the pointer's position in that row. */
    private fun pointedRow(): Pair<EntryRow, Vec2f>? {
        if (guiRenderer.widgetInput.inputType.isKeyboard) return null
        val origin = position(list) ?: return null
        val (row, local) = list.getAt(guiRenderer.currentMousePosition - layoutOffset - origin) ?: return null
        return Pair(row as? EntryRow ?: return null, local)
    }

    /** The entry list is one widget-row list candidate: the hovered row's widget, or only the list position where no widget is under the pointer. */
    override fun narratables(element: Element): List<NarratableEntry> {
        if (element !== list) return super.narratables(element)
        if (list.items.isEmpty()) return emptyList()
        val pointed = pointedRow()
        val hoveredRow = pointed?.let { list.items.indexOf(it.first) }?.takeIf { it >= 0 }
        val focusedWidget = list.focusedWidget
        val focusedRow = focusedWidget?.let { widget -> list.items.indexOfFirst { it is EntryRow && widget in it.widgets } }?.takeIf { it >= 0 }
        return listOf(NarratableEntry(list, focusedRow != null, hoveredRow != null) { output ->
            val index = WidgetNarration.narratedRow(output.trigger, hoveredRow, focusedRow) ?: return@NarratableEntry
            val row = list.items.getOrNull(index) as? EntryRow ?: return@NarratableEntry
            val hoveredWidget = pointed?.takeIf { list.items.indexOf(it.first) == index }?.let { (r, local) -> r.widgetAt(local) }
            val widgets = row.widgets
            val pick = rowSelector.select(widgets, output.trigger) { NarrationPriorities.of(it === focusedWidget, it === hoveredWidget, output.trigger) }?.entry
            val narration = pick?.let { NarratableEntry.widget(it, it === focusedWidget, it === hoveredWidget) }
            WidgetNarration.widgetRow(
                output, narration?.narrate, widgets.indexOf(pick), widgets.size, index, list.items.size,
            )
        })
    }

    private fun rebuild() {
        val reduced = guiRenderer.context.reducedDebugInfo
        val entries = visibleEntries(debug.restricted, search.value)
        list.items = entries.map { entry -> EntryRow(entry, reduced) }
    }

    private inner class EntryRow(
        private val entry: ResourceLocation,
        private val reduced: Boolean,
    ) : Element(guiRenderer), WidgetRow {
        private val dimmed = isDimmed(entry, reduced)
        private val statuses = listOf(DebugEntryStatus.NEVER, DebugEntryStatus.IN_OVERLAY, DebugEntryStatus.ALWAYS_ON)
        private val labels = listOf("OFF", "In Overlay", "Always")
        private val buttons = statuses.mapIndexed { index, status ->
            val label = labels[index]
            ButtonElement(guiRenderer, style(label), disabled = status == currentStatus()) {
                debug[entry] = status
                update()
            }.apply {
                cycle = { CycleNarration(entry.path, label, label, showsName = false) }
                narrationTitle = { output -> RowNarration.debugButton(output, entry.path, dimmed, state(), label) }
                tooltipNarration = { REDUCED_TOOLTIP.takeIf { dimmed } }
            }
        }
        private var hoveredButton: ButtonElement? = null
        private var popper: TextPopper? = null

        override val widgets: List<Element> get() = buttons
        override val rowKey: Any? get() = entry

        init {
            for (button in buttons) button.parent = this
            size = Vec2f(PREFERRED_WIDTH, ROW_HEIGHT)
            forceSilentApply()
        }

        private fun currentStatus(): DebugEntryStatus = debug[entry] ?: DebugEntryStatus.NEVER

        private fun state(): RowNarration.DebugStates = when (currentStatus()) {
            DebugEntryStatus.ALWAYS_ON -> RowNarration.DebugStates.ALWAYS
            DebugEntryStatus.IN_OVERLAY -> RowNarration.DebugStates.IN_OVERLAY
            DebugEntryStatus.NEVER -> RowNarration.DebugStates.NEVER
        }

        private fun style(text: String): ChatComponent {
            if (!dimmed) return TextComponent(text)
            return BaseComponent(TextComponent(text, color = DIMMED_COLOR.rgba()).italic())
        }

        private fun buttonLeft(index: Int): Float = size.x - BUTTONS_WIDTH + index * (BUTTON_WIDTH + BUTTON_GAP)

        /** The value button at [position] in this row, leaving a margin of 1 pixel above and below. */
        override fun widgetAt(position: Vec2f): Element? {
            if (position.y < 1.0f || position.y >= ROW_HEIGHT - 1.0f) return null
            for (index in buttons.indices) {
                val left = buttonLeft(index)
                if (position.x >= left && position.x < left + BUTTON_WIDTH) return buttons[index]
            }
            return null
        }

        private fun update() {
            val current = currentStatus()
            for ((index, button) in buttons.withIndex()) button.disabled = statuses[index] == current
            cacheUpToDate = false
        }

        private fun hover(position: Vec2f, absolute: Vec2f): Boolean {
            val next = widgetAt(position) as? ButtonElement
            if (next === hoveredButton) return next?.onMouseMove(position, absolute) ?: false
            hoveredButton?.onMouseLeave()
            hoveredButton = next
            return next?.onMouseEnter(position, absolute) ?: false
        }

        override fun forceSilentApply() {
            for (button in buttons) {
                button.size = Vec2f(BUTTON_WIDTH, ROW_HEIGHT - 2.0f)
                button.forceSilentApply()
            }
            cacheUpToDate = false
        }

        override fun onChildChange(child: Element) {
            cacheUpToDate = false
            super.onChildChange(child)
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val labelRight = buttonLeft(0).toInt() - 2
            if (labelRight > LABEL_X) {
                val canvas = HudCanvas(guiRenderer, offset, consumer, options)
                canvas.label(style(entry.path), LABEL_X, labelRight, 0, ROW_HEIGHT.toInt(), centre = LABEL_X)
            }
            for ((index, button) in buttons.withIndex()) button.render(offset + Vec2f(buttonLeft(index), 1.0f), consumer, options)
        }

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            if (dimmed && popper == null) {
                popper = TextPopper(guiRenderer, absolute, TextComponent(REDUCED_TOOLTIP), widget = Popper.widget(this, position, absolute)).also { guiRenderer.popper.add(it) }
            }
            return hover(position, absolute)
        }

        override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
            popper?.position = absolute
            return hover(position, absolute)
        }

        override fun onMouseLeave(): Boolean {
            popper?.let { guiRenderer.popper.remove(it); popper = null }
            hoveredButton?.onMouseLeave()
            hoveredButton = null
            return true
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            val target = widgetAt(position) as? ButtonElement ?: return false
            return target.onMouseAction(position, button, action, count)
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<DebugOptionsScreen>> {
        private const val PREFERRED_WIDTH = 280.0f
        private const val ROW_HEIGHT = 22.0f
        private const val BUTTON_WIDTH = 56.0f
        private const val BUTTON_GAP = 2.0f
        private const val BUTTONS_WIDTH = 3 * BUTTON_WIDTH + 2 * BUTTON_GAP
        private const val LABEL_X = 4
        val DIMMED_COLOR = RGBColor(0x808080)
        const val REDUCED_TOOLTIP = "Hidden by reduced debug info"

        fun visibleEntries(restricted: Boolean, query: String): List<ResourceLocation> {
            val needle = query.trim().lowercase()
            return DebugEntries.ALL.filter { entry ->
                (restricted || entry !in DebugEntries.RESTRICTED) && (needle.isEmpty() || entry.toString().lowercase().contains(needle))
            }
        }

        fun isDimmed(entry: ResourceLocation, reduced: Boolean): Boolean = reduced && entry !in DebugEntries.REDUCED

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<DebugOptionsScreen> {
            return LayoutedGUIElement(DebugOptionsScreen(guiRenderer))
        }
    }
}
