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
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.ChestMenu
import org.libreblock.data.container.types.HorseMenu
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.input.interaction.InteractionSpecUtil
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.protocol.network.network.client.netty.exceptions.ciritical.InvalidPacketDataError
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.player.HotbarSlotC2SP
import org.libreblock.data.world.World
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.InitializeS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.container.CloseContainerS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemsS2CP
import org.libreblock.protocol.packets.s2c.play.container.SetCursorItemS2CP
import org.libreblock.protocol.packets.s2c.play.container.SetPlayerInventoryS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityEquipmentS2CP
import org.libreblock.protocol.packets.s2c.play.entity.player.HotbarSlotS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.util.UUID

/** inventory/player-slots: the packets that write the player inventory and its menus. */
@Test(groups = ["player_slots"])
class PlayerSlotsPacketTest {
    private val PlaySession.inventory get() = player.items.inventory

    private fun session(): PlaySession = CreativeTestUtil.session().also { it.sent() }
    private fun PlaySession.sent() = generateSequence { (connection as TestNetwork).take() }.toList()
    private fun PlaySession.stack(id: String, count: Int = 1) = ItemStack(registries.item[minecraft(id)]!!, count)
    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    private fun PlaySession.setSlot(window: Int, state: Int, slot: Int, stack: ItemStack?) = ContainerItemS2CP(buffer { writeVarInt(window); writeVarInt(state); writeShort(slot); writeItemStack(stack) }).handle(this)
    private fun PlaySession.setContent(window: Int, state: Int, items: List<ItemStack?>, carried: ItemStack?) = ContainerItemsS2CP(buffer { writeVarInt(window); writeVarInt(state); writeVarInt(items.size); items.forEach(::writeItemStack); writeItemStack(carried) }).handle(this)
    private fun PlaySession.setInventory(slot: Int, stack: ItemStack?) = SetPlayerInventoryS2CP(buffer { writeVarInt(slot); writeItemStack(stack) }).handle(this)
    private fun PlaySession.setCursor(stack: ItemStack?) = SetCursorItemS2CP(buffer { writeItemStack(stack) }).handle(this)
    private fun PlaySession.heldSlot(slot: Int) = HotbarSlotS2CP(buffer { writeVarInt(slot) }).handle(this)
    private fun PlaySession.equipment(entity: Int, vararg entries: Pair<Int, ItemStack?>) = EntityEquipmentS2CP(buffer { writeVarInt(entity); for ((slot, stack) in entries) { writeByte(slot); writeItemStack(stack) } })

    private fun PlaySession.chest(id: Int = 1): ChestMenu {
        val chest = ChestMenu(this, registries.containerType[minecraft("generic_9x3")]!!, null, id, 3)
        player.items.containers[id] = chest
        player.items.opened = chest
        return chest
    }

    private fun assertStack(actual: ItemStack?, id: String?, count: Int = 1) = assertEquals(actual?.let { it.item.identifier.path to it.count }, id?.let { it to count })

    fun `a server close removes the open menu whatever its window id, without a close packet`() {
        for (window in listOf(0, 1, 2, 7)) {
            val session = session()
            val stale = session.chest(1)
            session.chest(2)
            CloseContainerS2CP(session.buffer { writeVarInt(window) }).handle(session)
            assertNull(session.player.items.opened, "window $window")
            assertNull(session.player.items.containers[2], "window $window")
            assertEquals(session.player.items.containers[1], if (window == 1) null else stale, "window $window")
            assertSame(session.player.items.containers[0], session.inventory, "window $window")
            assertEquals(session.sent(), emptyList<Any>())
        }
    }

    /** Seen on 1.16.5: its answer to the last click was still on its way when the inventory was closed. */
    fun `a cursor stack sent before the server read the close does not come back`() {
        for ((protocol, kept) in listOf(47 to false, 754 to false, 755 to true)) {
            for (send in listOf<PlaySession.(ItemStack?) -> Unit>({ setContent(0, 1, emptyList(), it) }, { setCursor(it) })) {
                val session = session()
                (session.connection as TestNetwork).serverProtocol = protocol
                session.player.items.opened = session.inventory
                session.send(session.stack("iron_ingot", 11))
                assertStack(session.inventory.floating, "iron_ingot", 11)

                session.inventory.close()
                session.send(session.stack("iron_ingot", 11))
                assertEquals(session.inventory.floating != null, kept, "$protocol")
            }
        }
    }

