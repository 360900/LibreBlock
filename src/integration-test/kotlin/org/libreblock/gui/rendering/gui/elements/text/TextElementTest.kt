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
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.data.text.events.hover.HoverEvent
import org.libreblock.data.text.events.hover.ItemHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.elements.text.background.TextBackground
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil.assetPrefSize
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil.assetSize
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.marginOf
import org.libreblock.data.text.ObjectComponent
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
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

    /** The italic second piece's hit area starts a pixel before its pen, over the first piece. */
    private fun overlapping(gui: GUIRenderer, first: TextComponent): TextElement {
        gui.context::window.forceSet(DummyWindow(gui.context))
        return TextElement(gui, BaseComponent(listOf(first, TextComponent("ee").italic())), background = null, properties = TextRenderProperties(shadow = false))
    }

    fun `a later hit without a hover event keeps the earlier hover`() {
        val log = mutableListOf<String>()
        val element = overlapping(GuiRenderTestUtil.create(), TextComponent("ee", hoverEvent = Recording("a", log)))
        val overlap = Vec2f(3.5f, 5.0f)
        assertTrue(FormattingCodes.ITALIC in element.getTextComponentAt(overlap)!!.first.formatting)
        element.onMouseEnter(overlap, overlap)
        assertEquals(log, listOf("enter a"))
        element.onMouseMove(Vec2f(6.0f, 5.0f), Vec2f(6.0f, 5.0f))
        element.onMouseMove(overlap, overlap)
        assertEquals(log, listOf("enter a", "leave a", "enter a"))
    }

    fun `a later hit without a click event keeps the earlier click`() {
        var clicks = 0
        val click = object : ClickEvent {
            override fun onClick(guiRenderer: GUIRenderer, position: Vec2f, button: MouseButtons, action: MouseActions) {
                clicks++
            }
        }
        val element = overlapping(GuiRenderTestUtil.create(), TextComponent("ee", clickEvent = click))
        assertTrue(element.onMouseAction(Vec2f(3.5f, 5.0f), MouseButtons.LEFT, MouseActions.PRESS, 1))
        assertEquals(clicks, 1)
        assertTrue(element.onMouseAction(Vec2f(6.0f, 5.0f), MouseButtons.LEFT, MouseActions.PRESS, 1))
        assertEquals(clicks, 1)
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

    /** A line begins where the one before it ends: its first pixel row hits its own glyphs */
    fun `the first pixel row of a line hits that line`() {
        val text = BaseComponent(listOf(TextComponent("ee\n"), TextComponent("ee\n").bold(), TextComponent("ee").italic()))
        val element = TextElement(GuiRenderTestUtil.create(), text, background = null, properties = TextRenderProperties(shadow = false, charBaseHeight = 9.0f, charSpacing = CharSpacing.VERTICAL))
        fun at(y: Float) = element.getTextComponentAt(Vec2f(3.0f, y))?.let { it.first.formatting.toSet() to it.second.y }
        assertEquals(at(0.0f), emptySet<FormattingCodes>() to 0.0f)
        assertEquals(at(6.5f), emptySet<FormattingCodes>() to 6.5f)
        assertEquals(at(9.0f), setOf(FormattingCodes.BOLD) to 0.0f)
        assertEquals(at(18.0f), setOf(FormattingCodes.ITALIC) to 0.0f)
        assertEquals(at(27.0f), null)
    }

    fun `lines are hit where they are drawn with line spacing`() {
        val text = BaseComponent(listOf(TextComponent("ee\n"), TextComponent("ee").bold()))
        val properties = TextRenderProperties(shadow = false, charBaseHeight = 9.0f, charSpacing = CharSpacing.VERTICAL, lineSpacing = 4.0f, scale = 2.0f)
        val element = TextElement(GuiRenderTestUtil.create(), text, background = null, properties = properties)
        assertEquals(element.getTextComponentAt(Vec2f(6.0f, 20.0f)), null) // between the lines
        assertEquals(element.getTextComponentAt(Vec2f(6.0f, 26.0f))?.second?.y, 0.0f)
        assertEquals(element.getTextComponentAt(Vec2f(6.0f, 39.0f))?.second?.y, 13.0f)
    }

    fun `a sprite of a padded element is hit where it is drawn, once it is there`() {
        val gui = GuiRenderTestUtil.create()
        val texture = Texture(DummyTextureLoader)
        val sprite = ObjectCodePointRenderer(listOf(ObjectCodePointRenderer.Layer(texture, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f))))
        gui.context.font.objects = { sprite }
        val stone = ObjectComponent(ObjectComponent.AtlasSprite(minecraft("blocks"), minecraft("block/stone")), "stone")
        val text = BaseComponent(listOf(TextComponent("ee\n"), TextComponent("ee\n").bold(), stone))
        val properties = TextRenderProperties(shadow = false, charBaseHeight = 9.0f, charSpacing = CharSpacing.VERTICAL, lineSpacing = 4.0f, scale = 2.0f)
        val element = TextElement(gui, text, background = TextBackground(size = marginOf(4.0f, 5.0f, 6.0f, 7.0f)), properties = properties)
        fun drawn() = RecordingGuiConsumer().also { element.forceRender(Vec2f.EMPTY, it, null) }.chars
        fun hits() = drawn().map { element.getTextComponentAt((it.start + it.end) * 0.5f)?.first?.let { piece -> if (piece is ObjectComponent) "sprite" else piece.formatting.toSet() } }
        val letters = List(2) { emptySet<FormattingCodes>() } + List(4) { setOf(FormattingCodes.BOLD) } // bold ones are drawn twice

        assertEquals(hits(), letters)
        val place = Vec2f(6.0f + 8.0f, 4.0f + 2 * 26.0f + 6.0f)
        assertEquals(element.getTextComponentAt(place), null)

        texture.load(gui.context)
        texture.renderData = DummyTextureRenderData
        assertEquals(hits(), letters + "sprite")
        assertSame(element.getTextComponentAt(place)?.first, element.getTextComponentAt(drawn().last().let { (it.start + it.end) * 0.5f })?.first)
        assertEquals(element.getTextComponentAt(Vec2f(3.0f, 10.0f)), null) // the padding
    }

    fun `the background of each line follows the line spacing`() {
        val properties = TextRenderProperties(shadow = false, charBaseHeight = 9.0f, charSpacing = CharSpacing.VERTICAL, lineSpacing = 4.0f, scale = 2.0f)
        val element = TextElement(GuiRenderTestUtil.create(), "ee\nee\nee", background = TextBackground(size = Vec4f(1.0f)), properties = properties)
        val recording = RecordingGuiConsumer().also { element.forceRender(Vec2f.EMPTY, it, null) }
        assertEquals(recording.quads.map { it.start.y }, listOf(0.0f, 26.0f, 52.0f))
        assertEquals(recording.chars.map { it.start.y }.distinct().map { it - recording.chars.first().start.y }, listOf(0.0f, 26.0f, 52.0f))
    }

    fun `lines away from the pointer cost no glyph once they are known`() {
        var lookups = 0
        val glyph = DummyCodePointRenderer()
        val gui = GuiRenderTestUtil.create()
        gui.context.font = FontManager(object : FontType {
            override fun get(codePoint: Int) = glyph.also { lookups++ }
        })
        val element = TextElement(gui, List(200) { "eeee" }.joinToString("\n"), background = null, properties = TextRenderProperties(shadow = false))
        val point = Vec2f(3.0f, 50 * element.properties.rowHeight + 5.0f)
        assertNotNull(element.getTextComponentAt(point))
        lookups = 0
        assertNotNull(element.getTextComponentAt(point))
        assertTrue(lookups in 1..12, "$lookups glyphs for one line")
    }

    fun `the first hit looks at the glyphs of the line below the pointer only`() {
        var lookups = 0
        val glyph = DummyCodePointRenderer()
        val gui = GuiRenderTestUtil.create()
        gui.context.font = FontManager(object : FontType {
            override fun get(codePoint: Int) = glyph.also { lookups++ }
        })
        val element = TextElement(gui, List(200) { "eeee" }.joinToString("\n"), background = null, properties = TextRenderProperties(shadow = false))
        lookups = 0
        assertNotNull(element.getTextComponentAt(Vec2f(3.0f, 50 * element.properties.rowHeight + 5.0f)))
        assertTrue(lookups in 1..12, "$lookups glyphs for one line")
        lookups = 0
        assertEquals(element.getTextComponentAt(Vec2f(3.0f, 300 * element.properties.rowHeight)), null)
        assertEquals(lookups, 0)
    }

    fun `a hit inside a line does not measure its bounds again`() {
        var lookups = 0
        val glyph = DummyCodePointRenderer()
        val gui = GuiRenderTestUtil.create()
        gui.context.font = FontManager(object : FontType {
            override fun get(codePoint: Int) = glyph.also { lookups++ }
        })
        val element = TextElement(gui, "ee", background = null, properties = TextRenderProperties(shadow = false))
        val point = Vec2f(3.0f, 4.0f)
        assertNotNull(element.getTextComponentAt(point))
        lookups = 0
        assertNotNull(element.getTextComponentAt(point))
        assertEquals(lookups, 2)
    }

    fun `obfuscated lines away from the pointer cost no glyph`() {
        var lookups = 0
        val glyph = DummyCodePointRenderer()
        val gui = GuiRenderTestUtil.create()
        gui.context.font = FontManager(object : FontType {
            override fun get(codePoint: Int) = glyph.also { lookups++ }
        })
        val text = BaseComponent(List(200) { TextComponent("eeee" + if (it < 199) "\n" else "").obfuscate() }.toMutableList<ChatComponent>())
        val element = TextElement(gui, text, background = null, properties = TextRenderProperties(shadow = false))
        val point = Vec2f(3.0f, 50 * element.properties.rowHeight + 5.0f)
        lookups = 0
        assertNotNull(element.getTextComponentAt(point))
        assertTrue(lookups in 1..12, "$lookups glyphs for one row")
    }

    private fun sprites(texture: Texture): Pair<GUIRenderer, ObjectComponent> {
        val gui = GuiRenderTestUtil.create()
        val sprite = ObjectCodePointRenderer(listOf(ObjectCodePointRenderer.Layer(texture, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f))))
        gui.context.font.objects = { sprite }
        return Pair(gui, ObjectComponent(ObjectComponent.AtlasSprite(minecraft("blocks"), minecraft("block/stone")), "stone"))
    }

    private fun Texture.arrive(gui: GUIRenderer) {
        load(gui.context)
        renderData = DummyTextureRenderData
    }

    fun `a sprite between letters is not hit before it is drawn`() {
        val texture = Texture(DummyTextureLoader)
        val (gui, stone) = sprites(texture)
        val letters = TextComponent("ee")
        val properties = TextRenderProperties(shadow = false, charBaseHeight = 9.0f, charSpacing = CharSpacing.VERTICAL)
        val element = TextElement(gui, BaseComponent(listOf(letters, stone, TextComponent("ee").bold())), background = null, properties = properties)
        val width = TextElement(gui, letters, background = null, properties = properties).size.x
        val place = Vec2f(width + 4.0f, 4.0f)
        assertEquals(element.getTextComponentAt(place), null)
        assertNotNull(element.getTextComponentAt(Vec2f(width - 2.0f, 4.0f)))
        assertNotNull(element.getTextComponentAt(Vec2f(width + 8.0f + 2.0f, 4.0f)))
        texture.arrive(gui)
        assertTrue(element.getTextComponentAt(place)?.first is ObjectComponent)
    }

    fun `a sprite behind a hard wrap is only in its own line`() {
        val texture = Texture(DummyTextureLoader)
        val (gui, stone) = sprites(texture)
        texture.arrive(gui)
        val properties = TextRenderProperties(shadow = false, charBaseHeight = 9.0f, charSpacing = CharSpacing.VERTICAL, wordWrap = false)
        val letters = TextComponent("eee")
        val width = TextElement(gui, letters, background = null, properties = properties).size.x
        val element = TextElement(gui, BaseComponent(listOf(letters, stone)), background = null, properties = properties)
        element.prefMaxSize = Vec2f(width + 4.0f, 100.0f)
        assertEquals(element.info.lines.map { line -> line.text.parts.map { it is ObjectComponent } }, listOf(listOf(false), listOf(true)))
        assertEquals(element.getTextComponentAt(Vec2f(width + 2.0f, 4.0f)), null)
        assertTrue(element.getTextComponentAt(Vec2f(4.0f, 9.0f + 4.0f))?.first is ObjectComponent)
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

    private fun renderWrapped(text: ChatComponent): DummyComponentConsumer {
        val consumer = DummyComponentConsumer()
        val element = TextElement(GuiRenderTestUtil.create(), text, background = null, properties = TextRenderProperties(font = consumer.Font(), shadow = false))
        element.prefMaxSize = Vec2f(1.0E6f, -1.0f)
        element.forceRender(Vec2f(), consumer, null)
        return consumer
    }

    fun `wrapped lines draw every piece of a full budget`() {
        val lines = BaseComponent(List(TextVisit.MAX_PIECES) { TextComponent(if (it < 4) "c\n" else "c") }.toMutableList<ChatComponent>())
        assertEquals(renderWrapped(lines).chars.size, TextVisit.MAX_PIECES)

        val split = BaseComponent((listOf(TextComponent("c\nc")) + List(TextVisit.MAX_PIECES - 1) { TextComponent("c") }).toMutableList<ChatComponent>())
        assertEquals(renderWrapped(split).chars.size, TextVisit.MAX_PIECES + 1)
    }

    fun `entity tooltip draws type and uuid after a full budget name`() {
        val name = BaseComponent(List(TextVisit.MAX_PIECES) { TextComponent("c") }.toMutableList<ChatComponent>())
        val tooltip = EntityHoverEvent(java.util.UUID(0L, 0xABCL), minecraft("pig"), name).tooltip(null)
        val rest = EntityHoverEvent(java.util.UUID(0L, 0xABCL), minecraft("pig"), null).tooltip(null).message
        assertEquals(renderWrapped(tooltip).chars.size, TextVisit.MAX_PIECES + rest.count { it in 'a'..'z' })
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


    private fun language(rightToLeft: Boolean) = object : Translator {
        override val rightToLeft get() = rightToLeft
        override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = null
    }

    private fun element(text: Any, rightToLeft: Boolean): TextElement {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.font.language = { language(rightToLeft) }
        return TextElement(renderer, text, background = null)
    }

    private fun TextElement.visual() = (TextElement::class.java.getDeclaredField("layoutText").apply { isAccessible = true }.get(this) as ChatComponent).message

    private fun visual(text: Any, rightToLeft: Boolean) = element(text, rightToLeft).visual()

    /** A string given to a text element is plain text, not a JSON component */
    fun `plain strings are not parsed as json and keep quotes`() {
        assertEquals(visual("""{"text":"א("}""", false), """{"text":"א("}""")
        assertEquals(visual("[1]", false), "[1]")
        assertEquals(visual("{}", false), "{}")
        assertEquals(visual("\"Bob\"", false), "\"Bob\"")
        assertEquals(visual("{א(", false), "{א(")
    }

    /** A component set after a plain string ends the raw string mode, even when it equals the parsed string */
    fun `component set after a raw string`() {
        val element = element("א(", false)
        assertEquals(element.visual(), "א(")
        element._chatComponent = ChatComponent.of("א(")
        element.forceSilentApply()
        assertEquals(element.visual(), ")א")
        element.text = "א("
        assertEquals(element.visual(), "א(")
    }

    /** Plain strings skip shaping and reordering in a left to right language */
    fun `raw string in left to right language`() {
        assertEquals(visual("\u05D0(", false), "\u05D0(")
        assertEquals(visual("لا", false), "لا")
        assertEquals(visual(TextComponent("\u05D0("), false), ")\u05D0")
    }

    /** Plain strings are reordered and mirrored in a right to left language */
    fun `raw string in right to left language`() {
        assertEquals(visual("\u05D0(", true), ")\u05D0")
    }

    /** The reordering happens before legacy codes are read, so codes in right to left runs are reversed */
    fun `raw string reorders before legacy codes`() {
        assertEquals(visual("\u05D0\u00A7c\u05D1", true), "\u05D1c")
    }

    private fun TextElement.measured(): Any {
        val shape = TextElement::class.java.getDeclaredField("shape").apply { isAccessible = true }.get(this)
        return shape.javaClass.getDeclaredField("info").apply { isAccessible = true }.get(shape)
    }

    /** A plain string that fits is shaped and rendered once: its unbounded measure is the layout */
    fun `fitting raw string is laid out once`() {
        val element = element("א(", true)
        assertSame(element.info, element.measured())
        assertEquals(element.visual(), ")א")
        assertEquals(element.size, element.prefSize)
    }

    /** A plain string wider than its maximum is wrapped in a second pass and keeps its unbounded preferred size */
    fun `wrapped raw string is laid out again`() {
        val renderer = GuiRenderTestUtil.create()
        renderer.context.font.language = { language(false) }
        val element = TextElement(renderer, "a b c d e f", background = null, properties = TextRenderProperties(wordWrap = true))
        val prefSize = element.prefSize
        element.prefMaxSize = Vec2f(prefSize.x / 2, -1.0f)
        assertNotSame(element.info, element.measured())
        assertEquals(element.prefSize, prefSize)
        assertTrue(element.info.lines.size > 1)
    }

    // TODO: test on mouse (click/hover events)
}
