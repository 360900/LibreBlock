/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.events.hover.HoverEvent
import org.libreblock.data.text.events.hover.ItemHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.elements.text.background.TextBackground
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil.assetPrefSize
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil.assetSize
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.marginOf
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["font", "gui"])
class TextElementTest {

    private class Recording(val name: String, val log: MutableList<String>) : HoverEvent {
        override fun onMouseEnter(guiRenderer: GUIRenderer, position: Vec2f, absolute: Vec2f) = true.also { log += "enter $name" }
        override fun onMouseLeave(guiRenderer: GUIRenderer) = true.also { log += "leave $name" }
    }

    /** Moving from one hovered piece to the next leaves the first and enters the second. */
    fun `hover moves leave and enter`() {
        val log = mutableListOf<String>()
        val text = BaseComponent(listOf(TextComponent("ee", hoverEvent = Recording("a", log)), TextComponent("ee", hoverEvent = Recording("b", log))))
        val gui = GuiRenderTestUtil.create()
        gui.context::window.forceSet(DummyWindow(gui.context))
        val element = TextElement(gui, text, background = null, properties = TextRenderProperties(shadow = false))
        element.onMouseEnter(Vec2f(2.0f, 5.0f), Vec2f(2.0f, 5.0f))
        element.onMouseMove(Vec2f(7.0f, 5.0f), Vec2f(7.0f, 5.0f))
        assertEquals(log, listOf("enter a", "leave a", "enter b"))
    }

    fun `pieces are hit only inside their glyph areas`() {
        val text = BaseComponent(listOf(TextComponent("ee"), TextComponent("ee").bold()))
        val element = TextElement(GuiRenderTestUtil.create(), text, background = null, properties = TextRenderProperties(shadow = false))
        assertEquals(element.getTextComponentAt(Vec2f(2.0f, 5.0f))?.first?.formatting?.contains(FormattingCodes.BOLD), false)
        val bold = element.getTextComponentAt(Vec2f(7.0f, 5.0f))!!
        assertEquals(FormattingCodes.BOLD in bold.first.formatting, true)
        assertEquals(bold.second, Vec2f(3.0f, 5.0f))
        assertEquals(element.getTextComponentAt(Vec2f(2.0f, 0.5f)), null) // above the 9 pixel glyph area, inside the line spacing
        assertEquals(element.getTextComponentAt(Vec2f(2.0f, 10.5f)), null) // below it
        assertEquals(element.getTextComponentAt(Vec2f(20.0f, 5.0f)), null) // after the last advance
    }

    fun `item hover shows nothing outside a play session`() {
        val gui = GuiRenderTestUtil.create()
        val event = ItemHoverEvent(mapOf("id" to "minecraft:stone"))
        assertEquals(event.onMouseEnter(gui, Vec2f(1.0f, 1.0f), Vec2f(1.0f, 1.0f)), false)
        assertEquals(event.onMouseLeave(gui), false)
    }

    fun `drawing and counting stop at the piece limit`() {
        val consumer = DummyComponentConsumer()
        val text = BaseComponent(List(TextVisit.MAX_PIECES + 1) { TextComponent("a") }.toMutableList<ChatComponent>())
        val element = TextElement(GuiRenderTestUtil.create(), text, background = null, properties = TextRenderProperties(font = consumer.Font(), shadow = false))
        element.forceRender(Vec2f(), consumer, null)
        assertEquals(consumer.chars.size, TextVisit.MAX_PIECES)
        assertEquals(consumer.primitives, TextVisit.MAX_PIECES * 2)
    }

    fun `size empty`() {
        val element = TextElement(GuiRenderTestUtil.create(), "")
        element.assetSize(Vec2f(0, 0))
    }

    fun `size of single char`() {
        val element = TextElement(GuiRenderTestUtil.create(), "b", background = null, properties = TextRenderProperties(shadow = false))
        element.assetSize(Vec2f(0.5f, 11.0f))
    }

