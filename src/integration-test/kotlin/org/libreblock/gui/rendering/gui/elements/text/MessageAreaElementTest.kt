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

package org.libreblock.gui.rendering.gui.elements.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.CodeOfConductScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerWarningScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The message text area of the warning screens: padded box, and the highlighted text field sprite as its focus cue. */
@Test(groups = ["gui"])
class MessageAreaElementTest {

    /** A renderer whose screen atlas holds the two text field sprites. */
    private fun renderer(): GUIRenderer {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create(session)
        ScreenSpriteTestUtil.load(session, renderer, FIELD, HIGHLIGHTED)
        renderer::gui.forceSet(GUIManager(renderer))
        return renderer
    }

    /** Feeds pointer, key, button and wheel events to [screen] the way the GUI renderer does: input tracker first, then the screen's layer. */
    private class Input(val screen: Menu) {
        private val renderer = screen.guiRenderer
        private val layer = LayoutedGUIElement(screen)

        init {
            renderer.widgetInput.onScreenOpened(false)
        }

        fun move(position: Vec2f) {
            renderer::currentMousePosition.forceSet(DataObserver(position))
            renderer.widgetInput.onMouseMove(position.x.toDouble(), position.y.toDouble())
            layer.onMouseMove(position)
        }

        fun key(code: KeyCodes) {
            renderer.widgetInput.onKeyEvent(WidgetKeys.fromKeyCode(code), true, screen.capturesTextInput)
            layer.onKey(code, KeyChangeTypes.PRESS)
            renderer.widgetInput.onKeyEvent(WidgetKeys.fromKeyCode(code), true, screen.capturesTextInput)
            layer.onKey(code, KeyChangeTypes.RELEASE)
        }

        fun click() {
            renderer.widgetInput.onMouseButton()
            layer.onKey(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.PRESS)
            renderer.widgetInput.onMouseButton()
            layer.onKey(KeyCodes.MOUSE_BUTTON_LEFT, KeyChangeTypes.RELEASE)
        }

        fun wheel() {
            renderer.widgetInput.onMouseWheel()
            layer.onScroll(Vec2f(0.0f, -1.0f))
        }
    }

    /** The text field sprite [screen] draws: one sprite, covering the message box from its (whole pixel) position to position + size. */
    private fun drawnSprite(screen: Menu, message: MessageAreaElement): String {
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        val drawn = ScreenSpriteTestUtil.drawn(screen.guiRenderer, recording, FIELD, HIGHLIGHTED)
        assertTrue(drawn.isNotEmpty(), recording.quads.toString())
        val start = Vec2f(drawn.minOf { it.second.start.x }, drawn.minOf { it.second.start.y })
        assertEquals(Vec2f(start.x.toInt().toFloat(), start.y.toInt().toFloat()), screen.position(message), drawn.toString())
        assertEquals(Vec2f(drawn.maxOf { it.second.end.x }, drawn.maxOf { it.second.end.y }), start + message.size, drawn.toString())
        return drawn.map { it.first }.distinct().single()
    }

    /** After the next tick a changed highlight is drawn again, even when no event reached the message. */
    private fun assertRedrawn(screen: Menu, message: MessageAreaElement, change: () -> Unit) {
        drawnSprite(screen, message)
        message.cacheUpToDate = true
        change()
        screen.tick()
        assertFalse(message.cacheUpToDate)
    }

    private fun assertHighlights(screen: Menu) {
        screen.forceSilentApply()
        val message = screen.narratables().first().element as MessageAreaElement
        val input = Input(screen)
        val away = Vec2f(2.0f, 2.0f)
        val over = screen.position(message)!! + Vec2f(10.0f, 5.0f)

        // mouse mode: highlighted while the pointer is over the box
        input.move(away)
        assertEquals(drawnSprite(screen, message), FIELD)
        input.move(over)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)
        input.move(away)
        assertEquals(drawnSprite(screen, message), FIELD)

