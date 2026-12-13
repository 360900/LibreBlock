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

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.abs

/** GUI scissors, smooth list scrolling and scrolling labels (ui/widgets statements 29, 30, 68, 69 and 73). */
@Test(groups = ["gui"])
class GuiClippingTest {

    /** Every drawn vertex in GUI pixels */
    private fun draw(gui: GUIRenderer, element: Element, offset: Vec2f): List<Vec2f> {
        val cache = GuiMeshCache(gui.context, gui.halfSize)
        element.render(offset, cache, null)
        val data = cache.data.toArray()
        val stride = GuiMeshBuilder.GUIMeshStruct.floats
        return (data.indices step stride).map { Vec2f((data[it] + 1.0f) * gui.halfSize.x, (1.0f - data[it + 1]) * gui.halfSize.y) }
    }

    /** List L of ui/widgets: 300 × 100, 20 entries 24 high */
    private fun list(gui: GUIRenderer) = ScrollListElement(gui, 24.0f).apply {
        items = List(20) { ColorElement(gui, Vec2f(300, 24)) }
        size = Vec2f(300, 0)
        fit(100.0f)
    }

    private companion object {
        const val E = 0.001f
    }

    private fun ScrollListElement.wheel(amount: Float) = onScroll(Vec2f(10, 10), Vec2f(0.0f, amount))

    fun `list scrolls by pixels`() {
        val list = list(GuiRenderTestUtil.create())
        assertEquals(list.size.y, 100.0f)
        assertEquals(list.entryTop(0), 2)
        assertTrue(list.isVisible(4))
        assertFalse(list.isVisible(5))

        list.wheel(-1.0f)
        assertEquals(list.entryTop(0), -10)
        val (item, position) = list.getAt(Vec2f(10, 0))!!
        assertEquals(item, list.items[0])
        assertEquals(position.y, 10.0f)

        list.wheel(-100.0f)
        assertEquals(list.entryTop(0), 2 - 384)
        assertEquals(list.entryTop(19) + 24, 98)
    }

    fun `list rows are clipped to the list`() {
        val gui = GuiRenderTestUtil.create()
        val list = list(gui)
        list.wheel(-1.0f)
        val vertices = draw(gui, list, Vec2f(0, 32))
        assertTrue(vertices.all { it.y in 32.0f - E..132.0f + E }, "drawn outside the list: ${vertices.filter { it.y !in 32.0f - E..132.0f + E }}")
        assertTrue(vertices.any { abs(it.y - 32.0f) < E }, "the first row is not cut at the list top")
    }

    fun `long button label scrolls inside the button`() {
        val gui = GuiRenderTestUtil.create()
        val button = ButtonElement(gui, "zzzzzzzzzz") {}.apply { size = Vec2f(60, 20) }
        val vertices = draw(gui, button, Vec2f(100, 100))
        assertTrue(vertices.all { abs(it.x - 100.0f) < E || abs(it.x - 160.0f) < E || it.x in 102.0f - E..158.0f + E }, "label outside its box: ${vertices.map { it.x }}")
        assertTrue(button.cache.animated)
    }

    fun `short button label is centred and static`() {
        val gui = GuiRenderTestUtil.create()
        val button = ButtonElement(gui, "zz") {}.apply { size = Vec2f(60, 20) }
        draw(gui, button, Vec2f(100, 100))
        assertFalse(button.cache.animated)
    }

    fun `button label glyphs start at the label text top`() {
        val gui = GuiRenderTestUtil.create()
        val button = ButtonElement(gui, "zz") {}.apply { size = Vec2f(60, 20) }
        val inner = draw(gui, button, Vec2f(100, 100)).map { it.y }.filter { it > 100.0f + E && it < 120.0f - E }
        assertEquals(inner.min(), 106.0f, E)
    }

    fun `obfuscated text is drawn again every frame`() {
        val gui = GuiRenderTestUtil.create()
        gui.context.font = FontManager(Font(listOf(FontProvider(EmptyFontType.of('a'.code to 5.0f, 'b'.code to 5.0f, 'c'.code to 5.0f))), EmptyCodeRenderer(6.0f)))
        val plain = TextElement(gui, TextComponent("abc"))
        val obfuscated = TextElement(gui, TextComponent("abc").obfuscate())
        draw(gui, plain, Vec2f(0, 0))
        draw(gui, obfuscated, Vec2f(0, 0))
        assertFalse(plain.cache.animated)
        assertTrue(obfuscated.cache.animated)
    }

    fun `scrolled out rows do not receive the mouse`() {
        val list = list(GuiRenderTestUtil.create())
        assertNull(list.getAt(Vec2f(10, 100)))
        assertNotNull(list.getAt(Vec2f(10, 99)))
    }
}
