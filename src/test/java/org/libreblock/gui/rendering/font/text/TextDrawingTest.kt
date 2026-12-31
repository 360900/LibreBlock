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

package org.libreblock.gui.rendering.font.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.LegacyComponentReader
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.component.TextComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.TestGlyphAtlas
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.font.types.unicode.unihex.UnihexFontType
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import kotlin.math.roundToInt

class TextDrawingTest {
    private val missing = MissingGlyph.create(null)
    private val buffer = RGBA8Buffer(Vec2i(8, 8)).apply { setRGBA(4, 0, 0xFF, 0xFF, 0xFF, 0xFF) }
    private val ascii = BitmapFontType.load(buffer, GlyphAtlas(null), BitmapFontType.Definition("font/ascii.png".toResourceLocation(), 8, 7, listOf(intArrayOf('A'.code))), missing)
    private val t = EmptyFontType.of('a'.code to 5.0f, 'c'.code to 5.0f, 'b'.code to 3.0f, 'e'.code to 4.0f, ' '.code to 4.0f, 'i'.code to 1.5f, 'w'.code to 9.0f)
    private val fonts = FontManager(Font(listOf(FontProvider(ascii), FontProvider(t)), missing))

    data class Quad(val start: Vec2f, val end: Vec2f, val topShift: Float, val bottomShift: Float, val color: Int, val glyph: Boolean)

    private class Recorder : CharVertexConsumer {
        val quads = ArrayList<Quad>()
        val layers = ArrayList<Float>()
        private var layer = 0.0f

