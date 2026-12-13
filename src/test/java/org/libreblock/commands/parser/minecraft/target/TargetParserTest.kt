/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands.parser.minecraft.target

import org.libreblock.commands.errors.reader.map.DuplicatedKeyMapError
import org.libreblock.commands.parser.minecraft.target.targets.identifier.name.InvalidNameError
import org.libreblock.commands.parser.minecraft.target.targets.identifier.name.NameEntityTarget
import org.libreblock.commands.parser.minecraft.target.targets.identifier.uuid.UUIDEntityTarget
import org.libreblock.commands.parser.minecraft.target.targets.selector.SelectorEntityTarget
import org.libreblock.commands.parser.minecraft.range._int.IntRangeParseError
import org.libreblock.commands.parser.minecraft.target.targets.selector.properties.GamemodeProperty
import org.libreblock.commands.parser.minecraft.target.targets.selector.properties.LevelProperty
import org.libreblock.commands.parser.minecraft.target.targets.selector.properties.NameProperty
import org.libreblock.commands.parser.minecraft.uuid.InvalidUUIDError
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.abilities.Gamemodes
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertTrue


internal class TargetParserTest {

    @Test
    fun testName() {
        val reader = CommandReader("Bixilon")
        val parser = TargetParser()
        assertEquals(parser.parse(reader), NameEntityTarget("Bixilon"))
    }

    @Test
    fun testInvalidName() {
        val reader = CommandReader("Bi§ilon")
        val parser = TargetParser()
        assertThrows<InvalidNameError> { parser.parse(reader) }
    }


    @Test
    fun testUUID() {
        val reader = CommandReader("9e6ce7c5-40d3-483e-8e5a-b6350987d65f")
        val parser = TargetParser()
        assertEquals(parser.parse(reader), UUIDEntityTarget(UUID.fromString("9e6ce7c5-40d3-483e-8e5a-b6350987d65f")))
    }

    @Test
    fun testTrimmedUUID() {
        val reader = CommandReader("9e6ce7c540d3483e8e5ab6350987d65f")
        val parser = TargetParser()
        assertEquals(parser.parse(reader), UUIDEntityTarget(UUID.fromString("9e6ce7c5-40d3-483e-8e5a-b6350987d65f")))
    }

    @Test
    fun testInvalidUUID() {
        val reader = CommandReader("9g6ce7c540d3483e8e5ab6350987d65f")
        val parser = TargetParser()
        assertThrows<InvalidUUIDError> { parser.parse(reader) }
    }

    @Test
    fun testTooShortUUID() {
        val reader = CommandReader("9e6ce7c540d3483e8e5ab63")
        val parser = TargetParser()
        assertThrows<InvalidUUIDError> { parser.parse(reader) }
    }

    @Test
    fun testTooLongUUID() {
        val reader = CommandReader("9e6ce7c540d3483e8e5ab6350987d65f123")
        val parser = TargetParser()
        assertThrows<InvalidUUIDError> { parser.parse(reader) }
    }

    @Test
    fun testSelectorDetection() {
        val reader = CommandReader("@a")
        val parser = TargetParser()
        val parsed = parser.parse(reader)
        assert(parsed is SelectorEntityTarget)
        parsed as SelectorEntityTarget
    }

    private fun getSelector(command: String): SelectorEntityTarget {
        val reader = CommandReader(command)
        val parser = TargetParser()
        val parsed = parser.parse(reader)
        return parsed as SelectorEntityTarget
    }

    @Test
    fun testSimpleSelector() {
        val parsed = getSelector("@a")
        assertEquals(parsed.selector, TargetSelectors.ALL_PLAYERS)
    }

    @Test
    fun testPropertiesEmpty() {
        val parsed = getSelector("@a")
        assertTrue(parsed.properties.isEmpty())
    }

    @Test
    fun testEmptyPropertiesEmpty() {
        val parsed = getSelector("@a[]")
        assertTrue(parsed.properties.isEmpty())
    }

    @Test
    fun testSingleProperties() {
        val parsed = getSelector("@a[name=Test]")
        assertEquals(parsed.properties.size, 1)
        assertTrue(parsed.properties["name"] is NameProperty)
        assertTrue((parsed.properties["name"] as NameProperty).name == "Test")
    }

    @Test
    fun testSelectorToString() {
        assertEquals("@a", getSelector("@a[]").toString())
        val string = getSelector("@a[name=Test]").toString()
        assertTrue(string.startsWith("@a[name=") && string.endsWith("]"), string)
    }

    @Test
    fun testMultipleProperties() {
        val parsed = getSelector("@a[name=Test,gamemode=creative]")
        assertEquals(parsed.properties.size, 2)
        assertTrue(parsed.properties["name"] is NameProperty)
        assertEquals((parsed.properties["name"] as NameProperty).name, "Test")
        assertTrue(parsed.properties["gamemode"] is GamemodeProperty)
        assertEquals((parsed.properties["gamemode"] as GamemodeProperty).gamemode, Gamemodes.CREATIVE)
    }

    @Test
    fun testDuplicatedProperties() {
        assertThrows<DuplicatedKeyMapError> { getSelector("@a[name=Test,name=Test2]") }
    }

    @Test
    fun testLevelProperty() {
        val parsed = getSelector("@a[level=1..10]")
        assertTrue(parsed.properties["level"] is LevelProperty)
        assertEquals((parsed.properties["level"] as LevelProperty).range, 1..10)
    }

    @Test
    fun testSingleLevelProperty() {
        val parsed = getSelector("@a[level=3]")
        assertEquals((parsed.properties["level"] as LevelProperty).range, 3..3)
    }

    @Test
    fun testOpenLevelProperty() {
        val parsed = getSelector("@a[level=3..]")
        assertEquals((parsed.properties["level"] as LevelProperty).range, 3..Int.MAX_VALUE)
    }

    @Test
    fun testInvalidLevelProperty() {
        assertThrows<IntRangeParseError> { getSelector("@a[level=ten]") }
    }
}
