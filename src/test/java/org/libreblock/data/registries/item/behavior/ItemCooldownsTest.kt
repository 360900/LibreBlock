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

package org.libreblock.data.registries.item.behavior

import org.junit.jupiter.api.Test
import org.libreblock.data.abilities.ItemCooldowns
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ItemCooldownsTest {

    private class TestItem(id: String, defaults: Map<String, Any?> = emptyMap()) : Item(minecraft(id)) {
        init {
            this.defaults = defaults
        }
    }

    @Test
    fun `test vector ender pearl cooldown at tick 100 queried at 105_5 and removed at 120`() {
        val pearl = TestItem("ender_pearl", mapOf("minecraft:use_cooldown" to mapOf("seconds" to 1.0f)))
        val stack = ItemStack(pearl)
        val tracker = ItemCooldowns()

        repeat(100) { tracker.tick() }
        assertEquals(100, tracker.now)
        tracker[tracker.group(stack)] = 20

        repeat(5) { tracker.tick() }
        assertEquals(105, tracker.now)
        assertTrue(stack in tracker)
        assertEquals(0.725f, tracker.fraction(stack, 0.5f), 1e-6f)

        repeat(15) { tracker.tick() }
        assertEquals(120, tracker.now)
        assertFalse(stack in tracker)
        assertEquals(0.0f, tracker.fraction(stack, 0.0f))
    }

    @Test
    fun `test vector shared cooldown group blocks both items`() {
        val shared = mapOf("minecraft:use_cooldown" to mapOf("seconds" to 1.0f, "cooldown_group" to "minecraft:shared"))
        val itemA = TestItem("item_a", shared)
        val itemB = TestItem("item_b", shared)
        val stackA = ItemStack(itemA)
        val stackB = ItemStack(itemB)

        val tracker = ItemCooldowns()
        tracker[tracker.group(stackA)] = 20
        tracker.tick()
        assertTrue(stackA in tracker)
        assertTrue(stackB in tracker)
        assertEquals(tracker.fraction(stackA, 0.25f), tracker.fraction(stackB, 0.25f))
    }

    @Test
    fun `packet duration 0 removes immediately and negative duration edge case`() {
        val group = minecraft("shield")
        val shield = ItemStack(TestItem("shield"))
        val tracker = ItemCooldowns()

        tracker[group] = 100
        assertTrue(shield in tracker)
        tracker[group] = 0
        assertFalse(shield in tracker)

        // Edge case: negative duration creates entry with end < start -> fraction at a=0 is 1.0 until next tick removes it
        tracker[group] = -5
        assertEquals(1.0f, tracker.fraction(shield, 0.0f))
        assertTrue(shield in tracker)
        tracker.tick()
        assertFalse(shield in tracker)
        assertEquals(0.0f, tracker.fraction(shield, 0.0f))
    }
}
