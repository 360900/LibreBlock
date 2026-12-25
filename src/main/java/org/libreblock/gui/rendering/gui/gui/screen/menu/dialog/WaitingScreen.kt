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
package org.libreblock.gui.rendering.gui.gui.screen.menu.dialog

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.DialogLogic
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.ElementFocusNode
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.navigateFocus
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.FocusDirection
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** Shown after an action of a `wait_for_response` dialog (spec ui/dialogs statements 33 to 36). It does not pause the game. */
class WaitingScreen(guiRenderer: GUIRenderer) : Screen(guiRenderer), EscapeHandler, NarratableScreen {
    private val titleComponent = DialogScreens.translate(guiRenderer, "gui.waitingForResponse.title")
    private val title = TextElement(guiRenderer, titleComponent, background = null, parent = this, properties = DIALOG_TEXT)
    val button = DialogButtonElement(guiRenderer, ChatComponent.of(""), WIDTH) { close() }
    private var ticks = 0
    private var hovered = false
    private var focused = false
    var state = DialogLogic.waiting(0)
        private set

    override val narrationTitle get() = titleComponent.plain
    override fun narratables(): List<NarratableEntry> = if (state.active) listOf(NarratableEntry.widget(button, focused, hovered && !guiRenderer.widgetInput.inputType.isKeyboard)) else emptyList()

    init {
        canPop = false
        button.parent = this
        button.disabled = true
    }

    private fun close() {
        if (state.active) DialogScreens.close(guiRenderer, this)
    }

    override fun tick() {
        super.tick()
        if (!state.active) step()
    }

    private fun step() {
        val previous = state
        val next = DialogLogic.waiting(ticks++)
        if (next == state) return
        state = next
        canPop = next.active
        button.disabled = !next.active
        button.textElement.text = when {
            next.active -> DialogScreens.translate(guiRenderer, "gui.back")
            next.visible -> DialogScreens.translate(guiRenderer, "gui.waitingForResponse.button.inactive", next.countdown)
            else -> ChatComponent.of("")
        }
        cacheUpToDate = false
        if (next.active && !previous.active) guiRenderer.gui.narration.changed(this)
    }

    private val buttonPosition get() = Vec2f(((size.x - WIDTH) / 2).toInt(), minOf(63.0f, size.y - DialogLogic.BUTTON_HEIGHT).toInt())

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        title.render(offset + Vec2f(ScreenSpec.frameX(size.x.toInt(), title.size.x.toInt()), (DialogLogic.HEADER_HEIGHT - DialogLogic.LINE_HEIGHT) / 2), consumer, options)
        if (state.visible) button.render(offset + buttonPosition, consumer, options)
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    private fun inside(position: Vec2f): Boolean {
        val delta = position - buttonPosition
        return state.visible && delta.x >= 0 && delta.y >= 0 && delta.x < WIDTH && delta.y < DialogLogic.BUTTON_HEIGHT
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        val inside = inside(position)
        if (inside != hovered) {
            hovered = inside
            if (inside) button.onMouseEnter(position - buttonPosition, absolute) else button.onMouseLeave()
        }
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (inside(position)) this.button.onMouseAction(position - buttonPosition, button, action, count)
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (focused && button.onKey(key, type)) return true
        if (type == KeyChangeTypes.RELEASE) return false
        val event = when (context.window.layoutKey(key)) {
            KeyCodes.KEY_TAB -> FocusNavigationEvent.Tab(!guiRenderer.isKeyDown(ModifierKeys.SHIFT))
            KeyCodes.KEY_RIGHT -> FocusNavigationEvent.Arrow(FocusDirection.RIGHT)
            KeyCodes.KEY_LEFT -> FocusNavigationEvent.Arrow(FocusDirection.LEFT)
            KeyCodes.KEY_DOWN -> FocusNavigationEvent.Arrow(FocusDirection.DOWN)
            KeyCodes.KEY_UP -> FocusNavigationEvent.Arrow(FocusDirection.UP)
            else -> return false
        }
        val rect = buttonPosition.let { Rect(it.x.toInt(), it.y.toInt(), WIDTH, DialogLogic.BUTTON_HEIGHT) }
        navigateFocus(Rect(0, 0, size.x.toInt(), size.y.toInt()), listOf(ElementFocusNode(button, button, rect)), button.takeIf { focused }, button, event) {
            focused = it != null
            button.onFocusChange(focused)
        }
        return true
    }

    override fun onEscape() = close()

    override fun onClose() {
        button.onMouseLeave()
        hovered = false
    }

    private companion object {
        const val WIDTH = 200
    }
}