    fun `set player inventory writes the backing index`() {
        val session = session()
        val inventory = session.inventory
        session.setInventory(38, session.stack("iron_chestplate"))
        session.setInventory(41, session.stack("leather_horse_armor"))
        session.setInventory(42, session.stack("saddle"))
        assertStack(inventory.items[6], "iron_chestplate")
        assertStack(inventory[EquipmentSlots.CHEST], "iron_chestplate")
        assertStack(inventory.getInventoryItem(41), "leather_horse_armor")
        assertStack(session.player.equipment[EquipmentSlots.BODY], "leather_horse_armor")
        assertStack(inventory.getInventoryItem(42), "saddle")
        assertStack(session.player.equipment[EquipmentSlots.SADDLE], "saddle")
        assertEquals(inventory.items.slots.keys, setOf(6))

        session.setInventory(43, session.stack("stone"))
        session.setInventory(1000, session.stack("stone"))
        assertEquals(inventory.items.slots.keys, setOf(6))
        expectThrows(IllegalArgumentException::class.java) { session.setInventory(-1, session.stack("stone")) }

        session.setInventory(42, null)
        assertNull(inventory.getInventoryItem(42))
        for (backing in 0 until PlayerSlots.SIZE) session.setInventory(backing, session.stack("stone", backing + 1))
        for (backing in 0 until PlayerSlots.SIZE) assertStack(inventory.getInventoryItem(backing), "stone", backing + 1)
        for (menu in 5 until PlayerSlots.MENU_SIZE) assertStack(inventory.items[menu], "stone", PlayerSlots.backing(menu)!! + 1)
    }

    fun `set player inventory leaves the state id, the pop time and the change counter`() {
        val session = session()
        val inventory = session.inventory
        inventory.serverRevision = 4
        val changes = inventory.changes
        session.setInventory(0, session.stack("stone", 2))
        assertStack(inventory.items[36], "stone", 2)
        assertSame(session.player.equipment[EquipmentSlots.MAIN_HAND], inventory.items[36])
        assertEquals(inventory.items[36]!!.popTime, 0)
        assertEquals(inventory.serverRevision, 4)
        assertEquals(inventory.changes, changes)
        assertEquals(session.sent(), emptyList<Any>())
    }

    fun `set player inventory shows in the open menu`() {
        val session = session()
        val chest = session.chest()
        val changes = session.inventory.changes
        session.setInventory(0, session.stack("apple"))
        session.setInventory(20, session.stack("stone"))
        session.setInventory(39, session.stack("iron_helmet"))
        assertStack(chest[54], "apple")
        assertStack(chest[38], "stone")
        assertEquals(chest.slots.filter { it.stack != null }.map { it.index }, listOf(38, 54))
        assertEquals(session.inventory.changes, changes)
        assertEquals(chest.serverRevision, 0)
    }

    fun `set equipment on the local player`() {
        val session = session()
        session.world.entities.add(7, null, session.player)
        session.player.items.hotbar = 3
        session.equipment(7, 0x80 to session.stack("stone"), 0x81 to session.stack("shield"), 0x05 to session.stack("diamond_helmet")).handle(session)
        val inventory = session.inventory
        assertStack(inventory.getInventoryItem(3), "stone")
        assertStack(inventory.items[39], "stone")
        assertStack(inventory.getInventoryItem(40), "shield")
        assertStack(inventory.items[45], "shield")
        assertStack(inventory.getInventoryItem(39), "diamond_helmet")
        assertStack(inventory.items[5], "diamond_helmet")
        assertStack(session.player.equipment[EquipmentSlots.MAIN_HAND], "stone")
        assertEquals(session.sent(), emptyList<Any>())

        session.equipment(7, 0x86 to session.stack("leather_horse_armor"), 0x87 to session.stack("saddle"), 0x00 to null).handle(session)
        assertStack(inventory.getInventoryItem(41), "leather_horse_armor")
        assertStack(inventory.getInventoryItem(42), "saddle")
        assertNull(inventory.getInventoryItem(3))
        assertNull(session.player.equipment[EquipmentSlots.MAIN_HAND])
        session.equipment(99, 0x00 to session.stack("stone")).handle(session)
        assertNull(inventory.getInventoryItem(3))
    }

