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

package org.libreblock.gui.rendering.gui.gui.screen.menu.dialog

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.dragged.DraggedManager
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Keyboard focus highlight of dialog widgets. */
@Test(groups = ["gui"])
class DialogFocusTest {

    private fun dialog(session: PlaySession) = DialogCodec.decode(mapOf(
        "type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none",
    ), session.registries, session.languageView)

    private fun renderer(session: PlaySession): GUIRenderer = GuiRenderTestUtil.create(session, Vec2f(427.0f, 240.0f)).apply {
        this::gui.forceSet(GUIManager(this))
        this::preedit.forceSet(PreeditLayer(this))
        this::popper.forceSet(PopperManager(this))
        this::dragged.forceSet(DraggedManager(this))
        this::currentMousePosition.forceSet(DataObserver(Vec2f.EMPTY))
    }

    /** Tab focuses the footer button and draws its highlighted sprite; moving focus on draws the normal one again. */
    fun `tab focused dialog button draws the highlighted sprite`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        ScreenSpriteTestUtil.loadButton(session, renderer)
        val screen = DialogScreen(renderer, dialog(session), session)
        screen.forceSilentApply()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(ScreenSpriteTestUtil.button(renderer, recording), "hovered")

        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        recording.clear()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(ScreenSpriteTestUtil.button(renderer, recording), "normal")
    }

    fun `waiting screen button is focused and pressed by keyboard once active`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        for (key in listOf(KeyCodes.KEY_ENTER, KeyCodes.KEY_SPACE)) {
            val screen = WaitingScreen(renderer)
            renderer.gui.push(screen)
            renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
            repeat(100) { screen.tick() }
            screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            screen.onKey(key, KeyChangeTypes.PRESS)
            assertEquals(renderer.gui.screens, listOf(screen))
            screen.tick()
            screen.onKey(key, KeyChangeTypes.PRESS)
            assertEquals(renderer.gui.screens, listOf(screen), "not focused yet")
            screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            assertTrue(screen.narratables().single().focused)
            screen.onKey(key, KeyChangeTypes.PRESS)
            assertTrue(renderer.gui.screens.isEmpty())
        }
    }

    fun `an item focused by keyboard shows its tooltip below the scrolled widget`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none",
            "body" to listOf(
                mapOf("type" to "minecraft:plain_message", "contents" to (1..20).joinToString("\n") { "line $it" }),
                mapOf("type" to "minecraft:item", "item" to "minecraft:stone"),
            ),
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        screen.forceSilentApply()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        repeat(3) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        val popper = renderer.popper.shown.single { !it.dead }
        assertEquals(popper.widget, Rect(205, 191, 16, 16))
        assertEquals(popper.layoutOffset, Vec2f(208.0f, 211.0f))
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(renderer.popper.shown.none { !it.dead })
    }

    fun `an item hovered by mouse shows its tooltip beside the cursor`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none",
            "body" to listOf(mapOf("type" to "minecraft:item", "item" to "minecraft:stone")),
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        screen.forceSilentApply()
        renderer.widgetInput.setType(InputType.MOUSE)
        val mouse = Vec2f(213.0f, 71.0f)
        screen.onMouseMove(mouse, mouse)
        val popper = renderer.popper.shown.single { !it.dead }
        assertNull(popper.widget)
        assertEquals(popper.layoutOffset, Vec2f(mouse.x + 12.0f, mouse.y - 12.0f))
    }

    fun `hovering a keyboard focused item hides its old tooltip`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:notice", "title" to "t", "pause" to 0.toByte(), "after_action" to "none",
            "body" to listOf(
                mapOf("type" to "minecraft:plain_message", "contents" to (1..20).joinToString("\n") { "line $it" }),
                mapOf("type" to "minecraft:item", "item" to "minecraft:stone"),
            ),
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        screen.forceSilentApply()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        repeat(3) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        val focused = renderer.popper.shown.single { !it.dead }
        assertEquals(focused.widget, Rect(205, 191, 16, 16))

        renderer.widgetInput.setType(InputType.MOUSE)
        val mouse = Vec2f(213.0f, 199.0f)
        screen.onMouseMove(mouse, mouse)
        assertTrue(focused.dead)
        val hovered = renderer.popper.shown.single { !it.dead }
        assertNull(hovered.widget)
        assertEquals(hovered.layoutOffset, Vec2f(mouse.x + 12.0f, mouse.y - 12.0f))
        screen.onMouseMove(Vec2f.EMPTY, Vec2f.EMPTY)
        assertTrue(renderer.popper.shown.none { !it.dead })
    }

    fun `email warning tooltip shows below the box focused by keyboard`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val dialog = DialogCodec.decode(mapOf(
            "type" to "minecraft:notice", "title" to "t", "inputs" to listOf(mapOf("type" to "minecraft:text", "key" to "k", "label" to "l")),
        ), session.registries, session.languageView)
        val screen = DialogScreen(renderer, dialog, session)
        fun shown() = renderer.popper.shown.filter { !it.dead }
        fun frame() {
            screen.forceRender(Vec2f.EMPTY, RecordingGuiConsumer(), null)
            screen.tick()
        }
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        repeat(2) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        frame()
        "a@b.c".forEach { screen.onCharPress(it.code) }
        // the box is 200 x 20 in a 427 wide window, below its label at the top of the content
        assertEquals(shown().single().widget, Rect(113, 63 + 13, 200, 20))

        renderer.widgetInput.setType(InputType.MOUSE)
        frame()
        assertTrue(shown().isEmpty())
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        frame()
        assertEquals(shown().size, 1)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(shown().isEmpty())
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        repeat(2) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        frame()
        screen.onHide()
        assertTrue(shown().isEmpty())
    }

    fun `warning tooltip hides below the screen opened by keyboard and returns with it`() {
        val session = SessionTestUtil.createSession()
        val renderer = renderer(session)
        val screen = DialogScreen(renderer, dialog(session), session)
        fun shown() = renderer.popper.shown.filter { !it.dead }
        renderer.gui.push(screen)
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(shown().size, 1)

        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        val confirm = renderer.gui.screens.first() as DialogConfirmScreen
        assertTrue(confirm.warning)
        assertTrue(shown().isEmpty())

        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        confirm.onEscape()
        assertEquals(renderer.gui.screens, listOf(screen))
        assertEquals(shown().size, 1)
    }
}
