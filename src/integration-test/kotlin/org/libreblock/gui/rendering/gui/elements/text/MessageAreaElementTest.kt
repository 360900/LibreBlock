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
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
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
        ScreenSpriteTestUtil.load(session, renderer, FIELD, HIGHLIGHTED, TRACK, HANDLE)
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

        fun wheel(amount: Float = -1.0f) {
            renderer.widgetInput.onMouseWheel()
            layer.onScroll(Vec2f(0.0f, amount))
        }

        fun button(type: KeyChangeTypes) {
            renderer.widgetInput.onMouseButton()
            layer.onKey(KeyCodes.MOUSE_BUTTON_LEFT, type)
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

        // Tab focuses the message with the pointer elsewhere, an unhandled press elsewhere keeps the focus but returns to mouse mode
        input.key(KeyCodes.KEY_TAB)
        assertEquals(screen.widgetInputType(), InputType.KEYBOARD_TAB)
        assertTrue(screen.narratables().first().focused)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)
        assertRedrawn(screen, message) { input.click() }
        assertTrue(screen.narratables().first().focused)
        assertEquals(screen.widgetInputType(), InputType.MOUSE)
        assertEquals(drawnSprite(screen, message), FIELD)

        // the wheel elsewhere keeps the focus but returns to mouse mode, where only the pointer highlights
        input.key(KeyCodes.KEY_ENTER)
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

        // with the focus on the checkbox, Enter enters a keyboard mode in which the hovered box is not highlighted
        input.move(away)
        input.click()
        input.move(over)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)
        assertRedrawn(screen, message) { input.key(KeyCodes.KEY_ENTER) }
        assertEquals(screen.widgetInputType(), InputType.KEYBOARD_SELECTION)
        assertTrue(screen.narratables()[1].focused)
        assertEquals(drawnSprite(screen, message), FIELD)
    }

    /**
     * Tab focuses the box under the pointer; the pointer then moves from the box's bottom row straight down to the
     * checkbox's top row, or 7 pixels into a wider gap above it, too little to leave the keyboard mode, so the menu passes the move to no element. [returnToMouse] there switches to mouse mode, in which the
     * box, no longer under the pointer, is not highlighted.
     */
    private fun assertHoverFollowsPointer(screen: Menu, gap: Boolean = false, returnToMouse: (Input) -> Unit) {
        screen.forceSilentApply()
        val message = screen.narratables().first().element as MessageAreaElement
        val check = screen.narratables()[1].element as Element
        val input = Input(screen)
        val box = screen.position(message)!!
        val checkAt = screen.position(check)!!
        val x = maxOf(box.x, checkAt.x) + 2.0f
        val over = Vec2f(x, (box.y.toInt()..checkAt.y.toInt()).last { screen.getAt(Vec2f(x, it.toFloat()))?.first === message }.toFloat())
        val onCheck = Vec2f(x, (box.y.toInt()..checkAt.y.toInt() + 2).first { screen.getAt(Vec2f(x, it.toFloat()))?.first === check }.toFloat())
        val below = if (gap) over + Vec2f(0.0f, 7.0f) else onCheck
        assertEquals(screen.getAt(over)?.first, message)
        assertEquals(screen.getAt(onCheck)?.first, check)
        assertEquals(screen.getAt(below)?.first, if (gap) null else check)
        assertTrue(below.y - over.y <= 7.0f, "box $box ${message.size}, check $checkAt")

        input.move(over)
        assertEquals(drawnSprite(screen, message), HIGHLIGHTED)
        input.key(KeyCodes.KEY_TAB)
        assertTrue(screen.narratables().first().focused)
        input.move(below)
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
        assertHoverFollowsPointer(MultiplayerWarningScreen(renderer()), gap = true) { it.click() }
        val renderer = renderer()
        assertHoverFollowsPointer(CodeOfConductScreen(renderer, renderer.context.requireSession(), "Be kind"), gap = true) { it.click() }
    }

    fun `wheel on the checkbox after a short keyboard mode move leaves the message unhighlighted`() {
        IntegratedLanguage.load("en_us")
        assertHoverFollowsPointer(MultiplayerWarningScreen(renderer()), gap = true) { it.wheel() }
        val renderer = renderer()
        assertHoverFollowsPointer(CodeOfConductScreen(renderer, renderer.context.requireSession(), "Be kind"), gap = true) { it.wheel() }
    }

    /** The box is the text's size, 9 pixels a line, plus 4 on every side, and the text is drawn 4 pixels right of and below the box's corner. */
    fun `box pads the text by 4`() {
        val renderer = renderer()
        val text = TextElement(renderer, TextComponent("Be kind"), background = null, properties = TextRenderProperties(charSpacing = CharSpacing(top = 0.0f, bottom = 1.0f)))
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

    /** Top of the first drawn line and the handle's rectangle relative to the box. */
    private fun scrolled(screen: Menu, message: MessageAreaElement): Pair<Float, Pair<Vec2f, Vec2f>> {
        val recording = RecordingGuiConsumer()
        message.forceRender(Vec2f.EMPTY, recording, null)
        val handle = ScreenSpriteTestUtil.drawn(screen.guiRenderer, recording, HANDLE).map { it.second }
        val box = ScreenSpriteTestUtil.drawn(screen.guiRenderer, recording, FIELD, HIGHLIGHTED).map { it.second }
        assertEquals(box.maxOf { it.end.x }, handle.minOf { it.start.x })
        assertTrue(recording.chars.all { it.start.y >= 1.0f && it.end.y <= box.maxOf { quad -> quad.end.y } - 1.0f })
        return recording.chars.minOf { it.start.y } to Pair(Vec2f(handle.minOf { it.start.x }, handle.minOf { it.start.y }), Vec2f(handle.maxOf { it.end.x }, handle.maxOf { it.end.y }))
    }

    private fun lines(count: Int) = (1..count).joinToString("\n") { "Rule" }

    fun `a long code of conduct scrolls and leaves the buttons on the screen`() {
        val renderer = renderer()
        val screen = CodeOfConductScreen(renderer, renderer.context.requireSession(), lines(50))
        screen.forceSilentApply()
        val message = screen.narratables().first().element as MessageAreaElement
        val height = 240.0f - 100.0f
        assertEquals(message.size.y, height)
        for (element in listOf(message, screen.check, screen.acknowledge, screen.disconnect)) {
            val at = screen.position(element)!!
            assertTrue(at.y >= 0.0f && at.y + element.size.y <= 240.0f, "$at ${element.size}")
        }

        val input = Input(screen)
        val box = screen.position(message)!!
        // content 50 * 9 + 8, so 318 pixels to scroll and 98 for the handle
        fun handleTop() = scrolled(screen, message).second.first.y
        val (top, handle) = scrolled(screen, message)
        assertEquals(handle.first.y, 0.0f)
        assertEquals(handle.second.y, 42.0f)

        input.move(box + Vec2f(5.0f, 5.0f))
        input.wheel()
        assertEquals(handleTop(), 2.0f)
        input.wheel(1.0f)
        assertEquals(scrolled(screen, message).first, top)

        input.key(KeyCodes.KEY_TAB)
        input.key(KeyCodes.KEY_DOWN)
        assertEquals(handleTop(), 2.0f)
        assertTrue(screen.narratables().first().focused)
        input.key(KeyCodes.KEY_UP)
        assertEquals(handleTop(), 0.0f)

        input.wheel()
        input.move(box + handle.first + Vec2f(2.0f, 10.0f))
        input.button(KeyChangeTypes.PRESS)
        input.move(box + handle.first + Vec2f(40.0f, 239.0f - box.y))
        input.button(KeyChangeTypes.RELEASE)
        assertEquals(handleTop(), height - 42.0f)
        assertEquals(scrolled(screen, message).second.second.y, height)
        input.move(box + handle.first + Vec2f(2.0f, 10.0f))
        assertEquals(handleTop(), height - 42.0f)

        assertTrue(screen.narratables().first().focused)
        input.key(KeyCodes.KEY_DOWN)
        assertTrue(screen.narratables()[1].focused)
    }

    fun `the message area follows the screen size`() {
        val renderer = renderer()
        val screen = CodeOfConductScreen(renderer, renderer.context.requireSession(), lines(20) + "\n" + "word ".repeat(200))
        val message = screen.narratables().first().element as MessageAreaElement
        renderer::scaledSize.forceSet(DataObserver(Vec2f(1000.0f, 1000.0f)))
        screen.forceSilentApply()
        val tall = message.size
        assertTrue(tall.x > 427.0f && tall.x <= 900.0f + 6.0f && tall.y < 900.0f, "$tall")
        renderer::scaledSize.forceSet(DataObserver(Vec2f(427.0f, 240.0f)))
        screen.forceSilentApply()
        assertTrue(message.size.x <= 327.0f + 6.0f, "${message.size}")
        assertEquals(message.size.y, 140.0f)
    }

    fun `the code of conduct is placed as one centred column`() {
        val renderer = renderer()
        fun place(count: Int): Pair<CodeOfConductScreen, List<Vec2f>> {
            val screen = CodeOfConductScreen(renderer, renderer.context.requireSession(), lines(count))
            screen.forceSilentApply()
            return Pair(screen, listOf(screen.message, screen.check, screen.acknowledge, screen.disconnect).map { screen.position(it)!! })
        }
        val (short, positions) = place(3)
        assertEquals(short.message.size, Vec2f(327.0f, 35.0f))
        assertEquals(positions[0], Vec2f(50.0f, 84.0f))
        assertEquals(positions[1].y, 139.0f)
        assertEquals(positions[2], Vec2f(59.0f, 164.0f))
        assertEquals(positions[3], Vec2f(217.0f, 164.0f))
        assertEquals(place(14).first.message.size, Vec2f(327.0f, 134.0f))
        val (long, scrolling) = place(15)
        assertEquals(long.message.size, Vec2f(327.0f + 6.0f, 140.0f)) // the bar right of the box, from x 377
        assertEquals(scrolling[0], Vec2f(50.0f, 32.0f))
    }

    fun `resizing keeps the checkbox of the code of conduct`() {
        val renderer = renderer()
        val screen = CodeOfConductScreen(renderer, renderer.context.requireSession(), lines(3))
        screen.forceSilentApply()
        screen.check.state = true
        renderer::scaledSize.forceSet(DataObserver(Vec2f(600.0f, 400.0f)))
        screen.forceSilentApply()
        assertTrue(screen.check.state)
        assertEquals(screen.message.size, Vec2f(500.0f, 35.0f))
        assertEquals(screen.position(screen.message), Vec2f(50.0f, 164.0f))
    }

    private companion object {
        const val TRACK = "widget/scroller_background"
        const val HANDLE = "widget/scroller"
        const val FIELD = "widget/text_field"
        const val HIGHLIGHTED = "widget/text_field_highlighted"
    }
}
