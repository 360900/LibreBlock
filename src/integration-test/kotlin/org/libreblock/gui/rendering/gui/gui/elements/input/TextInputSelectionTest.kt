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

package org.libreblock.gui.rendering.gui.gui.elements.input

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.elements.text.mark.MarkTextElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["font", "gui"])
class TextInputSelectionTest {

    private class Parent(guiRenderer: GUIRenderer) : Element(guiRenderer) {
        var changes = 0
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit
        override fun forceSilentApply() = Unit
        override fun onChildChange(child: Element) {
            changes++
        }
    }

    private class Box(guiRenderer: GUIRenderer, value: String, parent: Element, maxLength: Int = Int.MAX_VALUE) : TextInputElement(guiRenderer, value, maxLength, parent = parent) {
        val mark get() = Pair(textElement.markStartPosition, textElement.markEndPosition)
        val glyph get() = TextElement(guiRenderer, "k", background = null, properties = textElement.properties).info.lines.first().width

        fun press(x: Float, count: Int = 1) = onMouseAction(Vec2f(x, 1.0f), MouseButtons.LEFT, MouseActions.PRESS, count)
    }

    private fun renderer(vararg pressed: KeyCodes): GUIRenderer {
        val renderer = GuiRenderTestUtil.create()
        val input = InputManager::class.java.allocate()
        InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, KeyCodes.set().apply { addAll(pressed) })
        renderer.context::input.forceSet(input)
        return renderer
    }

    fun `control a selects everything, puts the cursor at the end and redraws`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_CONTROL)
        val parent = Parent(renderer)
        val box = Box(renderer, "hello world", parent)
        box._pointer = 3
        assertTrue(box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS))
        assertEquals(box.mark, Pair(0, 11))
        assertEquals(box._pointer, 11)
        assertEquals(parent.changes, 1)
    }

    fun `control arrows move by space separated words`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_CONTROL)
        val box = Box(renderer, "hello world foo", Parent(renderer))
        box._pointer = 0
        box.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 6)
        box._pointer = 12
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 6)
        val punctuation = Box(renderer, "a.b-c d", Parent(renderer))
        punctuation._pointer = 0
        punctuation.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(punctuation._pointer, 6)
        punctuation.onKey(KeyCodes.KEY_BACKSPACE, KeyChangeTypes.PRESS)
        assertEquals(punctuation.value, "d")
    }

    fun `arrows without shift collapse the selection at the moved cursor`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_SHIFT)
        val box = Box(renderer, "hello", Parent(renderer))
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box.mark, Pair(3, 5))
        box.onKey(KeyCodes.KEY_HOME, KeyChangeTypes.PRESS)
        assertEquals(box.mark, Pair(0, 5))
        val plain = renderer()
        val other = Box(plain, "hello", Parent(plain))
        other._pointer = 3
        other.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        other.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(other._pointer, 2)
        assertEquals(other.mark, Pair(-1, -1))
    }

    fun `section signs and control characters are refused, code points stay whole`() {
        val renderer = renderer()
        val box = Box(renderer, "", Parent(renderer))
        box.onCharPress('§'.code)
        box.insert("a§b\tc\n")
        assertEquals(box.value, "abc")
        box.onCharPress(0x1F600)
        assertEquals(box.value, "abc😀")
        box.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(box._pointer, 3)
        box.onKey(KeyCodes.KEY_DELETE, KeyChangeTypes.PRESS)
        assertEquals(box.value, "abc")
    }

    fun `a press lands before the glyph under it and collapses the selection`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_CONTROL)
        val box = Box(renderer, "kkkk", Parent(renderer))
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        box.press(box.glyph * 2.5f)
        assertEquals(box._pointer, 2)
        assertEquals(box.mark, Pair(-1, -1))
        box.press(box.glyph * 2.0f)
        assertEquals(box._pointer, 2)
        box.press(-3.0f)
        assertEquals(box._pointer, 0)
        box.press(box.glyph * 9.0f)
        assertEquals(box._pointer, 4)
    }

    fun `a shift press extends the selection from the cursor`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_SHIFT)
        val box = Box(renderer, "kkkk", Parent(renderer))
        box.press(box.glyph * 1.5f)
        assertEquals(box._pointer, 1)
        assertEquals(box.mark, Pair(1, 4))
    }

    fun `a double click selects from the previous to the next word boundary`() {
        val renderer = renderer()
        val box = Box(renderer, "kk kk  kk", Parent(renderer))
        box.press(0.0f, count = 2)
        assertEquals(box.mark, Pair(0, 3))
        assertEquals(box._pointer, 3)
    }

    fun `a drag extends the selection while the left button is held`() {
        val renderer = renderer(KeyCodes.MOUSE_BUTTON_LEFT)
        val box = Box(renderer, "kkkkk", Parent(renderer))
        box.press(0.0f)
        assertTrue(box.isCapturingMouse)
        box.onMouseMove(Vec2f(box.glyph * 3.5f, 30.0f), Vec2f.EMPTY)
        assertEquals(box.mark, Pair(0, 3))
        assertEquals(box._pointer, 3)
        assertTrue(box.onMouseActionOutside(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.RELEASE))
        box.onMouseMove(Vec2f(box.glyph, 1.0f), Vec2f.EMPTY)
        assertEquals(box._pointer, 3)

        val released = renderer()
        val other = Box(released, "kkkkk", Parent(released))
        other.press(0.0f)
        other.onMouseMove(Vec2f(other.glyph * 3.5f, 1.0f), Vec2f.EMPTY)
        assertEquals(other._pointer, 0)
    }

    fun `typing over a selection at the maximum length replaces it`() {
        val renderer = renderer(KeyCodes.KEY_LEFT_CONTROL)
        val box = Box(renderer, "kkkk", Parent(renderer), maxLength = 4)
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        box.onCharPress('a'.code)
        assertEquals(box.value, "a")
    }

    fun `a selection is highlighted on each wrapped line it covers`() {
        assertEquals(MarkTextElement.spans("kk kk kk", listOf("kk", "kk", "kk"), 4, 7), listOf(Triple(1, 1, 2), Triple(2, 0, 1)))
        assertEquals(MarkTextElement.spans("ab\ncd", listOf("ab", "cd"), 1, 4), listOf(Triple(0, 1, 2), Triple(1, 0, 1)))
        assertEquals(MarkTextElement.spans("kkkk", listOf("kk", "kk"), 0, 4), listOf(Triple(0, 0, 2), Triple(1, 0, 2)))
    }

    fun `a without control selects nothing`() {
        val renderer = renderer()
        val box = Box(renderer, "hello", Parent(renderer))
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        assertEquals(box.mark, Pair(-1, -1))
    }
}
