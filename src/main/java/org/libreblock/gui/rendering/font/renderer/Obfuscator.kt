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
import org.libreblock.gui.rendering.font.renderer.code.GlyphRenderer.Companion.isSuspicious
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.font.FilteredFont
import org.libreblock.gui.rendering.font.types.font.Font
import it.unimi.dsi.fastutil.ints.Int2ObjectMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import it.unimi.dsi.fastutil.ints.IntArrayList
import it.unimi.dsi.fastutil.ints.IntList
import java.util.*
import kotlin.math.ceil

/** Random glyph replacement for obfuscated text: a glyph of the same rounded up advance, drawn from the random of the font renderer, or from [shared] for every font when it is given. */
class Obfuscator(private val shared: Random? = null) {
    private val buckets: MutableMap<FontType, Int2ObjectMap<IntList>> = Collections.synchronizedMap(WeakHashMap())
    private val unfiltered = Random()
    private val filtered = Random()

    /** The unseeded random of the renderer drawing [font]: one for every unfiltered font, one for the filtered chat input font */
    fun random(font: FontType): Random = shared ?: if (font is FilteredFont) filtered else unfiltered

    /** The replacement for [original], the glyph of [codePoint] in [font]; null means the missing glyph. A space stays a space. */
    fun replace(font: FontType, codePoint: Int, original: CodePointRenderer): CodePointRenderer? {
        if (codePoint == ' '.code) return original
        if (original.isSprite) return original
        val bucket = buckets(font)[ceil(original.advance).toInt()] ?: return null
        if (bucket.isEmpty()) return null
        val replacement = bucket.getInt(random(font).nextInt(bucket.size))
        if (font is Font) return font.getFiltered(replacement).takeUnless { it === font.missing }
        val glyph = font[replacement] ?: return null
        if (glyph === font.missingGlyph || glyph.isSuspicious()) return null
        return glyph
    }

    fun buckets(font: FontType): Int2ObjectMap<IntList> {
        val resource = if (font is FilteredFont) font.delegate else font
        if (resource is Font) return resource.widths
        return buckets.getOrPut(font) {
            val buckets = Int2ObjectOpenHashMap<IntList>()
            val missing = resource.missingGlyph
            val iterator = resource.codePoints.iterator()
            while (iterator.hasNext()) {
                val codePoint = iterator.nextInt()
                val glyph = resource[codePoint] ?: continue
                if (glyph === missing) continue
                buckets.getOrPut(ceil(glyph.advance).toInt()) { IntArrayList() }.add(codePoint)
            }
            buckets
        }
    }
}
