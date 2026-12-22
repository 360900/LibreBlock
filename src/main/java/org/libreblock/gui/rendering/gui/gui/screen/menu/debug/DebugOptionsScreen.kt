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
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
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
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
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

    /** The entry list is one widget-row list: the hovered row's button, or only the list position where the pointer is on the row but not on its button. */
    override fun narratables(element: Element): List<NarratableEntry> {
        if (element !== list) return super.narratables(element)
        if (list.items.isEmpty()) return emptyList()
        val pointed = pointedRow()
        return listOf(NarratableEntry(list, false, pointed != null) { output ->
            val (row, local) = pointed ?: return@NarratableEntry
            WidgetNarration.widgetRow(output, row.takeIf { it.onButton(local) }?.let { it::narrate }, 0, 1, list.items.indexOf(row), list.items.size)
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
    ) : Element(guiRenderer) {
        private val dimmed = isDimmed(entry, reduced)
        private val button = ButtonElement(guiRenderer, label()) {
            debug[entry] = cycleStatus(debug[entry])
            updateLabel()
        }
        private var popper: TextPopper? = null

        override var size: Vec2f
            get() = super.size
            set(value) {
                super.size = value
                button.size = Vec2f(value.x, ROW_HEIGHT - 2.0f)
                button.forceSilentApply()
            }

        init {
            button.parent = this
            size = Vec2f(PREFERRED_WIDTH, ROW_HEIGHT)
        }

        /** Whether [position] in this row is on its button, which leaves a margin of 1 pixel above and below. */
        fun onButton(position: Vec2f) = position.y >= 1.0f && position.y < ROW_HEIGHT - 1.0f && position.x < button.size.x

        private fun statusLabel(status: DebugEntryStatus?): String = when (status ?: DebugEntryStatus.NEVER) {
            DebugEntryStatus.ALWAYS_ON -> "Always On"
            DebugEntryStatus.IN_OVERLAY -> "In Overlay"
            DebugEntryStatus.NEVER -> "Never"
        }

        fun narrate(output: NarrationOutput) {
            val status = debug[entry] ?: DebugEntryStatus.NEVER
            val state = when (status) {
                DebugEntryStatus.ALWAYS_ON -> RowNarration.DebugStates.ALWAYS
                DebugEntryStatus.IN_OVERLAY -> RowNarration.DebugStates.IN_OVERLAY
                DebugEntryStatus.NEVER -> RowNarration.DebugStates.NEVER
            }
            output.add(NarrationElements.TITLE, RowNarration.debugButton(output, entry.path, dimmed, state, statusLabel(status)))
            WidgetNarration.tooltip(output, REDUCED_TOOLTIP.takeIf { dimmed })
            output.add(NarrationElements.USAGE, output.tr("narration.cycle_button.usage.hovered", statusLabel(cycleStatus(status))))
        }

        private fun label(): ChatComponent {
            val text = "${entry.path}: ${statusLabel(debug[entry])}"
            if (!dimmed) return TextComponent(text)
            return BaseComponent(TextComponent(text, color = DIMMED_COLOR.rgba()).italic())
        }

        private fun updateLabel() {
            button.textElement.text = label()
            button.textElement.silentApply()
            cacheUpToDate = false
        }

        override fun forceSilentApply() {
            button.size = Vec2f(size.x, ROW_HEIGHT - 2.0f)
            button.forceSilentApply()
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            button.render(offset + Vec2f(0.0f, 1.0f), consumer, options)
        }

        override fun onFocusChange(focused: Boolean) {
            button.onFocusChange(focused)
        }

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            if (dimmed && popper == null) {
                popper = TextPopper(guiRenderer, absolute, TextComponent(REDUCED_TOOLTIP), widget = Popper.widget(this, position, absolute)).also { guiRenderer.popper.add(it) }
            }
            return button.onMouseEnter(position, absolute)
        }

        override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
            popper?.position = absolute
            return button.onMouseMove(position, absolute)
        }

        override fun onMouseLeave(): Boolean {
            popper?.let { guiRenderer.popper.remove(it); popper = null }
            return button.onMouseLeave()
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            return this.button.onMouseAction(position, button, action, count)
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<DebugOptionsScreen>> {
        private const val PREFERRED_WIDTH = 280.0f
        private const val ROW_HEIGHT = 22.0f
        val DIMMED_COLOR = RGBColor(0x808080)
        const val REDUCED_TOOLTIP = "Hidden by reduced debug info"

        fun visibleEntries(restricted: Boolean, query: String): List<ResourceLocation> {
            val needle = query.trim().lowercase()
            return DebugEntries.ALL.filter { entry ->
                (restricted || entry !in DebugEntries.RESTRICTED) && (needle.isEmpty() || entry.toString().lowercase().contains(needle))
            }
        }

        fun cycleStatus(status: DebugEntryStatus?): DebugEntryStatus = when (status ?: DebugEntryStatus.NEVER) {
            DebugEntryStatus.NEVER -> DebugEntryStatus.IN_OVERLAY
            DebugEntryStatus.IN_OVERLAY -> DebugEntryStatus.ALWAYS_ON
            DebugEntryStatus.ALWAYS_ON -> DebugEntryStatus.NEVER
        }

        fun isDimmed(entry: ResourceLocation, reduced: Boolean): Boolean = reduced && entry !in DebugEntries.REDUCED

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<DebugOptionsScreen> {
            return LayoutedGUIElement(DebugOptionsScreen(guiRenderer))
        }
    }
}
