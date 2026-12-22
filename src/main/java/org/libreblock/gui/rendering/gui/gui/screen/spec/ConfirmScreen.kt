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
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** A two-button confirmation screen (spec ui/screens statement 27); Escape answers "no" once the delay is over. */
open class ConfirmScreen(
    guiRenderer: GUIRenderer,
    val title: ChatComponent,
    message: ChatComponent,
    yes: ChatComponent,
    no: ChatComponent,
    background: Backgrounds = Backgrounds.MENU,
    private val delay: Int = 0,
    private val onEscape: (() -> Unit)? = null,
    private val onAnswer: (Boolean) -> Unit,
) : SpecScreen(guiRenderer, background) {
    val message = TextElement(guiRenderer, message, background = null, properties = WRAPPED).apply { maxLines = ScreenSpec.Confirm.MAX_LINES }
    val yesButton = button(yes) { onAnswer(true) }
    val noButton = button(no) { onAnswer(false) }
    private var ticks = 0

    override val narrationTitle get() = WidgetNarration.join(title.plain, message.chatComponent.plain)

    init {
        add(this.message)
        canPop = false
        updateDelay()
    }

    private fun updateDelay() {
        val waiting = ticks < delay
        yesButton.disabled = waiting
        noButton.disabled = waiting
    }

    override fun layout(width: Int, height: Int) {
        message.prefMaxSize = Vec2f(width - 50, ScreenSpec.Confirm.MAX_LINES * ScreenSpec.FONT_HEIGHT)
        val lines = if (message.chatComponent.message.isEmpty()) 0 else message.info.lines.size
        val (_, messageY, buttons) = ScreenSpec.Confirm.layout(width, height, lines)
        move(message, ScreenSpec.alignX(width, message.size.x.toInt()), messageY)
        move(yesButton, buttons.x, buttons.y)
        move(noButton, buttons.x + ScreenSpec.BUTTON_WIDTH + ScreenSpec.Confirm.BUTTON_GAP, buttons.y)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val lines = if (message.chatComponent.message.isEmpty()) 0 else message.info.lines.size
        val (titleY, _, _) = ScreenSpec.Confirm.layout(width, height, lines)
        canvas.text(title, ScreenSpec.centeredLeft(width / 2, canvas.width(title)), titleY)
    }

    override fun tick() {
        super.tick()
        if (ticks < delay) {
            ticks++
            updateDelay()
        }
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (key == KeyCodes.KEY_ESCAPE && type == KeyChangeTypes.PRESS) {
            if (ticks >= delay) onEscape?.invoke() ?: onAnswer(false)
            return true
        }
        return super.onKey(key, type)
    }

    companion object {
        val WRAPPED = TextRenderProperties(HorizontalAlignments.CENTER, charSpacing = CharSpacing(0.0f, 1.0f))
    }
}
