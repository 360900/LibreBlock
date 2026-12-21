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

package org.libreblock.gui.rendering.gui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.RowList
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.font.types.dummy.CaretFontType
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.primitive.SelectionHighlight
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.EditBoxModel
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File
import java.net.URL

/** Mouse scaling, cursor requests, edit box shortcuts, limits, blink and drawing, and cycle button steps. */
@Test(groups = ["font", "gui"])
class WidgetInputTest {

    private fun renderer(vararg pressed: KeyCodes, allowCursorChanges: Boolean = true): GUIRenderer {
        val renderer = GuiRenderTestUtil.create(Vec2f(501.0f, 300.0f))
        renderer.context.font = FontManager(CaretFontType)
        val input = InputManager::class.java.allocate()
        InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, KeyCodes.set().apply { addAll(pressed) })
        renderer.context::input.forceSet(input)
        renderer.context::window.forceSet(DummyWindow(renderer.context).apply { size = Vec2i(1001, 600) })
        GUIRenderer::class.java.getDeclaredField("profile").apply { isAccessible = true }.set(renderer, GUIProfile().apply { this.allowCursorChanges = allowCursorChanges })
        return renderer
    }

    private class Recorder : GuiVertexConsumer {
        val quads = ArrayList<Pair<FloatArray, RGBAColor>>()
        val chars = ArrayList<RGBAColor>()

        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Broken()
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Broken()
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Pair(floatArrayOf(startX, startY, endX, endY), tint)
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            chars += tint
        }
    }

    private class Input(renderer: GUIRenderer, maxLength: Int = 32) : TextInputElement(renderer, maxLength = maxLength, background = null) {
        val mark get() = Pair(textElement.markStartPosition, textElement.markEndPosition)
        /** 1 when the cursor is drawn: the `_` glyph, or the 1 by 11 insert bar from a pixel above the text top. */
        fun cursorDrawn(): Int {
            val drawn = RecordingGuiConsumer().also { forceRender(Vec2f.EMPTY, it, null) }
            val underscore = drawn.chars.any { it.end.y - it.start.y == CaretFontType.UNDERSCORE_HEIGHT }
            val bar = drawn.quads.any { it.start == Vec2f(cursorOffset.x, cursorOffset.y - 1.0f) && it.end == Vec2f(cursorOffset.x + 1.0f, cursorOffset.y + 10.0f) }
            return if (underscore || bar) 1 else 0
        }

        /** Whether the cursor is the `_`, at the end with room left. */
        val appending get() = appendMode
    }

    private class Buttons(renderer: GUIRenderer) : Menu(renderer) {
        val button = ButtonElement(renderer, "button") {}

        init {
            this += button
        }
    }

    fun `a menu hovers nothing in keyboard modes`() {
        val renderer = renderer()
        val menu = Buttons(renderer)
        val point = (0 until 300).firstNotNullOf { y -> (0 until 501).firstOrNull { x -> menu.getAt(Vec2f(x, y))?.first === menu.button }?.let { Vec2f(it, y) } }
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        menu.onMouseMove(point, point)
        assertFalse(menu.button.hovered)
        renderer.widgetInput.setType(InputType.MOUSE)
        menu.onMouseMove(point, point)
        assertTrue(menu.button.hovered)
        assertFalse(menu.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1))
    }

    fun `mouse positions scale by gui size over window size`() {
        val renderer = renderer()
        GUIRenderer::class.java.getDeclaredField("guiScale").apply { isAccessible = true }.setInt(renderer, 2)
        val scaled = with(renderer) { Vec2f(1000.0f, 599.0f).scale() }
        assertEquals(scaled.x, 1000.0f * 501.0f / 1001.0f, 0.0001f)
        assertEquals(scaled.y, 299.5f, 0.0001f)
    }

    fun `cursor requests follow the allow cursor changes option and the editable flag`() {
        val renderer = renderer()
        val box = Input(renderer)
        box.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        assertSame(renderer.context.window.cursorShape, CursorShapes.ARROW)
        renderer.updateCursor()
        assertSame(renderer.context.window.cursorShape, CursorShapes.IBEAM)
        box.editable = false
        renderer.updateCursor()
        assertSame(renderer.context.window.cursorShape, CursorShapes.NOT_ALLOWED)
        box.onMouseLeave()
        assertSame(renderer.context.window.cursorShape, CursorShapes.NOT_ALLOWED)
        renderer.updateCursor()
        assertSame(renderer.context.window.cursorShape, CursorShapes.ARROW)

        val off = renderer(allowCursorChanges = false)
        Input(off).onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        off.updateCursor()
        assertSame(off.context.window.cursorShape, CursorShapes.ARROW)
    }

    fun `the cursor is set once per frame from the requests standing in that frame`() {
        val renderer = renderer()
        val window = renderer.context.window
        val shapes = ArrayList<CursorShapes>()
        renderer.context::window.forceSet(object : Window by window {
            override var cursorShape: CursorShapes
                get() = window.cursorShape
                set(value) {
                    shapes += value
                    window.cursorShape = value
                }
        })
        val button = ButtonElement(renderer, "button") {}
        val other = ButtonElement(renderer, "other") {}
        button.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        button.onMouseLeave()
        button.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        assertEquals(shapes, emptyList<CursorShapes>())
        renderer.updateCursor()
        assertEquals(shapes, listOf(CursorShapes.HAND))
        renderer.updateCursor()
        assertEquals(shapes, listOf(CursorShapes.HAND))

        button.disabled = true
        renderer.updateCursor()
        assertEquals(shapes, listOf(CursorShapes.HAND, CursorShapes.NOT_ALLOWED))
        other.onMouseEnter(Vec2f.EMPTY, Vec2f.EMPTY)
        renderer.updateCursor()
        assertEquals(shapes.last(), CursorShapes.HAND)
        renderer.requestClickableText(this, true)
        other.disabled = true
        renderer.updateCursor()
        assertEquals(shapes.last(), CursorShapes.HAND)
        renderer.requestClickableText(this, false)
        renderer.updateCursor()
        assertEquals(shapes.last(), CursorShapes.NOT_ALLOWED)

        other.onMouseLeave()
        button.onMouseLeave()
        renderer.updateCursor()
        assertEquals(shapes.last(), CursorShapes.ARROW)
    }

    fun `the edit shortcut modifier is command on mac`() {
        assertSame(ModifierKeys.shortcut(OSTypes.MAC), ModifierKeys.SUPER)
        assertSame(ModifierKeys.shortcut(OSTypes.LINUX), ModifierKeys.CONTROL)
    }

    fun `clipboard shortcuts need control alone and paste drops unpaired surrogates`() {
        val previous = SystemUtil.api
        val clipboard = object : SystemAPI {
            var text = "a\uD800b😀"
            override fun openURL(url: URL) = Unit
            override fun openFile(file: File) = Unit
            override fun getClipboard() = text
            override fun setClipboard(data: String) {
                text = data
            }
        }
        SystemUtil.api = clipboard
        try {
            val shift = renderer(KeyCodes.KEY_LEFT_CONTROL, KeyCodes.KEY_LEFT_SHIFT)
            val held = Input(shift).apply { value = "hello" }
            held.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
            held.onKey(KeyCodes.KEY_X, KeyChangeTypes.PRESS)
            held.onKey(KeyCodes.KEY_V, KeyChangeTypes.PRESS)
            assertEquals(held.value, "hello")
            assertEquals(held.mark, Pair(0, 5))
            held.onKey(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
            assertEquals(clipboard.text, "a\uD800b😀")

            val control = renderer(KeyCodes.KEY_LEFT_CONTROL)
            val box = Input(control)
            box.onKey(KeyCodes.KEY_V, KeyChangeTypes.PRESS)
            assertEquals(box.value, "ab😀")
        } finally {
            SystemUtil.api = previous
        }
    }

    fun `edit boxes hold 32 units by default`() {
        val renderer = renderer()
        val input = TextInputElement(renderer)
        repeat(40) { input.onCharPress('a'.code) }
        assertEquals(input.value.length, 32)
        val box = TextBoxElement(renderer)
        box.value = "a".repeat(40)
        assertEquals(box.value.length, 32)
    }

    fun `text boxes scroll with fractional advances`() {
        val renderer = renderer()
        val box = TextBoxElement(renderer).apply { size = Vec2f(11.0f, 20.0f) }
        box.value = "dddddd"
        val model = TextBoxElement::class.java.getDeclaredField("model").apply { isAccessible = true }.get(box) as EditBoxModel
        assertEquals(model.visibleText, "dd")
        assertEquals(model.viewStart, 4)
    }

    fun `the cursor blinks from focus and typing does not restart it`() {
        val renderer = renderer()
        val box = Input(renderer)
        var now = 10_000L
        box.clock = { now }
        box.showCursor()
        assertEquals(box.cursorDrawn(), 1)
        now += 299
        box.tick()
        assertEquals(box.cursorDrawn(), 1)
        now += 1
        box.onCharPress('a'.code)
        box.tick()
        assertEquals(box.cursorDrawn(), 0)
        now += 299
        box.tick()
        assertEquals(box.cursorDrawn(), 0)
        now += 1
        box.tick()
        assertEquals(box.cursorDrawn(), 1)
        now += 300
        box.tick()
        assertEquals(box.cursorDrawn(), 0)
        box.showCursor()
        assertTrue(box.appending)
        assertEquals(box.cursorDrawn(), 1)
        box.hideCursor()
        assertEquals(box.cursorDrawn(), 0)

        box._pointer = 0
        box.forceSilentApply()
        box.showCursor()
        assertFalse(box.appending)
        assertEquals(box.cursorDrawn(), 1)
        now += 300
        box.tick()
        assertEquals(box.cursorDrawn(), 0)
        now += 300
        box.tick()
        assertEquals(box.cursorDrawn(), 1)
        box.hideCursor()
        assertEquals(box.cursorDrawn(), 0)
    }

    fun `edit box draws the selection before the cursor`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_SHIFT)
        val box = TextBoxElement(renderer, "abcdefghijkl").apply { size = Vec2f(68.0f, 20.0f) }
        box.onFocusChange(true)
        box.onKey(KeyCodes.KEY_HOME, KeyChangeTypes.PRESS)
        val quads = Recorder().also { box.forceRender(Vec2f.EMPTY, it, null) }.quads
        val cursor = quads.indexOfLast { (it.first[2] - it.first[0]) == 1.0f && (it.first[3] - it.first[1]) == 11.0f }
        val selection = quads.indexOfFirst { it.second == SelectionHighlight.BLUE }
        assertTrue(selection in 0 until cursor, "selection $selection cursor $cursor")
    }

    fun `a hint without colour takes the text colour, a plain one dark grey`() {
        val renderer = renderer()
        val styled = Recorder().also { TextBoxElement(renderer, hint = TextComponent("find").italic()).apply { size = Vec2f(68.0f, 20.0f) }.forceRender(Vec2f.EMPTY, it, null) }.chars
        assertTrue(styled.any { it.rgb == 0xE0E0E0 }, styled.toString())
        val plain = Recorder().also { TextBoxElement(renderer, hint = TextComponent("find")).apply { size = Vec2f(68.0f, 20.0f) }.forceRender(Vec2f.EMPTY, it, null) }.chars
        assertTrue(plain.any { it.rgb == 0x555555 }, plain.toString())
        assertFalse(plain.any { it.rgb == 0xFFFFFF })
    }

    fun `a cycle button moves back on a positive wheel amount and forward on a negative one`() {
        val renderer = renderer()
        var index = 0
        val button = ButtonElement(renderer, "cycle") { index = Math.floorMod(index + 1, 4) }
        button.previousStep = { index = Math.floorMod(index - 1, 4) }
        assertFalse(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, 1.0f)))
        assertEquals(index, 0)
        button.cycle = { CycleNarration("cycle", "$index", "${Math.floorMod(index + 1, 4)}") }
        assertTrue(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, 1.0f)))
        assertEquals(index, 3)
        assertTrue(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, 1.0f)))
        assertEquals(index, 2)
        assertTrue(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, -1.0f)))
        assertEquals(index, 3)
        assertTrue(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, -1.0f)))
        assertEquals(index, 0)
        assertTrue(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, 0.0f)))
        assertEquals(index, 0)
        button.disabled = true
        assertTrue(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, 1.0f)))
        assertEquals(index, 0)
        assertTrue(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, -1.0f)))
        assertEquals(index, 0)
        button.cycle = null
        assertFalse(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, 1.0f)))
        button.disabled = false
        assertFalse(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, -1.0f)))
        assertEquals(index, 0)
    }

    fun `a cycle button presses back with shift held and forward without`() {
        var index = 0
        fun button(renderer: GUIRenderer) = ButtonElement(renderer.apply { context.environment = RenderEnvironment(createProfiles().apply { audio.gui.button = false }, SessionAssetsManager::class.java.allocate(), null) }, "cycle") { index = Math.floorMod(index + 1, 4) }.apply {
            previousStep = { index = Math.floorMod(index - 1, 4) }
            cycle = { CycleNarration("cycle", "$index", "${Math.floorMod(index + 1, 4)}") }
        }
        button(renderer()).onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertEquals(index, 1)
        val shift = button(renderer(KeyCodes.KEY_LEFT_SHIFT))
        shift.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertEquals(index, 0)
        shift.previous()
        assertEquals(index, 3)
    }

    fun `a two value cycle without a previous step goes back by stepping forward`() {
        val renderer = renderer()
        var on = false
        val button = ButtonElement(renderer, "toggle") { on = !on }
        button.cycle = { CycleNarration("toggle", "$on", "${!on}") }
        assertTrue(button.onScroll(Vec2f.EMPTY, Vec2f(0.0f, 1.0f)))
        assertTrue(on)
        button.previous()
        assertFalse(on)
    }

    fun `a row list drags its bar, keeps fractional scroll and hovers the row moved under the pointer`() {
        val renderer = renderer()
        val list = RowList(renderer, 100, { 20 }, { 18 }, { _, _, _, _, _ -> }).apply { size = Vec2f(200.0f, 60.0f) }
        val hovered = { RowList::class.java.getDeclaredField("hovered").apply { isAccessible = true }.get(list) }
        list.onMouseMove(Vec2f(100.0f, 10.0f), Vec2f.EMPTY)
        repeat(2) { list.onScroll(Vec2f(100.0f, 10.0f), Vec2f(0.0f, -1.5f)) }
        assertEquals(list.scroll, 27)
        assertEquals(hovered(), 1)
        assertFalse(list.onMouseAction(Vec2f(10.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 1))
        list.onMouseAction(Vec2f(160.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertTrue(list.isCapturingMouse)
        list.onMouseMoveOutside(Vec2f(160.0f, 70.0f))
        assertEquals(list.scroll, 20 * 18 + 4 - 60)
    }

    fun `a text box draws its text at the text top and keeps a drag outside`() {
        val box = TextBoxElement(renderer(KeyCodes.MOUSE_BUTTON_LEFT), "dddd").apply { size = Vec2f(68.0f, 20.0f) }
        val drawn = { element: Element -> RecordingGuiConsumer().also { element.forceRender(Vec2f.EMPTY, it, null) }.chars.minOf { it.start.y } }
        val plain = TextElement(renderer(), "dddd", background = null)
        assertEquals(drawn(box), drawn(plain) - 1.0f + 6.0f)
        box.onMouseAction(Vec2f(4.0f, 10.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertTrue((box as MouseCapturing).isCapturingMouse)
    }
}
