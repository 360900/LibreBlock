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
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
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
}
