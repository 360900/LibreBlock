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


package org.libreblock.gui.rendering.font.types.bitmap

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.latch.AbstractLatch
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.ints.IntSet
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderUtil.fixUVEnd
import org.libreblock.gui.rendering.RenderUtil.fixUVStart
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.font.types.GlyphAtlas.Companion.updateArray
import org.libreblock.gui.rendering.font.types.PostInitFontType
import org.libreblock.gui.rendering.font.types.factory.FontCodecException
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.int
import org.libreblock.gui.rendering.font.types.factory.FontCodecException.Companion.location
import org.libreblock.gui.rendering.font.types.factory.FontTypeFactory
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture

class BitmapFontType(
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
        val file: ResourceLocation,
        val height: Int,
        val ascent: Int,
        val rows: List<IntArray>,
    )

    companion object : FontTypeFactory<BitmapFontType> {
        override val identifier = minecraft("bitmap")
        const val DEFAULT_HEIGHT = 8

        fun parse(data: JsonObject): Definition {
            val file = data.location("file")
            val height = data.int("height", DEFAULT_HEIGHT)
            val ascent = data.int("ascent")
            val chars = data["chars"] as? List<*> ?: throw FontCodecException("chars missing")
            if (chars.isEmpty()) throw FontCodecException("Empty chars")
            val rows = chars.map { (it as? String ?: throw FontCodecException("Invalid chars row: $it")).codePoints().toArray() }
            if (rows[0].isEmpty()) throw FontCodecException("Empty first chars row")
            if (rows.any { it.size != rows[0].size }) throw FontCodecException("Chars rows differ in length")
            if (ascent > height) throw FontCodecException("Ascent $ascent is greater than the height $height")
            return Definition(file, height, ascent, rows)
        }

        override fun validate(data: JsonObject) {
            parse(data)
        }

        override fun files(data: JsonObject) = listOf(parse(data).file.texture())

        override fun build(context: RenderContext, manager: FontManager, data: JsonObject): BitmapFontType {
            val definition = parse(data)
            val buffer = context.environment.assets[definition.file.texture()].readTexture()
            val texture = Texture(MemoryLoader { buffer }, 0)
            context.textures.font += texture
            return load(buffer, texture, definition, manager.missingGlyph)
        }

        fun actualWidth(buffer: TextureBuffer, x: Int, y: Int, width: Int, height: Int): Int {
            for (column in width - 1 downTo 0) {
                for (row in 0 until height) {
                    if (buffer.getA(x + column, y + row) != 0) return column + 1
                }
            }
            return 0
        }

        fun advance(actualWidth: Int, scale: Float) = (0.5 + (actualWidth * scale).toDouble()).toInt() + 1

        fun load(buffer: TextureBuffer, texture: Texture, definition: Definition, missing: CodePointRenderer): BitmapFontType {
            val columns = definition.rows[0].size
            val cellWidth = buffer.size.x / columns
            val cellHeight = buffer.size.y / definition.rows.size
            val scale = definition.height.toFloat() / cellHeight.toFloat()
            val chars = Int2ObjectOpenHashMap<CodePointRenderer>()

            for ((row, codePoints) in definition.rows.withIndex()) {
                for ((column, codePoint) in codePoints.withIndex()) {
                    if (codePoint == 0) continue
                    if (!GlyphAtlas.fits(cellWidth, cellHeight)) {
                        chars[codePoint] = missing; continue
                    }
                    val x = column * cellWidth
                    val y = row * cellHeight
                    val uvStart = MVec2f(x.toFloat() / buffer.size.x, y.toFloat() / buffer.size.y).apply { fixUVStart() }
                    val uvEnd = MVec2f((x + cellWidth).toFloat() / buffer.size.x, (y + cellHeight).toFloat() / buffer.size.y).apply { fixUVEnd() }
                    val advance = advance(actualWidth(buffer, x, y, cellWidth, cellHeight), scale)

                    chars[codePoint] = TextureGlyph(texture, uvStart.unsafe, uvEnd.unsafe, advance.toFloat(), cellWidth, cellHeight, 1.0f / scale, 0.0f, definition.ascent.toFloat())
                }
            }
            chars.trim()
            return BitmapFontType(chars)
        }
    }
}
