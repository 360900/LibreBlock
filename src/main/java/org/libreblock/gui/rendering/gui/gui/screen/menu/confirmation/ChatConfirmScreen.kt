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

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu

/** Confirmation screen (spec ui/chat statements 35 and 36, ui/screens statement 27): rows 8 apart, 16 extra above the buttons, message wrapped at GUI width - 50. */
open class ChatConfirmScreen(
    guiRenderer: GUIRenderer,
    title: ChatComponent,
    message: ChatComponent,
    warning: ChatComponent?,
    private val buttonWidth: Float,
    buttons: List<Pair<ChatComponent, () -> Unit>>,
) : Menu(guiRenderer, guiRenderer.scaledSize.x - MESSAGE_MARGIN, BUTTON_GAP, ROW_GAP) {

    val buttons = buttons.map { (text, action) -> ButtonElement(guiRenderer, text) { action() } }
    private val messageElement = TextElement(guiRenderer, message, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, charSpacing = CharSpacing(0.0f, 1.0f))).apply { maxLines = MAX_LINES; fit() }

    /** Title and message joined, then the warning when there is one (ui/narration 48, ui/chat 35). */
    override val narrationTitle = WidgetNarration.join(*listOfNotNull(title, message, warning).map { it.plain }.toTypedArray())

    init {
        add(TextElement(guiRenderer, title, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, charSpacing = CharSpacing(0.0f, 1.0f))))
        add(messageElement)
        if (warning != null) add(TextElement(guiRenderer, warning, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, fallbackColor = WARNING_COLOR, charSpacing = CharSpacing(0.0f, 1.0f))))
        add(SpacerElement(guiRenderer, Vec2f(0.0f, BUTTON_SPACING - ROW_GAP)))
        for (button in this.buttons) button.size = Vec2f(buttonWidth, BUTTON_HEIGHT)
        add(*this.buttons.toTypedArray())
    }

    override fun applyMaxSize(max: MVec2f) = Unit

    override fun elementWidth(row: List<Element>) = if (row.firstOrNull() is ButtonElement) buttonWidth else null

    private fun TextElement.fit() {
        prefMaxSize = Vec2f(guiRenderer.scaledSize.x - MESSAGE_MARGIN, MAX_LINES * 9.0f)
    }

    override fun onGuiResize() {
        messageElement.fit()
        super.onGuiResize()
    }

    fun show() = guiRenderer.gui.push(this)

    companion object {
        const val MESSAGE_MARGIN = 50.0f
        const val MAX_LINES = 15
        const val ROW_GAP = 8.0f
        const val BUTTON_SPACING = 16.0f
        const val BUTTON_GAP = 4.0f
        const val BUTTON_HEIGHT = 20.0f
        const val LINK_BUTTON_WIDTH = 100.0f
        const val COMMAND_BUTTON_WIDTH = 150.0f
        val WARNING_COLOR = RGBAColor(0xFF, 0xCC, 0xCC, 0xFF)
    }
}
