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

package org.libreblock.gui.rendering.gui.gui.elements.input

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.CompositionPopup
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class SystemTextInputTest {
    private val stored = Composition.convert("か", -1, 0)!!

    private class EmptyMenu(renderer: GUIRenderer) : Menu(renderer)

    private class Setup(val renderer: GUIRenderer, val window: DummyWindow)

    private val boxOffset = Vec2f(10.0f, 20.0f)

    private fun setup(guiScale: Int = 1, pixelDensity: Vec2f = Vec2f(1.0f, 1.0f)): Setup {
        val renderer = GuiRenderTestUtil.create(SessionTestUtil.createSession(), Vec2f(1920.0f, 1080.0f))
        val window = renderer.context.window as DummyWindow
        window.size = Vec2i(1920, 1080)
        window.pixelDensity = pixelDensity
        (renderer.context.font.missingGlyph as TextureGlyph).texture.renderData = DummyTextureRenderData
        renderer.preedit.route(stored)
        renderer::guiScale.forceSet(guiScale)
        renderer.gui.push(EmptyMenu(renderer))
        renderer.widgetInput.setType(InputType.MOUSE)
        return Setup(renderer, window)
    }

    private fun Setup.focusedBox() = TextBoxElement(renderer).apply {
        size = Vec2f(100.0f, 20.0f)
        onFocusChange(true)
        onComposition(null)
    }

    fun `a focused text box reports a scaled text input area with minimum size`() {
        val setup = setup(1, Vec2f(3.0f, 4.0f))
        setup.window.systemScale = Vec2f(9.0f, 9.0f)
        setup.focusedBox().forceRender(boxOffset, RecordingGuiConsumer(), null)
        setup.renderer.preedit.drawAsync()
        assertTrue(setup.window.textInputActive)
        assertEquals(setup.window.textInputArea!!.toList(), listOf(5, 7, 1, 3))
    }

    fun `text input area scales by GUI scale over the framebuffer pixel density`() {
        val setup = setup()
        setup.window.systemScale = Vec2f(2.0f)
        setup.focusedBox().forceRender(boxOffset, RecordingGuiConsumer(), null)
        setup.renderer.preedit.drawAsync()
        assertEquals(setup.window.textInputArea!!.toList(), listOf(14, 26, 1, 10))

        setup.window.pixelDensity = Vec2f(2.0f)
        setup.renderer.preedit.drawAsync()
        assertEquals(setup.window.textInputArea!!.toList(), listOf(7, 13, 1, 5))

        val scaledGui = setup(2, Vec2f(2.0f))
        scaledGui.focusedBox().forceRender(boxOffset, RecordingGuiConsumer(), null)
        scaledGui.renderer.preedit.drawAsync()
        assertEquals(scaledGui.window.textInputArea!!.toList(), listOf(14, 26, 1, 10))
    }

    fun `an idle focused box keeps its area without marking animation or rebuilding its cache`() {
        val setup = setup()
        val renderer = setup.renderer
        val box = setup.focusedBox()
        val consumer = GuiMeshCache(renderer.context, renderer.halfSize)

        box.render(boxOffset, consumer, null)
        assertFalse(box.cache.animated)
        val revision = box.cache.revision
        box.render(boxOffset, consumer, null)
        assertEquals(box.cache.revision, revision)

        renderer.preedit.drawAsync()
        assertTrue(setup.window.textInputActive)
        assertEquals(setup.window.textInputArea!!.toList(), listOf(14, 26, 1, 10))
        box.render(boxOffset, consumer, null)
        renderer.preedit.drawAsync()
        assertEquals(box.cache.revision, revision)
        assertEquals(setup.window.textInputArea!!.toList(), listOf(14, 26, 1, 10))
        assertEquals(setup.window.textInputStarts, 1)

        box.render(boxOffset + Vec2f(5.0f, 12.0f), consumer, null)
        renderer.preedit.drawAsync()
        assertFalse(box.cache.animated)
        assertEquals(setup.window.textInputArea!!.toList(), listOf(19, 38, 1, 10))
    }

    fun `losing focus clears the cached area and stops text input`() {
        val setup = setup()
        val renderer = setup.renderer
        val box = setup.focusedBox()
        box.forceRender(boxOffset, RecordingGuiConsumer(), null)
        renderer.preedit.drawAsync()
        assertTrue(setup.window.textInputActive)

        val stops = setup.window.textInputStops
        box.onFocusChange(false)
        box.forceRender(boxOffset, RecordingGuiConsumer(), null)
        renderer.preedit.drawAsync()
        assertFalse(setup.window.textInputActive)
        assertEquals(setup.window.textInputStops, stops + 1)
    }

    fun `moving to another field turns text input off and on again`() {
        val setup = setup()
        val first = setup.focusedBox()
        val second = TextBoxElement(setup.renderer).apply { size = Vec2f(100.0f, 20.0f) }
        first.forceRender(boxOffset, RecordingGuiConsumer(), null)
        repeat(3) { setup.renderer.preedit.drawAsync() }
        assertEquals(Pair(setup.window.textInputStarts, setup.window.textInputStops), Pair(1, 0))
        first.onFocusChange(false)
        second.onFocusChange(true)
        second.onComposition(null)
        second.forceRender(boxOffset, RecordingGuiConsumer(), null)
        setup.renderer.preedit.drawAsync()
        assertTrue(setup.window.textInputActive)
        assertEquals(Pair(setup.window.textInputStarts, setup.window.textInputStops), Pair(2, 1))
    }

    fun `a field that is left and entered within a frame restarts text input`() {
        val setup = setup()
        val first = setup.focusedBox()
        val second = TextBoxElement(setup.renderer).apply { size = Vec2f(100.0f, 20.0f) }
        first.forceRender(boxOffset, RecordingGuiConsumer(), null)
        setup.renderer.preedit.drawAsync()
        first.onFocusChange(false)
        second.onFocusChange(true)
        second.onFocusChange(false)
        first.onFocusChange(true)
        first.onComposition(null)
        first.forceRender(boxOffset, RecordingGuiConsumer(), null)
        setup.renderer.preedit.drawAsync()
        assertTrue(setup.window.textInputActive)
        assertEquals(Pair(setup.window.textInputStarts, setup.window.textInputStops), Pair(2, 1))
    }

    fun `keys act while text is composed`() {
        val setup = setup()
        val box = setup.focusedBox()
        box.onCharPress('a'.code)
        box.onComposition(stored)
        assertTrue(box.onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS))
        assertEquals(box.value, "")
        assertSame(box.composition, stored)
    }

    fun `a composition popup reports its text rectangle and a new screen stops text input`() {
        val setup = setup()
        val renderer = setup.renderer
        val box = TextBoxElement(renderer)
        box.size = Vec2f(100.0f, 20.0f)
        box.onFocusChange(true)
        assertSame(box.composition, stored)
        box.forceRender(boxOffset, RecordingGuiConsumer(), null)
        renderer.preedit.drawAsync()
        assertTrue(setup.window.textInputActive)
        val width = HudCanvas.width(renderer, PreeditLayer.styled(stored))
        val rect = CompositionPopup.place(14, 26, width, 1920, 1080)
        assertEquals(setup.window.textInputArea!!.toList(), listOf(rect[0], rect[1], rect[2] - rect[0], rect[3] - rect[1]))
        renderer.gui.push(EmptyMenu(renderer))
        assertFalse(setup.window.textInputActive)
        assertSame(renderer.preedit.stored, stored)
    }
}
