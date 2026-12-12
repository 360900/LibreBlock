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

    private class Box(guiRenderer: GUIRenderer, value: String, parent: Element) : TextInputElement(guiRenderer, value, parent = parent) {
        val mark get() = Pair(textElement.markStartPosition, textElement.markEndPosition)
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

    fun `a without control selects nothing`() {
        val renderer = renderer()
        val box = Box(renderer, "hello", Parent(renderer))
        box.onKey(KeyCodes.KEY_A, KeyChangeTypes.PRESS)
        assertEquals(box.mark, Pair(-1, -1))
    }
}
