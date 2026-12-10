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

package org.libreblock.commands.parser.minecraft.range._int

import org.libreblock.commands.util.CommandReader
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals

internal class IntRangeParserTest {

    @Test
    fun `read exact value`() {
        assertEquals(5..5, IntRangeParser().parse(CommandReader("5")))
    }

    @Test
    fun `read closed range`() {
        assertEquals(5..10, IntRangeParser().parse(CommandReader("5..10")))
    }

    @Test
    fun `read open max`() {
        assertEquals(5..Int.MAX_VALUE, IntRangeParser().parse(CommandReader("5..")))
    }

    @Test
    fun `read open min`() {
        assertEquals(Int.MIN_VALUE..5, IntRangeParser().parse(CommandReader("..5")))
    }

    @Test
    fun `read invalid range`() {
        assertThrows<IntRangeParseError> { IntRangeParser().parse(CommandReader("..")) }
        assertThrows<IntRangeParseError> { IntRangeParser().parse(CommandReader("")) }
        assertThrows<IntRangeParseError> { IntRangeParser().parse(CommandReader("abc")) }
    }
}
