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

package org.libreblock.commands.parser.minecraft.resource.tag

import org.libreblock.commands.parser.minecraft.resource.ResourceTestUtil
import org.libreblock.commands.parser.minecraft.resource.location.InvalidResourceLocationError
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertTrue

internal class ResourceOrTagKeyParserTest {

    @Test
    fun `read resource key`() {
        val parser = ResourceOrTagKeyParser(null)
        assertEquals(ResourceOrTagKey(minecraft("dirt"), false), parser.parse(CommandReader("minecraft:dirt")))
    }

    @Test
    fun `read tag key`() {
        val parser = ResourceOrTagKeyParser(null)
        assertEquals(ResourceOrTagKey(minecraft("logs"), true), parser.parse(CommandReader("#minecraft:logs")))
    }

    @Test
    fun `read invalid tag key`() {
        val parser = ResourceOrTagKeyParser(null)
        assertThrows<InvalidResourceLocationError> { parser.parse(CommandReader("#")) }
    }

    @Test
    fun `suggest resources and tags`() {
        val parser = ResourceOrTagKeyParser(ResourceTestUtil.registry(minecraft("dirt")), ResourceTestUtil.tags(minecraft("logs")))
        assertEquals(listOf("#minecraft:logs"), parser.getSuggestions(CommandReader("#")).map { it.text })
        assertEquals(listOf("minecraft:dirt"), parser.getSuggestions(CommandReader("minecraft:di")).map { it.text })
    }

    @Test
    fun `suggest without registry`() {
        assertTrue(ResourceOrTagKeyParser(null).getSuggestions(CommandReader("dirt")).isEmpty())
    }
}
