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

package org.libreblock.data.container

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Trade
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.*
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.gui.rendering.gui.gui.screen.container.BeaconState
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerFormulas
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerInput
import org.libreblock.gui.rendering.gui.gui.screen.container.LoomScreen
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.testEntryGamemode
import org.libreblock.test.testInfiniteMaterials
import org.testng.Assert.*
import org.testng.annotations.Test

/** Integration tests encoding the input, click handler and menu logic vectors of spec inventory/containers. */
@Test(groups = ["container"])
class ContainerInputAndMenuVectorsTest {
    private val none = ContainerInput.Modifiers()

    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY): ItemStack {
        val item = registries.item[minecraft(name)]!!
        return ItemStack(item, count = count, components = components)
    }

    private fun PlaySession.stone(count: Int = 1) = item("stone", count)

    private fun PlaySession.wireHex(packet: PlayC2SPacket): String {
        val type = DefaultPackets.C2S[ProtocolStates.PLAY]!![packet::class]
        val id = Versions["26.4"]!!.c2s[ProtocolStates.PLAY, type]
        val buf = PlayOutByteBuffer(this)
        buf.writeVarInt(id)
        packet.write(buf)
        return buf.toArray().joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
    }

    private fun PlaySession.takeHex(): String {
        val packet = test().take() as? PlayC2SPacket ?: throw AssertionError("Expected a PlayC2SPacket, got null")
        return wireHex(packet)
    }

    private fun PlaySession.takeClick() = test().take() as? ContainerClickC2SP ?: throw AssertionError("Expected a container click")

    private fun varInt(value: Int): String {
        val bytes = ArrayList<String>()
        var rest = value
        while (rest and 0x7F.inv() != 0) {
            bytes += "%02X".format((rest and 0x7F) or 0x80)
            rest = rest ushr 7
        }
        bytes += "%02X".format(rest)
        return bytes.joinToString(" ")
    }

    /** The hashed slot of a stack without added components, counts 1 to 127. */
    private fun PlaySession.hashed(name: String, count: Int) = "01 ${varInt(registries.item.getId(registries.item[minecraft(name)]!!))} ${"%02X".format(count)} 00 00"

    /** The screen's hit test: inactive slots are never hovered (common rule 8). */
    private fun Container.slotAt(x: Int, y: Int) = slots.firstOrNull { it.active && x >= it.x - 1 && x < it.x + 17 && y >= it.y - 1 && y < it.y + 17 }

    private fun PlaySession.bundleTag() {
        tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(ContainerClicks.BUNDLES to Tag<RegistryItem>(setOf(registries.item[minecraft("bundle")]!!))))))
    }

    fun `the pick key outside sends a clone click that changes nothing`() {
        val s = createSession()
        val inv = s.player.items.inventory
        inv.floating = s.stone(5)
        val input = ContainerInput(inv)
        input.press(0, null, outside = true, none, 100L)
        input.release(0, null, outside = true, none, pickItem = true)
        val click = s.takeClick()
        assertEquals(Triple(click.slot, click.button, click.mode), Triple(Container.OUTSIDE, 0, Container.CLONE))
        assertEquals(inv.floating?.count, 5)
        s.assertNoPacket()
    }

    fun `only a drag of two or more slots tests its slots again`() {
        val s = createSession()
        val inv = s.player.items.inventory
        inv.floating = s.stone(9)
        val input = ContainerInput(inv)
        fun slot(index: Int) = inv.slots.first { it.index == index }
        input.press(0, slot(9), outside = false, none, 100L)
        input.drag(slot(9))
        inv.setItem(9, s.item("dirt"))
        input.refreshDrag()
        assertEquals(input.dragSlots.map { it.index }, listOf(9))
        input.release(0, slot(9), outside = false, none)
        assertEquals(List(3) { s.takeClick().mode }, List(3) { Container.QUICK_CRAFT })
        s.assertNoPacket()
        assertEquals(inv.floating?.count, 9)
        assertEquals(inv[9]?.item, s.item("dirt").item)
    }

    fun `a drag reduced to one slot is a normal click on it`() {
        val s = createSession()
        val inv = s.player.items.inventory
        inv.floating = s.stone(9)
        val input = ContainerInput(inv)
        fun slot(index: Int) = inv.slots.first { it.index == index }
        input.press(0, slot(9), outside = false, none, 100L)
        for (index in 9..10) input.drag(slot(index))
        inv.setItem(9, s.item("dirt"))
        input.refreshDrag()
        assertEquals(input.dragSlots.map { it.index }, listOf(10))
        input.release(0, null, outside = true, none)
        assertEquals(inv[10]?.count, 9)
        assertNull(inv.floating)
    }

    fun `the drag remainder is stale until a slot joins or leaves`() {
        val s = createSession()
        val inv = s.player.items.inventory
        inv.floating = s.stone(10)
        val input = ContainerInput(inv)
        fun slot(index: Int) = inv.slots.first { it.index == index }
        input.press(0, slot(9), outside = false, none, 100L)
        for (index in 9..11) input.drag(slot(index))
        assertEquals(input.carriedCount(), 1)
        inv.setItem(9, s.stone(63))
        input.refreshDrag()
        assertEquals(input.preview(slot(9)), 66)
        assertEquals(input.carriedCount(), 1)
        input.drag(slot(12))
        assertEquals(input.carriedCount(), 10 - 1 - 3 * 2)
        inv.floating = null
        input.drag(slot(13))
        input.refreshDrag()
        assertEquals(input.dragSlots.size, 4)
        input.release(0, slot(12), outside = false, none)
        assertEquals(List(6) { s.takeClick().mode }, List(6) { Container.QUICK_CRAFT })
        assertNull(inv[12])
    }

    fun `vector 618 outside press with an empty carried stack sends the drop mode and changes nothing`() {
        val s = createSession()
        val inv = s.player.items.inventory
        inv.setItem(36, s.stone(1))
        val input = ContainerInput(inv)
        input.press(0, null, outside = true, none, 100L)
        assertEquals(s.takeHex(), "12 00 00 FC 19 00 04 00 00")
        input.release(0, null, outside = true, none)
        s.assertNoPacket()
        assertEquals(inv[36]?.item, s.stone().item)
        assertEquals(inv[36]?.count, 1)
        assertNull(inv.floating)
    }

    fun `vectors 622 to 624 crafter spectator and swap toggles`() {
        val crafterType = ContainerTestUtil.menuType("crafter_3x3")
        run {
            val s = createSession()
            s.player.testEntryGamemode(Gamemodes.SPECTATOR)
            val menu = CrafterMenu(s, crafterType, null, 8)
            ContainerClicks.click(menu, 0, 0, Container.PICKUP)
            assertEquals(menu.data[0], 0)
            assertFalse(menu.disabled(0))
            assertEquals(s.takeHex(), "12 08 00 00 00 00 00 00 00")
            s.assertNoPacket()
        }
        run {
            val s = createSession()
            val menu = CrafterMenu(s, crafterType, null, 8)
            menu.setData(0, 1)
            s.player.items.inventory.setItem(PlayerInventory.OFFHAND_SLOT, s.stone(1))
            ContainerClicks.click(menu, 0, Container.OFFHAND_BUTTON, Container.SWAP)
            assertFalse(menu.disabled(0))
            assertEquals(menu[0]?.count, 1)
            assertNull(s.player.items.inventory[PlayerInventory.OFFHAND_SLOT])
            assertEquals(s.takeHex(), "14 00 08 01")
            assertEquals(s.takeHex(), "12 08 00 00 00 28 02 01 00 00 01 01 01 00 00 00")
            s.assertNoPacket()
        }
        run {
            val s = createSession()
            val menu = CrafterMenu(s, crafterType, null, 8)
            menu.setData(0, 1)
            ContainerClicks.click(menu, 0, 2, Container.SWAP)
            assertTrue(menu.disabled(0))
            assertEquals(s.takeHex(), "12 08 00 00 00 02 02 00 00")
            s.assertNoPacket()
        }
    }

    fun `vectors 628 and 629 recipe book strip is not outside`() {
        val left = ContainerFormulas.imageLeft(400, 176, book = true)
        val top = ContainerFormulas.imageTop(300, 166)
        assertEquals(left, 189)
        assertEquals(top, 67)
        run {
            val s = createSession()
            val craft = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
            craft.floating = s.stone(3)
            val input = ContainerInput(craft)
            val outside = ContainerFormulas.outside(187.5, 77.0, left, top, 176, 166, book = true)
            assertFalse(outside)
            input.press(0, null, outside, none, 100L)
            assertFalse(input.dragging)
            s.assertNoPacket()
            input.release(0, null, outside, none)
            assertEquals(s.takeHex(), "12 01 00 FF FF 00 00 00 01 01 03 00 00")
            s.assertNoPacket()
            assertEquals(craft.floating?.count, 3)
        }
        run {
            val s = createSession()
            val craft = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
            craft.floating = s.stone(3)
            val input = ContainerInput(craft)
            val outside = ContainerFormulas.outside(187.5, 67.0, left, top, 176, 166, book = true)
            assertTrue(outside)
            input.press(0, null, outside, none, 100L)
            s.assertNoPacket()
            input.release(0, null, outside, none)
            assertEquals(s.takeHex(), "12 01 00 FC 19 00 00 00 00")
            s.assertNoPacket()
            assertNull(craft.floating)
        }
    }

    fun `vectors 630 to 632 enchanting option buttons`() {
        val s = createSession()
        val menu = EnchantmentMenu(s, ContainerTestUtil.menuType("enchantment"), null, 3)
        s.player.experienceCondition = s.player.experienceCondition.copy(level = 5)
        menu.setData(0, 5)
        menu.setItem(0, s.item("diamond_sword"))
        menu.setItem(1, s.item("lapis_lazuli"))
        assertTrue(menu.active(0))
        assertTrue(ContainerClicks.button(menu, 0))
        assertEquals(s.takeHex(), "11 03 00")
        s.assertNoPacket()

        menu.setItem(1, null)
        assertFalse(menu.active(0))
        assertFalse(ContainerClicks.button(menu, 0))
        s.assertNoPacket()

        menu.setItem(0, null)
        menu.setItem(1, s.item("lapis_lazuli"))
        assertTrue(menu.active(0))
        assertFalse(ContainerClicks.button(menu, 0))
        s.assertNoPacket()
    }

    fun `vectors 633 and 634 loom pattern buttons`() {
        val s = createSession()
        val menu = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4)
        menu.setItem(2, s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1, 2))))))
        menu.setItem(0, s.item("white_banner"))
        menu.setItem(1, s.item("white_dye"))
        assertEquals(menu.selectable.size, 3)
        assertEquals(menu.selected, -1)
        assertNull(menu[3])
        assertTrue(ContainerClicks.button(menu, 2))
        assertEquals(menu.selected, 2)
        assertEquals(menu[3], s.item("white_banner", 1, ItemComponents(added = mapOf(LoomMenu.BANNER_PATTERNS to listOf(mapOf("pattern" to Codecs.IdOr<Any?>(2, null), "color" to 0))))))
        assertEquals(s.takeHex(), "11 04 02")
        s.assertNoPacket()
        assertTrue(ContainerClicks.button(menu, 2))
        assertEquals(menu.selected, 2)
        assertEquals(s.takeHex(), "11 04 02")
        s.assertNoPacket()
        assertFalse(ContainerClicks.button(menu, 3))
        s.assertNoPacket()
    }

    fun `loom pattern button tooltip is the pattern translation key and the dye colour`() {
        val s = createSession()
        val patterns = listOf("base", "flower").map { minecraft(it) to mapOf("asset_id" to "minecraft:$it", "translation_key" to "block.minecraft.banner.$it") }
        SyncedRegistryCollector().apply { addEntries(LoomMenu.BANNER_PATTERN, patterns) }.finish(s.registries, TagManager(), KnownPackRepository.EMPTY, emptySet(), strict = false)
        val menu = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4)
        menu.setItem(2, s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1))))))
        menu.setItem(0, s.item("white_banner"))
        menu.setItem(1, s.item("red_dye", 1, ItemComponents(added = mapOf(ItemRules.DYE to 14))))
        val key = { name: String -> s.language.forceTranslate(minecraft(name)).message }
        assertEquals(LoomScreen.patternTooltip(menu, 1)?.message, key("block.minecraft.banner.flower.red"))
        assertEquals(LoomScreen.patternTooltip(menu, 0)?.message, key("block.minecraft.banner.base.red"))
        assertNull(LoomScreen.patternTooltip(menu, 2))
        menu.setItem(1, s.item("blue_dye", 1, ItemComponents(added = mapOf(ItemRules.DYE to "blue"))))
        assertEquals(LoomScreen.patternTooltip(menu, 1)?.message, key("block.minecraft.banner.flower.blue"))
        menu.setItem(1, s.item("red_dye", 1, ItemComponents(removed = setOf(ItemRules.DYE))))
        assertEquals(LoomScreen.patternTooltip(menu, 1)?.message, key("block.minecraft.banner.flower.white"))
        assertTrue(menu.clickButton(1))
        assertNull(menu[3])
    }

    fun `the loom adds a red layer to one banner of five and keeps its other components`() {
        val s = createSession()
        val menu = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4)
        val first = mapOf("pattern" to Codecs.IdOr<Any?>(0, null), "color" to 4)
        val glint = minecraft("enchantment_glint_override") to true
        menu.setItem(2, s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1, 2))))))
        menu.setItem(0, s.item("white_banner", 5, ItemComponents(added = mapOf(LoomMenu.BANNER_PATTERNS to listOf(first), glint))))
        menu.setItem(1, s.item("red_dye", 1, ItemComponents(added = mapOf(ItemRules.DYE to 14))))
        assertTrue(menu.clickButton(2))
        val layers = listOf(first, mapOf("pattern" to Codecs.IdOr<Any?>(2, null), "color" to 14))
        assertEquals(menu[3], s.item("white_banner", 1, ItemComponents(added = mapOf(LoomMenu.BANNER_PATTERNS to layers, glint))))
    }

    fun `vectors 635 and 636 stonecutter recipe buttons`() {
        val s = createSession()
        val stoneId = s.registries.item.getId(s.stone().item)
        val graniteId = s.registries.item.getId(s.item("granite").item)
        s.player.items.recipes.stonecutter = listOf(
            RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(stoneId)), ItemSlotDisplay(stoneId)),
            RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(stoneId)), ItemSlotDisplay(graniteId)),
        )
        val menu = StonecutterMenu(s, ContainerTestUtil.menuType("stonecutter"), null, 5)
        menu.setItem(0, s.stone(1))
        assertEquals(menu.selected, -1)
        assertTrue(ContainerClicks.button(menu, 1))
        assertEquals(menu.selected, 1)
        assertNull(menu[1])
        assertEquals(s.takeHex(), "11 05 01")
        s.assertNoPacket()
        assertFalse(ContainerClicks.button(menu, 1))
        assertEquals(menu.selected, 1)
        s.assertNoPacket()
        assertTrue(ContainerClicks.button(menu, 0))
        assertEquals(menu.selected, 0)
        assertNull(menu[1])
        assertEquals(s.takeHex(), "11 05 00")
        s.assertNoPacket()
        menu.setItem(1, s.item("granite"))
        assertNotNull(menu[1])
    }

    fun `taking the stonecutter result uses one input and keeps the selection, a partial quick move keeps the remainder and swings`() {
        val s = createSession()
        val stoneId = s.registries.item.getId(s.stone().item)
        val granite = s.item("granite").item
        s.player.items.recipes.stonecutter = listOf(RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(stoneId)), ItemSlotDisplay(s.registries.item.getId(granite))))
        val menu = StonecutterMenu(s, ContainerTestUtil.menuType("stonecutter"), null, 5)
        menu.setItem(0, s.stone(3))
        assertTrue(menu.clickButton(0))
        assertNull(menu[1])
        menu.setItem(1, s.item("granite"))
        menu.click(1, 0, Container.PICKUP)
        assertEquals(menu.floating?.item, granite)
        assertEquals(menu[0]?.count, 2)
        assertNull(menu[1])
        assertEquals(menu.selected, 0)

        menu.floating = null
        for (index in 2 until 38) menu.slots[index].stack = s.stone(64)
        menu.slots[37].stack = s.item("granite", 63)
        menu.slots[1].stack = s.item("granite", 4)
        assertNull(s.player.swing.active)
        menu.click(1, 0, Container.QUICK_MOVE)
        assertEquals(menu[37]?.count, 64)
        assertEquals(menu[1]?.count, 3)
        assertEquals(menu[0]?.count, 1)
        assertNotNull(s.player.swing.active)

        menu.slots[37].stack = null
        menu.slots[1].stack = s.item("granite", 1)
        menu.click(1, 0, Container.PICKUP)
        assertNull(menu[0])
        assertNull(menu[1])
        assertEquals(menu.selected, -1)
    }

    fun `taking the loom result removes one banner and one dye and clears the selection when one runs out`() {
        val s = createSession()
        val menu = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4)
        menu.setItem(2, s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1, 2))))))
        menu.setItem(0, s.item("white_banner", 2))
        menu.setItem(1, s.item("white_dye", 1))
        assertTrue(menu.clickButton(2))
        menu.slots[3].stack = s.item("white_banner")
        menu.click(3, 0, Container.QUICK_MOVE)
        assertEquals(menu[0]?.count, 1)
        assertNull(menu[1])
        assertEquals(menu.selected, -1)
    }

    fun `the loom result adds the pattern to the banner, follows the inputs and is computed again after a take`() {
        val s = createSession()
        val menu = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4)
        fun layer(pattern: Int, color: Int) = mapOf("pattern" to Codecs.IdOr<Any?>(pattern, null), "color" to color)
        fun banner(count: Int, vararg layers: Map<String, Any?>) = s.item("white_banner", count, ItemComponents(added = mapOf(LoomMenu.BANNER_PATTERNS to layers.toList())))
        fun dye(name: String, color: Int, count: Int) = s.item(name, count, ItemComponents(added = mapOf(ItemRules.DYE to color)))
        menu.setItem(2, s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1, 2))))))
        menu.setItem(0, banner(3, layer(0, 4)))
        menu.setItem(1, dye("red_dye", 14, 3))
        assertTrue(menu.clickButton(1))
        assertEquals(menu[3], banner(1, layer(0, 4), layer(1, 14)))

        menu.setItem(1, dye("blue_dye", 11, 3))
        assertEquals(menu.selected, 1)
        assertEquals(menu[3], banner(1, layer(0, 4), layer(1, 11)))

        menu.click(3, 0, Container.PICKUP)
        assertEquals(menu.floating, banner(1, layer(0, 4), layer(1, 11)))
        assertEquals(listOf(menu[0]?.count, menu[1]?.count, menu[2]?.count), listOf(2, 2, 1))
        assertEquals(menu[3], menu.floating)

        menu.floating = null
        menu.click(3, 0, Container.QUICK_MOVE)
        assertEquals((4 until 40).sumOf { menu[it]?.count ?: 0 }, 2)
        for (slot in listOf(0, 1, 3)) assertNull(menu[slot])
        assertEquals(menu.selected, -1)

        menu.setItem(0, banner(1))
        menu.setItem(1, dye("red_dye", 14, 1))
        assertTrue(menu.clickButton(0))
        menu.setItem(1, null)
        assertNull(menu[3])
    }

    fun `vector 639 press on an inactive mount slot is a press on no slot`() {
        val s = createSession()
        val llama = Llama(s, s.registries.entityType[minecraft("llama")]!!, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val menu = HorseMenu(s, 2, 0, llama)
        menu.floating = s.stone(3)
        assertFalse(menu.slots[0].active)
        val slot = menu.slotAt(8, 18)
        assertNull(slot)
        val input = ContainerInput(menu)
        input.press(0, slot, outside = false, none, 100L)
        assertFalse(input.dragging)
        s.assertNoPacket()
        input.release(0, slot, outside = false, none)
        assertEquals(s.takeHex(), "12 02 00 FF FF 00 00 00 01 01 03 00 00")
        s.assertNoPacket()
        assertNull(menu[0])
        assertEquals(menu.floating?.count, 3)
    }

    private fun mountMenu(protocol: Int, columns: Int, chest: Int): HorseMenu {
        val s = createSession()
        (s.connection as TestNetwork).serverProtocol = protocol
        val llama = Llama(s, s.registries.entityType[minecraft("llama")]!!, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val menu = HorseMenu(s, 2, columns, llama)
        for (slot in 2 until 2 + chest) menu.setItem(slot, s.item("dirt", 64))
        menu.setItem(menu.playerStart, s.stone(3))
        menu.setItem(menu.playerStart + 35, s.item("dirt", 5))
        return menu
    }

    fun `a quick move into a full mount chest crosses inventory and hotbar, not on servers before 1_15`() {
        for ((protocol, crosses) in listOf(47 to false, 340 to false, 498 to false, 573 to true, 754 to true, ProtocolDefinition.PROTOCOL_VERSION to true)) {
            for (columns in listOf(0, 5)) {
                val menu = mountMenu(protocol, columns, 3 * columns)
                val start = menu.playerStart
                menu.quickMove(start)
                assertEquals(menu[start] == null, crosses, "$protocol $columns")
                assertEquals(menu[start + 27]?.count, if (crosses) 3 else null, "$protocol $columns")
                menu.quickMove(start + 35)
                assertEquals(menu[start + 35] == null, crosses, "$protocol $columns")
                assertEquals(menu[start]?.item?.identifier?.path, if (crosses) "dirt" else "stone", "$protocol $columns")
            }
        }
    }

    fun `a stack above the limit of its item is put down whole on servers before 1_17`() {
        fun counts(protocol: Int, number: Boolean, target: String? = null): List<Int?> {
            val s = createSession()
            (s.connection as TestNetwork).serverProtocol = protocol
            val chest = ContainerTestUtil.createChest(s, id = 1)
            val picks = s.item("diamond_pickaxe", 5)
            chest.setItem(0, target?.let { s.item(it, 1) })
            if (number) chest.inventory.setInventoryItem(0, picks) else chest.floating = picks
            chest.click(0, 0, if (number) Container.SWAP else Container.PICKUP)
            return listOf(chest[0]?.count, if (number) chest.inventory.getInventoryItem(0)?.count else chest.floating?.count)
        }
        for (protocol in listOf(316, 754)) {
            assertEquals(counts(protocol, false), listOf(5, null), "$protocol")
            assertEquals(counts(protocol, true), listOf(5, null), "$protocol")
            assertEquals(counts(protocol, false, "bread"), listOf(5, 1), "$protocol")
            assertEquals(counts(protocol, true, "bread"), listOf(5, 1), "$protocol")
            assertEquals(counts(protocol, false, "diamond_pickaxe"), listOf(1, 5), "$protocol")
        }
        for (protocol in listOf(755, ProtocolDefinition.PROTOCOL_VERSION)) {
            assertEquals(counts(protocol, false), listOf(1, 4), "$protocol")
            assertEquals(counts(protocol, true), listOf(1, 4), "$protocol")
            assertEquals(counts(protocol, false, "bread"), listOf(1, 5), "$protocol")
        }
    }

    fun `a drag over one slot puts a stack down up to the limit of its item on servers before 1_17`() {
        for ((protocol, type) in listOf(316 to 0, 754 to 0, 754 to 1, 755 to 0, ProtocolDefinition.PROTOCOL_VERSION to 0)) {
            val s = createSession()
            (s.connection as TestNetwork).serverProtocol = protocol
            val chest = ContainerTestUtil.createChest(s, id = 1)
            chest.floating = s.item("diamond_pickaxe", 5)
            chest.click(Container.OUTSIDE, 4 * type, Container.QUICK_CRAFT)
            chest.click(0, 4 * type + 1, Container.QUICK_CRAFT)
            chest.click(Container.OUTSIDE, 4 * type + 2, Container.QUICK_CRAFT)
            assertEquals(listOf(chest[0]?.count, chest.floating?.count), listOf(1, 4), "$protocol")
            assertFalse(chest.quickCrafting)
        }
    }

    fun `a clone drag over one slot fills it only on servers before 1_17`() {
        for ((protocol, count) in listOf(47 to 64, 316 to 64, 754 to 64, 755 to null, ProtocolDefinition.PROTOCOL_VERSION to null)) {
            val s = createSession()
            (s.connection as TestNetwork).serverProtocol = protocol
            s.player.abilities = s.player.abilities.copy(infiniteMaterials = true)
            val chest = ContainerTestUtil.createChest(s, id = 1)
            chest.floating = s.item("bread", 64)
            chest.click(Container.OUTSIDE, 8, Container.QUICK_CRAFT)
            chest.click(0, 9, Container.QUICK_CRAFT)
            chest.click(Container.OUTSIDE, 10, Container.QUICK_CRAFT)
            assertEquals(chest[0]?.count, count, "$protocol")
            assertFalse(chest.quickCrafting)
        }
    }

    fun `no click makes or loses items of a stack of more than 64`() {
        for (protocol in listOf(47, 316, 754, 755, ProtocolDefinition.PROTOCOL_VERSION)) for (number in listOf(false, true)) for (target in listOf(null, "bread", "diamond_pickaxe")) for (button in 0..1) {
            val s = createSession()
            (s.connection as TestNetwork).serverProtocol = protocol
            val chest = ContainerTestUtil.createChest(s, id = 1)
            val picks = s.item("diamond_pickaxe", 70)
            chest.setItem(0, target?.let { s.item(it, 1) })
            if (number) chest.inventory.setInventoryItem(button, picks) else chest.floating = picks
            chest.click(0, button, if (number) Container.SWAP else Container.PICKUP)
            val stacks = chest.slots.mapNotNull { it.stack } + listOfNotNull(chest.floating)
            fun count(path: String) = stacks.filter { it.item.identifier.path == path }.sumOf { it.count }
            val case = "$protocol $number $target $button"
            assertEquals(count("diamond_pickaxe"), if (target == "diamond_pickaxe") 71 else 70, case)
            assertEquals(count("bread"), if (target == "bread") 1 else 0, case)
            if (target == null && (number || button == 0)) assertEquals(chest[0]?.count, if (protocol < 755) 64 else 1, case)
        }
    }

    fun `1_8 swaps with an occupied slot by rules of its own, so the limit of old stacks stays out of it`() {
        fun swapped(protocol: Int): List<Int?> {
            val s = createSession()
            (s.connection as TestNetwork).serverProtocol = protocol
            val chest = ContainerTestUtil.createChest(s, id = 1)
            chest.setItem(0, s.item("bread", 1))
            chest.inventory.setInventoryItem(0, s.item("diamond_pickaxe", 5))
            chest.click(0, 0, Container.SWAP)
            return listOf(chest[0]?.count, chest.inventory.getInventoryItem(0)?.count)
        }
        assertEquals(swapped(47), swapped(ProtocolDefinition.PROTOCOL_VERSION))
        assertEquals(swapped(110), listOf(5, 1))
    }

    fun `a quick move into a mount chest with room goes there on every server`() {
        for (protocol in listOf(47, 498, 573, ProtocolDefinition.PROTOCOL_VERSION)) {
            val menu = mountMenu(protocol, 5, 14)
            menu.quickMove(menu.playerStart)
            assertNull(menu[menu.playerStart], "$protocol")
            assertEquals(menu[16]?.count, 3, "$protocol")
        }
    }

    /** Which item servers before 1.17 accept with a click was measured on 1.8.9, 1.11.2, 1.12, 1.12.2 and 1.16.5: with another one they ignore the clicks that follow. */
    fun `clicks name the item that a server before 1_17 expects`() {
        fun click(protocol: Int, stack: ItemStack?, carried: ItemStack?, slot: Int, button: Int, mode: Int): ItemStack? {
            val s = createSession()
            (s.connection as TestNetwork).serverProtocol = protocol
            if (mode == Container.CLONE) s.player.testInfiniteMaterials()
            val chest = ContainerTestUtil.createChest(s, id = 1)
            chest.setItem(0, stack?.let { s.stone(it.count) })
            chest.floating = carried?.let { s.stone(it.count) }
            ContainerClicks.click(chest, slot, button, mode)
            return s.takeClick().item
        }

        val stone = createSession().stone()
        val ten = stone.with(count = 10)
        for (protocol in listOf(47, 340, 754)) {
            assertEquals(click(protocol, ten, null, 0, 0, Container.PICKUP)?.count, 10, "take, $protocol")
            assertEquals(click(protocol, ten, null, 0, 1, Container.PICKUP)?.count, 10, "take half, $protocol")
            assertEquals(click(protocol, ten, stone, 0, 0, Container.PICKUP)?.count, 10, "add, $protocol")
            assertEquals(click(protocol, ten, ten, 0, 1, Container.PICKUP)?.count, 10, "add one, $protocol")
            assertNull(click(protocol, null, ten, 0, 1, Container.PICKUP), "place one, $protocol")
            assertNull(click(protocol, ten, ten, Container.OUTSIDE, 1, Container.PICKUP), "throw one, $protocol")
            assertNull(click(protocol, ten, null, 0, 2, Container.CLONE), "clone, $protocol")
            assertNull(click(protocol, ten, stone, 1, 0, Container.PICKUP_ALL), "collect, $protocol")
            assertNull(click(protocol, ten, stone, Container.OUTSIDE, 0, Container.QUICK_CRAFT), "drag, $protocol")
        }
        assertEquals(click(316, ten, null, 0, 0, Container.QUICK_MOVE)?.count, 10)
        for (protocol in listOf(335, 754)) assertNull(click(protocol, ten, null, 0, 0, Container.QUICK_MOVE), "$protocol")
        for (protocol in listOf(755, ProtocolDefinition.PROTOCOL_VERSION)) {
            assertEquals(click(protocol, ten, null, 0, 1, Container.PICKUP)?.count, 5, "$protocol")
            assertEquals(click(protocol, null, ten, 0, 1, Container.PICKUP)?.count, 9, "$protocol")
        }
    }

    fun `a quick move that moves nothing names no item on servers before 1_12`() {
        val s = createSession()
        (s.connection as TestNetwork).serverProtocol = 47
        val chest = ContainerTestUtil.createChest(s, id = 1)
        chest.setItem(0, s.stone(10))
        for (slot in chest.playerStart until chest.slots.size) chest.setItem(slot, s.item("dirt", 64))
        ContainerClicks.click(chest, 0, 0, Container.QUICK_MOVE)
        assertNull(s.takeClick().item)
    }

    fun `vector 650 greedy drag wins over the pick-item clone on the right button`() {
        val s = createSession()
        s.player.testInfiniteMaterials()
        val chest = ContainerTestUtil.createChest(s, id = 1)
        chest.floating = s.stone(3)
        val input = ContainerInput(chest)
        input.press(1, chest.slots[0], outside = false, none, 100L, pickItem = true)
        assertEquals(input.dragType, ContainerInput.GREEDY)
        input.drag(chest.slots[0])
        input.drag(chest.slots[1])
        input.release(1, chest.slots[1], outside = false, none, pickItem = true)
        assertEquals(s.takeHex(), "12 01 00 FC 19 04 05 00 01 01 03 00 00")
        assertEquals(s.takeHex(), "12 01 00 00 00 05 05 00 01 01 03 00 00")
        assertEquals(s.takeHex(), "12 01 00 00 01 05 05 00 01 01 03 00 00")
        assertEquals(s.takeHex(), "12 01 00 FC 19 06 05 02 00 00 01 01 01 00 00 00 01 01 01 01 00 00 01 01 01 00 00")
        s.assertNoPacket()
        assertEquals(chest[0]?.count, 1)
        assertEquals(chest[1]?.count, 1)
        assertEquals(chest.floating?.count, 1)
    }

    fun `vectors 657 and 658 double click on the crafting result never collects`() {
        for (shift in listOf(false, true)) {
            val s = createSession()
            val craft = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
            craft.floating = s.stone(3)
            val input = ContainerInput(craft)
            val mods = ContainerInput.Modifiers(shift = shift)
            val expected = if (shift) "12 01 00 00 00 00 01 00 01 01 03 00 00" else "12 01 00 00 00 00 00 00 01 01 03 00 00"
            input.press(0, craft.slots[0], false, mods, 100L)
            input.release(0, craft.slots[0], false, mods)
            assertEquals(s.takeHex(), expected)
            input.press(0, craft.slots[0], false, mods, 200L)
            input.release(0, craft.slots[0], false, mods)
            assertEquals(s.takeHex(), expected)
            s.assertNoPacket()
            assertNull(craft[0])
            assertEquals(craft.floating?.count, 3)
        }
    }

    fun `vector 668 Control wins over Alt for a keyboard drag`() {
        val s = createSession()
        s.player.testInfiniteMaterials()
        val chest = ContainerTestUtil.createChest(s, id = 1)
        chest.floating = s.stone(3)
        val input = ContainerInput(chest)
        val altCtrl = ContainerInput.Modifiers(control = true, alt = true)
        input.keyPress("ENTER", false, chest.slots[0], null, altCtrl, 100L, selection = true)
        assertEquals(input.dragType, ContainerInput.GREEDY)
        input.keyRelease(chest.slots[0], altCtrl)
        assertEquals(s.takeHex(), "12 01 00 FC 19 04 05 00 01 01 03 00 00")
        assertEquals(s.takeHex(), "12 01 00 00 00 05 05 00 01 01 03 00 00")
        assertEquals(s.takeHex(), "12 01 00 FC 19 06 05 01 00 00 01 01 01 00 00 01 01 02 00 00")
        s.assertNoPacket()
        assertEquals(chest[0]?.count, 1)
        assertEquals(chest.floating?.count, 2)
    }

    fun `vectors 669 and 670 keyboard double press collects only with the same key`() {
        for (secondKey in listOf("ENTER", "SPACE")) {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(1)
            inv.setItem(37, s.stone(1))
            val input = ContainerInput(inv)
            input.keyPress("ENTER", false, inv.slots[36], null, none, 100L, selection = true)
            input.keyRelease(inv.slots[36], none)
            assertEquals(s.takeHex(), "12 00 00 FC 19 00 05 00 01 01 01 00 00")
            assertEquals(s.takeHex(), "12 00 00 00 24 01 05 00 01 01 01 00 00")
            assertEquals(s.takeHex(), "12 00 00 FC 19 02 05 01 00 24 01 01 01 00 00 00")
            s.assertNoPacket()
            assertEquals(inv[36]?.count, 1)
            assertNull(inv.floating)

            input.keyPress(secondKey, false, inv.slots[36], null, none, 200L, selection = true)
            assertEquals(s.takeHex(), "12 00 00 00 24 00 00 01 00 24 00 01 01 01 00 00")
            s.assertNoPacket()
            input.keyRelease(inv.slots[36], none)
            if (secondKey == "ENTER") {
                assertEquals(s.takeHex(), "12 00 00 00 24 00 06 01 00 25 00 01 01 02 00 00")
                assertEquals(inv.floating?.count, 2)
                assertNull(inv[37])
            } else {
                assertEquals(inv.floating?.count, 1)
                assertEquals(inv[37]?.count, 1)
            }
            s.assertNoPacket()
            assertNull(inv[36])
        }
    }

    fun `vectors 681 and 682 player inventory result remainder client prediction`() {
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(1, s.item("oak_log"))
            inv.setItem(0, s.item("oak_planks", 4))
            for (slot in 9..43) inv.setItem(slot, s.stone(64))
            inv.setItem(44, s.item("oak_planks", 63))
            ContainerClicks.click(inv, 0, 0, Container.QUICK_MOVE)
            assertEquals(inv[44]?.count, 64)
            assertEquals(inv[0]?.item, s.item("oak_planks").item)
            assertEquals(inv[0]?.count, 3)
            assertNull(inv[1])
            assertEquals(s.takeHex(), "12 00 00 00 00 00 01 03 00 00 ${s.hashed("oak_planks", 3)} 00 01 00 00 2C ${s.hashed("oak_planks", 64)} 00")
            s.assertNoPacket()
        }
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(1, s.item("oak_log"))
            inv.setItem(0, s.item("oak_planks", 4))
            for (slot in 9..44) inv.setItem(slot, s.stone(64))
            ContainerClicks.click(inv, 0, 0, Container.QUICK_MOVE)
            assertEquals(inv[0]?.count, 4)
            assertEquals(inv[1]?.count, 1)
            assertEquals(s.takeHex(), "12 00 00 00 00 00 01 00 00")
            s.assertNoPacket()
        }
    }

    fun `vector 683 stonecutter result remainder client prediction`() {
        val s = createSession()
        val menu = StonecutterMenu(s, ContainerTestUtil.menuType("stonecutter"), null, 5)
        menu.setItem(0, s.stone(1))
        menu.setData(0, 0)
        menu.setItem(1, s.item("stone_slab", 2))
        for (slot in 2..36) menu.setItem(slot, s.stone(64))
        menu.setItem(37, s.item("stone_slab", 63))
        ContainerClicks.click(menu, 1, 0, Container.QUICK_MOVE)
        assertEquals(menu[37]?.count, 64)
        assertNull(menu[0])
        assertNull(menu[1])
        assertEquals(menu.selected, -1)
        assertNotNull(s.player.swing.active)
        assertEquals(s.takeHex(), "12 05 00 00 01 00 01 03 00 00 00 00 01 00 00 25 ${s.hashed("stone_slab", 64)} 00")
        s.assertNoPacket()
    }

    fun `vectors 691 and 784 anvil rename packets`() {
        run {
            val s = createSession()
            val anvil = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 2)
            anvil.setItem(0, s.stone(1))
            assertEquals(s.takeHex(), "31 00")
            assertTrue(anvil.rename("Hi"))
            assertEquals(s.takeHex(), "31 02 48 69")
            assertTrue(anvil.rename(""))
            assertTrue(anvil.rename("Hi"))
            assertEquals(s.takeHex(), "31 00")
            assertEquals(s.takeHex(), "31 02 48 69")
            s.assertNoPacket()
            assertEquals(anvil.name, "Hi")
        }
        run {
            val s = createSession()
            val anvil = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 2)
            anvil.setItem(0, s.stone(1).copy(components = ItemComponents(added = mapOf(minecraft("custom_name") to "Dirt"))))
            assertEquals(s.takeHex(), "31 04 44 69 72 74")
            assertFalse(anvil.rename("Dirt"))
            assertTrue(anvil.rename(""))
            assertEquals(s.takeHex(), "31 00")
            s.assertNoPacket()
            assertEquals(anvil.name, "")
        }
    }

    fun `vector 718 beacon confirm with primary and secondary speed`() {
        val s = createSession()
        val menu = BeaconMenu(s, ContainerTestUtil.menuType("beacon"), null, 4)
        menu.setData(0, 4)
        val state = BeaconState(menu)
        menu.setItem(0, s.item("iron_ingot"))
        state.selectPrimary(minecraft("speed"))
        state.selectSecondary(minecraft("speed"))
        assertEquals(state.secondary, minecraft("speed"))
        s.player.items.opened = menu
        assertTrue(state.confirmActive)
        assertTrue(state.confirm())
        assertEquals(s.takeHex(), "35 01 00 01 00")
        assertEquals(s.takeHex(), "13 04")
        s.assertNoPacket()
        assertNull(s.player.items.opened)
    }

    fun `vectors 754 and 755 bundle deselection packets`() {
        run {
            val s = createSession()
            s.bundleTag()
            val inv = s.player.items.inventory
            inv.setItem(36, s.item("bundle"))
            assertNull(inv.bundleSelection[36])
            ContainerClicks.deselectBundle(inv, 36)
            assertEquals(s.takeHex(), "03 24 FF FF FF FF 0F")
            s.assertNoPacket()
            ContainerClicks.deselectBundle(inv, 37)
            s.assertNoPacket()
        }
        run {
            val s = createSession()
            s.bundleTag()
            val inv = s.player.items.inventory
            inv.setItem(9, s.item("bundle"))
            inv.bundleSelection[9] = 1
            ContainerClicks.click(inv, 9, 0, Container.QUICK_MOVE)
            assertEquals(s.takeHex(), "03 09 FF FF FF FF 0F")
            assertEquals(s.takeHex(), "12 00 00 00 09 00 01 02 00 09 00 00 24 ${s.hashed("bundle", 1)} 00")
            s.assertNoPacket()
            assertNull(inv.bundleSelection[9])
            assertNull(inv[9])
            assertEquals(inv[36]?.item, s.item("bundle").item)
        }
    }

    fun `vectors 765 and 767 loom layer limit and smithing error flag`() {
        run {
            val s = createSession()
            val loom = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4)
            loom.setItem(2, s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1, 2))))))
            loom.setItem(0, s.item("white_banner"))
            loom.setItem(1, s.item("white_dye"))
            assertTrue(ContainerClicks.button(loom, 1))
            assertEquals(s.takeHex(), "11 04 01")
            loom.setItem(3, s.item("white_banner"))
            val layers = List(LoomMenu.MAX_LAYERS) { mapOf("pattern" to 0, "color" to 0) }
            loom.setItem(0, s.item("white_banner", 1, ItemComponents(added = mapOf(LoomMenu.BANNER_PATTERNS to layers))))
            assertEquals(loom.layers(), 6)
            assertEquals(loom.selected, -1)
            assertNull(loom[3])
            s.assertNoPacket()
        }
        run {
            val s = createSession()
            val smithing = SmithingMenu(s, ContainerTestUtil.menuType("smithing"), null, 7)
            smithing.setItem(0, s.item("netherite_upgrade_smithing_template"))
            smithing.setItem(1, s.item("diamond_chestplate"))
            smithing.setItem(2, s.item("netherite_ingot"))
            assertNull(smithing[3])
            assertEquals(smithing.data[0], 0)
            assertFalse(smithing.error)
            smithing.setData(0, 1)
            assertTrue(smithing.error)
        }
    }

    fun `loom clickButton at the layer limit clears the selection and result`() {
        val s = createSession()
        val loom = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4)
        loom.setItem(2, s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1, 2))))))
        val layers = List(LoomMenu.MAX_LAYERS) { mapOf("pattern" to 0, "color" to 0) }
        loom.setItem(0, s.item("white_banner", 1, ItemComponents(added = mapOf(LoomMenu.BANNER_PATTERNS to layers))))
        loom.setItem(1, s.item("white_dye"))
        assertEquals(loom.selectable.size, 3)
        assertEquals(loom.layers(), LoomMenu.MAX_LAYERS)
        loom.clickButton(1)
        assertEquals(loom.selected, -1)
        assertNull(loom[3])
        assertEquals(loom.layers(), LoomMenu.MAX_LAYERS)
    }

    fun `vector 780 client close sends only the close packet and keeps the carried stack`() {
        val s = createSession()
        val anvil = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 3)
        s.player.items.opened = anvil
        anvil.floating = s.stone(1)
        anvil.close()
        assertEquals(s.takeHex(), "13 03")
        s.assertNoPacket()
        assertNull(s.player.items.opened)
        assertEquals(anvil.floating?.count, 1)
    }

    fun `vectors 815 and 820 merchant offers replacement and trade selection`() {
        run {
            val s = createSession()
            val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6)
            val trade = Trade(s.item("emerald"), s.item("bread"), null, true, 0, 12, 1, 0, 0f, 0)
            menu.update(List(10) { trade }, 1, 0, true, true)
            assertEquals(ContainerFormulas.MERCHANT.max(10 * 20), 61)
            menu.selected = 9
            menu.update(List(4) { trade }, 1, 0, true, true)
            assertEquals(menu.selected, 0)
            assertEquals(ContainerFormulas.MERCHANT.max(4 * 20), 0)
            menu.selected = 3
            menu.update(List(4) { trade }, 1, 0, true, true)
            assertEquals(menu.selected, 3)
            s.assertNoPacket()
        }
        run {
            val s = createSession()
            val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6)
            val trade = Trade(s.item("emerald", 5), s.item("bread"), null, true, 0, 12, 1, 0, 0f, 0)
            menu.update(List(2) { trade }, 1, 0, true, true)
            menu.setItem(0, s.item("emerald", 5))
            for (slot in 3 until 39) menu.setItem(slot, s.item("granite", 64))
            menu.selectTrade(1)
            assertEquals(s.takeHex(), "34 01")
            s.assertNoPacket()
            assertEquals(menu.selected, 1)
            assertEquals(menu[0]?.item, s.item("emerald").item)
            assertEquals(menu[0]?.count, 5)
            assertNull(menu[1])
            for (slot in 3 until 39) {
                assertEquals(menu[slot]?.item, s.item("granite").item)
                assertEquals(menu[slot]?.count, 64)
            }
        }
    }

    fun `vector 827 brewing fuel quick move ends after one move`() {
        val s = createSession()
        val blazeId = s.registries.item.getId(s.item("blaze_powder").item)
        s.player.items.recipes.propertySets = mapOf(BrewingStandMenu.REAGENT to setOf(blazeId))
        s.registries.misc.rawUpdate(mapOf("item_components" to mapOf("minecraft:blaze_powder" to mapOf("minecraft:brewing_fuel" to mapOf("uses" to 1)))), s.registries)
        val menu = BrewingStandMenu(s, ContainerTestUtil.menuType("brewing_stand"), null, 1)
        menu.setItem(4, s.item("blaze_powder", 63))
        menu.setItem(5, s.item("blaze_powder", 64))
        ContainerClicks.click(menu, 5, 0, Container.QUICK_MOVE)
        assertEquals(menu[4]?.count, 64)
        assertEquals(menu[5]?.count, 63)
        assertNull(menu[3])
        val click = s.takeClick()
        assertEquals(click.changes.keys.toSet(), setOf(4, 5))
        assertEquals(s.wireHex(click), "12 01 00 00 05 00 01 02 00 04 ${s.hashed("blaze_powder", 64)} 00 05 ${s.hashed("blaze_powder", 63)} 00")
        s.assertNoPacket()
    }

    fun `vector 843 crafting table toggle press lands in the strip`() {
        assertEquals(ContainerFormulas.imageLeft(427, 176, book = false), 125)
        assertEquals(ContainerFormulas.imageTop(240, 166), 37)
        val left = ContainerFormulas.imageLeft(427, 176, book = true)
        assertEquals(left, 202)
        val s = createSession()
        val craft = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
        craft.floating = s.stone(3)
        val outside = ContainerFormulas.outside(135.0, 75.0, left, 37, 176, 166, book = true)
        assertFalse(outside)
        assertNull(craft.slotAt(135 - left, 75 - 37))
        val input = ContainerInput(craft)
        assertFalse(input.swallowRelease)
        input.press(0, null, outside, none, 100L)
        assertFalse(input.dragging)
        s.assertNoPacket()
        input.release(0, null, outside, none)
        assertEquals(s.takeHex(), "12 01 00 FF FF 00 00 00 01 01 03 00 00")
        s.assertNoPacket()
        assertEquals(craft.floating?.count, 3)
    }

    fun `vector 844 swallowed release keeps the drag and the next release commits it`() {
        val s = createSession()
        val inv = s.player.items.inventory
        inv.floating = s.stone(2)
        val input = ContainerInput(inv)
        input.keyPress("ENTER", false, null, null, none, 50L, selection = true)
        input.swallowRelease = true
        input.keyRelease(null, none)
        s.assertNoPacket()
        input.press(0, inv.slots[36], false, none, 100L)
        input.drag(inv.slots[36])
        input.drag(inv.slots[37])
        input.release(0, inv.slots[37], false, none)
        s.assertNoPacket()
        assertFalse(input.swallowRelease)
        assertTrue(input.dragging)
        assertEquals(input.dragSlots.map { it.index }, listOf(36, 37))
        input.press(0, inv.slots[37], false, none, 400L)
        s.assertNoPacket()
        input.release(0, inv.slots[37], false, none)
        assertEquals(s.takeHex(), "12 00 00 FC 19 00 05 00 01 01 02 00 00")
        assertEquals(s.takeHex(), "12 00 00 00 24 01 05 00 01 01 02 00 00")
        assertEquals(s.takeHex(), "12 00 00 00 25 01 05 00 01 01 02 00 00")
        assertEquals(s.takeHex(), "12 00 00 FC 19 02 05 02 00 24 01 01 01 00 00 00 25 01 01 01 00 00 00")
        s.assertNoPacket()
        assertEquals(inv[36]?.count, 1)
        assertEquals(inv[37]?.count, 1)
        assertNull(inv.floating)
    }

    fun `vector 845 swallowed right release changes nothing and the next release is normal`() {
        val s = createSession()
        val inv = s.player.items.inventory
        inv.floating = s.stone(3)
        val input = ContainerInput(inv)
        input.press(0, inv.slots[36], false, none, 100L)
        input.swallowRelease = true
        input.release(1, null, outside = true, none)
        s.assertNoPacket()
        assertFalse(input.swallowRelease)
        assertTrue(input.dragging)
        assertEquals(input.dragButton, 0)
        assertEquals(inv.floating?.count, 3)
        input.release(0, inv.slots[36], false, none)
        assertEquals(s.takeHex(), "12 00 00 00 24 00 00 01 00 24 01 01 03 00 00 00")
        s.assertNoPacket()
        assertEquals(inv[36]?.count, 3)
        assertNull(inv.floating)
    }
}
