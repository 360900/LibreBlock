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

package org.libreblock.commands.parser.factory

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.test.assertEquals

/** Inline-or-reference arguments of command/arguments rule 50. */
class LootContextParserTest {
    private val parser = LootContextParser()

    private fun parse(input: String, parser: LootContextParser = this.parser): Pair<Any, String?> {
        val reader = CommandReader(input)
        return Pair(parser.parse(reader), reader.peekRemaining())
    }

    @Test
    fun `identifier with dots`() {
        assertEquals(Pair(ResourceLocation("my.pack", "loot/chests.simple_dungeon"), " 1"), parse("my.pack:loot/chests.simple_dungeon 1"))
    }

    @Test
    fun `identifier is tried first`() {
        assertEquals(Pair(minecraft("true"), null), parse("true"))
    }

    @Test
    fun `inline value with spaces`() {
        assertEquals(Pair(mapOf("pools" to emptyList<Any>()), null), parse("{pools:[]}"))
        assertEquals(Pair(mapOf("pools" to listOf(mapOf("rolls" to 1))), " ~"), parse("{pools: [ {rolls: 1} ]} ~"))
        assertEquals(Pair(mapOf("condition" to "minecraft:random_chance", "chance" to 0.5), null), parse("{condition: \"minecraft:random_chance\", chance: 0.5}"))
    }

    @Test
    fun `inline values follow the snbt grammar`() {
        assertEquals(Pair(mapOf("type" to "minecraft:notice", "title" to "Hi"), null), parse("{ type : \"minecraft:notice\" , title : \"Hi\" , }"))
        assertEquals(Pair(mapOf("a" to listOf(1, 2), "b" to -5, "c" to "x.y", "d" to (-1).toByte()), null), parse("{a:[1,2,],b:- 5,c:x.y,d:255ub}"))
    }

    @Test
    fun `unfinished inline value fails`() {
        assertThrows<LootContextParser.InvalidInlineValueError> { parse("{pools: [") }
    }

    @Test
    fun `slot ranges before identifiers`() {
        val slots = LootContextParser(true)
        assertEquals(Pair("armor.*", " x"), parse("armor.* x", slots))
        assertEquals(Pair("hotbar.0", null), parse("hotbar.0", slots))
        assertEquals(Pair(minecraft("armor.feet.extra"), null), parse("armor.feet.extra", slots))
    }
}
