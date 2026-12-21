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

package org.libreblock.data.container.stack

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** Item-specific defaults registered without loaded assets or registries, for items the built-in table does not list. */
class ItemDefaultsRegistrationTest {

    private fun item(name: String, defaults: Map<String, Any?>) = object : Item(libreblock(name)) {
        init {
            this.defaults = defaults
        }
    }

    @Test
    fun `defaults registered for a custom item are checked merged with its own defaults`() {
        val tool = item("registration_tool", mapOf("minecraft:damage" to 0, "minecraft:max_stack_size" to 1))
        try {
            ItemDefaults.register(tool.identifier, mapOf(minecraft("max_stack_size") to 16))
            assertEquals(mapOf(minecraft("max_stack_size") to 16), ItemDefaults.specific(tool.identifier))
            assertFailsWith<IllegalArgumentException> { ItemDefaults.of(tool, null) }

            ItemDefaults.register(tool.identifier, mapOf(minecraft("rarity") to 1))
            assertEquals(mapOf(minecraft("damage") to 0, minecraft("max_stack_size") to 1, minecraft("rarity") to 1), ItemDefaults.of(tool, null))
        } finally {
            ItemDefaults.unregister(tool.identifier)
        }
    }

    @Test
    fun `defaults that add damage to a stackable custom item fail where they merge`() {
        val block = item("registration_block", mapOf("minecraft:max_stack_size" to 64))
        try {
            ItemDefaults.register(block.identifier, mapOf(minecraft("damage") to 0))
            assertFailsWith<IllegalArgumentException> { ItemDefaults.of(block, null) }
        } finally {
            ItemDefaults.unregister(block.identifier)
        }
        assertEquals(mapOf(minecraft("max_stack_size") to 64), ItemDefaults.of(block, null))
    }

    @Test
    fun `invalid defaults on their own are refused at registration`() {
        val id = libreblock("registration_unknown")
        assertFailsWith<IllegalArgumentException> { ItemDefaults.register(id, mapOf(minecraft("damage") to 0, minecraft("max_stack_size") to 2)) }
        assertNull(ItemDefaults.specific(id))
        ItemDefaults.register(id, mapOf(minecraft("damage") to 0, minecraft("max_stack_size") to 1))
        try {
            assertEquals(mapOf(minecraft("damage") to 0, minecraft("max_stack_size") to 1), ItemDefaults.specific(id))
        } finally {
            ItemDefaults.unregister(id)
        }
    }
}
