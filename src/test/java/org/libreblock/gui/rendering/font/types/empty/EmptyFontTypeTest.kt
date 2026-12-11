/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.font.types.empty

import de.bixilon.kutil.json.JsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.gui.rendering.font.types.factory.FontCodecException

class EmptyFontTypeTest {

    @Test
    fun empty1() {
        val json: JsonObject = mapOf()
        assertThrows<FontCodecException> { EmptyFontType.load(json) }
    }

    @Test
    fun empty2() {
        val json: JsonObject = mapOf("advances" to mapOf<String, Any>())
        assertEquals(EmptyFontType.load(json), mapOf<Int, EmptyCodeRenderer>())
    }

    @Test
    fun singleChar() {
        val json: JsonObject = mapOf("advances" to mapOf(" " to 10))
        assertEquals(EmptyFontType.load(json), mapOf(' '.code to EmptyCodeRenderer(10.0f)))
    }

    @Test
    fun multipleChars() {
        val json: JsonObject = mapOf("advances" to mapOf(" " to 10, "a" to 0, "\u200c" to 0.5))
        assertEquals(EmptyFontType.load(json), mapOf(' '.code to EmptyCodeRenderer(10.0f), 'a'.code to EmptyCodeRenderer(0.0f), 0x200C to EmptyCodeRenderer(0.5f)))
    }

    @Test
    fun wide() {
        val json: JsonObject = mapOf("advances" to mapOf("r" to 1037, "s" to -2.5))
        assertEquals(EmptyFontType.load(json), mapOf('r'.code to EmptyCodeRenderer(1037.0f), 's'.code to EmptyCodeRenderer(-2.5f)))
    }

    @Test
    fun invalidKeys() {
        assertThrows<FontCodecException> { EmptyFontType.load(mapOf("advances" to mapOf("ab" to 1))) }
        assertThrows<FontCodecException> { EmptyFontType.load(mapOf("advances" to mapOf("" to 1))) }
        assertThrows<FontCodecException> { EmptyFontType.load(mapOf("advances" to mapOf("a" to "1"))) }
    }
}
