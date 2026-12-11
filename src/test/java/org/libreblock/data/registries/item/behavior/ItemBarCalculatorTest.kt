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
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ItemBarCalculatorTest {

    private class TestItem(id: String, defaults: Map<String, Any?> = emptyMap()) : Item(minecraft(id)) {
        init {
            this.defaults = defaults
        }
    }

    @Test
    fun `durability bar test vectors`() {
        fun tool(max: Int, damage: Int, unbreakable: Boolean = false): ItemStack {
            val added = mutableMapOf<ResourceLocation, Any?>(
                minecraft("max_damage") to max,
                minecraft("damage") to damage,
            )
            if (unbreakable) added[minecraft("unbreakable")] = Unit
            return ItemStack(TestItem("iron_pickaxe"), components = ItemComponents(added = added))
        }

        // max_damage = 250, damage = 0 -> hidden
        assertNull(ItemBarCalculator.evaluate(tool(250, 0)))

        // max_damage = 250, damage = 125 -> width 7, color 0x00FFFF00
        assertEquals(ItemBarCalculator.BarState(7, 0x00FFFF00), ItemBarCalculator.evaluate(tool(250, 125)))

        // max_damage = 250, damage = 250 -> width 0, color 0x00FF0000
        assertEquals(ItemBarCalculator.BarState(0, 0x00FF0000), ItemBarCalculator.evaluate(tool(250, 250)))

        // max_damage = 100, damage = 75 -> width 3, color 0x00FF7F00
        assertEquals(ItemBarCalculator.BarState(3, 0x00FF7F00), ItemBarCalculator.evaluate(tool(100, 75)))

        // max_damage = 59, damage = 1 -> width 13, color 0x0008FF00
        assertEquals(ItemBarCalculator.BarState(13, 0x0008FF00), ItemBarCalculator.evaluate(tool(59, 1)))

        // Unbreakable -> hidden
        assertNull(ItemBarCalculator.evaluate(tool(250, 125, unbreakable = true)))

        // Edge case: max_damage = 0 -> hidden, direct width = 0, direct color = 0x00FF0000
        assertNull(ItemBarCalculator.evaluate(tool(0, 0)))
        assertEquals(0, ItemBarCalculator.durabilityBarWidth(0, 0))
        assertEquals(0x00FF0000, ItemBarCalculator.durabilityBarColor(0, 0))
    }

    @Test
    fun `bundle bar test vectors including nested bundle and overflow`() {
        val bundleItem = TestItem("bundle", mapOf("minecraft:max_stack_size" to 1, "minecraft:bundle_contents" to emptyList<Any>()))
        val stoneItem = TestItem("stone", mapOf("minecraft:max_stack_size" to 64))
        val lookup: (Any) -> Item? = { key ->
            when (key.toString()) {
                "minecraft:bundle" -> bundleItem
                "minecraft:stone" -> stoneItem
                else -> null
            }
        }

        fun bundleOf(vararg entries: Any): ItemStack = ItemStack(
            bundleItem,
            components = ItemComponents(added = mapOf(minecraft("bundle_contents") to entries.toList())),
        )

        // 0 items -> hidden
        assertNull(ItemBarCalculator.evaluate(bundleOf(), lookup))

        // 1 stone (1/64) -> width 1, 0xFF7087FF
        assertEquals(ItemBarCalculator.BarState(1, ItemBarCalculator.BUNDLE_PARTIAL_COLOR), ItemBarCalculator.evaluate(bundleOf(ItemStack(stoneItem, 1)), lookup))

        // 32 stone (1/2) -> width 7, 0xFF7087FF
        assertEquals(ItemBarCalculator.BarState(7, ItemBarCalculator.BUNDLE_PARTIAL_COLOR), ItemBarCalculator.evaluate(bundleOf(ItemStack(stoneItem, 32)), lookup))

        // 64 stone (1/1) -> width 13, 0xFFFF5454
        assertEquals(ItemBarCalculator.BarState(13, ItemBarCalculator.BUNDLE_FULL_COLOR), ItemBarCalculator.evaluate(bundleOf(ItemStack(stoneItem, 64)), lookup))

        // Nested bundle with 32 stone (1/16 + 1/2 = 9/16) -> width 7, 0xFF7087FF
        val nested = bundleOf(ItemStack(stoneItem, 32))
        val outer = bundleOf(nested)
        assertEquals(Rational(9, 16), ItemBarCalculator.bundleWeight(outer, lookup))
        assertEquals(ItemBarCalculator.BarState(7, ItemBarCalculator.BUNDLE_PARTIAL_COLOR), ItemBarCalculator.evaluate(outer, lookup))

        // Overflow fallback -> safe weight 1 (width 13, red) and bundleWeightOrNull == null
        var deep: ItemStack = bundleOf(ItemStack(stoneItem, 1))
        repeat(70) { deep = bundleOf(deep) }
        assertNull(ItemBarCalculator.bundleWeightOrNull(deep, lookup))
        assertEquals(ItemBarCalculator.BarState(13, ItemBarCalculator.BUNDLE_FULL_COLOR), ItemBarCalculator.evaluate(deep, lookup))
    }
}