    fun `set equipment applies repeated entries in packet order`() {
        val session = session()
        session.world.entities.add(7, null, session.player)
        val writes = mutableListOf<String>()
        session.inventory.items::slots.observeMap(this) { change ->
            for ((slot, stack) in change.adds) if (slot == 36 || slot == 5) writes += "$slot ${stack.item.identifier.path}"
        }
        session.equipment(7, 0x80 to session.stack("stone"), 0x85 to session.stack("iron_helmet"), 0x00 to session.stack("dirt")).handle(session)
        assertEquals(writes, listOf("36 stone", "5 iron_helmet", "36 dirt"))
        assertStack(session.inventory.getInventoryItem(0), "dirt")
        assertStack(session.inventory.getInventoryItem(39), "iron_helmet")
    }

    fun `set equipment wire ids`() {
        val session = session()
        session.world.entities.add(7, null, session.player)
        for ((id, slot) in EquipmentSlots.VALUES.withIndex()) {
            session.equipment(7, id to session.stack("stone", id + 1)).handle(session)
            assertStack(session.inventory[slot], "stone", id + 1)
        }
        expectThrows(InvalidPacketDataError::class.java) { session.equipment(1, 0x08 to null) }
        expectThrows(InvalidPacketDataError::class.java) { session.equipment(1, 0x80 to null, 0x7F to null) }
    }

    fun `set held slot is echoed on the next tick`() {
        val player = InteractionSpecUtil.create()
        val session = player.session
        val hotbar = session.camera.interactions.hotbar
        assertEquals(player.clientTick(), emptyList<Any>())
        session.heldSlot(5)
        assertEquals(player.items.hotbar, 5)
        assertEquals(hotbar.sent, 0)
        assertEquals(player.clientTick().map { (it as HotbarSlotC2SP).slot }, listOf(5))
        assertEquals(hotbar.sent, 5)
        assertEquals(player.clientTick(), emptyList<Any>())
    }

    fun `set held slot outside the hotbar is ignored`() {
        val player = InteractionSpecUtil.create()
        val session = player.session
        session.heldSlot(4)
        player.clientTick()
        session.heldSlot(9)
        session.heldSlot(-1)
        assertEquals(player.items.hotbar, 4)
        assertEquals(player.clientTick(), emptyList<Any>())
    }

    fun `respawn selects slot 0 and keeps the last sent slot`() {
        val player = InteractionSpecUtil.create()
        val session = player.session
        val hotbar = session.camera.interactions.hotbar
        session.heldSlot(4)
        player.clientTick()
        player.items.reset()
        assertEquals(player.items.hotbar, 0)
        assertEquals(hotbar.sent, 4)
        assertEquals(player.clientTick().map { (it as HotbarSlotC2SP).slot }, listOf(0))

        session.heldSlot(4)
        player.clientTick()
        player.items.reset()
        session.heldSlot(4)
        assertEquals(player.clientTick(), emptyList<Any>())
    }

