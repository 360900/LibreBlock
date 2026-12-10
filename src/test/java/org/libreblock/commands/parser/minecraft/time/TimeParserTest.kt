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

package org.libreblock.commands.parser.minecraft.time

import org.libreblock.commands.parser.brigadier._float.FloatParseError
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.world.time.WorldTime
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds


internal class TimeParserTest {

    @Test
    fun testNoUnit() {
        val reader = CommandReader("1235")
        assertEquals(TimeParser().parse(reader), 1235.ticks.duration)
    }

    @Test
    fun testTickUnit() {
        val reader = CommandReader("7382t")
        assertEquals(TimeParser().parse(reader), 7382.ticks.duration)
    }

    @Test
    fun testSecondsUnit() {
        val reader = CommandReader("64s")
        assertEquals(TimeParser().parse(reader), 64.seconds)
    }

    @Test
    fun testDaysUnit() {
        val reader = CommandReader("89d")
        assertEquals(TimeParser().parse(reader), (89.ticks * WorldTime.TICKS_PER_DAY).duration)
    }

    @Test
    fun testEmpty() {
        val reader = CommandReader("")
        assertThrows<FloatParseError> { TimeParser().parse(reader) }
    }

    @Test
    fun testInvalidUnit() {
        val reader = CommandReader("48i")
        assertThrows<InvalidTimeUnitError> { TimeParser().parse(reader) }
    }

    @Test
    fun testFractionalTicksAreRounded() {
        assertEquals(2.ticks.duration, TimeParser().parse(CommandReader("1.6t")))
        assertEquals(1.ticks.duration, TimeParser().parse(CommandReader("1.4t")))
    }

    @Test
    fun testFractionalDaysAreRounded() {
        assertEquals((0.5 * WorldTime.TICKS_PER_DAY).toInt().ticks.duration, TimeParser().parse(CommandReader("0.5d")))
    }

    @Test
    fun testMinimum() {
        assertThrows<TimeOutOfRangeError> { TimeParser(10.ticks.duration).parse(CommandReader("5t")) }
        assertEquals(15.ticks.duration, TimeParser(10.ticks.duration).parse(CommandReader("15t")))
    }

    @Test
    fun testSuggestions() {
        val suggestions = TimeParser().getSuggestions(CommandReader("12"))
        assertEquals(listOf("t", "s", "d"), suggestions.map { it.text })
        assertEquals(suggestions.first().offset, 2)
        assertEquals(listOf("s"), TimeParser().getSuggestions(CommandReader("12s")).map { it.text })
        assertEquals(emptyList(), TimeParser().getSuggestions(CommandReader("")))
        assertEquals(emptyList(), TimeParser().getSuggestions(CommandReader("12x")))
        assertEquals(emptyList(), TimeParser().getSuggestions(CommandReader("12 ")))
    }
}
