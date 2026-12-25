/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.data.container

import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.BrewingStandMenu
import org.libreblock.data.container.types.GrindstoneMenu
import org.libreblock.data.container.types.LoomMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["container"])
class WorkstationRulesTest {
    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY): ItemStack {
        val item = registries.item[minecraft(name)]!!
        return ItemStack(item, count = count, components = components)
    }

    private fun PlaySession.setItemTags(vararg tags: Pair<ResourceLocation, Set<Item>>) {
        this.tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(tags.associate { (name, items) -> name to Tag<RegistryItem>(items) })))
    }

    fun `grindstone damageable test follows the anvil terms`() {
        val s = createSession()
        val menu = GrindstoneMenu(s, ContainerTestUtil.menuType("grindstone"), null, 1)
        val valid = s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.MAX_DAMAGE to 10, ItemRules.DAMAGE to 0)))
        assertTrue(ItemRules.damageable(s, valid))
        assertTrue(menu.slots[0].mayPlace(valid))

        val maxOnly = s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.MAX_DAMAGE to 10)))
        assertFalse(ItemRules.damageable(s, maxOnly))
        assertFalse(menu.slots[0].mayPlace(maxOnly))

        val damageOnly = s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.DAMAGE to 0)))
        assertFalse(ItemRules.damageable(s, damageOnly))
        assertFalse(menu.slots[0].mayPlace(damageOnly))

        val unbreakable = s.item("diamond_sword", 1, ItemComponents(added = mapOf(ItemRules.MAX_DAMAGE to 10, ItemRules.DAMAGE to 0, ItemRules.UNBREAKABLE to Unit)))
        assertFalse(ItemRules.damageable(s, unbreakable))
        assertFalse(menu.slots[0].mayPlace(unbreakable))

        val enchanted = s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.ENCHANTMENTS to mapOf(0 to 1))))
        assertFalse(ItemRules.damageable(s, enchanted))
        assertTrue(menu.slots[0].mayPlace(enchanted))

        val sword = s.item("diamond_sword")
        assertTrue(ItemRules.damageable(s, sword))
        assertTrue(menu.slots[0].mayPlace(sword))
        val removedDamage = ItemStack(sword.item, components = ItemComponents(removed = setOf(ItemRules.DAMAGE)))
        assertFalse(ItemRules.damageable(s, removedDamage))
        val removedMax = ItemStack(sword.item, components = ItemComponents(removed = setOf(ItemRules.MAX_DAMAGE)))
        assertFalse(ItemRules.damageable(s, removedMax))
        val unbreakableSword = ItemStack(sword.item, components = ItemComponents(added = mapOf(ItemRules.UNBREAKABLE to Unit)))
        assertFalse(ItemRules.damageable(s, unbreakableSword))
    }

    fun `brewing bottles accept the brewing potion inputs item tag`() {
        val s = createSession()
        val potion = s.item("potion")
        val glass = s.item("glass_bottle")
        val stone = s.item("stone")
        s.setItemTags(ItemRules.BREWING_POTION_INPUTS to setOf(potion.item, glass.item))
        val menu = BrewingStandMenu(s, ContainerTestUtil.menuType("brewing_stand"), null, 1)
        assertTrue(menu.slots[0].mayPlace(potion))
        assertTrue(menu.slots[0].mayPlace(glass))
        assertFalse(menu.slots[0].mayPlace(stone))

        // quick move of an accepted potion input goes to 0 to 2
        menu.setItem(5, potion)
        assertTrue(menu.quickMove(5) != null)
        assertNull(menu[5])
        assertEquals(menu[0]?.item, potion.item)

        s.setItemTags(ItemRules.BREWING_POTION_INPUTS to setOf(stone.item))
        assertTrue(menu.slots[0].mayPlace(stone))
        assertFalse(menu.slots[0].mayPlace(potion))
    }

    /** A brewing stand of an older server, which has no brewing_potion_inputs tag, with [items] from slot 32 on. */
    private fun oldBrewing(protocol: Int, vararg items: Pair<String, Int>): BrewingStandMenu {
        val s = createSession()
        s.setItemTags(minecraft("other") to setOf(s.item("stone").item))
        (s.connection as TestNetwork).serverProtocol = protocol
        s.player.items.recipes.propertySets = mapOf(BrewingStandMenu.REAGENT to setOf("blaze_powder", "nether_wart").map { s.registries.item.getId(s.item(it).item) }.toSet())
        val menu = BrewingStandMenu(s, ContainerTestUtil.menuType("brewing_stand"), null, 1)
        for ((index, item) in items.withIndex()) menu.setItem(32 + index, s.item(item.first, item.second, if (item.first == "blaze_powder") ItemComponents(added = mapOf(ItemRules.BREWING_FUEL to mapOf("uses" to 20))) else ItemComponents.EMPTY))
        for (index in items.indices) menu.quickMove(32 + index)
        return menu
    }

    private fun BrewingStandMenu.name(slot: Int) = this[slot]?.let { "${it.item.identifier.path} ${it.count}" }

    fun `brewing bottles of an older server without the tag`() {
        for (protocol in listOf(404, 754, 763)) {
            val menu = oldBrewing(protocol)
            for (item in listOf("potion", "splash_potion", "lingering_potion", "glass_bottle")) assertTrue(menu.slots[0].mayPlace(menu.session.item(item)), item)
            for (item in listOf("stone", "experience_bottle", "tipped_arrow")) assertFalse(menu.slots[0].mayPlace(menu.session.item(item)), item)
        }
        val current = oldBrewing(ProtocolDefinition.PROTOCOL_VERSION)
        assertFalse(current.slots[0].mayPlace(current.session.item("potion")))
    }

    /** Measured on 1.13.2, 1.14.4 (498), 1.15.2 (578) and 1.16.5 (754). */
    fun `brewing stand quick move on servers that do not correct it`() {
        for (protocol in listOf(404, 498, 578, 754)) {
            val menu = oldBrewing(protocol, "potion" to 1, "potion" to 1, "glass_bottle" to 2, "blaze_powder" to 4, "nether_wart" to 2, "stone" to 2)
            assertEquals(menu.name(0), "potion 1")
            assertEquals(menu.name(1), "potion 1")
            assertNull(menu[2])
            assertEquals(menu.name(5), "glass_bottle 2")
            assertEquals(menu.name(6), "stone 2")
            if (protocol < 550) {
                assertEquals(menu.name(3), "blaze_powder 4")
                assertNull(menu[4])
                assertEquals(menu.name(36), "nether_wart 2")
            } else {
                assertEquals(menu.name(3), "nether_wart 2")
                assertEquals(menu.name(4), "blaze_powder 4")
            }
        }
    }

    /** Measured on 1.8.9, 1.12.2 and 1.16.5 (they throw the stack without a packet for the cursor) and on 1.17, 1.17.1, 1.19.4 and 1.20.4 (they empty it). */
    fun `closing with a carried stack empties the cursor for servers that do not`() {
        for ((protocol, kept) in listOf(47 to false, 340 to false, 754 to false, 755 to true, 756 to true, 765 to true, ProtocolDefinition.PROTOCOL_VERSION to true)) {
            val session = createSession()
            val connection = session.connection as TestNetwork
            connection.serverProtocol = protocol
            val inventory = session.player.items.inventory
            session.player.items.opened = inventory
            inventory.floating = session.item("stone", 5)
            inventory.close()
            assertTrue(connection.take() is CloseContainerC2SP, "$protocol")
            assertEquals(inventory.floating != null, kept, "$protocol")
        }
    }

    fun `the off hand key over a slot does nothing on servers before 1_16`() {
        for ((protocol, swaps) in listOf(47 to false, 498 to false, 578 to false, 754 to true, ProtocolDefinition.PROTOCOL_VERSION to true)) {
            val menu = oldBrewing(protocol)
            menu.setItem(32, menu.session.item("stone", 5))
            ContainerClicks.click(menu, 32, Container.OFFHAND_BUTTON, Container.SWAP)
            assertEquals(menu[32] == null, swaps, "$protocol")
            assertEquals((menu.session.connection as TestNetwork).take() is ContainerClickC2SP, swaps, "$protocol")
        }
    }

    fun `loom quick move uses the dye and pattern slot filters`() {
        val s = createSession()
        val taggedDye = s.item("red_dye")
        val pattern = s.item("flower_banner_pattern")
        s.setItemTags(
            LoomMenu.LOOM_DYES to setOf(taggedDye.item),
            LoomMenu.LOOM_PATTERNS to setOf(pattern.item),
        )
        val menu = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4)

        // Has a dye component but is not in loom_dyes: not moved to the dye slot, falls through to inventory/hotbar split.
        val untaggedDye = s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.DYE to 14)))
        menu.setItem(4, untaggedDye)
        assertTrue(menu.quickMove(4) != null)
        assertNull(menu[4])
        assertEquals(menu[31]?.item, untaggedDye.item)

        // Both tag and dye component: moved to the dye slot.
        val taggedWithComponent = s.item("red_dye", 1, ItemComponents(added = mapOf(ItemRules.DYE to 14)))
        menu.setItem(20, taggedWithComponent)
        assertTrue(menu.quickMove(20) != null)
        assertNull(menu[20])
        assertEquals(menu[1]?.item, taggedWithComponent.item)

        // Pattern component without the loom_patterns tag: not moved to the pattern slot.
        val untaggedPattern = s.item("paper", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0)))))
        menu.setItem(5, untaggedPattern)
        assertTrue(menu.quickMove(5) != null)
        assertNull(menu[5])
        assertEquals(menu[32]?.item, untaggedPattern.item)

        // Both tag and provides_banner_patterns: moved to the pattern slot.
        val taggedPattern = s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0)))))
        menu.setItem(21, taggedPattern)
        assertTrue(menu.quickMove(21) != null)
        assertNull(menu[21])
        assertEquals(menu[2]?.item, taggedPattern.item)
    }
}