        override fun layer(z: Float) {
            layer = z
        }

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Quad(Vec2f(start.x, start.y), Vec2f(end.x, end.y), 0.0f, 0.0f, tint.argb, false)
            layers += layer
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Quad(Vec2f(start.x, start.y), Vec2f(end.x, end.y), topShift, bottomShift, tint.argb, true)
            layers += layer
        }
    }

    private fun draw(text: ChatComponent, shadow: Boolean = false, color: Int = 0xFFFFFFFF.toInt(), x: Float = 10.0f, properties: TextRenderProperties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = shadow, fallbackColor = argb(color))): List<Quad> {
        val info = TextRenderInfo(Vec2f.MAX)
        ChatComponentRenderer.render(TextOffset(Vec2f(x, 20.0f)), fonts, properties, info, null, null, text)
        info.rewind()
        val recorder = Recorder()
        ChatComponentRenderer.render(TextOffset(Vec2f(x, 20.0f)), fonts, properties, info, recorder, null, text)
        return recorder.quads
    }

    private fun argb(color: Int) = RGBAColor((color shr 16) and 0xFF, (color shr 8) and 0xFF, color and 0xFF, color ushr 24)

    private fun shadow(draw: Int, style: Int? = null, color: RGBAColor? = null, dropShadow: Boolean = true): Int? {
        val properties = TextRenderProperties(shadow = dropShadow, fallbackColor = argb(draw))
        val text = TextComponent("a", color = color).apply { shadowColor = style }
        return TextComponentRenderer.getShadowColor(properties, text, TextComponentRenderer.getColor(properties, text))?.argb
    }

    @Test
    fun `glyph with drop shadow`() {
        assertEquals(listOf(
            Quad(Vec2f(11.0f, 21.0f), Vec2f(19.0f, 29.0f), 0.0f, 0.0f, 0xFF3F3F3F.toInt(), true),
            Quad(Vec2f(10.0f, 20.0f), Vec2f(18.0f, 28.0f), 0.0f, 0.0f, 0xFFFFFFFF.toInt(), true),
        ), draw(TextComponent("A"), shadow = true))
    }

    @Test
    fun `drawing visits at most 65536 pieces`() {
        val text = BaseComponent((List(TextVisit.MAX_PIECES) { TextComponent("A") } + TextComponent("A")).toMutableList<ChatComponent>())
        assertEquals(TextVisit.MAX_PIECES, draw(text).size)
    }

    @Test
    fun `italic shear`() {
        val main = draw(TextComponent("A").italic()).single()
        assertEquals(11.0f, main.start.x + main.topShift)
        assertEquals(19.0f, main.end.x + main.topShift)
        assertEquals(9.0f, main.start.x + main.bottomShift)
        assertEquals(17.0f, main.end.x + main.bottomShift)
    }

    @Test
    fun `bold copies grow`() {
        val (first, second) = draw(TextComponent("A").bold())
        assertEquals(Vec2f(9.9f, 19.9f), first.start)
        assertEquals(Vec2f(18.1f, 28.1f), first.end)
        assertEquals(Vec2f(10.9f, 19.9f), second.start)
        assertEquals(Vec2f(19.1f, 28.1f), second.end)
    }

    @Test
    fun `text and shadow colors`() {
        val properties = TextRenderProperties(fallbackColor = argb(0x80FFFFFF.toInt()))
        assertEquals(0x80FF5555.toInt(), TextComponentRenderer.getColor(properties, TextComponent("a", color = ChatColors.RED)).argb)
        assertEquals(0x803F1515.toInt(), shadow(0x80FFFFFF.toInt(), color = ChatColors.RED))
        assertEquals(0xFF2A2A2A.toInt(), shadow(0xFFAAAAAA.toInt()))
        assertEquals(0xFF00FF00.toInt(), shadow(0xFFFFFFFF.toInt(), style = 0xFF00FF00.toInt(), dropShadow = false))
        assertEquals(0x4000FF00, shadow(0x80FFFFFF.toInt(), style = 0x8000FF00.toInt()))
        assertNull(shadow(0xFFFFFFFF.toInt(), style = 0))
    }

    @Test
    fun `alpha 0 draws nothing`() {
        assertTrue(draw(TextComponent("A").underline(), color = 0x00FFFFFF).isEmpty())
    }

    @Test
    fun `underline per glyph`() {
        assertEquals(listOf(
            Quad(Vec2f(9.0f, 28.0f), Vec2f(15.0f, 29.0f), 0.0f, 0.0f, 0xFFFFFFFF.toInt(), false),
            Quad(Vec2f(15.0f, 28.0f), Vec2f(18.0f, 29.0f), 0.0f, 0.0f, 0xFFFFFFFF.toInt(), false),
        ), draw(TextComponent("ab").underline()).filter { !it.glyph })
    }

    @Test
    fun `same style neighbours share one extension`() {
        val language = fonts.language
        fonts.language = { object : Translator { override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = null } }
        try {
            val text = BaseComponent(TextComponent("a").underline(), TextComponent("b").underline())
            assertEquals(listOf(9.0f to 15.0f, 15.0f to 18.0f), draw(text).filter { !it.glyph }.map { it.start.x to it.end.x })
        } finally {
            fonts.language = language
        }
    }

    /** Where the underline of each glyph starts, the pen of the third at 12 */
    private fun underlines(text: ChatComponent): List<Float> {
        val language = fonts.language
        fonts.language = { object : Translator { override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = null } }
        try {
            return draw(text, x = 4.0f).filter { !it.glyph }.map { it.start.x }
        } finally {
            fonts.language = language
        }
    }

    private fun piece(text: String, vararg style: Pair<String, Any>) = mapOf("text" to text, "underlined" to true, *style)

    @Test
    fun `a flag set to false is another style than none`() {
        assertEquals(listOf(3.0f, 9.0f, 12.0f), underlines(ChatComponent.of(listOf("", piece("ab"), piece("c")))))
        for (flag in listOf("bold", "italic", "strikethrough", "obfuscated")) {
            assertEquals(listOf(3.0f, 9.0f, 11.0f), underlines(ChatComponent.of(listOf("", piece("ab"), piece("c", flag to false)))), flag)
            assertEquals(listOf(3.0f, 9.0f, 12.0f), underlines(ChatComponent.of(listOf("", piece("ab", flag to false), piece("c", flag to false)))), flag)
        }
        assertEquals(listOf(3.0f, 9.0f, 11.0f), underlines(ChatComponent.of(listOf("", piece("ab"), piece("c", "font" to "minecraft:default")))))
    }

    @Test
    fun `an inherited false flag stays and a set one replaces it`() {
        val inherited = mapOf("text" to "", "bold" to false, "extra" to listOf(piece("ab"), piece("c", "bold" to false)))
        assertEquals(listOf(3.0f, 9.0f, 12.0f), underlines(ChatComponent.of(inherited)))
        val set = mapOf("text" to "", "underlined" to false, "extra" to listOf(piece("ab"), piece("c", "underlined" to true)))
        assertEquals(listOf(3.0f, 9.0f, 12.0f), underlines(ChatComponent.of(set)))
    }

    @Test
    fun `a legacy color code sets every flag to false`() {
        fun red(text: String) = TextComponent(text, ChatColors.RED).underline()
        assertEquals(listOf(3.0f, 9.0f, 12.0f), underlines(BaseComponent(red("ab"), red("c"))))
        assertEquals(listOf(3.0f, 9.0f, 11.0f), underlines(BaseComponent(red("ab"), LegacyComponentReader.parse(legacy = "§c§nc"))))
        assertEquals(listOf(3.0f, 9.0f, 12.0f), underlines(BaseComponent(LegacyComponentReader.parse(legacy = "§c§nab"), LegacyComponentReader.parse(legacy = "§c§nc"))))
    }

    @Test
    fun `rectangles follow all glyphs of the text`() {
        val quads = draw(BaseComponent(listOf(TextComponent("A").underline(), TextComponent("A"))))
        assertEquals(listOf(true, true, false), quads.map { it.glyph })
    }

    @Test
    fun `underline of a right to left piece`() {
        val pieces = TextLayout.visualOrder(listOf(TextComponent("אב").underline()))
        val quads = draw(pieces.single()).filter { !it.glyph }
        assertEquals(listOf(10.0f to 16.0f, 15.0f to 22.0f), quads.map { it.start.x to it.end.x })
    }

    @Test
    fun `strikethrough of the first glyph`() {
        assertEquals(listOf(Quad(Vec2f(9.0f, 23.5f), Vec2f(16.0f, 24.5f), 0.0f, 0.0f, 0xFFFFFFFF.toInt(), false)), draw(TextComponent("z").strikethrough()).filter { !it.glyph })
    }

    @Test
    fun `background margins`() {
        val recorder = Recorder()
        val properties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false)
        ChatComponentRenderer.render3d(fonts, properties, Vec2f.MAX, recorder, TextComponent("zz"), argb(0x40000000))
        assertEquals(Quad(Vec2f(-1.0f, -1.0f), Vec2f(12.0f, 9.0f), 0.0f, 0.0f, 0x40000000, false), recorder.quads.first())
    }

    @Test
    fun `world depth layers`() {
        val recorder = Recorder()
        val properties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = true)
        ChatComponentRenderer.render3d(fonts, properties, Vec2f.MAX, recorder, TextComponent("A").bold().underline(), argb(0x40000000))
        assertEquals(listOf(-10, 0, 1, 30, 31, 10, 40), recorder.layers.map { (it * 1000.0f).roundToInt() })

        val plain = Recorder()
        ChatComponentRenderer.render3d(fonts, properties.copy(shadow = false), Vec2f.MAX, plain, TextComponent("A"), null)
        assertEquals(listOf(0.0f), plain.layers)
    }

    @Test
    fun `outline forces the color and omits text decorations`() {
        val properties = TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false, forcedColor = argb(0xFF000000.toInt()), outline = Vec2f(-1, 1))
        val quads = draw(TextComponent("A", color = ChatColors.RED).underline().strikethrough(), properties = properties)
        assertEquals(listOf(Quad(Vec2f(9.0f, 21.0f), Vec2f(17.0f, 29.0f), 0.0f, 0.0f, 0xFF000000.toInt(), true)), quads)
    }

    private val sprite = ObjectCodePointRenderer(listOf(ObjectCodePointRenderer.Layer(object : DynamicTexture("sprite") {
        override val shaderId = 0
    }.apply { state = DynamicTextureState.LOADED }, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f))))

    @Test
    fun `atlas object glyph`() {
        fonts.objects = { if (it is ObjectComponent.AtlasSprite && it.atlas == ObjectComponent.BLOCKS) sprite else ObjectCodePointRenderer.MISSING }
        val stone = ChatComponent.of("""{"type":"object","sprite":"minecraft:block/stone"}""")
        assertEquals(ObjectComponent.PLACEHOLDER.toString(), stone.message)
        assertEquals("[block/stone]", stone.plain)
        assertEquals(8, TextLayout.width(stone, fonts))
        assertEquals(listOf(Quad(Vec2f(10.0f, 19.0f), Vec2f(18.0f, 27.0f), 0.0f, 0.0f, 0xFFFFFFFF.toInt(), true)), draw(stone))
        val bold = ChatComponent.of("""{"type":"object","sprite":"minecraft:block/stone","bold":true,"italic":true}""")
        assertEquals(9, TextLayout.width(bold, fonts))
        assertEquals(listOf(Quad(Vec2f(10.0f, 19.0f), Vec2f(18.0f, 27.0f), 0.0f, 0.0f, 0xFFFFFFFF.toInt(), true)), draw(bold))

        val unknown = ChatComponent.of("""{"type":"object","sprite":"minecraft:block/stone","atlas":"foo:bar"}""")
        assertEquals(ObjectComponent.PLACEHOLDER.toString(), unknown.message)
        assertEquals("[block/stone@foo:bar]", unknown.plain)
        assertEquals(6, TextLayout.width(unknown, fonts))
    }

    @Test
    fun `object glyph waits for its texture`() {
        val texture = object : DynamicTexture("late") {
            override val shaderId = 0
        }
        fonts.objects = { ObjectCodePointRenderer(listOf(ObjectCodePointRenderer.Layer(texture, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f)))) }
        val stone = ChatComponent.of("""{"type":"object","sprite":"minecraft:block/stone"}""")
        assertTrue(TextLayout.pending(stone, fonts))
        assertEquals(emptyList<Quad>(), draw(stone))
        texture.state = DynamicTextureState.LOADED
        assertTrue(!TextLayout.pending(stone, fonts))
        assertEquals(listOf(Quad(Vec2f(10.0f, 19.0f), Vec2f(18.0f, 27.0f), 0.0f, 0.0f, 0xFFFFFFFF.toInt(), true)), draw(stone))
        assertTrue(!TextLayout.pending(TextComponent("A"), fonts))
    }

    @Test
    fun `player object plain text`() {
        assertEquals("[Mia head]", ChatComponent.of("""{"type":"object","object":"player","player":{"name":"Mia"}}""").plain)
        assertEquals("[unknown player head]", ChatComponent.of("""{"type":"object","object":"player","player":{}}""").plain)
        assertEquals("x", ChatComponent.of("""{"type":"object","object":"player","player":{},"fallback":"x"}""").plain)
    }

    @Test
    fun `obfuscation keeps the width bucket`() {
        val fonts = FontManager(Font(listOf(FontProvider(t)), missing))
        val font = fonts.default as Font
        assertEquals(setOf('a'.code, 'c'.code), font.widths[5]!!.toSet())
        assertEquals(setOf('e'.code, ' '.code), font.widths[4]!!.toSet())
        repeat(20) { assertEquals(5.0f, fonts.obfuscate(font, 'a'.code, font['a'.code]).advance) }
        assertSame(font[' '.code], fonts.obfuscate(font, ' '.code, font[' '.code]))
        assertSame(fonts.missingGlyph, fonts.obfuscate(Font(listOf(FontProvider(EmptyFontType.of('a'.code to 5.0f))), missing), 'w'.code, font['w'.code]))
    }

    @Test
    fun `no extension after a leading legacy code before the first reload`() {
        val quads = draw(LegacyComponentReader.parse(legacy = "§nab")).filter { !it.glyph }
        assertEquals(listOf(10.0f to 15.0f, 15.0f to 18.0f), quads.map { it.start.x to it.end.x })
        assertEquals(listOf(28.0f to 29.0f, 28.0f to 29.0f), quads.map { it.start.y to it.end.y })
    }

    @Test
    fun `drawn bounds hold only drawn quads and rectangles`() {
        val bounds = TextLayout.bounds(TextComponent("ab").underline(), fonts, TextRenderProperties(charSpacing = CharSpacing.VERTICAL, shadow = false))
        assertTrue(Vec2f(-1.0f, 8.0f) in bounds)
        assertTrue(Vec2f(7.9f, 8.9f) in bounds)
        assertFalse(Vec2f(2.0f, 4.0f) in bounds)
        assertFalse(Vec2f(2.0f, 9.0f) in bounds)
    }

    @Test
    fun `extension on the glyph at raw offset 0 before the first reload`() {
        val quads = draw(LegacyComponentReader.parse(TextComponent("").underline(), "a§xb")).filter { !it.glyph }
        assertEquals(listOf(9.0f to 15.0f, 15.0f to 18.0f), quads.map { it.start.x to it.end.x })
    }

    @Test
    fun `marks are drawn beside their letter`() {
        val glyphs = Int2ObjectOpenHashMap<UnihexFontType.HexGlyph>()
        UnihexFontType.read(("0065:" + "7E".repeat(16) + "\n0301:" + "3C".repeat(4) + "00".repeat(12) + "\n00E9:" + "FF".repeat(16)).toByteArray(), glyphs)
        val fonts = FontManager(Font(listOf(FontProvider(UnihexFontType.load(glyphs, emptyList(), DynamicGlyphAtlas(TestGlyphAtlas.array()), missing))), missing))
        val text = TextComponent("e\u0301")
        val info = TextRenderInfo(Vec2f.MAX)
        ChatComponentRenderer.render(TextOffset(Vec2f(0.0f, 0.0f)), fonts, TextRenderProperties(shadow = false), info, null, null, text)
        info.rewind()
        val recorder = Recorder()
        ChatComponentRenderer.render(TextOffset(Vec2f(0.0f, 0.0f)), fonts, TextRenderProperties(shadow = false), info, recorder, null, text)
        assertEquals(listOf(0.0f to 3.0f, 4.0f to 6.0f), recorder.quads.map { it.start.x to it.end.x })
        assertEquals(7, TextLayout.width(text, fonts))
    }
}