        // Tab focuses the message with the pointer elsewhere, a press elsewhere clears focus and returns to mouse mode
        input.key(KeyCodes.KEY_TAB)
        assertEquals(screen.widgetInputType(), InputType.KEYBOARD_TAB)
        assertTrue(screen.narratables().first().focused)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)
        assertRedrawn(screen, message) { input.click() }
        assertFalse(screen.narratables().first().focused)
        assertEquals(screen.widgetInputType(), InputType.MOUSE)
        assertEquals(drawnSprite(screen, message), FIELD)

        // the wheel elsewhere keeps the focus but returns to mouse mode, where only the pointer highlights
        input.key(KeyCodes.KEY_TAB)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)
        assertRedrawn(screen, message) { input.wheel() }
        assertTrue(screen.narratables().first().focused)
        assertEquals(screen.widgetInputType(), InputType.MOUSE)
        assertEquals(drawnSprite(screen, message), FIELD)

        // Tab moves the focus on to the checkbox
        input.key(KeyCodes.KEY_TAB)
        assertTrue(screen.narratables()[1].focused)
        assertEquals(drawnSprite(screen, message), FIELD)

        // a click on the message focuses it under the pointer; in a keyboard mode the pointer no longer highlights
        input.move(over)
        input.click()
        assertTrue(screen.narratables().first().focused)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)
        input.key(KeyCodes.KEY_TAB)
        assertTrue(screen.narratables()[1].focused)
        assertEquals(drawnSprite(screen, message), FIELD)

        // with the focus cleared by a press elsewhere, Enter enters a keyboard mode in which the hovered box is not highlighted
        input.move(away)
        input.click()
        assertTrue(screen.narratables().none { it.focused })
        input.move(over)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)
        assertRedrawn(screen, message) { input.key(KeyCodes.KEY_ENTER) }
        assertEquals(screen.widgetInputType(), InputType.KEYBOARD_SELECTION)
        assertTrue(screen.narratables().none { it.focused })
        assertEquals(drawnSprite(screen, message), FIELD)
    }

    /**
     * Tab focuses the box under the pointer; the pointer then moves from the box's bottom row straight down to the
     * checkbox's top row, too little to leave the keyboard mode, so the menu passes the move to no element. [returnToMouse] there switches to mouse mode, in which the
     * box, no longer under the pointer, is not highlighted.
     */
    private fun assertHoverFollowsPointer(screen: Menu, returnToMouse: (Input) -> Unit) {
        screen.forceSilentApply()
        val message = screen.narratables().first().element as MessageAreaElement
        val check = screen.narratables()[1].element as Element
        val input = Input(screen)
        val box = screen.position(message)!!
        val checkAt = screen.position(check)!!
        val x = maxOf(box.x, checkAt.x) + 2.0f
        val over = Vec2f(x, (box.y.toInt()..checkAt.y.toInt()).last { screen.getAt(Vec2f(x, it.toFloat()))?.first === message }.toFloat())
        val onCheck = Vec2f(x, (box.y.toInt()..checkAt.y.toInt() + 2).first { screen.getAt(Vec2f(x, it.toFloat()))?.first === check }.toFloat())
        assertEquals(screen.getAt(over)?.first, message)
        assertEquals(screen.getAt(onCheck)?.first, check)
        assertTrue(onCheck.y - over.y <= 7.0f, "box $box ${message.size}, check $checkAt")

        input.move(over)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)
        input.key(KeyCodes.KEY_TAB)
        assertTrue(screen.narratables().first().focused)
        input.move(onCheck)
        assertEquals(screen.widgetInputType(), InputType.KEYBOARD_TAB)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)

        assertRedrawn(screen, message) { returnToMouse(input) }
        assertEquals(screen.widgetInputType(), InputType.MOUSE)
        assertEquals(drawnSprite(screen, message), FIELD)
    }

    private fun Menu.widgetInputType() = guiRenderer.widgetInput.inputType

    fun `safety warning message highlights by hover and keyboard focus`() {
        IntegratedLanguage.load("en_us")
        assertHighlights(MultiplayerWarningScreen(renderer()))
    }

    fun `code of conduct message highlights by hover and keyboard focus`() {
        val renderer = renderer()
        assertHighlights(CodeOfConductScreen(renderer, renderer.context.requireSession(), "Be kind"))
    }

    fun `click on the checkbox after a short keyboard mode move leaves the message unhighlighted`() {
        IntegratedLanguage.load("en_us")
        assertHoverFollowsPointer(MultiplayerWarningScreen(renderer())) { it.click() }
        val renderer = renderer()
        assertHoverFollowsPointer(CodeOfConductScreen(renderer, renderer.context.requireSession(), "Be kind")) { it.click() }
    }

    fun `wheel on the checkbox after a short keyboard mode move leaves the message unhighlighted`() {
        IntegratedLanguage.load("en_us")
        assertHoverFollowsPointer(MultiplayerWarningScreen(renderer())) { it.wheel() }
        val renderer = renderer()
        assertHoverFollowsPointer(CodeOfConductScreen(renderer, renderer.context.requireSession(), "Be kind")) { it.wheel() }
    }

    /** The box is the text's size plus 4 on every side, and the text is drawn 4 pixels right of and below the box's corner. */
    fun `box pads the text by 4`() {
        val renderer = renderer()
        val text = TextElement(renderer, TextComponent("Be kind"), background = null)
        val area = MessageAreaElement(renderer, TextComponent("Be kind"))
        val corner = Vec2f(30.0f, 20.0f)

        val plain = RecordingGuiConsumer()
        text.forceRender(corner, plain, null)
        val recording = RecordingGuiConsumer()
        area.forceRender(corner, recording, null)

        val box = ScreenSpriteTestUtil.drawn(renderer, recording, FIELD, HIGHLIGHTED)
        assertTrue(box.isNotEmpty(), recording.quads.toString())
        assertEquals(Vec2f(box.minOf { it.second.start.x }, box.minOf { it.second.start.y }), corner, box.toString())
        assertEquals(Vec2f(box.maxOf { it.second.end.x }, box.maxOf { it.second.end.y }), corner + text.size + Vec2f(8.0f, 8.0f), box.toString())

        assertTrue(plain.chars.isNotEmpty())
        assertEquals(recording.chars.map { it.start to it.end }, plain.chars.map { it.start + Vec2f(4.0f, 4.0f) to it.end + Vec2f(4.0f, 4.0f) })
    }

    private companion object {
        const val FIELD = "widget/text_field"
        const val HIGHLIGHTED = "widget/text_field_highlighted"
    }
}
