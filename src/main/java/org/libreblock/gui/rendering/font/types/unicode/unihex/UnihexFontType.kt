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


package org.libreblock.gui.rendering.font.types.unicode.unihex

import de.bixilon.kutil.json.JsonObject
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.ints.IntSet
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.font.manager.FontBuild
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer
import org.libreblock.gui.rendering.font.types.DynamicGlyphAtlas
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.GlyphPages
import org.libreblock.gui.rendering.font.types.LazyGlyph
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.types.factory.FontCodecException
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.codePoint
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.int
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.location
import org.libreblock.gui.rendering.font.types.factory.FontTypeFactory
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/** The metrics of every glyph are known, its pixels go to the atlas of [pages] when it is first drawn; glyphs of a closed font draw as the missing glyph. */
class UnihexFontType private constructor(
    private val chars: Int2ObjectOpenHashMap<CodePointRenderer>,
    private val pages: GlyphPages,
    private val missing: CodePointRenderer,
) : FontType, AutoCloseable {
    private var closed = false
    override val codePoints: IntSet get() = chars.keys

    override fun sheets() = pages.sheets()

    override fun get(codePoint: Int): CodePointRenderer? {
        return chars[codePoint]
    }

    @Synchronized
    override fun close() {
        closed = true
    }

    private inner class Glyph(
        private val rows: IntArray,
        private val column: Int,
        override val pixelWidth: Int,
    ) : LazyGlyph(pages, missing) {
        override val advance get() = advance(pixelWidth)
        override val pixelHeight get() = HEIGHT
        override val oversample get() = OVERSAMPLE
        override val boldOffset get() = OFFSET
        override val shadowOffset get() = OFFSET
        override val lock get() = this@UnihexFontType

        override fun rasterize(): CodePointRenderer {
            if (closed) return missing
            return pages.atlas.add(pixelWidth, HEIGHT, advance, OVERSAMPLE, 0.0f, GlyphRenderer.BASELINE, OFFSET, OFFSET) { x, y ->
                val column = column + x
                if (column in 0..31 && (rows[y] ushr (31 - column)) and 1 != 0) 0xFF else 0
            }
        }
    }

    /** 16 rows, each left aligned in an int (column 0 is the highest bit) */
    class HexGlyph(val rows: IntArray, val bits: Int)

    data class SizeOverride(val from: Int, val to: Int, val left: Int, val right: Int)

    companion object : FontTypeFactory<UnihexFontType> {
        override val identifier = minecraft("unihex")
        const val HEIGHT = 16
        const val OVERSAMPLE = 2.0f
        const val OFFSET = 0.5f
        private val LENGTHS = intArrayOf(32, 64, 96, 128)

        /** The first bytes of an archive with entries and of an empty one. */
        private val ZIP_HEADERS = arrayOf("PK\u0003\u0004".toByteArray(), "PK\u0005\u0006".toByteArray())

        fun parseOverrides(data: JsonObject): List<SizeOverride> {
            val overrides = data["size_overrides"] ?: return emptyList()
            if (overrides !is List<*>) throw FontCodecException("Invalid size_overrides: $overrides")
            return overrides.map {
                val override = it as? Map<*, *> ?: throw FontCodecException("Invalid size override: $it")
                val from = override["from"].codePoint()
                val to = override["to"].codePoint()
                if (from >= to) throw FontCodecException("Size override from $from is not lower than $to")
                @Suppress("UNCHECKED_CAST")
                override as Map<String, Any?>
                SizeOverride(from, to, override.int("left"), override.int("right"))
            }
        }

        override fun validate(data: JsonObject) {
            data.location("hex_file")
            parseOverrides(data)
        }

        override fun files(data: JsonObject) = listOf(data.location("hex_file"))

        override fun build(build: FontBuild, data: JsonObject): UnihexFontType {
            val overrides = parseOverrides(data)
            val glyphs = Int2ObjectOpenHashMap<HexGlyph>()
            ZipInputStream(archive(build.assets[data.location("hex_file")])).use {
                while (true) {
                    val entry = it.nextEntry ?: break
                    if (!entry.name.endsWith(".hex")) continue
                    read(it.readAllBytes(), glyphs)
                }
            }
            return load(glyphs, overrides, build.atlas, build.missingGlyph).also { build.register(it) }
        }

        /** [ZipInputStream] reads a file that is no ZIP archive as an empty one. */
        private fun archive(stream: InputStream): InputStream {
            val archive = stream.buffered()
            archive.mark(Int.SIZE_BYTES)
            val header = archive.readNBytes(Int.SIZE_BYTES)
            archive.reset()
            if (ZIP_HEADERS.none { it.contentEquals(header) }) {
                archive.close()
                throw IOException("Not a ZIP archive")
            }
            return archive
        }

        private fun Byte.hex(): Int = when (val char = toInt()) {
            in '0'.code..'9'.code -> char - '0'.code
            in 'A'.code..'F'.code -> char - 'A'.code + 10
            else -> throw IOException("Invalid hex digit: ${char.toChar()}")
        }

        fun read(data: ByteArray, output: Int2ObjectOpenHashMap<HexGlyph>) {
            var index = 0
            while (index < data.size) {
                var codePoint = 0
                val start = index
                while (index < data.size && data[index] != ':'.code.toByte()) {
                    codePoint = (codePoint shl 4) or data[index++].hex()
                    if (index - start > 6) throw IOException("Code point too long")
                }
                if (index >= data.size || index - start < 4) throw IOException("Invalid unihex line at $start")
                if (codePoint > Character.MAX_CODE_POINT) throw IOException("Invalid code point: $codePoint")
                index++

                val dataStart = index
                while (index < data.size && data[index] != '\n'.code.toByte()) data[index++].hex()
                val length = index - dataStart
                if (length !in LENGTHS) throw IOException("Invalid unihex data length $length for $codePoint")
                index++

                val digits = length / HEIGHT
                val bits = digits * 4
                val rows = IntArray(HEIGHT)
                for (row in 0 until HEIGHT) {
                    var value = 0
                    for (digit in 0 until digits) value = (value shl 4) or data[dataStart + row * digits + digit].hex()
                    rows[row] = if (bits == Int.SIZE_BITS) value else value shl (Int.SIZE_BITS - bits)
                }
                output[codePoint] = HexGlyph(rows, bits)
            }
        }

        /** The inclusive left and right column of a glyph */
        fun bounds(codePoint: Int, glyph: HexGlyph, overrides: List<SizeOverride>): IntArray {
            overrides.find { codePoint in it.from..it.to }?.let { return intArrayOf(it.left, it.right) }
            var mask = 0
            for (row in glyph.rows) mask = mask or row
            if (mask == 0) return intArrayOf(0, glyph.bits)
            return intArrayOf(Integer.numberOfLeadingZeros(mask), 31 - Integer.numberOfTrailingZeros(mask))
        }

        fun advance(width: Int) = (width / 2 + 1).toFloat()

        fun load(glyphs: Int2ObjectOpenHashMap<HexGlyph>, overrides: List<SizeOverride>, atlas: DynamicGlyphAtlas, missing: CodePointRenderer): UnihexFontType {
            val chars = Int2ObjectOpenHashMap<CodePointRenderer>(glyphs.size)
            val font = UnihexFontType(chars, GlyphPages(atlas), missing)
            val iterator = glyphs.int2ObjectEntrySet().fastIterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val glyph = entry.value
                val (left, right) = bounds(entry.intKey, glyph, overrides)
                val width = right - left + 1
                chars[entry.intKey] = when {
                    !GlyphAtlas.fits(width, HEIGHT) -> missing
                    width <= 0 -> EmptyCodeRenderer(advance(width), OFFSET, OFFSET)
                    else -> font.Glyph(glyph.rows, left, width)
                }
            }
            chars.trim()
            return font
        }
    }
}