    fun `login resets the last sent slot`() {
        val session = PlayPacketTestUtil.session()
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        val hotbar = session.camera.interactions.hotbar
        session.heldSlot(3)
        hotbar.sync()
        assertEquals(hotbar.sent, 3)
        val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"
        read(session, "00 00 00 01 00 01 $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP).handle(session)
        assertEquals(hotbar.sent, 0)
        session.sent()
        hotbar.sync()
        assertEquals(session.sent(), emptyList<Any>())
        session.heldSlot(3)
        hotbar.sync()
        assertEquals(session.sent().map { (it as HotbarSlotC2SP).slot }, listOf(3))
    }

    fun `set slot of window 0 pops grown hotbar and offhand stacks`() {
        val session = session()
        val inventory = session.inventory
        inventory.items[36] = session.stack("stone")
        inventory.items[37] = session.stack("stone", 2)
        session.setSlot(0, 1, 36, session.stack("dirt", 2))
        session.setSlot(0, 1, 37, session.stack("dirt"))
        session.setSlot(0, 1, 45, session.stack("shield"))
        session.setSlot(0, 1, 9, session.stack("stone"))
        assertEquals(listOf(36, 37, 45, 9).map { inventory.items[it]!!.popTime }, listOf(5, 0, 5, 0))
        assertStack(inventory.getInventoryItem(0), "dirt", 2)
        assertStack(inventory.getInventoryItem(1), "dirt")
        assertStack(inventory.getInventoryItem(40), "shield")
        assertStack(inventory.getInventoryItem(9), "stone")

        session.setSlot(0, 1, 36, session.stack("dirt", 2))
        assertEquals(inventory.items[36]!!.popTime, 0)
        session.setSlot(0, 1, 44, session.stack("stone"))
        repeat(3) { inventory.tick() }
        assertEquals(listOf(44, 45).map { inventory.items[it]!!.popTime }, listOf(2, 2))
        repeat(3) { inventory.tick() }
        assertEquals(listOf(44, 45).map { inventory.items[it]!!.popTime }, listOf(0, 0))
        session.setSlot(0, 1, 45, null)
        assertNull(inventory.getInventoryItem(40))
    }

    fun `set slot and set content of window 0 write equipment, offhand and crafting grid by menu slot`() {
        val session = session()
        val inventory = session.inventory
        val armor = mapOf(5 to "diamond_helmet", 6 to "iron_chestplate", 7 to "golden_leggings", 8 to "leather_boots")
        for ((slot, id) in armor) session.setSlot(0, 1, slot, session.stack(id))
        session.setSlot(0, 1, 45, session.stack("shield"))
        for (slot in 1..4) session.setSlot(0, 1, slot, session.stack("stone", slot))
        for ((slot, id) in armor) assertStack(inventory.getInventoryItem(44 - slot), id)
        assertStack(inventory[EquipmentSlots.HEAD], "diamond_helmet")
        assertStack(inventory[EquipmentSlots.CHEST], "iron_chestplate")
        assertStack(inventory[EquipmentSlots.LEGS], "golden_leggings")
        assertStack(inventory[EquipmentSlots.FEET], "leather_boots")
        assertStack(inventory[EquipmentSlots.OFF_HAND], "shield")
        for (slot in 1..4) assertStack(inventory[slot], "stone", slot)
        for (backing in 0 until PlayerSlots.STORAGE) assertNull(inventory.getInventoryItem(backing))

        session.setContent(0, 2, List(46) { if (it in 1..8 || it == 45) session.stack("dirt", it) else null }, null)
        for (menu in 5..8) assertStack(inventory.getInventoryItem(44 - menu), "dirt", menu)
        assertStack(inventory.getInventoryItem(PlayerSlots.OFFHAND), "dirt", 45)
        for (slot in 1..4) assertStack(inventory[slot], "dirt", slot)
        for (backing in 0 until PlayerSlots.STORAGE) assertNull(inventory.getInventoryItem(backing))
    }

    fun `set slot of window 0 while a chest is open`() {
        val session = session()
        val chest = session.chest()
        session.setSlot(0, 7, 5, session.stack("iron_helmet"))
        assertStack(session.inventory.getInventoryItem(39), "iron_helmet")
        assertEquals(session.inventory.items[5]!!.popTime, 0)
        assertEquals(session.inventory.serverRevision, 7)
        assertEquals(chest.serverRevision, 0)
        assertEquals(chest.items.slots.keys, emptySet<Int>())

        session.setSlot(0, 8, 36, session.stack("stone"))
        assertStack(chest[54], "stone")
        assertEquals(session.inventory.items[36]!!.popTime, 5)
    }

    fun `set slot of the open chest writes its player block`() {
        val session = session()
        val chest = session.chest()
        val changes = session.inventory.changes
        session.setSlot(1, 3, 54, session.stack("apple"))
        assertStack(session.inventory.getInventoryItem(0), "apple")
        assertSame(session.inventory.items[36], chest[54])
        assertEquals(chest.serverRevision, 3)
        assertEquals(session.inventory.serverRevision, 0)
        assertEquals(chest[54]!!.popTime, 0)
        assertEquals(session.inventory.changes, changes + 1)

        session.setSlot(1, 4, 38, session.stack("stone"))
        assertStack(session.inventory.getInventoryItem(20), "stone")
        session.setSlot(1, 5, 0, session.stack("dirt"))
        assertEquals(session.inventory.items.slots.keys, setOf(20, 36))
        assertEquals(session.inventory.changes, changes + 2)
        session.setSlot(1, 6, 54, null)
        assertNull(session.inventory.getInventoryItem(0))
    }

    fun `set slot bounds and other windows`() {
        val session = session()
        expectThrows(IllegalArgumentException::class.java) { session.setSlot(0, 1, -1, session.stack("stone")) }
        expectThrows(IllegalArgumentException::class.java) { session.setSlot(0, 1, 46, session.stack("stone")) }
        for (window in listOf(1, -1, -2)) session.setSlot(window, 9, -1, session.stack("stone"))
        assertNull(session.inventory.floating)
        assertEquals(session.inventory.serverRevision, 0)

        val chest = session.chest()
        expectThrows(IllegalArgumentException::class.java) { session.setSlot(1, 1, -1, session.stack("stone")) }
        expectThrows(IllegalArgumentException::class.java) { session.setSlot(1, 1, 63, session.stack("stone")) }
        session.setSlot(2, 9, 0, session.stack("stone"))
        session.setSlot(-2, 9, 0, session.stack("stone"))
        assertEquals(chest.items.slots.keys, emptySet<Int>())
        assertEquals(chest.serverRevision, 0)
        assertEquals(session.inventory.items.slots.keys, emptySet<Int>())

        session.player.items.creative.sync.attach()
        for (window in listOf(0, 1, 2, -1, -2)) expectThrows(IllegalArgumentException::class.java) { session.setSlot(window, 1, 46, session.stack("stone")) }
        expectThrows(IllegalArgumentException::class.java) { session.setSlot(-1, 1, -1, session.stack("stone")) }
    }

    fun `the change counter grows on menu slots 5 to 45 only`() {
        val session = session()
        val inventory = session.inventory
        val changes = inventory.changes
        for (slot in 0..4) session.setSlot(0, 1, slot, session.stack("stone"))
        assertEquals(inventory.changes, changes)
        session.setSlot(0, 1, 5, session.stack("iron_helmet"))
        session.setSlot(0, 1, 45, session.stack("shield"))
        assertEquals(inventory.changes, changes + 2)
        session.setSlot(0, 1, 9, null)
        session.setSlot(0, 1, 45, session.stack("shield"))
        assertEquals(inventory.changes, changes + 4)
        session.chest()
        session.setSlot(1, 1, 27, null)
        session.setSlot(1, 1, 0, null)
        assertEquals(inventory.changes, changes + 5)
    }

    fun `a write from another thread during a chest set slot still counts`() {
        val session = session()
        val inventory = session.inventory
        val chest = session.chest()
        val changes = inventory.changes
        var other: Thread? = null
        inventory.items::slots.observeMap(this) {
            if (other != null) return@observeMap
            val thread = Thread { inventory.items[10] = session.stack("dirt") }.apply { start() }
            other = thread
            val end = System.nanoTime() + 10_000_000_000L
            while (thread.state == Thread.State.NEW || thread.state == Thread.State.RUNNABLE) {
                check(System.nanoTime() < end) { "the other write neither waited nor finished" }
                Thread.sleep(1)
            }
        }
        session.setSlot(1, 1, 27, session.stack("stone"))
        other!!.join(5000)
        assertStack(chest[27], "stone")
        assertStack(inventory.items[10], "dirt")
        assertEquals(inventory.changes, changes + 2)
    }

    fun `short set content of window 0`() {
        val session = session()
        val inventory = session.inventory
        val chest = session.chest()
        chest.floating = session.stack("dirt")
        inventory.items[45] = session.stack("shield")
        for (slot in 0..20) inventory.items[slot] = session.stack("dirt")
        session.setContent(0, 9, List(10) { null }, session.stack("stone"))
        assertEquals(inventory.items.slots.keys, (10..20).toSet() + 45)
        assertStack(inventory.items[45], "shield")
        assertEquals(inventory.items[45]!!.popTime, 0)
        assertStack(inventory.floating, "stone")
        assertStack(chest.floating, "dirt")
        assertEquals(inventory.serverRevision, 9)
        assertEquals(chest.serverRevision, 0)

        session.setContent(0, 10, List(46) { session.stack("stone", it + 1) }, null)
        assertNull(inventory.floating)
        for (slot in 0 until 46) assertStack(inventory.items[slot], "stone", slot + 1)
        assertEquals((36..45).map { inventory.items[it]!!.popTime }, List(10) { 0 })
        assertStack(chest[27], "stone", 10)
        assertStack(chest[62], "stone", 45)
        expectThrows(IllegalArgumentException::class.java) { session.setContent(0, 11, List(47) { null }, null) }
        assertEquals(inventory.serverRevision, 10)
    }

    fun `set content of the open chest`() {
        val session = session()
        val chest = session.chest()
        session.inventory.floating = session.stack("dirt")
        session.setContent(2, 4, List(63) { session.stack("dirt") }, session.stack("dirt"))
        assertEquals(chest.items.slots.keys, emptySet<Int>())
        assertEquals(chest.serverRevision, 0)

        session.setContent(1, 5, List(63) { session.stack("stone", it + 1) }, session.stack("apple"))
        assertEquals(chest.serverRevision, 5)
        assertStack(chest.floating, "apple")
        assertStack(session.inventory.floating, "dirt")
        for (backing in 0 until PlayerSlots.STORAGE) assertStack(session.inventory.getInventoryItem(backing), "stone", PlayerSlots.slot(backing, 27)!! + 1)
        assertEquals(session.inventory.items.slots.keys, (9..44).toSet())
        expectThrows(IllegalArgumentException::class.java) { session.setContent(1, 6, List(64) { null }, null) }
    }

    fun `set cursor item`() {
        val session = session()
        val inventory = session.inventory
        inventory.serverRevision = 3
        session.setCursor(session.stack("stone"))
        assertStack(inventory.floating, "stone")
        assertEquals(inventory.serverRevision, 3)

        session.player.items.creative.sync.attach()
        session.setCursor(null)
        assertStack(inventory.floating, "stone")
        session.setCursor(session.stack("dirt"))
        assertStack(inventory.floating, "stone")
        session.player.items.creative.sync.detach()
        session.setCursor(null)
        assertNull(inventory.floating)

        val chest = session.chest()
        session.setCursor(session.stack("apple"))
        assertStack(chest.floating, "apple")
        assertNull(inventory.floating)
    }

    fun `player blocks of every menu share the inventory`() {
        val session = session()
        val inventory = session.inventory
        val main = session.stack("stone")
        val hotbar = session.stack("dirt")
        inventory.items[9] = main
        inventory.items[44] = hotbar
        var id = 1
        val llama = Llama(session, session.registries.entityType[minecraft("llama")]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        val menus = BASES.mapNotNull { (name, base) -> session.registries.containerType[minecraft(name)]?.let { type -> Triple(name, base, type.factory!!.build(session, type, null, 0, id++)) } } + Triple("horse", 17, HorseMenu(session, id++, 5, llama))
        for ((name, base, container) in menus) {
            assertEquals(container.playerStart, base, name)
            assertEquals(container.size, if (name == "crafter_3x3") 46 else base + 36, name)
            assertSame(container[base], main, name)
            assertSame(container[base + 35], hotbar, name)
            val stack = session.stack("apple", id)
            container.setItem(base + 27, stack)
            assertSame(inventory.items[36], stack, name)
            container.setItem(base + 27, null)
            assertNull(inventory.items[36], name)
        }
        assert(menus.size == BASES.size + 1) { "Only ${menus.size} menus" }
        val lectern = session.registries.containerType[minecraft("lectern")]!!
        assertEquals(lectern.factory!!.build(session, lectern, null, 0, id).size, 1)
    }

    private companion object {
        /** inventory/containers, Menu layouts: first slot of each menu's player block. */
        val BASES = mapOf(
            "generic_9x1" to 9, "generic_9x2" to 18, "generic_9x3" to 27, "generic_9x4" to 36, "generic_9x5" to 45, "generic_9x6" to 54, "generic_3x3" to 9, "crafter_3x3" to 9,
            "jukebox" to 27, "anvil" to 3, "beacon" to 1, "blast_furnace" to 3, "brewing_stand" to 5, "crafting" to 10, "enchantment" to 2, "furnace" to 3,
            "grindstone" to 3, "hopper" to 5, "loom" to 4, "merchant" to 3, "shulker_box" to 27, "smithing" to 4, "smoker" to 3, "cartography_table" to 3, "stonecutter" to 2,
        )
    }
}
