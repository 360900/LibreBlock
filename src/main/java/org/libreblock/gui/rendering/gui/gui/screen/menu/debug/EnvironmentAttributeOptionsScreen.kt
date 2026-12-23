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
import org.libreblock.data.world.environment.EnvironmentAttribute
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.gui.narrator.NarratableRow
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu

/** Debug Environment Attribute Options screen (F3+5): selects the attribute shown by the HUD entry and world visualizer. */
class EnvironmentAttributeOptionsScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val debug = guiRenderer.context.debug
    private val list = ScrollListElement(guiRenderer, ROW_HEIGHT)
    private val search: TextBoxElement

    init {
        this += TextElement(guiRenderer, "Environment Attribute Options", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        guiRenderer.gui.narration.building(this)
        search = TextBoxElement(guiRenderer, placeholder = "Search...", onChangeCallback = { rebuild(); guiRenderer.gui.narration.changed(this) })
        this += search
        this += list
        list.onSelect = { (it as? AttributeRow)?.submit() }
        this += ButtonElement(guiRenderer, "Done") { guiRenderer.gui.pop() }
        rebuild()
    }

    override fun onOpen() {
        super.onOpen()
        list.items.firstOrNull { (it as AttributeRow).rowSelected }?.let { list.reveal(it, keyboard = false) }
    }

    /** The screen and the HUD pass both draw the debug overlay, the screen's copy behind its menu blur. */
    override fun drawBehindBlur() {
        guiRenderer.hud?.drawDebugPreview()
    }

    override fun drawAfterBlur() {
        guiRenderer.hud?.drawDebugCharts()
    }

    private fun rebuild() {
        val needle = search.value.trim().lowercase()
        list.items = EnvironmentAttributes.ATTRIBUTES
            .filter { needle.isEmpty() || it.identifier.toString().lowercase().contains(needle) }
            .map(::AttributeRow)
    }

    private fun label(attribute: EnvironmentAttribute<*>): String =
        if (attribute == debug.selectedEnvironmentAttribute) "> ${attribute.identifier}" else attribute.identifier.toString()

    private fun select(attribute: EnvironmentAttribute<*>) {
        val previous = debug.selectedEnvironmentAttribute
        if (attribute == previous) return
        debug.selectedEnvironmentAttribute = attribute
        for (row in list.items.filterIsInstance<AttributeRow>()) {
            if (row.attribute == previous || row.attribute == attribute) row.textElement.text = label(row.attribute)
        }
        guiRenderer.gui.narration.changed(this)
    }

    private inner class AttributeRow(val attribute: EnvironmentAttribute<*>) :
        ButtonElement(guiRenderer, label(attribute), onSubmit = { select(attribute) }), NarratableRow {
        override val rowSelected get() = attribute == debug.selectedEnvironmentAttribute
        override val rowHovered get() = list.hovered === this
        override fun rowTitle(output: NarrationOutput) = attribute.identifier.toString()

        init {
            size = Vec2f(PREFERRED_WIDTH, ROW_HEIGHT - 2.0f)
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<EnvironmentAttributeOptionsScreen>> {
        private const val PREFERRED_WIDTH = 280.0f
        private const val ROW_HEIGHT = 22.0f

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(EnvironmentAttributeOptionsScreen(guiRenderer))
    }
}
