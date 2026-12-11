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
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AttackStrengthTrackerTest {

    private class TestItem(id: String, defaults: Map<String, Any?> = emptyMap()) : Item(minecraft(id)) {
        init {
            this.defaults = defaults
        }
    }

    @Test
    fun `test vector bare hand attack speed 4_0 counter 3`() {
        val tracker = AttackStrengthTracker()
        repeat(3) { tracker.tick(null) }
        assertEquals(5.0f, tracker.delay(4.0))
        assertEquals(0.6f, tracker.attackStrengthScale(4.0, 0.0f), 1e-6f)
        assertEquals(0.7f, tracker.attackStrengthScale(4.0, 0.5f), 1e-6f)
        assertEquals(0.592f, tracker.damageMultiplier(4.0), 1e-6f)
    }

    @Test
    fun `test vector wooden shovel attack speed 1_0 counter 17 vs 18`() {
        val shovel = TestItem("wooden_shovel")
        val stack = ItemStack(shovel)
        val tracker = AttackStrengthTracker()
        // First tick switches from null -> shovel (resets to 0), then 17 ticks -> counter 17
        tracker.tick(stack)
        repeat(17) { tracker.tick(stack) }
        assertEquals(20.0f, tracker.delay(1.0))
        assertEquals(0.875f, tracker.attackStrengthScale(1.0, 0.5f), 1e-6f)
        assertFalse(tracker.isFullStrength(1.0))

        tracker.tick(stack)
        assertEquals(0.925f, tracker.attackStrengthScale(1.0, 0.5f), 1e-6f)
        assertTrue(tracker.isFullStrength(1.0))
        assertEquals(0.8845f, tracker.damageMultiplier(1.0), 1e-5f)
    }

    @Test
    fun `test vector wooden spear minimum attack charge and attack-only reset`() {
        val spear = TestItem("wooden_spear", mapOf("minecraft:minimum_attack_charge" to 1.0f))
        val stack = ItemStack(spear)
        val speed = 20.0 / 13.0 // delay = 13.0f
        val tracker = AttackStrengthTracker()
        tracker.tick(stack) // switch -> 0
        repeat(12) { tracker.tick(stack) }

        assertEquals(13.0f, tracker.delay(speed))
        assertTrue(tracker.isBlockedByMinimumCharge(stack, speed, 0.0f))

        tracker.tick(stack) // counter 13
        assertFalse(tracker.isBlockedByMinimumCharge(stack, speed, 0.0f))
        assertEquals(13, tracker.swapCounter)

        // Piercing stab resets ONLY attack counter, preserving swap counter
        tracker.resetAttackOnly()
        assertEquals(0, tracker.attackCounter)
        assertEquals(13, tracker.swapCounter)
    }

    @Test
    fun `component or count change does not reset counters while item type change resets both`() {
        val sword = TestItem("diamond_sword")
        val pickaxe = TestItem("diamond_pickaxe")
        val tracker = AttackStrengthTracker()

        tracker.tick(ItemStack(sword, 1))
        repeat(5) { tracker.tick(ItemStack(sword, 1)) }
        assertEquals(5, tracker.attackCounter)

        // Same item, different component/count -> does NOT reset
        tracker.tick(ItemStack(sword, 2, components = ItemComponents(added = mapOf(minecraft("damage") to 10))))
        assertEquals(6, tracker.attackCounter)
        assertEquals(6, tracker.swapCounter)

        // Different item -> resets both to 0
        tracker.tick(ItemStack(pickaxe, 1))
        assertEquals(0, tracker.attackCounter)
        assertEquals(0, tracker.swapCounter)
    }
}
