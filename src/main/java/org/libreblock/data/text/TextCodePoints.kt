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
package org.libreblock.data.text

import it.unimi.dsi.fastutil.ints.IntArrayList

object TextCodePoints {
    const val REPLACEMENT = 0xFFFD

    /** Code points of a piece: a surrogate pair is one code point, an unpaired surrogate becomes U+FFFD. */
    fun of(text: String): IntArray {
        val codePoints = IntArrayList(text.length)
        var index = 0
        while (index < text.length) {
            val char = text[index++]
            when {
                Character.isHighSurrogate(char) && index < text.length && Character.isLowSurrogate(text[index]) -> codePoints.add(Character.toCodePoint(char, text[index++]))
                Character.isSurrogate(char) -> codePoints.add(REPLACEMENT)
                else -> codePoints.add(char.code)
            }
        }
        return codePoints.toIntArray()
    }
}
