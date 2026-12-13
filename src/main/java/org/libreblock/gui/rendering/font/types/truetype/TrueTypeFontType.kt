/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.font.types.truetype

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.latch.AbstractLatch
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.ints.IntOpenHashSet
import it.unimi.dsi.fastutil.ints.IntSet
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.GlyphAtlas.Companion.updateArray
import org.libreblock.gui.rendering.font.types.PostInitFontType
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.types.factory.FontCodecException
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.float
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.location
import org.libreblock.gui.rendering.font.types.factory.FontTypeFactory
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.freetype.FT_Face
import org.lwjgl.util.freetype.FT_Vector
import org.lwjgl.util.freetype.FreeType.*
import java.io.IOException

class TrueTypeFontType(
    val chars: Int2ObjectOpenHashMap<CodePointRenderer>,
) : PostInitFontType {
    private var postInit = false
    override val codePoints: IntSet get() = chars.keys

    override fun get(codePoint: Int): CodePointRenderer? {
        return chars[codePoint]
    }

    @Synchronized
    override fun postInit(latch: AbstractLatch) {
        if (postInit) return
        for (char in chars.values) char.updateArray()
        postInit = true
    }

    class Definition(
        val size: Float,
        val oversample: Float,
        val shiftX: Float,
        val shiftY: Float,
        val skip: IntSet,
    )

    companion object : FontTypeFactory<TrueTypeFontType> {
        override val identifier = minecraft("ttf")
        const val METRICS_FLAGS = 0x400008
        const val RENDER_FLAGS = 4
        private const val GRAY = 2
        private const val MAX_SHIFT = 512.0f

        fun parse(data: JsonObject): Definition {
            data.location("file")
            val shift = data["shift"] ?: listOf(0.0f, 0.0f)
            if (shift !is List<*> || shift.size != 2 || shift.any { it !is Number || it.toFloat() !in -MAX_SHIFT..MAX_SHIFT }) throw FontCodecException("Invalid shift: $shift")
            val skip = when (val skip = data["skip"] ?: "") {
                is String -> skip
                is List<*> -> skip.joinToString("") { it as? String ?: throw FontCodecException("Invalid skip: $it") }
                else -> throw FontCodecException("Invalid skip: $skip")
            }
            return Definition(data.float("size", 11.0f), data.float("oversample", 1.0f), (shift[0] as Number).toFloat(), (shift[1] as Number).toFloat(), IntOpenHashSet(skip.codePoints().toArray()))
        }

        override fun validate(data: JsonObject) {
            parse(data)
        }

        fun pixelsPerEm(size: Float, oversample: Float) = Math.round(size * oversample)

        /** The shift in 1/64 pixels; positive y moves glyphs down */
        fun shift(x: Float, y: Float, oversample: Float) = intArrayOf(Math.round(x * oversample * 64.0f), Math.round(-y * oversample * 64.0f))

        fun advance(advanceX: Long, oversample: Float) = (advanceX / 64.0f) / oversample

        fun glyph(advance: Float, left: Int, top: Int, width: Int, rows: Int, oversample: Float, atlas: GlyphAtlas, missing: CodePointRenderer, pixel: (Int, Int) -> Int): CodePointRenderer {
            if (width <= 0 || rows <= 0) return EmptyCodeRenderer(advance)
            if (!GlyphAtlas.fits(width, rows)) return missing
            return atlas.add(width, rows, advance, oversample, left / oversample, top / oversample, 1.0f, 1.0f, pixel)
        }

        private fun Int.check(action: String) {
            if (this != 0) throw IOException("Freetype error $this: $action")
        }

        override fun files(data: JsonObject) = listOf(data.location("file").prefix("font/"))

        override fun build(context: RenderContext, manager: FontManager, data: JsonObject): TrueTypeFontType {
            val definition = parse(data)
            val bytes = context.environment.assets[data.location("file").prefix("font/")].use { it.readAllBytes() }
            return load(bytes, definition, GlyphAtlas(context.textures.font), manager.missingGlyph)
        }

        fun load(bytes: ByteArray, definition: Definition, atlas: GlyphAtlas, missing: CodePointRenderer): TrueTypeFontType {
            val buffer = MemoryUtil.memAlloc(bytes.size).put(bytes).flip()
            val chars = Int2ObjectOpenHashMap<CodePointRenderer>()
            try {
                MemoryStack.stackPush().use { stack ->
                    val pointer = stack.mallocPointer(1)
                    FT_Init_FreeType(pointer).check("init")
                    val library = pointer[0]
                    try {
                        FT_New_Memory_Face(library, buffer, 0, pointer).check("open font")
                        val face = FT_Face.create(pointer[0])
                        try {
                            if (FT_Get_Font_Format(face) != "TrueType") throw IOException("Not a TrueType font: ${FT_Get_Font_Format(face)}")
                            FT_Select_Charmap(face, FT_ENCODING_UNICODE).check("no unicode character map")
                            val pixels = pixelsPerEm(definition.size, definition.oversample)
                            FT_Set_Pixel_Sizes(face, pixels, pixels).check("set size")
                            val (x, y) = shift(definition.shiftX, definition.shiftY, definition.oversample)
                            FT_Set_Transform(face, null, FT_Vector.malloc(stack).x(x.toLong()).y(y.toLong()))

                            val index = stack.mallocInt(1)
                            var codePoint = FT_Get_First_Char(face, index)
                            while (index[0] != 0) {
                                val glyphIndex = index[0]
                                if (codePoint.toInt() !in definition.skip) {
                                    chars[codePoint.toInt()] = load(face, glyphIndex, definition.oversample, atlas, missing)
                                }
                                codePoint = FT_Get_Next_Char(face, codePoint, index)
                            }
                        } finally {
                            FT_Done_Face(face)
                        }
                    } finally {
                        FT_Done_FreeType(library)
                    }
                }
            } finally {
                MemoryUtil.memFree(buffer)
            }
            chars.trim()
            return TrueTypeFontType(chars)
        }

        private fun load(face: FT_Face, index: Int, oversample: Float, atlas: GlyphAtlas, missing: CodePointRenderer): CodePointRenderer {
            FT_Load_Glyph(face, index, METRICS_FLAGS).check("load glyph $index")
            val slot = face.glyph() ?: throw IOException("No glyph slot")
            val advance = advance(slot.advance().x(), oversample)
            val metrics = slot.bitmap()
            val width = metrics.width()
            val rows = metrics.rows()
            val left = slot.bitmap_left()
            val top = slot.bitmap_top()
            if (width <= 0 || rows <= 0 || !GlyphAtlas.fits(width, rows)) return glyph(advance, left, top, width, rows, oversample, atlas, missing) { _, _ -> 0 }

            FT_Load_Glyph(face, index, RENDER_FLAGS).check("render glyph $index")
            val bitmap = slot.bitmap()
            if (bitmap.pixel_mode().toInt() != GRAY) throw IOException("Glyph $index is not grayscale: ${bitmap.pixel_mode()}")
            val pitch = bitmap.pitch()
            val pixels = bitmap.buffer(pitch * bitmap.rows()) ?: throw IOException("Glyph $index has no bitmap")
            return glyph(advance, left, top, minOf(width, bitmap.width()), minOf(rows, bitmap.rows()), oversample, atlas, missing) { x, y -> pixels[y * pitch + x].toInt() and 0xFF }
        }
    }
}
