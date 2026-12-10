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
import org.libreblock.commands.parser.minecraft.resource.UnknownResourceError
import org.libreblock.commands.parser.minecraft.resource.location.InvalidResourceLocationError
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.tags.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

internal class ResourceOrTagParserTest {

    private fun parser(): ResourceOrTagParser {
        return ResourceOrTagParser(ResourceTestUtil.registry(minecraft("dirt")), ResourceTestUtil.tags(minecraft("logs")))
    }

    @Test
    fun `read resource`() {
        val parsed = parser().parse(CommandReader("minecraft:dirt"))
        assertEquals(false, parsed.tag)
        assertEquals(ResourceTestUtil.TestItem(minecraft("dirt")), parsed.value)
    }

    @Test
    fun `read tag`() {
        val parsed = parser().parse(CommandReader("#minecraft:logs"))
        assertTrue(parsed.tag)
        assertIs<Tag<*>>(parsed.value)
    }

    @Test
    fun `read unknown resource`() {
        assertThrows<UnknownResourceError> { parser().parse(CommandReader("minecraft:stone")) }
    }

    @Test
    fun `read unknown tag`() {
        assertThrows<UnknownTagError> { parser().parse(CommandReader("#minecraft:stone")) }
    }

    @Test
    fun `read invalid resource`() {
        assertThrows<InvalidResourceLocationError> { parser().parse(CommandReader("@")) }
    }

    @Test
    fun `suggest resources and tags`() {
        assertEquals(listOf("#minecraft:logs"), parser().getSuggestions(CommandReader("#")).map { it.text })
        assertEquals(listOf("minecraft:dirt"), parser().getSuggestions(CommandReader("minecraft:di")).map { it.text })
    }
}
