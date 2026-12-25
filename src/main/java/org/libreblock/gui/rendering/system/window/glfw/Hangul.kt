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

package org.libreblock.gui.rendering.system.window.glfw

/** How many keys of a korean keyboard a character takes: one per letter, two for the vowels and final consonants made of two. */
object Hangul {
    private val SYLLABLES = 0xAC00..0xD7A3
    private val CONSONANTS = 0x3131..0x314E
    private val VOWELS = 0x314F..0x3163
    private const val MEDIALS = 21
    private const val FINALS = 28

    private val DOUBLE_VOWELS = setOf(9, 10, 11, 14, 15, 16, 19)
    private val DOUBLE_FINALS = setOf(3, 5, 6, 9, 10, 11, 12, 13, 14, 15, 18)
    private val DOUBLE_CONSONANTS = setOf(0x3133, 0x3135, 0x3136, 0x313A, 0x313B, 0x313C, 0x313D, 0x313E, 0x313F, 0x3140, 0x3144)

    fun contains(code: Int) = code in SYLLABLES || code in CONSONANTS || code in VOWELS

    fun strokes(code: Int): Int = when (code) {
        in SYLLABLES -> {
            val index = code - SYLLABLES.first
            val final = index % FINALS
            1 + vowel(index / FINALS % MEDIALS) + (if (final == 0) 0 else if (final in DOUBLE_FINALS) 2 else 1)
        }
        in VOWELS -> vowel(code - VOWELS.first)
        else -> if (code in DOUBLE_CONSONANTS) 2 else 1
    }

    private fun vowel(index: Int) = if (index in DOUBLE_VOWELS) 2 else 1
}
