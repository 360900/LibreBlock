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
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container.types

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.local.ExperienceCondition
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.gui.screen.container.AnvilField
import org.libreblock.gui.rendering.gui.gui.screen.container.AnvilScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerInput
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.gui.rendering.gui.gui.screen.container.Draw
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.block.AnvilItemNameC2SP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemsS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerPropertiesS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.tags.TagManager
import org.libreblock.test.testEntryGamemode
import org.libreblock.test.testInfiniteMaterials
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The test vectors of spec inventory/anvil. */
@Test(groups = ["container"])
class AnvilMenuTest {
    private val enchantment = minecraft("enchantment")
    private val item = minecraft("item")
    private val names = listOf("sharpness", "smite", "unbreaking", "silk_touch", "fortune", "e", "high_level")

    private fun entry(supported: String, max: Int, cost: Int, exclusive: String? = null) = listOfNotNull("supported_items" to supported, "max_level" to max, "anvil_cost" to cost, exclusive?.let { "exclusive_set" to it }).toMap()

    /** A session with the vanilla values the vectors use, an anvil in window 2 and a player at level 100 in survival. */
    private fun anvil(): AnvilMenu {
        val s = createSession()
        fun ids(vararg items: String) = items.map { s.registries.item.getId(s.registries.item[minecraft(it)]!!) }.toIntArray()
        s.tags = SyncedRegistryCollector().apply {
            addEntries(enchantment, listOf(
                minecraft("sharpness") to entry("#minecraft:swords", 5, 1, "#minecraft:exclusive_set/damage"),
                minecraft("smite") to entry("#minecraft:swords", 5, 2, "#minecraft:exclusive_set/damage"),
                minecraft("unbreaking") to entry("#minecraft:swords", 3, 2),
                minecraft("silk_touch") to entry("#minecraft:pickaxes", 1, 8, "#minecraft:exclusive_set/mining"),
                minecraft("fortune") to entry("#minecraft:pickaxes", 3, 4, "#minecraft:exclusive_set/mining"),
                minecraft("e") to entry("#minecraft:pickaxes", 5, 1073741824),
                minecraft("high_level") to entry("#minecraft:pickaxes", 256, 2),
            ))
            addTags(mapOf(
                enchantment to mapOf(minecraft("exclusive_set/damage") to intArrayOf(0, 1), minecraft("exclusive_set/mining") to intArrayOf(3, 4)),
                item to mapOf(minecraft("swords") to ids("diamond_sword"), minecraft("pickaxes") to ids("iron_pickaxe"), minecraft("diamond_tool_materials") to ids("diamond"), minecraft("iron_tool_materials") to ids("iron_ingot")),
            ))
        }.finish(s.registries, TagManager(), KnownPackRepository.EMPTY, setOf(item), strict = false)
        s.player.experienceCondition = ExperienceCondition(level = 100)
        val menu = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 2)
        s.player.items.containers[2] = menu
        s.player.items.opened = menu
        return menu
    }

    private val AnvilMenu.s get() = session

    private fun AnvilMenu.stack(name: String, count: Int = 1, vararg components: Pair<String, Any?>) =
        ItemStackUtil.of(session.registries.item[minecraft(name)]!!, count, session, ItemComponents(added = components.associate { (type, value) -> minecraft(type) to value }))!!

    private fun ench(vararg entries: Pair<String, Int>) = entries.associateTo(LinkedHashMap()) { (name, level) -> names.indexOf(name) to level }

    private fun AnvilMenu.book(vararg entries: Pair<String, Int>, repairCost: Int = 0) = stack("enchanted_book", 1, "stored_enchantments" to ench(*entries), "repair_cost" to repairCost)

    private fun AnvilMenu.sword(vararg components: Pair<String, Any?>) = stack("diamond_sword", 1, *components)

    private fun AnvilMenu.put(input: ItemStack?, addition: ItemStack? = null, name: String? = "") {
        setItem(0, input)
        setItem(1, addition)
        if (name != null) rename(name)
        drain()
    }

    private fun AnvilMenu.drain() = generateSequence { (session.connection as TestNetwork).take() }.toList()

    private fun AnvilMenu.creative() {
        session.player.testInfiniteMaterials()
    }

    private fun AnvilMenu.take() {
        ContainerClicks.click(this, 2, 0, Container.PICKUP)
        drain()
    }

    private val AnvilMenu.result get() = this[2]

    private fun ItemStack.int(type: String) = components.added[minecraft(type)] as Int? ?: 0
    private fun ItemStack.enchantments(type: String = "enchantments") = components.added[minecraft(type)] ?: emptyMap<Int, Int>()
    private val ItemStack.customName get() = components.added[minecraft("custom_name")]
    private fun AnvilMenu.assertNone() {
        assertNull(result)
        assertEquals(cost, 0)
    }

    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)
    private fun AnvilMenu.serverSlot(slot: Int, stack: ItemStack?) = ContainerItemS2CP(session.buffer { writeVarInt(this@serverSlot.id); writeVarInt(0); writeShort(slot); writeItemStack(stack) }).handle(session)
    private fun AnvilMenu.serverContent(items: List<ItemStack?>) = ContainerItemsS2CP(session.buffer { writeVarInt(this@serverContent.id); writeVarInt(0); writeVarInt(this@serverContent.size); for (index in 0 until this@serverContent.size) writeItemStack(items.getOrNull(index)); writeItemStack(null) }).handle(session)
    private fun AnvilMenu.serverCost(value: Int) = ContainerPropertiesS2CP(session.buffer { writeVarInt(this@serverCost.id); writeShort(0); writeShort(value) }).handle(session)

    /** The two-slot smithing table of 1.16 to 1.19.4, opened as an anvil that keeps its title. */
    private fun old(protocol: Int, title: String): AnvilMenu {
        val menu = anvil()
        (menu.session.connection as TestNetwork).serverProtocol = protocol
        return AnvilMenu(menu.session, ContainerTestUtil.menuType("anvil"), ChatComponent.of(mapOf("translate" to title), menu.session.languageView), 3).also {
            menu.session.player.items.containers[3] = it
            menu.session.player.items.opened = it
        }
    }

    fun `smithing table of an old server takes no name and leaves the result to the server`() {
        val menu = old(754, "container.upgrade")
        assertTrue(menu.smithing)
        menu.drain()
        menu.setItem(0, menu.sword())
        menu.setItem(1, menu.stack("netherite_ingot", 2))
        val field = AnvilField(menu)
        field.poll(false)
        assertFalse(field.editable)
        assertFalse(field.focused)
        assertEquals(field.press(80.0, 30.0, 0, false), AnvilField.Press.NONE)
        assertFalse(menu.rename("Foo"))
        assertEquals(menu.drain(), emptyList<Any>())

        val result = menu.stack("netherite_sword")
        menu.serverSlot(2, result)
        menu.setItem(1, menu.stack("netherite_ingot", 2))
        assertEquals(menu.result, result)
        val level = menu.s.player.experienceCondition.level
        menu.take()
        assertEquals(menu.floating, result)
        assertNull(menu[0])
        assertEquals(menu[1]!!.count, 1)
        assertEquals(menu.s.player.experienceCondition.level, level)
    }

    fun `anvils of old and current servers keep their name`() {
        for ((protocol, title) in listOf(754 to "container.repair", 47 to "container.upgrade", 763 to "container.upgrade", ProtocolDefinition.PROTOCOL_VERSION to "container.upgrade")) {
            val menu = old(protocol, title)
            assertFalse(menu.smithing, "$protocol $title")
            menu.setItem(0, menu.sword())
            assertTrue(menu.rename("Foo"), "$protocol $title")
        }
    }

    fun `material repair takes units of a quarter of max damage`() {
        val menu = anvil()
        menu.put(menu.sword("damage" to 1000), menu.stack("diamond", 3))
        assertEquals(menu.result!!.int("damage"), 0)
        assertEquals(menu.result!!.int("repair_cost"), 1)
        assertEquals(menu.cost, 3)
        assertEquals(menu.units, 3)
    }

    fun `taking a material repair keeps the unused units and removes the cost`() {
        val menu = anvil()
        menu.put(menu.sword("damage" to 1000), menu.stack("diamond", 5))
        menu.take()
        assertEquals(menu.floating!!.int("damage"), 0)
        assertEquals(menu.floating!!.int("repair_cost"), 1)
        assertEquals(menu[1]!!.count, 2)
        assertNull(menu[0])
        assertEquals(menu.s.player.experienceCondition.level, 97)
        menu.assertNone()
    }

    fun `two diamonds repair 780 and empty the addition`() {
        val menu = anvil()
        menu.put(menu.sword("damage" to 1000), menu.stack("diamond", 2))
        assertEquals(menu.result!!.int("damage"), 220)
        assertEquals(menu.cost, 2)
        menu.take()
        assertNull(menu[1])
    }

    fun `material repair without damage or with max damage below 4 gives nothing`() {
        val menu = anvil()
        menu.put(menu.sword(), menu.stack("diamond"))
        menu.assertNone()
        menu.put(menu.sword("max_damage" to 3, "damage" to 2), menu.stack("diamond"))
        menu.assertNone()
    }

    fun `same item combine repairs with the 12 percent bonus`() {
        val menu = anvil()
        menu.put(menu.stack("iron_pickaxe", 1, "damage" to 200), menu.stack("iron_pickaxe", 1, "damage" to 150))
        assertEquals(menu.result!!.int("damage"), 70)
        assertEquals(menu.result!!.int("repair_cost"), 1)
        assertEquals(menu.cost, 2)
        menu.take()
        assertNull(menu[1])
        menu.put(menu.stack("iron_pickaxe"), menu.stack("iron_pickaxe", 1, "damage" to 150))
        menu.assertNone()
    }

    fun `book merges charge the resulting level`() {
        val menu = anvil()
        menu.put(menu.sword("enchantments" to ench("sharpness" to 4)), menu.book("sharpness" to 4))
        assertEquals(menu.result!!.enchantments(), ench("sharpness" to 5))
        assertEquals(menu.result!!.int("repair_cost"), 1)
        assertEquals(menu.cost, 5)
        menu.put(menu.sword("enchantments" to ench("sharpness" to 5)), menu.book("sharpness" to 5))
        assertEquals(menu.cost, 5)
        assertEquals(menu.result!!.enchantments(), ench("sharpness" to 5))
        assertEquals(menu.result!!.int("repair_cost"), 1)
        menu.put(menu.sword("enchantments" to ench("sharpness" to 3)), menu.book("sharpness" to 2))
        assertEquals(menu.cost, 3)
        menu.put(menu.sword(), menu.book("smite" to 3))
        assertEquals(menu.cost, 3)
        menu.put(menu.sword(), menu.sword("enchantments" to ench("smite" to 3)))
        assertEquals(menu.cost, 6)
    }

    fun `book merges cap the written level without reducing the fee`() {
        val menu = anvil()
        menu.creative()
        menu.put(menu.stack("iron_pickaxe", 1, "enchantments" to ench("high_level" to 255)), menu.book("high_level" to 255))
        assertEquals(menu.result!!.enchantments(), ench("high_level" to 255))
        assertEquals(menu.cost, 256)
    }

    fun `exclusive enchantments add a penalty and block the merge`() {
        val menu = anvil()
        menu.put(menu.sword("enchantments" to ench("sharpness" to 5)), menu.book("smite" to 5))
        menu.assertNone()
        menu.put(menu.sword("enchantments" to ench("sharpness" to 5)), menu.book("smite" to 5, "unbreaking" to 3))
        assertEquals(menu.cost, 4)
        assertEquals(menu.result!!.enchantments(), ench("sharpness" to 5, "unbreaking" to 3))
        assertEquals(menu.result!!.int("repair_cost"), 1)
    }

    fun `repair costs add to the cost and double`() {
        val menu = anvil()
        menu.put(menu.sword("repair_cost" to 3), menu.book("unbreaking" to 1, repairCost = 1))
        assertEquals(menu.cost, 5)
        assertEquals(menu.result!!.int("repair_cost"), 7)
    }

    fun `books merge into books and exclusive books do not`() {
        val menu = anvil()
        menu.put(menu.book("sharpness" to 1), menu.book("sharpness" to 1))
        assertEquals(menu.cost, 2)
        assertEquals(menu.result!!.enchantments("stored_enchantments"), ench("sharpness" to 2))
        assertEquals(menu.result!!.int("repair_cost"), 1)
        menu.put(menu.book("silk_touch" to 1), menu.book("fortune" to 3))
        menu.assertNone()
    }

    fun `infinite materials accept any enchantment without the too expensive limit`() {
        val menu = anvil()
        menu.put(menu.stack("stick"), menu.book("sharpness" to 1))
        menu.assertNone()
        menu.creative()
        menu.put(menu.stack("stick"), menu.book("sharpness" to 1))
        assertEquals(menu.result!!.enchantments(), ench("sharpness" to 1))
        assertEquals(menu.result!!.int("repair_cost"), 1)
        assertEquals(menu.cost, 1)
        menu.take()
        assertEquals(menu.s.player.experienceCondition.level, 100)
        menu.put(menu.stack("stick", 5), menu.book("sharpness" to 1))
        assertEquals(menu.cost, 40)
        assertEquals(menu.result!!.count, 5)
        assertEquals(menu.result!!.enchantments(), ench("sharpness" to 1))
    }

    fun `pure rename of a stack`() {
        val menu = anvil()
        menu.put(menu.stack("stone", 64), name = "Rock")
        assertEquals(menu.result!!.count, 64)
        assertEquals(menu.result!!.customName, "Rock")
        assertEquals(menu.result!!.int("repair_cost"), 0)
        assertEquals(menu.cost, 1)
        assertTrue(menu.renameOnly)
        menu.take()
        assertNull(menu[0])
        assertEquals(menu.floating!!.customName, "Rock")
        val other = anvil()
        other.put(other.stack("stone", 1, "custom_name" to "Dirt"), name = other.hoverText(other.stack("stone")))
        other.setItem(0, other.stack("stone", 64))
        other.assertNone()
    }

    fun `a pure rename with an addition adds its repair cost and leaves it`() {
        val menu = anvil()
        menu.put(menu.stack("stone"), menu.book(repairCost = 2), "Rock")
        assertEquals(menu.cost, 3)
        assertTrue(menu.renameOnly)
        assertEquals(menu.result!!.int("repair_cost"), 2)
        menu.take()
        assertEquals(menu[1]!!.int("repair_cost"), 2)
        assertEquals(menu.s.player.experienceCondition.level, 97)
    }

    fun `a click that fills the addition evaluates`() {
        val menu = anvil()
        menu.put(menu.sword("damage" to 1000))
        menu.floating = menu.stack("diamond", 3)
        ContainerClicks.click(menu, 1, 0, Container.PICKUP)
        assertEquals(menu.result!!.int("damage"), 0)
        assertEquals(menu.cost, 3)
    }

    fun `blank names remove the custom name and U+0085 is not blank`() {
        for (name in listOf("", "   ")) {
            val menu = anvil()
            menu.put(menu.sword("custom_name" to "Blade"), name = name)
            assertNull(menu.result!!.customName)
            assertEquals(menu.result!!.int("repair_cost"), 0)
            assertEquals(menu.cost, 1)
        }
        val menu = anvil()
        menu.put(menu.sword("custom_name" to "Blade"), name = "\u0085")
        assertEquals(menu.result!!.customName, "\u0085")
        assertEquals(menu.cost, 1)
    }

    fun `written book titles count as hover names only when not blank`() {
        fun book(menu: AnvilMenu, title: String) = menu.stack("written_book", 1, "written_book_content" to mapOf("title" to mapOf("raw" to title), "author" to "a", "generation" to 0, "pages" to emptyList<Any>(), "resolved" to false))
        val menu = anvil()
        menu.put(book(menu, "\u0085"), name = "\u0085")
        menu.assertNone()
        menu.put(book(menu, "\u000B"), name = "\u0085")
        assertEquals(menu.result!!.customName, "\u0085")
        assertEquals(menu.cost, 1)
    }

    fun `blank names use unicode categories and separators`() {
        for (name in listOf("\u00A0", "\u3000", "\u2028", "\u2029", "\u0009", "\u001C", "\u00A0\u3000", "")) {
            val menu = anvil()
            menu.put(menu.sword("custom_name" to "Blade"), name = name)
            assertNull(menu.result!!.customName, "name=${name.codePoints().toArray().toList()}")
            assertEquals(menu.result!!.int("repair_cost"), 0)
            assertEquals(menu.cost, 1)
        }
        val menu = anvil()
        menu.put(menu.sword("custom_name" to "Blade"), name = "\u0085")
        assertEquals(menu.result!!.customName, "\u0085")
        assertEquals(menu.cost, 1)
        fun book(menu: AnvilMenu, title: String) = menu.stack("written_book", 1, "written_book_content" to mapOf("title" to mapOf("raw" to title), "author" to "a", "generation" to 0, "pages" to emptyList<Any>(), "resolved" to false))
        for (title in listOf("\u00A0", "\u3000", "\u2028")) {
            val test = anvil()
            test.put(book(test, title), name = "\u0085")
            assertEquals(test.result!!.customName, "\u0085")
            assertEquals(test.cost, 1)
        }
    }

    fun `no rename with the name unset`() {
        val menu = anvil()
        menu.put(menu.sword(), name = null)
        menu.assertNone()
    }

    fun `pure rename cost is capped at 39`() {
        val menu = anvil()
        menu.put(menu.sword("repair_cost" to 63), name = "X")
        assertEquals(menu.cost, 39)
        assertEquals(menu.result!!.customName, "X")
        assertEquals(menu.result!!.int("repair_cost"), 63)
        menu.s.player.experienceCondition = ExperienceCondition(level = 38)
        assertFalse(menu.takeable)
        menu.s.player.experienceCondition = ExperienceCondition(level = 39)
        assertTrue(menu.takeable)
    }

    fun `too expensive without infinite materials`() {
        val menu = anvil()
        menu.put(menu.sword("repair_cost" to 39, "damage" to 1000), menu.stack("diamond"), "X")
        assertNull(menu.result)
        assertEquals(menu.cost, 41)
        val plan = AnvilScreen.costPlan(menu, 0, 0, 176) { 60 }
        assertEquals((plan[1] as Draw.Text).text.message, menu.session.language.tr("container.repair.expensive").message)
        val creative = anvil()
        creative.creative()
        creative.put(creative.sword("repair_cost" to 39, "damage" to 1000), creative.stack("diamond"), "X")
        assertEquals(creative.result!!.int("damage"), 610)
        assertEquals(creative.result!!.customName, "X")
        assertEquals(creative.result!!.int("repair_cost"), 79)
        assertEquals(creative.cost, 41)
    }

    fun `infinite materials follow the ability flag, not the tab list game mode`() {
        val menu = anvil()
        menu.session.player.testEntryGamemode(Gamemodes.CREATIVE)
        menu.put(menu.sword("repair_cost" to 39, "damage" to 1000), menu.stack("diamond"), "X")
        assertNull(menu.result)
        menu.session.player.testEntryGamemode(Gamemodes.SURVIVAL)
        menu.creative()
        menu.put(menu.sword("repair_cost" to 39, "damage" to 1000), menu.stack("diamond"), "X")
        assertEquals(menu.result!!.int("damage"), 610)
        assertTrue(menu.takeable)
    }

    fun `cost and repair cost stop at the integer maximum`() {
        val menu = anvil()
        menu.creative()
        menu.put(menu.sword(), menu.book("unbreaking" to 1, repairCost = Int.MAX_VALUE))
        assertEquals(menu.cost, Int.MAX_VALUE)
        assertEquals(menu.result!!.int("repair_cost"), Int.MAX_VALUE)
    }

    fun `negative repair costs from the wire lower the penalty and have no lower bound in the result`() {
        val menu = anvil()
        menu.put(menu.sword("repair_cost" to -10), name = "X")
        assertEquals(menu.cost, 0)
        assertEquals(menu.result!!.customName, "X")
        assertEquals(menu.result!!.int("repair_cost"), 0)
        assertFalse(menu.takeable)
        menu.put(menu.sword("repair_cost" to -5), menu.book("unbreaking" to 1, repairCost = -7))
        assertEquals(menu.cost, 0)
        assertEquals(menu.result!!.int("repair_cost"), -9)
        assertEquals(menu.result!!.enchantments(), ench("unbreaking" to 1))
        menu.put(menu.sword("repair_cost" to Int.MIN_VALUE), menu.book("unbreaking" to 1, repairCost = Int.MIN_VALUE))
        assertEquals(menu.cost, 0)
        assertEquals(menu.result!!.int("repair_cost"), 1)
    }

    /**
     * protocol/item-components, Hashed slot: a changed or carried stack that fails to hash (repair_cost is an int of at least 0 in its data form) sends no click packet;
     * the click is undone locally, back to the exact stacks from before it.
     */
    fun `a click on a stack with a negative repair cost is undone and not sent`() {
        val menu = anvil()
        val sword = menu.sword("repair_cost" to -5)
        menu.put(sword, menu.book("unbreaking" to 1, repairCost = -7))
        val result = menu.result
        assertEquals(result!!.int("repair_cost"), -9)
        assertTrue(ContainerClicks.hashError(menu, menu.result)!!.contains("minecraft:repair_cost"))
        assertNull(ContainerClicks.hashError(menu, menu.sword("repair_cost" to 3)))

        ContainerClicks.click(menu, 0, 0, Container.PICKUP)
        menu.session.assertNoPacket()
        assertNull(menu.floating)
        assertSame(menu[0], sword)
        assertSame(menu.result, result)

        val input = ContainerInput(menu)
        input.press(0, menu.slots[0], false, ContainerInput.Modifiers(), 0L)
        input.release(0, menu.slots[0], false, ContainerInput.Modifiers())
        menu.session.assertNoPacket()
        assertNull(menu.floating)
        assertSame(menu[0], sword)
        assertSame(menu.result, result)
        assertEquals(menu.cost, 0)
    }

    fun `a custom name longer than 50 keeps the stored name`() {
        val menu = anvil()
        val field = AnvilField(menu)
        menu.setItem(0, menu.stack("stone"))
        field.set("Foo")
        menu.setItem(0, null)
        menu.drain()
        assertEquals(menu.name, "Foo")
        menu.setItem(0, menu.stack("stone", 1, "custom_name" to "x".repeat(60)))
        menu.session.assertNoPacket()
        assertEquals(menu.name, "Foo")
        assertEquals(menu.result!!.customName, "Foo")
        assertEquals(menu.cost, 1)
    }

    fun `a rename of 51 units is rejected without evaluation`() {
        val menu = anvil()
        menu.put(menu.stack("stone"), name = "Foo")
        menu.setData(0, 77)
        assertFalse(menu.rename("y".repeat(51)))
        menu.session.assertNoPacket()
        assertEquals(menu.cost, 77)
        assertEquals(menu.name, "Foo")
    }

    fun `the packet carries the name before filtering`() {
        val menu = anvil()
        AnvilField(menu)
        menu.setItem(0, menu.stack("stone", 1, "custom_name" to "a§b"))
        menu.session.assertPacket(AnvilItemNameC2SP("a§b"))
        assertEquals(menu.name, "ab")
        assertEquals(menu.result!!.customName, "ab")
        assertEquals(menu.cost, 1)
    }

    fun `the server cost arrives as a signed short`() {
        val menu = anvil()
        menu.creative()
        menu.put(menu.sword("repair_cost" to 39999), menu.book("unbreaking" to 1))
        assertEquals(menu.cost, 40000)
        menu.serverCost(40000)
        assertEquals(menu.cost, -25536)
        assertEquals(AnvilScreen.costPlan(menu, 0, 0, 176) { 60 }, emptyList<Draw>())
        assertFalse(menu.takeable)
    }

    fun `local values stay until the server overrides them`() {
        val menu = anvil()
        menu.put(menu.stack("stone", 5), name = "X")
        assertEquals(menu.cost, 1)
        menu.serverSlot(0, menu.stack("stone", 5))
        assertEquals(menu.cost, 1)
        menu.serverSlot(2, null)
        assertNull(menu.result)
        assertEquals(menu.cost, 1)
        menu.serverCost(9)
        assertEquals(menu.cost, 9)
        menu.serverSlot(1, null)
        assertEquals(menu.cost, 1)
        assertEquals(menu.result!!.customName, "X")
    }

    fun `a full resend evaluates and then takes the server values`() {
        val menu = anvil()
        menu.put(menu.stack("stone"), name = "X")
        assertEquals(menu.cost, 1)
        val stone = menu[0]
        menu.serverContent(listOf(stone))
        assertNull(menu.result)
        assertEquals(menu.cost, 1)
        menu.serverCost(0)
        assertEquals(menu.cost, 0)
    }

    fun `a full resend before the screen exists keeps the server values`() {
        val menu = anvil()
        val server = menu.stack("stone", 2)
        menu.serverContent(listOf(menu.stack("stone"), null, server))
        menu.serverCost(1)
        menu.session.assertPacket(AnvilItemNameC2SP(""))
        assertEquals(menu.name, "")
        AnvilField(menu).poll(keyboard = false)
        menu.session.assertNoPacket()
        assertEquals(menu.result, server)
        assertEquals(menu.cost, 1)
    }

    /** The field attaches after the full resend and a resize comes before the first draw: the field already holds the custom name, so the rebuild ends on it. */
    fun `a resize before the first draw keeps a named input's name and the server values`() {
        val menu = anvil()
        // A full resend writes the slots in index order, then the cost; the server keeps the custom name and enchants the sword
        menu.setItem(0, menu.sword("custom_name" to "Dirt"))
        menu.setItem(1, menu.book("unbreaking" to 1))
        menu.session.assertPacket(AnvilItemNameC2SP("Dirt"))
        val server = menu.result!!
        val serverCost = menu.cost
        assertEquals(server.customName, "Dirt")
        assertEquals(server.enchantments(), ench("unbreaking" to 1))
        assertTrue(serverCost > 0)
        menu.setItem(2, server)
        menu.serverCost(serverCost)
        menu.session.assertNoPacket()
        val field = AnvilField(menu)
        assertEquals(field.text, "Dirt")
        menu.session.assertNoPacket()
        field.rebuild(keyboard = false)
        menu.session.assertPacket(AnvilItemNameC2SP(""))
        menu.session.assertPacket(AnvilItemNameC2SP("Dirt"))
        menu.session.assertNoPacket()
        assertEquals(field.text, "Dirt")
        assertEquals(menu.name, "Dirt")
        assertEquals(menu.result, server)
        assertEquals(menu.cost, serverCost)
        field.poll(keyboard = false)
        menu.session.assertNoPacket()
        assertEquals(menu.result, server)
        assertEquals(menu.cost, serverCost)
    }

    fun `the rename handler does nothing while slot 0 is empty`() {
        val menu = anvil()
        val field = AnvilField(menu)
        menu.setItem(0, menu.stack("stone"))
        field.set("Foo")
        menu.drain()
        menu.setItem(0, null)
        menu.session.assertNoPacket()
        assertEquals(menu.name, "Foo")
        field.set("")
        field.set("Foo")
        menu.session.assertNoPacket()
        assertEquals(menu.name, "Foo")
        assertEquals(menu.cost, 0)
    }

    fun `a long written book title normalizes to the empty name`() {
        val menu = anvil()
        val field = AnvilField(menu)
        menu.setItem(0, menu.stack("stone"))
        field.set("Foo")
        menu.setItem(0, null)
        menu.drain()
        menu.setItem(0, menu.stack("written_book", 1, "written_book_content" to mapOf("title" to mapOf("raw" to "t".repeat(60)), "author" to "a", "generation" to 0, "pages" to emptyList<Any>(), "resolved" to false)))
        menu.session.assertPacket(AnvilItemNameC2SP(""))
        assertEquals(menu.name, "")
        menu.assertNone()
    }

    fun `the price wraps as a 32 bit integer`() {
        val menu = anvil()
        menu.put(menu.stack("iron_pickaxe", 1, "enchantments" to ench("e" to 1)), menu.stack("iron_pickaxe", 1, "enchantments" to ench("e" to 1)))
        menu.assertNone()
    }

    fun `negative repair costs from the wire`() {
        val menu = anvil()
        menu.put(menu.sword("repair_cost" to -10), name = "X")
        assertEquals(menu.cost, 0)
        assertEquals(menu.result!!.customName, "X")
        assertEquals(menu.result!!.int("repair_cost"), 0)
        assertFalse(menu.takeable)
        menu.put(menu.sword("repair_cost" to -5), menu.book("unbreaking" to 1, repairCost = -7))
        assertEquals(menu.cost, 0)
        assertEquals(menu.result!!.enchantments(), ench("unbreaking" to 1))
        assertEquals(menu.result!!.int("repair_cost"), -9)
        menu.put(menu.sword("repair_cost" to Int.MIN_VALUE), menu.book("unbreaking" to 1, repairCost = Int.MIN_VALUE))
        assertEquals(menu.cost, 0)
        assertEquals(menu.result!!.int("repair_cost"), 1)
    }

    fun `level 0 entries from the wire`() {
        val menu = anvil()
        menu.put(menu.sword(), menu.book("unbreaking" to 0))
        assertEquals(menu.cost, 1)
        assertEquals(menu.result!!.enchantments(), ench("unbreaking" to 1))
        assertEquals(menu.result!!.int("repair_cost"), 1)
        menu.put(menu.sword("enchantments" to ench("smite" to 0)), menu.book("sharpness" to 1))
        menu.assertNone()
    }

    private fun AnvilMenu.focusedField(): AnvilField {
        val field = AnvilField(this)
        setItem(0, sword())
        field.poll(keyboard = false)
        assertTrue(field.focused)
        drain()
        return field
    }

    private fun AnvilMenu.click(input: ContainerInput, button: Int, slot: Int) {
        input.press(button, slots[slot], false, ContainerInput.Modifiers(), 0L)
        input.release(button, slots[slot], false, ContainerInput.Modifiers())
        drain()
    }

    /** Other buttons on a slot keep the field focused and typing. */
    fun `a right press on a slot keeps the rename field focused`() {
        val menu = anvil()
        val field = menu.focusedField()
        menu.setItem(3, menu.stack("stone", 8))
        assertEquals(field.press(8.0, 84.0, 1, slot = true), AnvilField.Press.NONE)
        menu.click(ContainerInput(menu), 1, 3)
        assertEquals(menu.floating!!.count, 4)
        assertTrue(field.focused)
        val before = field.text
        assertTrue(field.box.model.onChar('x'.code))
        assertEquals(field.text, before + "x")
    }

    /** A right press that takes the item out of slot 0 keeps the field focused, also after a keyboard refill. */
    fun `emptying slot 0 keeps the rename field focused`() {
        val menu = anvil()
        val field = menu.focusedField()
        assertEquals(field.press(27.0, 47.0, 1, slot = true), AnvilField.Press.NONE)
        menu.click(ContainerInput(menu), 1, 0)
        assertNull(menu[0])
        field.poll(keyboard = false)
        assertTrue(field.focused)
        menu.setItem(0, menu.sword())
        field.poll(keyboard = true)
        assertTrue(field.focused)
    }

    /** A left press on a result that cannot be taken still unfocuses the field. */
    fun `a left press on a result too costly unfocuses the field`() {
        val menu = anvil()
        val field = menu.focusedField()
        menu.setItem(1, menu.book("unbreaking" to 1))
        menu.s.player.experienceCondition = ExperienceCondition(level = 0)
        assertEquals(field.press(134.0, 47.0, 0, slot = true), AnvilField.Press.SLOT)
        assertFalse(field.focused)
        assertFalse(field.box.model.editing)
        menu.click(ContainerInput(menu), 0, 2)
        assertNull(menu.floating)
    }

    /** The sprite margin and points outside the image keep the focus. */
    fun `presses on no slot and not on the field box keep the focus`() {
        val menu = anvil()
        val field = menu.focusedField()
        assertEquals(field.press(60.0, 22.0, 0, slot = false), AnvilField.Press.NONE)
        assertEquals(field.press(166.0, 30.0, 0, slot = false), AnvilField.Press.NONE)
        assertEquals(field.press(-10.0, -10.0, 0, slot = false), AnvilField.Press.NONE)
        assertTrue(field.focused)
        assertEquals(field.press(62.0, 24.0, 1, slot = false), AnvilField.Press.NONE)
        assertTrue(field.focused)
    }

    /** A left press on the field box focuses it even while it is not editable. */
    fun `a left press on the field focuses it without slot 0`() {
        val menu = anvil()
        val field = AnvilField(menu)
        assertFalse(field.focused)
        assertEquals(field.press(100.0, 30.0, 0, slot = false), AnvilField.Press.FIELD)
        assertTrue(field.focused)
        assertTrue(field.box.model.editing)
        assertFalse(field.box.model.capturesText)
        assertFalse(field.box.model.onChar('x'.code))
        assertEquals(field.text, "")
    }

    /** The press focuses the slot, the placement then refocuses the field. */
    fun `placing a stack into slot 0 refocuses the field after the press`() {
        val menu = anvil()
        val field = menu.focusedField()
        menu.setItem(0, null)
        field.poll(keyboard = false)
        assertTrue(field.focused)
        assertEquals(field.press(100.0, 30.0, 0, slot = false), AnvilField.Press.FIELD)
        menu.floating = menu.sword()
        assertEquals(field.press(27.0, 47.0, 0, slot = true), AnvilField.Press.SLOT)
        assertFalse(field.focused)
        menu.click(ContainerInput(menu), 0, 0)
        assertEquals(menu[0]!!.item.identifier, minecraft("diamond_sword"))
        field.poll(keyboard = false)
        assertTrue(field.focused)
    }

    /** A resize gives the field the keyboard's initial focus, and nothing in mouse mode. */
    fun `a resize refocuses only with the keyboard`() {
        val menu = anvil()
        val field = menu.focusedField()
        field.rebuild(keyboard = true)
        assertTrue(field.focused)
        field.rebuild(keyboard = false)
        assertFalse(field.focused)
        field.poll(keyboard = false)
        assertFalse(field.focused)
    }
}
