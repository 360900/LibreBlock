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

import org.libreblock.data.container.Container
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerInput
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeMenu
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemsS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.test.testInfiniteMaterials
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.nio.file.Files

/** ui/creative-inventory: set creative mode slot (rules 47 to 53). */
@Test(groups = ["creative"])
class CreativeInventorySyncTest {

    private fun hex(text: String) = text.split(' ').map { it.toInt(16).toByte() }.toByteArray()

    private fun PlaySession.sent(): List<String> {
        val type = DefaultPackets.C2S[ProtocolStates.PLAY]!!["set_creative_mode_slot"]!!
        val id = Versions["26.4"]!!.c2s[ProtocolStates.PLAY, type]
        val out = ArrayList<String>()
        while (true) {
            val packet = (connection as TestNetwork).take() ?: break
            val buffer = PlayOutByteBuffer(this)
            buffer.writeVarInt(id)
            (packet as PlayC2SPacket).write(buffer)
            out += buffer.toArray().joinToString(" ") { "%02X".format(it) }
        }
        return out
    }

    private fun session(): PlaySession = CreativeTestUtil.session().also { it.sent() }

    private val PlaySession.sync get() = player.items.creative.sync
    private val PlaySession.inventory get() = player.items.inventory

    private fun PlaySession.setSlot(container: Int, slot: Int, stack: String, revision: Int = 0) {
        val item = registries.item.getId(registries.stack(stack).item)
        val bytes = byteArrayOf(container.toByte(), revision.toByte(), 0, slot.toByte(), 1, item.toByte(), 0, 0)
        ContainerItemS2CP(PlayInByteBuffer(bytes, this)).handle(this)
    }

    fun `broadcast sends changed slots`() {
        val session = session()
        session.sync.attach()
        session.inventory.items[36] = session.registries.stack("stone")
        session.sync.broadcast()
        assertEquals(session.sent(), listOf("39 00 24 01 01 00 00"))
        session.sync.broadcast()
        assertEquals(session.sent(), emptyList<String>())
        session.inventory.items[36] = null
        session.sync.broadcast()
        assertEquals(session.sent(), listOf("39 00 24 00"))
    }

    fun `first open after join sends every non-empty slot`() {
        val session = session()
        session.inventory.items[36] = session.registries.stack("stone")
        session.sync.attach()
        assertEquals(session.sent(), listOf("39 00 24 01 01 00 00"))
        session.sync.detach()
        session.sync.attach()
        assertEquals(session.sent(), emptyList<String>())
        session.player.items.reset()
        session.inventory.items[36] = session.registries.stack("stone")
        session.sync.attach()
        assertEquals(session.sent(), listOf("39 00 24 01 01 00 00"))
    }

    fun `items the release of the server lacks are neither offered nor sent`() {
        val session = session()
        (session.connection as TestNetwork).serverProtocol = 774
        ViaTranslation.prepare(session.connection.serverProtocol)
        val creative = session.player.items.creative
        creative.update(false)
        val offered = creative.contents!![CreativeTabs.SEARCH].items.map { it.id }.toSet()
        assertFalse("sulfur" in offered)
        assertTrue("stone" in offered && "copper_spear" in offered)

        assertFalse(session.sync.send(38, session.registries.stack("sulfur")))
        assertTrue(session.sync.send(38, session.registries.stack("stone")))
        assertEquals(session.sent(), listOf("39 00 26 01 01 00 00"))

        val hotbars = SavedHotbars(Files.createTempDirectory("libreblock-hotbar").resolve("hotbar.nbt"))
        hotbars.set(0, List(SavedHotbars.SLOTS) { if (it == 0) session.registries.stack("sulfur") else session.registries.stack("stone") }, session.registries)
        assertEquals(creative.hotbarEntries(hotbars, "C", List(9) { "$it" }).take(2).map { it?.id }, listOf(null, "stone"))
        creative.loadHotbar(0, hotbars)
        assertNull(session.inventory.getHotbarSlot(0))
        assertEquals(session.inventory.getHotbarSlot(1)?.id, "stone")

        (session.connection as TestNetwork).serverProtocol = ProtocolDefinition.PROTOCOL_VERSION
        assertTrue(creative.update(false))
        assertTrue("sulfur" in creative.contents!![CreativeTabs.SEARCH].items.map { it.id })
    }

