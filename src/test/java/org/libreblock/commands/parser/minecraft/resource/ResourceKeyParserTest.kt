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

package org.libreblock.commands.parser.minecraft.resource

import org.libreblock.commands.parser.minecraft.resource.location.InvalidResourceLocationError
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class ResourceKeyParserTest {

    @Test
    fun `read namespaced key`() {
        val parser = ResourceKeyParser(null)
        assertEquals(minecraft("dirt"), parser.parse(CommandReader("minecraft:dirt")))
    }

    @Test
    fun `read default namespace key`() {
        val parser = ResourceKeyParser(null)
        assertEquals(minecraft("dirt"), parser.parse(CommandReader("dirt")))
    }

    @Test
    fun `read invalid key`() {
        val parser = ResourceKeyParser(null)
        assertThrows<InvalidResourceLocationError> { parser.parse(CommandReader("")) }
    }

    @Test
    fun `read invalid namespace`() {
        val parser = ResourceKeyParser(null)
        assertThrows<InvalidResourceLocationError> { parser.parse(CommandReader("Invalid:dirt")) }
    }

    @Test
    fun `suggest registry entries`() {
        val parser = ResourceKeyParser(ResourceTestUtil.registry(minecraft("dirt"), minecraft("stone")))
        val suggestions = parser.getSuggestions(CommandReader("minecraft:di"))
        assertEquals(listOf("minecraft:dirt"), suggestions.map { it.text })
    }

    @Test
    fun `suggest without registry`() {
        val parser = ResourceKeyParser(null)
        assertTrue(parser.getSuggestions(CommandReader("dirt")).isEmpty())
    }
}
