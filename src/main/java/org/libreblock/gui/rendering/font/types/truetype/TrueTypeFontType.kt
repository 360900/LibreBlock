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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonObject
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.ints.IntOpenHashSet
import it.unimi.dsi.fastutil.ints.IntSet
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.font.manager.FontBuild
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer
import org.libreblock.gui.rendering.font.renderer.code.RasterizedCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.GlyphSheet
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.types.factory.FontCodecException
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.float
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.location
import org.libreblock.gui.rendering.font.types.factory.FontTypeFactory
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.freetype.FT_Face
import org.lwjgl.util.freetype.FT_Vector
import org.lwjgl.util.freetype.FreeType.*
import java.io.IOException
import java.lang.ref.Cleaner
import java.nio.ByteBuffer
import java.util.Collections
import java.util.IdentityHashMap

/**
 * A TrueType font: the metrics of the glyphs a font selects from an active provider are read when it is loaded, the others when first looked up;
 * its bitmap is rendered into [atlas] when it is first drawn and again after the atlas was cleared.
 * Its Freetype face is freed by [close], which the font build calls when its fonts are replaced or the renderer shuts down;
 * glyphs of a closed font draw as the missing glyph. An unreachable font that was not closed is freed by a [Cleaner].
 */
class TrueTypeFontType private constructor(
    private val face: Face,
    private val indices: Int2IntOpenHashMap,
    private val oversample: Float,
    private val atlas: DynamicGlyphAtlas,
    private val missing: CodePointRenderer,
) : FontType, AutoCloseable {
    private val glyphs = Int2ObjectOpenHashMap<CodePointRenderer>()
    /** The pages of [atlas] this font rendered glyphs into since the atlas was last rebuilt, at [pagesEpoch]; under its own lock */
    private val pages: MutableSet<Texture> = Collections.newSetFromMap(IdentityHashMap())
    private var pagesEpoch = 0
    private val cleanable = CLEANER.register(this, face)
    override val codePoints: IntSet get() = indices.keys

    /** Frees the Freetype face now, after the glyph being rasterized is added to the atlas; does nothing once it is freed */
    override fun close() = cleanable.clean()

    override fun get(codePoint: Int): CodePointRenderer? = synchronized(face) { metrics(codePoint) }

    override fun sheets(): List<GlyphSheet> {
        val epoch = atlas.epoch()
        val current = synchronized(pages) {
            rebuilt(epoch)
            if (pages.isEmpty()) return emptyList()
            Collections.newSetFromMap(IdentityHashMap<Texture, Boolean>()).apply { addAll(pages) }
        }
        return atlas.sheets().filter { it.texture in current }
    }

    /** Forgets the pages of earlier builds once the atlas was rebuilt at [epoch]: its glyphs are rendered again, maybe into other pages; under the lock of [pages] */
    private fun rebuilt(epoch: Int) {
        if (epoch <= pagesEpoch) return
        pages.clear()
        pagesEpoch = epoch
    }

    /** Notes the page of this glyph, added to the atlas at [epoch]; a glyph of a build that is gone already is not noted */
    private fun CodePointRenderer.track(epoch: Int) = also {
        if (this !is TextureGlyph) return@also
        synchronized(pages) {
            rebuilt(epoch)
            if (epoch == pagesEpoch) pages += texture
        }
    }

    private fun metrics(codePoint: Int): CodePointRenderer? {
        glyphs[codePoint]?.let { return it }
        if (codePoint !in indices) return null
        val index = indices[codePoint]
        val slot = face.load(index, METRICS_FLAGS)
        val advance = advance(slot.advance().x(), oversample)
        val width = slot.bitmap().width()
        val rows = slot.bitmap().rows()
        val left = slot.bitmap_left()
        val top = slot.bitmap_top()
        val glyph = if (width <= 0 || rows <= 0 || !GlyphAtlas.fits(width, rows)) atlas.epoch().let { epoch -> glyph(advance, left, top, width, rows, oversample, atlas, missing) { _, _ -> 0 }.track(epoch) } else LazyGlyph(index, advance, width, rows, left, top)
        glyphs[codePoint] = glyph
        return glyph
    }

    private inner class LazyGlyph(
        private val index: Int,
        override val advance: Float,
        override val pixelWidth: Int,
        override val pixelHeight: Int,
        private val bitmapLeft: Int,
        private val bitmapTop: Int,
    ) : GlyphRenderer {
        override val oversample get() = this@TrueTypeFontType.oversample
        override val bearingLeft get() = bitmapLeft / oversample
        override val bearingTop get() = bitmapTop / oversample
        private var rendered: CodePointRenderer? = null
        private var epoch = 0

        private fun rendered(): CodePointRenderer = synchronized(face) { rasterize() }

        private fun rasterize(): CodePointRenderer {
            val epoch = atlas.epoch()
            rendered?.takeIf { this.epoch == epoch }?.let { return it }
            val glyph = try {
                val bitmap = face.load(index, RENDER_FLAGS).bitmap()
                if (bitmap.pixel_mode().toInt() != GRAY) throw IOException("Glyph $index is not grayscale: ${bitmap.pixel_mode()}")
                val pitch = bitmap.pitch()
                val pixels = bitmap.buffer(pitch * bitmap.rows()) ?: throw IOException("Glyph $index has no bitmap")
                glyph(advance, bitmapLeft, bitmapTop, minOf(pixelWidth, bitmap.width()), minOf(pixelHeight, bitmap.rows()), oversample, atlas, missing) { x, y -> pixels[y * pitch + x].toInt() and 0xFF }.track(epoch)
            } catch (error: IOException) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not render glyph $index: $error" }
                // the glyph keeps its size, its place on the page stays empty
                if (face.closed) missing else glyph(advance, bitmapLeft, bitmapTop, pixelWidth, pixelHeight, oversample, atlas, missing) { _, _ -> 0 }.track(epoch)
            }
            // the epoch read before adding: if the atlas was cleared meanwhile, the glyph is rasterized again on its next draw
            this.rendered = glyph
            this.epoch = epoch
            return glyph
        }

        private fun rasterized() = rendered() as? RasterizedCodePointRenderer ?: missing as RasterizedCodePointRenderer
        override val texture get() = rasterized().texture
        override val uvStart get() = rasterized().uvStart
        override val uvEnd get() = rasterized().uvEnd

        override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
            rendered().render(position, properties, color, shadow, bold, italic, scale, consumer, options)
        }
    }

    /** One Freetype library and face, freed by [run] once its font is closed or unreachable */
    private class Face(private val buffer: ByteBuffer, private val library: Long, val face: FT_Face) : Runnable {
        @Volatile
        var closed = false
            private set

        fun load(index: Int, flags: Int) = synchronized(this) {
            if (closed) throw IOException("The font is closed")
            FT_Load_Glyph(face, index, flags).check("load glyph $index")
            face.glyph() ?: throw IOException("No glyph slot")
        }

        override fun run() {
            synchronized(this) {
                if (closed) return
                closed = true
                FT_Done_Face(face)
                FT_Done_FreeType(library)
                MemoryUtil.memFree(buffer)
            }
        }

        companion object {

            fun open(bytes: ByteArray): Face {
                val buffer = MemoryUtil.memAlloc(bytes.size).put(bytes).flip()
                var library = 0L
                try {
                    MemoryStack.stackPush().use { stack ->
                        val pointer = stack.mallocPointer(1)
                        FT_Init_FreeType(pointer).check("init")
                        library = pointer[0]
                        FT_New_Memory_Face(library, buffer, 0, pointer).check("open font")
                        return Face(buffer, library, FT_Face.create(pointer[0]))
                    }
                } catch (error: Throwable) {
                    if (library != 0L) FT_Done_FreeType(library)
                    MemoryUtil.memFree(buffer)
                    throw error
                }
            }
        }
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
        private val CLEANER = Cleaner.create()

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

        fun glyph(advance: Float, left: Int, top: Int, width: Int, rows: Int, oversample: Float, atlas: DynamicGlyphAtlas, missing: CodePointRenderer, pixel: (Int, Int) -> Int): CodePointRenderer {
            if (width <= 0 || rows <= 0) return EmptyCodeRenderer(advance)
            if (!GlyphAtlas.fits(width, rows)) return missing
            return atlas.add(width, rows, advance, oversample, left / oversample, top / oversample, 1.0f, 1.0f, pixel)
        }

        private fun Int.check(action: String) {
            if (this != 0) throw IOException("Freetype error $this: $action")
        }

        private fun fontFile(data: JsonObject): ResourceLocation {
            val file = data.location("file")
            return file.copy(path = "font/${file.path}")
        }

        override fun files(data: JsonObject) = listOf(fontFile(data))

        override fun build(build: FontBuild, data: JsonObject): TrueTypeFontType {
            val definition = parse(data)
            val bytes = build.assets[fontFile(data)].use { it.readAllBytes() }
            return load(bytes, definition, build.atlas, build.missingGlyph).also { build.register(it) }
        }

        fun load(bytes: ByteArray, definition: Definition, atlas: DynamicGlyphAtlas, missing: CodePointRenderer): TrueTypeFontType {
            val face = Face.open(bytes)
            val indices = Int2IntOpenHashMap()
            try {
                if (FT_Get_Font_Format(face.face) != "TrueType") throw IOException("Not a TrueType font: ${FT_Get_Font_Format(face.face)}")
                FT_Select_Charmap(face.face, FT_ENCODING_UNICODE).check("no unicode character map")
                val pixels = pixelsPerEm(definition.size, definition.oversample)
                FT_Set_Pixel_Sizes(face.face, pixels, pixels).check("set size")
                val (x, y) = shift(definition.shiftX, definition.shiftY, definition.oversample)
                MemoryStack.stackPush().use { stack ->
                    FT_Set_Transform(face.face, null, FT_Vector.malloc(stack).x(x.toLong()).y(y.toLong()))
                    val index = stack.mallocInt(1)
                    var codePoint = FT_Get_First_Char(face.face, index)
                    while (index[0] != 0) {
                        if (codePoint.toInt() !in definition.skip) indices[codePoint.toInt()] = index[0]
                        codePoint = FT_Get_Next_Char(face.face, codePoint, index)
                    }
                }
            } catch (error: Throwable) {
                face.run()
                throw error
            }
            indices.trim()
            return TrueTypeFontType(face, indices, definition.oversample, atlas, missing)
        }
    }
}
