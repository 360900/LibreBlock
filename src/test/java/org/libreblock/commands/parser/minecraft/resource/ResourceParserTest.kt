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

internal class ResourceParserTest {

    @Test
    fun `read registered resource`() {
        val registry = ResourceTestUtil.registry(minecraft("dirt"))
        val parser = ResourceParser(minecraft("block"), registry)
        assertEquals(ResourceTestUtil.TestItem(minecraft("dirt")), parser.parse(CommandReader("minecraft:dirt")))
    }

    @Test
    fun `read unknown resource`() {
        val registry = ResourceTestUtil.registry(minecraft("dirt"))
        val parser = ResourceParser(minecraft("block"), registry)
        assertThrows<UnknownResourceError> { parser.parse(CommandReader("minecraft:stone")) }
    }

    @Test
    fun `read invalid resource`() {
        val parser = ResourceParser(minecraft("block"), ResourceTestUtil.registry())
        assertThrows<InvalidResourceLocationError> { parser.parse(CommandReader("@")) }
    }

    @Test
    fun `suggest registry entries`() {
        val parser = ResourceParser(minecraft("block"), ResourceTestUtil.registry(minecraft("dirt"), minecraft("stone")))
        assertEquals(listOf("minecraft:stone"), parser.getSuggestions(CommandReader("minecraft:st")).map { it.text })
    }
}