    /** Releases before 1.13 share their numeric ids, so an id alone does not tell there. */
    fun `items the servers before 1_13 lack are known`() {
        val registries = session().registries
        fun has(protocol: Int, item: String) = ViaTranslation.hasItem(protocol, registries.item.getId(registries.stack(item).item))
        for (protocol in listOf(340, 110, 47)) {
            ViaTranslation.prepare(protocol)
            for (item in listOf("stone", "granite", "potion", "enchanted_book", "zombie_spawn_egg", "player_head", "red_bed", "white_banner", "oak_door")) {
                assertTrue(has(protocol, item), "$item on protocol $protocol")
            }
            assertFalse(has(protocol, "kelp"), "kelp on protocol $protocol")
        }
        val newer = listOf("red_concrete", "shulker_box", "white_shulker_box", "totem_of_undying", "magma_block")
        for (item in newer + listOf("shield", "elytra")) assertTrue(has(340, item), "$item on 1.12.2")
        assertEquals(newer.filter { has(110, it) }, emptyList<String>())
        for (item in listOf("shield", "elytra", "tipped_arrow")) assertTrue(has(110, item), "$item on 1.9.4")
        assertTrue(has(110, "end_crystal"))
        assertEquals((newer + listOf("shield", "elytra", "tipped_arrow", "purpur_block", "end_crystal")).filter { has(47, it) }, emptyList<String>())
        ViaTranslation.prepare(210)
        assertEquals(listOf(210, 110, 47).filter { has(it, "structure_block") }, listOf(210))
    }

    fun `drop throttle`() {
        val session = session()
        val menu = CreativeMenu(session, session.inventory)
        session.sync.attach()
        menu.floating = session.registries.stack("stone")
        menu.creativeClick(null, 0, Container.PICKUP, outside = true)
        assertEquals(session.sent(), listOf("39 FF FF 01 01 00 00"))
        assertEquals(session.sync.throttle, 20)
        assertNull(menu.floating)

        session.sync.throttle = 1270
        menu.floating = session.registries.stack("stone")
        menu.creativeClick(null, 0, Container.PICKUP, outside = true)
        assertEquals(session.sync.throttle, 1290)
        assertEquals(session.sent().size, 1)

        session.sync.throttle = 1280
        val carried = session.registries.stack("stone")
        menu.floating = carried
        menu.creativeClick(null, 0, Container.PICKUP, outside = true)
        assertEquals(session.sent(), emptyList<String>())
        assertEquals(menu.floating, carried)

        session.sync.throttle = 1
        session.sync.tick()
        assertEquals(session.sync.throttle, 1)
        session.world.loaded = true
        session.sync.tick()
        session.sync.tick()
        assertEquals(session.sync.throttle, 0)
    }

    fun `64 creative drops in one tick fill the throttle`() {
        val session = session()
        session.world.loaded = true
        val stone = session.registries.stack("stone")
        repeat(64) { assertTrue(session.sync.drop(stone)) }
        assertEquals(session.sync.throttle, 1280)
        assertFalse(session.sync.drop(stone))
        session.sync.tick()
        assertEquals(session.sync.throttle, 1279)
        assertTrue(session.sync.drop(stone))
    }

    fun `drop is refused while another container screen is open`() {
        val session = session()
        val menu = CreativeMenu(session, session.inventory)
        session.sync.attach()
        session.sent()
        session.player.items.opened = session.inventory
        val carried = session.registries.stack("stone")
        menu.floating = carried
        menu.creativeClick(null, 0, Container.PICKUP, outside = true)
        assertEquals(session.sent(), emptyList<String>())
        assertSame(menu.floating, carried)

        session.player.items.opened = menu
        menu.creativeClick(null, 0, Container.PICKUP, outside = true)
        assertEquals(session.sent(), listOf("39 FF FF 01 01 00 00"))
        assertNull(menu.floating)
    }

    fun `slot sends need the item features enabled`() {
        val session = session()
        session.features = emptySet()
        assertFalse(session.sync.send(36, session.registries.stack("stone")))
        assertEquals(session.sent(), emptyList<String>())
        session.features = setOf(minecraft("vanilla"))
        assertTrue(session.sync.send(36, session.registries.stack("stone")))
        assertEquals(session.sent(), listOf("39 00 24 01 01 00 00"))
    }

    fun `no infinite materials sends nothing`() {
        val session = session()
        session.player.abilities = session.player.abilities.copy(infiniteMaterials = false)
        session.inventory.items[36] = session.registries.stack("stone")
        session.sync.attach()
        assertEquals(session.sent(), emptyList<String>())
        session.player.abilities = session.player.abilities.copy(infiniteMaterials = true)
        session.sync.broadcast()
        assertEquals(session.sent(), emptyList<String>())
        session.sync.drop(session.registries.stack("stone"))
        assertEquals(session.sent().size, 1)
    }