    fun `size of multiple chars`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bc", background = null, properties = TextRenderProperties(shadow = false))
        element.assetSize(Vec2f(1.5f, 11.0f))
    }

    fun `size with new line`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bc\nbc", background = null, properties = TextRenderProperties(shadow = false))
        element.assetSize(Vec2f(1.5f, 22.0f))
    }

    fun `size with background`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bc", background = TextBackground(size = Vec4f(1)), properties = TextRenderProperties(shadow = false))
        element.assetSize(Vec2f(3.5f, 13.0f))
    }

    fun `size with background and newline`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bc\nbc", background = TextBackground(size = Vec4f(1)), properties = TextRenderProperties(shadow = false))
        element.assetSize(Vec2f(3.5f, 24.0f))
    }

    fun `size with background and newlines`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bcd\nbcd\nbcd", background = TextBackground(size = Vec4f(1)), properties = TextRenderProperties(shadow = false))
        element.assetSize(Vec2f(5.0f, 35.0f))
    }

    fun `size if text changed`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bc\nbc", background = TextBackground(size = Vec4f(1)), properties = TextRenderProperties(shadow = false))
        element.text = "bcd\nbcd\nbcd"
        element.assetSize(Vec2f(5.0f, 35.0f))
    }

    fun `size if background cleared`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bcd\nbcd\nbcd", background = TextBackground(size = Vec4f(1)), properties = TextRenderProperties(shadow = false))
        element.background = null
        element.assetSize(Vec2f(3.0f, 33.0f))
    }

    fun `size if background set`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bcd\nbcd\nbcd", properties = TextRenderProperties(shadow = false))
        element.background = TextBackground(size = Vec4f(2.0f))
        element.assetSize(Vec2f(7.0f, 37.0f))
    }

    fun `limited size but not actually limited`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bcd\nbcd\nbcd", background = null, properties = TextRenderProperties(shadow = false))
        element.prefMaxSize = Vec2f(10.0f, 11.0f)
        element.assetSize(Vec2f(3.0f, 11.0f))
    }

    fun `limited size`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bcd\nbcd\nbcd", background = null, properties = TextRenderProperties(shadow = false))
        element.prefMaxSize = Vec2f(3.0f, 11.0f)
        element.assetSize(Vec2f(3.0f, 11.0f))
        assertEquals(element.info.size, MVec2f(3.0f, 11.0f))
    }

    fun `limited size with background`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bcd\nbcd\nbcd", background = TextBackground(size = Vec4f(1.0f)), properties = TextRenderProperties(shadow = false))
        element.prefMaxSize = Vec2f(5.0f, 11.0f)
        element.assetSize(Vec2f(0.0f, 0.0f))
        assertEquals(element.info.size, MVec2f(0.0f, 0.0f))
    }

    fun `limited size with background 2`() {
        val element = TextElement(GuiRenderTestUtil.create(), "bcd\nbcd\nbcd", background = TextBackground(size = Vec4f(1.0f)), properties = TextRenderProperties(shadow = false))
        element.prefMaxSize = Vec2f(5.0f, 13.0f)
        element.assetSize(Vec2f(5.0f, 13.0f))
        assertEquals(element.info.size, MVec2f(3.0f, 11.0f))
    }

    fun `single line background and text`() {
        val consumer = DummyComponentConsumer()
        val element = TextElement(GuiRenderTestUtil.create(), "bcd", background = TextBackground(size = Vec4f(1.0f)), properties = TextRenderProperties(font = consumer.Font(), shadow = false))

        element.forceRender(Vec2f(), consumer, null)


        consumer.assert(
            DummyComponentConsumer.RenderedCodePoint(Vec2f(1, 1)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(1.5f, 1f)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(2.5f, 1f)),
        )

        consumer.assert(
            DummyComponentConsumer.RenderedQuad(Vec2f(0, 0), Vec2f(5, 13)),
        )
    }

    fun `single line with different background sizes and text`() {
        val consumer = DummyComponentConsumer()
        val element = TextElement(GuiRenderTestUtil.create(), "bcd", background = TextBackground(size = marginOf(1.0f, 2.0f, 3.0f, 4.0f)), properties = TextRenderProperties(font = consumer.Font(), shadow = false))

        element.forceRender(Vec2f(), consumer, null)
        element.assetSize(Vec2f(9, 15))
        element.assetPrefSize(Vec2f(9, 15))


        consumer.assert(
            DummyComponentConsumer.RenderedCodePoint(Vec2f(4.0f, 1f)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(4.5f, 1f)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(5.5f, 1f)),
        )

        consumer.assert(
            DummyComponentConsumer.RenderedQuad(Vec2f(0, 0), Vec2f(9, 15)),
        )
    }

    fun `multiple lines background and text`() {
        val consumer = DummyComponentConsumer()
        val element = TextElement(GuiRenderTestUtil.create(), "bcd\nbcd\nbcd", background = TextBackground(size = Vec4f(1.0f)), properties = TextRenderProperties(font = consumer.Font(), shadow = false))

        element.forceRender(Vec2f(), consumer, null)


        consumer.assert(
            DummyComponentConsumer.RenderedCodePoint(Vec2f(1, 1)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(1.5f, 1f)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(2.5f, 1f)),

            DummyComponentConsumer.RenderedCodePoint(Vec2f(1, 12)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(1.5f, 12f)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(2.5f, 12f)),

            DummyComponentConsumer.RenderedCodePoint(Vec2f(1, 23)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(1.5f, 23f)),
            DummyComponentConsumer.RenderedCodePoint(Vec2f(2.5f, 23f)),
        )

        consumer.assert(
            DummyComponentConsumer.RenderedQuad(Vec2f(0, 0), Vec2f(5, 13)),
            DummyComponentConsumer.RenderedQuad(Vec2f(0, 11), Vec2f(5, 24)),
            DummyComponentConsumer.RenderedQuad(Vec2f(0, 22), Vec2f(5, 35)),
        )
    }


    // TODO: test on mouse (click/hover events)
}
