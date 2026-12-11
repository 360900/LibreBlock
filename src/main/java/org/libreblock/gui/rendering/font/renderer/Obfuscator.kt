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
package org.libreblock.gui.rendering.font.renderer

import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.properties.FormattingProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.font.Font
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.ints.IntArrayList
import java.util.*
import kotlin.math.ceil

/** Random glyph replacement for obfuscated text: a glyph of the same rounded up width, drawn from one random source per font renderer. */
class Obfuscator(val random: Random = Random()) {
    private val buckets: MutableMap<FontType, Int2ObjectOpenHashMap<IntArrayList>> = Collections.synchronizedMap(WeakHashMap())

    /** The replacement for [original], the glyph of [codePoint] in [font]; null means the missing glyph. A space stays a space. */
    fun replace(font: FontType, codePoint: Int, original: CodePointRenderer): CodePointRenderer? {
        if (codePoint == ' '.code) return original
        val bucket = buckets(font)[original.width()] ?: return null
        if (bucket.isEmpty) return null
        return nonSuspicious(font, bucket.getInt(random.nextInt(bucket.size)))
    }

    fun buckets(font: FontType): Int2ObjectOpenHashMap<IntArrayList> = buckets.getOrPut(font) {
        val buckets = Int2ObjectOpenHashMap<IntArrayList>()
        val iterator = font.codePoints.iterator()
        while (iterator.hasNext()) {
            val codePoint = iterator.nextInt()
            val glyph = font[codePoint] ?: continue
            buckets.getOrPut(glyph.width()) { IntArrayList() }.add(codePoint)
        }
        buckets
    }

    private fun nonSuspicious(font: FontType, codePoint: Int): CodePointRenderer? {
        val providers = if (font is Font) font.providers else arrayOf(font)
        for (provider in providers) {
            val glyph = provider[codePoint] ?: continue
            val width = glyph.calculateWidth(1.0f, false)
            if (width in 0.0f..MAX_ADVANCE && width + FormattingProperties.BOLD_OFFSET <= MAX_ADVANCE) return glyph
        }
        return null
    }

    private fun CodePointRenderer.width() = ceil(calculateWidth(1.0f, false)).toInt()

    private companion object {
        const val MAX_ADVANCE = 32.0f
    }
}