    fun `set slot is echoed back while the screen is open`() {
        val session = session()
        session.sync.attach()
        session.setSlot(0, 36, "stone")
        assertEquals(session.sent(), listOf("39 00 24 01 01 00 00"))
        session.sync.detach()
        session.setSlot(0, 37, "stone")
        assertEquals(session.sent(), emptyList<String>())
    }

    fun `set slot outside the menu is a handling error while the screen is open`() {
        val session = session()
        session.setSlot(5, 46, "stone")
        session.sync.attach()
        expectThrows(IllegalArgumentException::class.java) { session.setSlot(5, 46, "stone") }
    }

    fun `load hotbar`() {
        val session = session()
        val hotbars = SavedHotbars(Files.createTempDirectory("hotbars").resolve("hotbar.nbt"))
        hotbars.set(0, listOf(session.registries.stack("stone")), session.registries)
        session.player.items.creative.loadHotbar(0, hotbars)
        assertEquals(session.sent(), listOf("39 00 24 01 01 00 00") + (0x25..0x2C).map { "39 00 %02X 00".format(it) })
        session.sync.attach()
        assertEquals(session.sent(), emptyList<String>())
    }

    fun `shift click on the inventory tab moves like the player inventory`() {
        val session = session()
        session.inventory.items[36] = session.registries.stack("stone").copy(count = 5)
        val menu = CreativeMenu(session, session.inventory)
        menu.selectTab(CreativeTabs.INVENTORY)
        session.sync.attach()
        session.sent()

        menu.creativeClick(31, 0, Container.QUICK_MOVE)
        assertNull(session.inventory.items[36])
        assertEquals(session.inventory.items[9]?.count, 5)
        assertEquals(session.sent(), listOf("39 00 09 05 01 00 00", "39 00 24 00"))

        menu.creativeClick(4, 0, Container.QUICK_MOVE)
        assertNull(session.inventory.items[9])
        assertEquals(session.inventory.items[36]?.count, 5)
        assertEquals(session.sent(), listOf("39 00 09 00", "39 00 24 05 01 00 00"))

        session.inventory.items[45] = session.registries.stack("stone")
        session.sync.broadcast()
        session.sent()
        menu.creativeClick(40, 0, Container.QUICK_MOVE)
        assertNull(session.inventory.items[45])
        assertEquals(session.inventory.items[36]?.count, 6)
        CreativeInventory.selected = CreativeTabs.DEFAULT
    }

    fun `destroy with shift leaves the copy`() {
        val session = session()
        session.inventory.items[36] = session.registries.stack("stone")
        session.sync.attach()
        session.sent()
        session.sync.destroyAll()
        session.sent()
        assertNull(session.inventory.items[36])
        session.sync.broadcast()
        assertEquals(session.sent(), listOf("39 00 24 00"))
    }

    fun `a mouse drag over the hotbar row distributes the carried stack and broadcasts at its end`() {
        val session = session()
        session.player.testInfiniteMaterials()
        val menu = CreativeMenu(session, session.inventory)
        menu.selectTab(CreativeTabs.BUILDING_BLOCKS)
        session.sync.attach()
        session.sent()
        val input = ContainerInput(menu) { slot, button, mode -> menu.creativeClick(slot, button, mode) }
        val hotbar = menu.slots.filterIsInstance<CreativeMenu.WrappedSlot>()
        val grid = menu.slots.first { it is CreativeMenu.CreativeGridSlot }

        menu.floating = session.registries.stack("stone").copy(count = 64)
        input.press(0, hotbar[0], outside = false, ContainerInput.Modifiers(), 100L)
        assertEquals(session.sent(), emptyList<String>())
        for (slot in hotbar.take(4) + grid) input.drag(slot)
        input.release(0, hotbar[3], outside = false, ContainerInput.Modifiers())
        assertEquals((36..39).map { session.inventory.items[it]?.count }, listOf(16, 16, 16, 16))
        assertNull(menu.floating)
        assertEquals(session.sent(), (0x24..0x27).map { "39 00 %02X 10 01 00 00".format(it) })

        menu.floating = session.registries.stack("stone")
        input.press(2, hotbar[4], outside = false, ContainerInput.Modifiers(), 1000L, pickItem = true)
        for (slot in hotbar.subList(4, 6)) input.drag(slot)
        input.release(2, hotbar[5], outside = false, ContainerInput.Modifiers(), pickItem = true)
        assertEquals((40..41).map { session.inventory.items[it]?.count }, listOf(64, 64))
        assertNull(menu.floating)
        assertEquals(session.sent(), listOf("39 00 28 40 01 00 00", "39 00 29 40 01 00 00"))
        CreativeInventory.selected = CreativeTabs.DEFAULT
    }

