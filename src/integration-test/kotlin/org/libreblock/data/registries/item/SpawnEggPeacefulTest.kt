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

package org.libreblock.data.registries.item

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.world.difficulty.Difficulties
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** item/client-behavior statements 29.4 and 47.7 with entity/types (Creation and peaceful): the type's allowed-in-peaceful flag decides. */
@Test(groups = ["creative"])
class SpawnEggPeacefulTest {
    private val registries by lazy { CreativeTestUtil.vanilla }

    private fun type(name: String) = registries.entityType[minecraft(name)]!!

    private fun warning(name: String, difficulty: Difficulties): Boolean {
        val stack = ItemStack(registries.item[minecraft("pig_spawn_egg")]!!, components = ItemComponents(mapOf(minecraft("entity_data") to mapOf("id" to "minecraft:$name"))))
        return ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(registries = registries, difficulty = difficulty)).any { it.message == "item.spawn_egg.peaceful" }
    }

    fun `can spawn`() {
        assertFalse(PerItemPredictions.canSpawn(type("zombie"), peaceful = true))
        assertTrue(PerItemPredictions.canSpawn(type("zombie"), peaceful = false))
        for (name in listOf("piglin", "ender_dragon", "shulker", "cow")) assertTrue(PerItemPredictions.canSpawn(type(name), peaceful = true), name)
        assertFalse(PerItemPredictions.canSpawn(null, peaceful = false))
    }

    fun `peaceful tooltip`() {
        assertTrue(warning("zombie", Difficulties.PEACEFUL))
        assertFalse(warning("zombie", Difficulties.EASY))
        assertEquals(listOf("shulker", "ender_dragon", "piglin").map { warning(it, Difficulties.PEACEFUL) }, listOf(false, false, false))
    }
}
