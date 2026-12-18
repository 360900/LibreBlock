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

package org.libreblock.gui.rendering.entities.feature.text

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import it.unimi.dsi.fastutil.ints.IntArrayList
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors.RED
import org.libreblock.data.text.formatting.color.ChatColors.WHITE
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.types.bitmap.BitmapFontType
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.util.KUtil.toResourceLocation
import kotlin.test.Test
import kotlin.test.assertEquals

/** rendering/entity-team-names 6, with a five-cell font whose brackets advance four and letters five. */
class TeamLabelDrawingTest {
    private val missing = MissingGlyph.create(null)
    private val pixels = RGBA8Buffer(Vec2i(40, 8)).apply {
        for ((i, width) in listOf(3, 4, 4, 4, 3).withIndex()) for (x in 0 until width) setRGBA(i * 8 + x, 0, 255, 255, 255, 255)
    }
    private val bitmap = BitmapFontType.load(pixels, GlyphAtlas(null, colored = true), BitmapFontType.Definition("font/test.png".toResourceLocation(), 8, 7, listOf("[ABC]".codePoints().toArray())), missing)
    private val font = Font(listOf(FontProvider(bitmap)), missing)
    private val fonts = FontManager(font)

    private class Recorder : CharVertexConsumer {
        var glyphs = ""
        val colors = mutableListOf<RGBAColor>()
        val rectangles = mutableListOf<Triple<Vec2f, Vec2f, RGBAColor>>()

        override fun layer(z: Float) = Unit

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            rectangles += Triple(start, end, tint)
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            // the 8 pixel cells sit side by side in their glyph page, one pixel apart
            glyphs += "[ABC]"[Math.round(uvStart.x * GlyphAtlas.PAGE_SIZE / 9.0f)]
            colors += tint
        }
    }

    @Test
    fun `obfuscated pig name has independent glyphs at the same half pixel origin`() {
        val team = TeamFormatting(TextComponent("R"), TextComponent("["), TextComponent("]"), RED.rgb())
        val tag = team.decorate(TextComponent("A").obfuscate())
        val passes = mutableListOf<String>()
        val light = LightLevel(1, 7)
        NameTagLogic.passes(false, NameTagLogic.opacity(true, 0.0f)) { opaque, alpha, background ->
            font.widths[5] = IntArrayList.of(if (opaque) 'B'.code else 'C'.code)
            val recorder = Recorder()
            val width = BillboardTextFeature.render(fonts, tag, alpha, background, recorder)
            assertEquals(-6.5f, NameTagLogic.penX(width))
            assertEquals(4.5f, NameTagLogic.height(4.0f, 0.0f))
            assertEquals(List(3) { RED.with(alpha = if (opaque) 255 else 127) }, recorder.colors)
            if (opaque) {
                assertEquals(LightLevel(2, 7), NameTagLogic.solidLight(light))
                assertEquals(emptyList(), recorder.rectangles)
            } else {
                assertEquals(Triple(Vec2f(-1.0f), Vec2f(13.0f, 9.0f), RGBAColor(0, 0, 0, 63)), recorder.rectangles.single())
            }
            passes += recorder.glyphs
        }
        assertEquals(listOf("[B]", "[C]"), passes)
    }

    @Test
    fun `discrete labels use original light and one dim pass`() {
        for ((opacity, expected) in listOf(0.0f to (127 to 0), 0.5f to (159 to 127))) {
            val passes = mutableListOf<Pair<Int, Int>>()
            NameTagLogic.passes(true, NameTagLogic.opacity(false, opacity)) { opaque, alpha, background ->
                assertEquals(false, opaque)
                val recorder = Recorder()
                BillboardTextFeature.render(fonts, TextComponent("A"), alpha, background, recorder)
                passes += recorder.colors.single().alpha to (recorder.rectangles.singleOrNull()?.third?.alpha ?: 0)
            }
            assertEquals(listOf(expected), passes)
        }
    }

    @Test
    fun `explicitly empty frame name has only the one by ten backdrop`() {
        val recorder = Recorder()
        NameTagLogic.passes(false, NameTagLogic.opacity(true, 0.0f)) { _, alpha, background ->
            assertEquals(0.0f, BillboardTextFeature.render(fonts, ChatComponent.EMPTY, alpha, background, recorder))
        }
        assertEquals("", recorder.glyphs)
        assertEquals(Triple(Vec2f(-1.0f), Vec2f(0.0f, 9.0f), RGBAColor(0, 0, 0, 63)), recorder.rectangles.single())
        BillboardTextFeature.render(fonts, TextComponent("A"), 255, 0, recorder)
        assertEquals(listOf(WHITE), recorder.colors)
    }
}
