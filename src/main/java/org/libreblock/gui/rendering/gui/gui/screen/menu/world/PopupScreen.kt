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

package org.libreblock.gui.rendering.gui.gui.screen.menu.world

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.widgets.PopupLayout

/** A popup over the screen behind it, which is drawn below the popup with its own blur; closing returns to that screen. */
open class PopupScreen(
    guiRenderer: GUIRenderer,
    private val behind: SpecScreen?,
    val title: ChatComponent,
    message: ChatComponent,
    buttons: List<Pair<ChatComponent, () -> Unit>>,
) : SpecScreen(guiRenderer, if (behind == null) Backgrounds.MENU else Backgrounds.NONE) {
    private val titleText = add(TextElement(guiRenderer, ScreenText.styled(title) { it.bold() }, background = null, properties = ConfirmScreen.WRAPPED))
    val message = add(TextElement(guiRenderer, message, background = null, properties = ConfirmScreen.WRAPPED))
    val buttons: List<ButtonElement> = buttons.map { (text, action) -> button(text, PopupLayout.buttonWidth(buttons.size)) { action() } }
    private var frame = ScreenSpec.Rect(0, 0, 0, 0)

    override val narrationTitle get() = WidgetNarration.join(title.message, message.chatComponent.plain)
    override val menuBlur get() = behind?.menuBlur ?: super.menuBlur
    override val backgroundScreen get() = behind
    override val keepsBackgroundBlur get() = true

    override fun layout(width: Int, height: Int) {
        val content = PopupLayout.contentWidth()
        for (text in listOf(titleText, message)) text.prefMaxSize = Vec2f(content, Short.MAX_VALUE.toInt())
        val total = titleText.size.y.toInt() + PopupLayout.SPACING + message.size.y.toInt() + PopupLayout.SPACING + ScreenSpec.BUTTON_HEIGHT
        val x = ScreenSpec.alignX(width, content)
        var y = ScreenSpec.alignX(height, total)
        frame = ScreenSpec.Rect(x - PopupLayout.MARGIN, y - PopupLayout.MARGIN, content + 2 * PopupLayout.MARGIN, total + 2 * PopupLayout.MARGIN)
        for (text in listOf(titleText, message)) {
            move(text, x + ScreenSpec.alignX(content, text.textWidth), y)
            y += text.size.y.toInt() + PopupLayout.SPACING
        }
        val row = buttons.sumOf { it.size.x.toInt() } + PopupLayout.BUTTON_SPACING * (buttons.size - 1)
        var left = x + ScreenSpec.alignX(content, row)
        for (button in buttons) {
            move(button, left, y)
            left += button.size.x.toInt() + PopupLayout.BUTTON_SPACING
        }
    }

    override fun drawBackground(canvas: HudCanvas) {
        if (behind == null) super.drawBackground(canvas) else canvas.fill(0, 0, width, height, DIM)
        ScreenCanvas(guiRenderer, canvas.offset, canvas.consumer, canvas.options).sprite(PopupLayout.BACKGROUND.path, frame.x, frame.y, frame.width, frame.height)
    }

    private companion object {
        const val DIM = 0x80000000.toInt()
    }
}