    fun `drop key on an inventory tab slot with a carried stack still drops from the slot`() {
        val session = session()
        session.inventory.items[36] = session.registries.stack("stone").copy(count = 5)
        val menu = CreativeMenu(session, session.inventory)
        session.sync.attach()
        session.sent()
        menu.selectTab(CreativeTabs.INVENTORY)
        menu.floating = session.registries.stack("dirt").copy(count = 3)
        menu.creativeClick(menu.slots.single { (it as? CreativeMenu.WrappedSlot)?.wrapped?.index == 36 }, 0, Container.THROW, outside = false)
        assertEquals(session.sent(), listOf("39 FF FF 01 01 00 00", "39 00 24 04 01 00 00"))
        assertEquals(menu.floating?.id, "dirt")
        assertEquals(menu.floating?.count, 3)
        CreativeInventory.selected = CreativeTabs.DEFAULT
    }

    fun `set slot for another container changes no slot while creative is open`() {
        val session = session()
        session.sync.attach()
        session.inventory.serverRevision = 3
        session.setSlot(5, 36, "stone", revision = 7)
        assertEquals(session.sent(), emptyList<String>())
        assertNull(session.inventory.items[36])
        assertEquals(session.inventory.serverRevision, 3)
    }

    fun `set slot for window 0 is echoed back when it differs from the last-broadcast copy`() {
        val session = session()
        session.sync.attach()
        session.setSlot(0, 36, "stone", revision = 7)
        assertEquals(session.inventory.items[36]?.id, "stone")
        assertEquals(session.inventory.serverRevision, 7)
        assertEquals(session.sent(), listOf("39 00 24 01 01 00 00"))
        session.setSlot(0, 36, "stone")
        assertEquals(session.sent(), emptyList<String>())
    }

    fun `set slot without infinite materials updates the last-broadcast copy but sends nothing`() {
        val session = session()
        session.sync.attach()
        session.player.testInfiniteMaterials(false)
        session.setSlot(0, 36, "stone")
        assertEquals(session.sent(), emptyList<String>())
        session.player.testInfiniteMaterials()
        session.sync.broadcast()
        assertEquals(session.sent(), emptyList<String>())
    }

    fun `set content of window 0 replaces the carried stack shared with the creative picker`() {
        val session = session()
        val menu = CreativeMenu(session, session.inventory)
        val item = session.registries.item.getId(session.registries.stack("stone").item)
        ContainerItemsS2CP(PlayInByteBuffer(byteArrayOf(0, 0, 0, 1, item.toByte(), 0, 0), session)).handle(session)
        assertEquals(menu.floating?.id, "stone")
        menu.floating = null
        assertNull(session.inventory.floating)
    }

    fun `drop key on an inventory tab slot sends the remainder without updating the copy`() {
        val session = session()
        session.inventory.items[36] = session.registries.stack("stone").copy(count = 5)
        val menu = CreativeMenu(session, session.inventory)
        session.sync.attach()
        session.sent()
        menu.selectTab(CreativeTabs.INVENTORY)
        menu.creativeClick(menu.slots.single { (it as? CreativeMenu.WrappedSlot)?.wrapped?.index == 36 }, 0, Container.THROW, outside = false)
        assertEquals(session.sent(), listOf("39 FF FF 01 01 00 00", "39 00 24 04 01 00 00"))
        session.sync.broadcast()
        assertEquals(session.sent(), listOf("39 00 24 04 01 00 00"))
        menu.selectTab(CreativeTabs.BUILDING_BLOCKS)
        menu.creativeClick(menu.slots.single { (it as? CreativeMenu.WrappedSlot)?.wrapped?.index == 36 }, 1, Container.THROW, outside = false)
        assertEquals(session.sent(), listOf("39 FF FF 04 01 00 00", "39 00 24 00"))
        session.sync.broadcast()
        assertEquals(session.sent(), emptyList<String>())
        CreativeInventory.selected = CreativeTabs.DEFAULT
    }
}
