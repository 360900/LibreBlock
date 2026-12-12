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

package org.libreblock.singleplayer.creation

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** Test vectors of spec ui/world-create, seed (statements 32 and 33). */
class WorldSeedTest {
    private fun parse(text: String) = WorldSeed.parse(text) { RANDOM }

    @Test
    fun `blank text draws a random seed`() {
        assertEquals(RANDOM, parse(""))
        assertEquals(RANDOM, parse("   "))
    }

    @Test
    fun `decimal integers are read`() {
        assertEquals(listOf(42L, -7L, 5L, 0L), listOf("42", " -7 ", "+5", "-0").map { parse(it) })
        assertEquals(9223372036854775807L, parse("9223372036854775807"))
        assertEquals(12L, parse("١٢"))
    }

    @Test
    fun `other text is hashed`() {
        assertEquals(listOf(96354L, 69609650L, 48568L, 1546855L), listOf("abc", "Hello", "1.5", "0x10").map { parse(it) })
        assertEquals(-2147483648L, parse("polygenelubricants"))
    }

    @Test
    fun `the creation state draws again for every blank edit`() {
        var draws = 0L
        val creation = WorldCreation("New World") { ++draws }
        assertEquals(1L, creation.seed)
        creation.seedText = "42"
        assertEquals(42L, creation.seed)
        creation.seedText = ""
        assertEquals(2L, creation.seed)
    }

    private companion object {
        const val RANDOM = 1234567L
    }
}
