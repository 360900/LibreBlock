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

package org.libreblock.data.container.creative

import org.libreblock.data.container.creative.CreativeTestUtil.registries
import org.libreblock.protocol.packets.s2c.play.entity.player.PlayerAbilitiesS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** ui/creative-inventory: opening and closing (rules 1 and 2) and the tab list (rules 3 and 4). */
@Test(groups = ["creative"])
class CreativeTabsTest {

    private fun abilities(flags: Int): PlayerAbilitiesS2CP {
        val session = CreativeTestUtil.session()
        val bytes = byteArrayOf(flags.toByte(), 0x3D, 0x4C, 0xCC.toByte(), 0xCD.toByte(), 0x3D, 0xCC.toByte(), 0xCC.toByte(), 0xCD.toByte())
        return PlayerAbilitiesS2CP(PlayInByteBuffer(bytes, session)).also { it.handle(session); assertEquals(session.player.abilities.infiniteMaterials, it.creative) }
    }

    fun `infinite materials is abilities flag 0x08`() {
        assertTrue(abilities(0x08).creative)
        assertFalse(abilities(0x07).creative)
    }

    fun `selected tab survives and falls back to building blocks when not shown`() {
        val contents = CreativeContents(CreativeTestUtil.parameters())
        CreativeInventory.selected = CreativeTabs.COMBAT
        assertEquals(CreativeInventory.init(contents), CreativeTabs.COMBAT)
        CreativeInventory.selected = CreativeTabs.OP_BLOCKS
        assertEquals(CreativeInventory.init(contents), CreativeTabs.BUILDING_BLOCKS)
        CreativeInventory.selected = CreativeTabs.DEFAULT
    }

    fun `tabs in registry order with titles and types`() {
        assertEquals(CreativeTabs.entries.map { it.identifier.path }, listOf(
            "building_blocks", "colored_blocks", "natural_blocks", "functional_blocks", "redstone_blocks", "hotbar", "search",
            "tools_and_utilities", "combat", "food_and_drinks", "ingredients", "spawn_eggs", "op_blocks", "inventory",
        ))
        assertEquals(CreativeTabs.entries.map { it.translationKey }, listOf(
            "itemGroup.buildingBlocks", "itemGroup.coloredBlocks", "itemGroup.natural", "itemGroup.functional", "itemGroup.redstone", "itemGroup.hotbar", "itemGroup.search",
            "itemGroup.tools", "itemGroup.combat", "itemGroup.foodAndDrink", "itemGroup.ingredients", "itemGroup.spawnEggs", "itemGroup.op", "itemGroup.inventory",
        ))
        assertEquals(CreativeTabs.HOTBAR.type, CreativeTabs.Types.HOTBAR)
        assertEquals(CreativeTabs.SEARCH.type, CreativeTabs.Types.SEARCH)
        assertEquals(CreativeTabs.INVENTORY.type, CreativeTabs.Types.INVENTORY)
        assertEquals(CreativeTabs.entries.count { it.type == CreativeTabs.Types.CATEGORY }, 11)
    }

    fun `only category tabs with contents are shown and only the inventory tab hides its title`() {
        val contents = CreativeContents(CreativeTestUtil.parameters(registries = registries()))
        assertEquals(contents.shown, CreativeTabs.entries - CreativeTabs.OP_BLOCKS)
        assertEquals(CreativeTabs.entries.filter { !it.showTitle }, listOf(CreativeTabs.INVENTORY))
        assertEquals(CreativeTabs.entries.filter { !it.canScroll }, listOf(CreativeTabs.INVENTORY))
        assertEquals(CreativeTabs.TITLE, "container.creative_inventory")
    }
}
