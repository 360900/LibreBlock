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

import org.libreblock.data.Trade
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.creative.SavedHotbars
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.*
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.container.*
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.container.ContainerButtonC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.protocol.packets.c2s.play.recipe.CraftingRecipeC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.*
import org.testng.annotations.Test
import java.nio.file.Files

/** Integration tests encoding the click, drag, keyboard, bundle and menu wire-byte vectors of spec inventory/containers. */
@Test(groups = ["container"])
class ContainerClickVectorsTest {

    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY): ItemStack {
        val item = registries.item[minecraft(name)]!!
        return ItemStack(item, count = count, components = components)
    }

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

    private fun PlaySession.stone(count: Int = 1) = item("stone", count)
    private fun PlaySession.granite(count: Int = 1) = item("granite", count)

    fun `basic click modes wire bytes vectors 610 to 620`() {
        // Vector 610: left click slot 36 holding stone 1
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(36, s.stone(1))
            ContainerClicks.click(inv, 36, 0, Container.PICKUP)
            assertNull(inv[36])
            assertEquals(inv.floating?.count, 1)
            assertEquals(s.takeHex(), "12 00 00 00 24 00 00 01 00 24 00 01 01 01 00 00")
            s.assertNoPacket()
        }
        // Vector 611: right click slot 36 holding stone 2
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(36, s.stone(2))
            ContainerClicks.click(inv, 36, 1, Container.PICKUP)
            assertEquals(inv[36]?.count, 1)
            assertEquals(inv.floating?.count, 1)
            assertEquals(s.takeHex(), "12 00 00 00 24 01 00 01 00 24 01 01 01 00 00 01 01 01 00 00")
        }
        // Vector 612: shift click slot 9 stone 1 -> slot 36
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(9, s.stone(1))
            ContainerClicks.click(inv, 9, 0, Container.QUICK_MOVE)
            assertNull(inv[9])
            assertEquals(inv[36]?.count, 1)
            assertEquals(s.takeHex(), "12 00 00 00 09 00 01 02 00 09 00 00 24 01 01 01 00 00 00")
        }
        // Vector 613: swap number key 0 over slot 9
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(9, s.stone(1))
            ContainerClicks.click(inv, 9, 0, Container.SWAP)
            assertNull(inv[9])
            assertEquals(inv[36]?.count, 1)
            assertEquals(s.takeHex(), "12 00 00 00 09 00 02 02 00 09 00 00 24 01 01 01 00 00 00")
        }
        // Vector 614: drop key over slot 36 stone 3
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(36, s.stone(3))
            ContainerClicks.click(inv, 36, 0, Container.THROW)
            assertEquals(inv[36]?.count, 2)
            assertEquals(s.takeHex(), "12 00 00 00 24 00 04 01 00 24 01 01 02 00 00 00")
        }
        // Vector 615: charitable left drag stone 3 across slots 36, 37
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            ContainerClicks.drag(inv, 0, listOf(36, 37))
            assertEquals(inv[36]?.count, 1)
            assertEquals(inv[37]?.count, 1)
            assertEquals(inv.floating?.count, 1)
            assertEquals(s.takeHex(), "12 00 00 FC 19 00 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 00 00 00 24 01 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 00 00 00 25 01 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 00 00 FC 19 02 05 02 00 24 01 01 01 00 00 00 25 01 01 01 00 00 01 01 01 00 00")
        }
        // Vector 616: double-click collect slot 36
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(1)
            inv.setItem(37, s.stone(1))
            ContainerClicks.click(inv, 36, 0, Container.PICKUP_ALL)
            assertNull(inv[37])
            assertEquals(inv.floating?.count, 2)
            assertEquals(s.takeHex(), "12 00 00 00 24 00 06 01 00 25 00 01 01 02 00 00")
        }
        // Vector 617: creative middle click clone
        run {
            val s = createSession()
            s.player.testEntryGamemode(Gamemodes.CREATIVE)
            val inv = s.player.items.inventory
            inv.setItem(36, s.stone(1))
            ContainerClicks.click(inv, 36, 2, Container.CLONE)
            assertEquals(inv[36]?.count, 1)
            assertEquals(inv.floating?.count, 64)
            assertEquals(s.takeHex(), "12 00 00 00 24 02 03 00 01 01 40 00 00")
        }
        // Vector 618: click outside -999 with empty carried
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(36, s.stone(1))
            val input = ContainerInput(inv)
            input.press(0, null, outside = true, ContainerInput.Modifiers(), 100L)
            assertEquals(s.takeHex(), "12 00 00 FC 19 00 04 00 00")
        }
        // Vector 619: furnace window 1 shift click slot 0 -> slot 3
        run {
            val s = createSession()
            val furnace = ContainerTestUtil.createFurnace(s, id = 1)
            furnace.setItem(0, s.stone(1))
            ContainerClicks.click(furnace, 0, 0, Container.QUICK_MOVE)
            assertNull(furnace[0])
            assertEquals(furnace[3]?.count, 1)
            assertEquals(s.takeHex(), "12 01 00 00 00 00 01 02 00 00 00 00 03 01 01 01 00 00 00")
        }
        // Vector 620: greedy right drag stone 2 across 36, 37
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(2)
            ContainerClicks.drag(inv, 1, listOf(36, 37))
            assertEquals(inv[36]?.count, 1)
            assertEquals(inv[37]?.count, 1)
            assertNull(inv.floating)
            assertEquals(s.takeHex(), "12 00 00 FC 19 04 05 00 01 01 02 00 00")
            assertEquals(s.takeHex(), "12 00 00 00 24 05 05 00 01 01 02 00 00")
            assertEquals(s.takeHex(), "12 00 00 00 25 05 05 00 01 01 02 00 00")
            assertEquals(s.takeHex(), "12 00 00 FC 19 06 05 02 00 24 01 01 01 00 00 00 25 01 01 01 00 00 00")
        }
    }

    fun `crafter toggle vectors 621 to 624`() {
        val crafterType = ContainerTestUtil.menuType("crafter_3x3")
        // Vector 621: left click enabled empty slot 0 -> disabled, state packet then click packet
        run {
            val s = createSession()
            val menu = CrafterMenu(s, crafterType, null, 8)
            ContainerClicks.click(menu, 0, 0, Container.PICKUP)
            assertTrue(menu.disabled(0))
            assertEquals(s.takeHex(), "14 00 08 00")
            assertEquals(s.takeHex(), "12 08 00 00 00 00 00 00 00")
        }
        // Vector 622: spectator -> no state packet, stays enabled, only click packet
        run {
            val s = createSession()
            s.player.testEntryGamemode(Gamemodes.SPECTATOR)
            val menu = CrafterMenu(s, crafterType, null, 8)
            ContainerClicks.click(menu, 0, 0, Container.PICKUP)
            assertFalse(menu.disabled(0))
            assertEquals(s.takeHex(), "12 08 00 00 00 00 00 00 00")
            s.assertNoPacket()
        }
        // Vector 623: disabled empty slot 0, offhand holds stone -> offhand swap enables first
        run {
            val s = createSession()
            val menu = CrafterMenu(s, crafterType, null, 8)
            menu.setData(0, 1)
            s.player.items.inventory.setItem(PlayerInventory.OFFHAND_SLOT, s.stone(1))
            ContainerClicks.click(menu, 0, Container.OFFHAND_BUTTON, Container.SWAP)
            assertFalse(menu.disabled(0))
            assertEquals(s.takeHex(), "14 00 08 01")
            val click = s.test().take() as ContainerClickC2SP
            assertEquals(click.button, 40)
            assertEquals(click.mode, Container.SWAP)
        }
        // Vector 624: disabled empty slot 0, hotbar 2 empty -> no toggle, only swap click
        run {
            val s = createSession()
            val menu = CrafterMenu(s, crafterType, null, 8)
            menu.setData(0, 1)
            ContainerClicks.click(menu, 0, 2, Container.SWAP)
            assertTrue(menu.disabled(0))
            val click = s.test().take() as ContainerClickC2SP
            assertEquals(click.mode, Container.SWAP)
            s.assertNoPacket()
        }
    }

    fun `outside shift drop and mouse button rules vectors 625 to 627 and 649 to 680`() {
        // Vectors 625, 626: Shift held, press and release left/right outside -> mode 0 at -999
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            val input = ContainerInput(inv)
            val shift = ContainerInput.Modifiers(shift = true)
            input.press(0, null, outside = true, shift, 100L)
            s.assertNoPacket()
            input.release(0, null, outside = true, shift)
            assertNull(inv.floating)
            assertEquals(s.takeHex(), "12 00 00 FC 19 00 00 00 00")
        }
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            val input = ContainerInput(inv)
            val shift = ContainerInput.Modifiers(shift = true)
            input.press(1, null, outside = true, shift, 100L)
            input.release(1, null, outside = true, shift)
            assertEquals(inv.floating?.count, 2)
            assertEquals(s.takeHex(), "12 00 00 FC 19 01 00 00 01 01 02 00 00")
        }
        // Vector 627: server/handler shift click at -999 drops all
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            inv.click(-999, 0, Container.QUICK_MOVE)
            assertNull(inv.floating)
        }
        // Vector 649: creative pick-item bound to left button -> clone drag type 2
        run {
            val s = createSession()
            s.player.testEntryGamemode(Gamemodes.CREATIVE)
            val chest = ContainerTestUtil.createChest(s, id = 1)
            chest.floating = s.stone(3)
            val input = ContainerInput(chest)
            input.press(0, chest.slots[0], outside = false, ContainerInput.Modifiers(), 100L, pickItem = true)
            input.drag(chest.slots[0])
            input.drag(chest.slots[1])
            input.release(0, chest.slots[1], outside = false, ContainerInput.Modifiers(), pickItem = true)
            assertEquals(chest[0]?.count, 64)
            assertEquals(chest[1]?.count, 64)
            assertNull(chest.floating)
            assertEquals(s.takeHex(), "12 01 00 FC 19 08 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 01 00 00 00 09 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 01 00 00 01 09 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 01 00 FC 19 0A 05 02 00 00 01 01 40 00 00 00 01 01 01 40 00 00 00")
        }
        // Vector 650: creative pick-item bound to right button -> greedy type 1 wins over clone
        run {
            val s = createSession()
            s.player.testEntryGamemode(Gamemodes.CREATIVE)
            val chest = ContainerTestUtil.createChest(s, id = 1)
            chest.floating = s.stone(3)
            val input = ContainerInput(chest)
            input.press(1, chest.slots[0], outside = false, ContainerInput.Modifiers(), 100L, pickItem = true)
            assertEquals(input.dragType, ContainerInput.GREEDY)
            input.drag(chest.slots[0])
            input.drag(chest.slots[1])
            input.release(1, chest.slots[1], outside = false, ContainerInput.Modifiers(), pickItem = true)
            assertEquals(chest[0]?.count, 1)
            assertEquals(chest[1]?.count, 1)
            assertEquals(chest.floating?.count, 1)
        }
        // Vectors 651, 652: quick-craft state machine malformed transitions
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            inv.click(-999, 0, Container.QUICK_CRAFT)
            inv.click(36, 1, Container.QUICK_CRAFT)
            inv.click(-999, 0, Container.QUICK_CRAFT) // start while collecting -> reset
            inv.click(-999, 2, Container.QUICK_CRAFT) // end while idle -> reset
            assertNull(inv[36])
            assertEquals(inv.floating?.count, 3)
            // Continue while idle -> reset
            inv.click(36, 1, Container.QUICK_CRAFT)
            assertNull(inv[36])
        }
        // Vectors 657, 658, 659: double-click collect refused on crafting result & merchant
        run {
            val s = createSession()
            val craft = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
            craft.floating = s.stone(3)
            val input = ContainerInput(craft)
            input.press(0, craft.slots[0], false, ContainerInput.Modifiers(), 100L)
            input.release(0, craft.slots[0], false, ContainerInput.Modifiers())
            s.test().take() // first release click
            input.press(0, craft.slots[0], false, ContainerInput.Modifiers(), 200L)
            input.release(0, craft.slots[0], false, ContainerInput.Modifiers())
            assertEquals(s.takeHex(), "12 01 00 00 00 00 00 00 01 01 03 00 00")
        }
        run {
            val s = createSession()
            val merchant = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6)
            merchant.floating = s.stone(3)
            merchant.setItem(4, s.stone(1))
            val input = ContainerInput(merchant)
            input.press(0, merchant.slots[3], false, ContainerInput.Modifiers(), 100L)
            // second press within 250ms on same slot 3, then release (no collect on merchant)
            input.press(0, merchant.slots[3], false, ContainerInput.Modifiers(), 200L)
            input.release(0, merchant.slots[3], false, ContainerInput.Modifiers())
            assertEquals(merchant[3]?.count, 3)
            assertNull(merchant.floating)
            assertEquals(merchant[4]?.count, 1)
            assertEquals(s.takeHex(), "12 06 00 00 03 00 00 01 00 03 01 01 03 00 00 00")
        }
        // Vectors 660, 661, 662: mouse buttons bound to swap keys
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(9, s.stone(1))
            val input = ContainerInput(inv)
            input.press(4, inv.slots[9], false, ContainerInput.Modifiers(), 100L, swap = 0)
            assertEquals(s.takeHex(), "12 00 00 00 09 00 02 02 00 09 00 00 24 01 01 01 00 00 00")
        }
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(36, s.stone(1))
            val input = ContainerInput(inv)
            input.press(2, inv.slots[36], false, ContainerInput.Modifiers(), 100L, swap = 40)
            assertEquals(s.takeHex(), "12 00 00 00 24 28 02 02 00 24 00 00 2D 01 01 01 00 00 00")
        }
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(1)
            val input = ContainerInput(inv)
            input.press(2, inv.slots[9], false, ContainerInput.Modifiers(), 100L, swap = 0)
            s.assertNoPacket()
        }
        // Vectors 675, 676, 677, 678, 679, 680: middle survival, button 4, inside no slot, cancel drag
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            val input = ContainerInput(inv)
            input.press(2, inv.slots[36], false, ContainerInput.Modifiers(), 100L, pickItem = true)
            s.assertNoPacket()
            input.release(2, inv.slots[36], false, ContainerInput.Modifiers(), pickItem = true)
            assertEquals(s.takeHex(), "12 00 00 00 24 02 03 00 01 01 03 00 00")
        }
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            val input = ContainerInput(inv)
            input.press(4, inv.slots[36], false, ContainerInput.Modifiers(), 100L)
            input.release(4, inv.slots[36], false, ContainerInput.Modifiers())
            assertEquals(s.takeHex(), "12 00 00 00 24 04 00 00 01 01 03 00 00")
            input.press(4, null, outside = true, ContainerInput.Modifiers(), 200L)
            input.release(4, null, outside = true, ContainerInput.Modifiers())
            assertEquals(s.takeHex(), "12 00 00 FC 19 04 00 00 01 01 03 00 00")
            input.press(0, null, outside = false, ContainerInput.Modifiers(), 300L)
            input.release(0, null, outside = false, ContainerInput.Modifiers())
            assertEquals(s.takeHex(), "12 00 00 FF FF 00 00 00 01 01 03 00 00")
            input.press(0, null, outside = false, ContainerInput.Modifiers(shift = true), 400L)
            input.release(0, null, outside = false, ContainerInput.Modifiers(shift = true))
            assertEquals(s.takeHex(), "12 00 00 FF FF 00 01 00 01 01 03 00 00")
        }
        // Vector 680: active left drag cancelled by releasing button 4
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            val input = ContainerInput(inv)
            input.press(0, inv.slots[36], false, ContainerInput.Modifiers(), 100L)
            input.release(4, inv.slots[36], false, ContainerInput.Modifiers())
            s.assertNoPacket()
            assertFalse(input.dragging)
            assertTrue(input.skipRelease)
        }
    }

    fun `keyboard click vectors 663 to 672`() {
        // Vector 663: drop key with Control
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.setItem(36, s.stone(3))
            val input = ContainerInput(inv)
            input.keyPress("Q", false, inv.slots[36], null, ContainerInput.Modifiers(control = true), 100L, drop = true)
            assertNull(inv[36])
            assertEquals(s.takeHex(), "12 00 00 00 24 01 04 01 00 24 00 00")
        }
        // Vector 664: Return on empty slot 36 with carried stone 3 -> 1-slot charitable drag
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            val input = ContainerInput(inv)
            input.keyPress("ENTER", false, inv.slots[36], null, ContainerInput.Modifiers(), 100L, selection = true)
            input.keyRelease(inv.slots[36], ContainerInput.Modifiers())
            assertEquals(inv[36]?.count, 3)
            assertNull(inv.floating)
            assertEquals(s.takeHex(), "12 00 00 FC 19 00 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 00 00 00 24 01 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 00 00 FC 19 02 05 01 00 24 01 01 03 00 00 00")
        }
        // Vector 665: Control+Return -> 1-slot greedy drag
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            val input = ContainerInput(inv)
            val ctrl = ContainerInput.Modifiers(control = true)
            input.keyPress("ENTER", false, inv.slots[36], null, ctrl, 100L, selection = true)
            input.keyRelease(inv.slots[36], ctrl)
            assertEquals(inv[36]?.count, 1)
            assertEquals(inv.floating?.count, 2)
            assertEquals(s.takeHex(), "12 00 00 FC 19 04 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 00 00 00 24 05 05 00 01 01 03 00 00")
            assertEquals(s.takeHex(), "12 00 00 FC 19 06 05 01 00 24 01 01 01 00 00 01 01 02 00 00")
        }
        // Vector 666: Return on slot holding granite 1 with carried stone 3 -> swaps on release
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(3)
            inv.setItem(36, s.granite(1))
            val input = ContainerInput(inv)
            input.keyPress("ENTER", false, inv.slots[36], null, ContainerInput.Modifiers(), 100L, selection = true)
            input.keyRelease(inv.slots[36], ContainerInput.Modifiers())
            assertEquals(inv[36]?.item, s.stone(1).item)
            assertEquals(inv[36]?.count, 3)
            assertEquals(inv.floating?.item, s.granite(1).item)
            assertEquals(s.takeHex(), "12 00 00 00 24 00 00 01 00 24 01 01 03 00 00 01 02 01 00 00")
        }
        // Vector 667 & 668: Alt+Control+Return in creative
        run {
            val s = createSession()
            s.player.testEntryGamemode(Gamemodes.CREATIVE)
            val chest = ContainerTestUtil.createChest(s, id = 1)
            chest.setItem(0, s.stone(1))
            val input = ContainerInput(chest)
            val altCtrl = ContainerInput.Modifiers(control = true, alt = true)
            input.keyPress("ENTER", false, chest.slots[0], null, altCtrl, 100L, selection = true)
            assertEquals(chest.floating?.count, 64)
            assertEquals(s.takeHex(), "12 01 00 00 00 01 03 00 01 01 40 00 00")
            input.keyRelease(chest.slots[0], altCtrl)
            s.assertNoPacket()
        }
        run {
            val s = createSession()
            s.player.testEntryGamemode(Gamemodes.CREATIVE)
            val chest = ContainerTestUtil.createChest(s, id = 1)
            chest.floating = s.stone(3)
            val input = ContainerInput(chest)
            val altCtrl = ContainerInput.Modifiers(control = true, alt = true)
            input.keyPress("ENTER", false, chest.slots[0], null, altCtrl, 100L, selection = true)
            input.keyRelease(chest.slots[0], altCtrl)
            assertEquals(chest[0]?.count, 1)
            assertEquals(chest.floating?.count, 2)
        }
        // Vectors 669 & 670: double-press Return collects, Return then Space does not
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(1)
            inv.setItem(37, s.stone(1))
            val input = ContainerInput(inv)
            input.keyPress("ENTER", false, inv.slots[36], null, ContainerInput.Modifiers(), 100L, selection = true)
            input.keyRelease(inv.slots[36], ContainerInput.Modifiers())
            repeat(3) { s.test().take() }
            input.keyPress("ENTER", false, inv.slots[36], null, ContainerInput.Modifiers(), 200L, selection = true)
            assertEquals(s.takeHex(), "12 00 00 00 24 00 00 01 00 24 00 01 01 01 00 00")
            input.keyRelease(inv.slots[36], ContainerInput.Modifiers())
            assertEquals(s.takeHex(), "12 00 00 00 24 00 06 01 00 25 00 01 01 02 00 00")
            assertEquals(inv.floating?.count, 2)
            assertNull(inv[37])
        }
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            inv.floating = s.stone(1)
            inv.setItem(37, s.stone(1))
            val input = ContainerInput(inv)
            input.keyPress("ENTER", false, inv.slots[36], null, ContainerInput.Modifiers(), 100L, selection = true)
            input.keyRelease(inv.slots[36], ContainerInput.Modifiers())
            repeat(3) { s.test().take() }
            input.keyPress("SPACE", false, inv.slots[36], null, ContainerInput.Modifiers(), 200L, selection = true)
            s.test().take()
            input.keyRelease(inv.slots[36], ContainerInput.Modifiers())
            s.assertNoPacket()
            assertEquals(inv.floating?.count, 1)
            assertEquals(inv[37]?.count, 1)
        }
        // Vectors 671 & 672: crafting result all-or-nothing
        run {
            val s = createSession()
            val craft = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
            craft.setItem(0, s.item("oak_planks", 4))
            craft.floating = s.item("oak_planks", 62)
            craft.click(0, 0, Container.PICKUP)
            assertEquals(craft[0]?.count, 4)
            assertEquals(craft.floating?.count, 62)
            craft.floating = s.item("oak_planks", 60)
            craft.click(0, 0, Container.PICKUP)
            assertNull(craft[0])
            assertEquals(craft.floating?.count, 64)
        }
    }

    fun `workstations beacon brewing anvil merchant bundle and creative vectors`() {
        // Vectors 630, 631, 632: enchanting button checks
        run {
            val s = createSession()
            val menu = EnchantmentMenu(s, ContainerTestUtil.menuType("enchantment"), null, 3)
            menu.setItem(0, s.item("diamond_sword", 1))
            menu.setItem(1, s.item("lapis_lazuli", 1))
            menu.setData(0, 5)
            s.player.experienceCondition = s.player.experienceCondition.copy(level = 5)
            assertTrue(menu.active(0))
            assertTrue(menu.clickButton(0))
            s.connection.send(ContainerButtonC2SP(menu.id, 0))
            assertEquals(s.takeHex(), "11 03 00")
            // No lapis -> inactive
            menu.setItem(1, null)
            assertFalse(menu.active(0))
            // Empty item slot with stale data -> active true, clickButton false (vector 632)
            menu.setItem(0, null)
            menu.setItem(1, s.item("lapis_lazuli", 1))
            assertTrue(menu.active(0))
            assertFalse(menu.clickButton(0))
        }
        // Vectors 635, 636: stonecutter select & re-select
        run {
            val s = createSession()
            val stoneId = s.registries.item.getId(s.stone().item)
            s.player.items.recipes.stonecutter = listOf(
                RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(stoneId)), ItemSlotDisplay(stoneId)),
                RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(stoneId)), ItemSlotDisplay(stoneId)),
            )
            val menu = StonecutterMenu(s, ContainerTestUtil.menuType("stonecutter"), null, 5)
            menu.setItem(0, s.stone(1))
            assertTrue(menu.clickButton(1))
            assertEquals(menu.selected, 1)
            assertFalse(menu.clickButton(1))
            // Component change does NOT clear selection; item change DOES clear selection
            menu.setItem(0, s.stone(1).copy(components = ItemComponents(added = mapOf(minecraft("custom_name") to "x"))))
            assertEquals(menu.selected, 1)
            menu.setItem(0, s.granite(1))
            assertEquals(menu.selected, -1)
        }
        // Vectors 653, 820: merchant select trade & full inventory
        run {
            val s = createSession()
            val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6)
            menu.selectTrade(2)
            assertEquals(s.takeHex(), "34 02")
            // Fill slots 3..38 with granite, put emerald 5 in slot 0 -> selectTrade(1) aborts move, still sends 34 01
            menu.setItem(0, s.item("emerald", 5))
            for (i in 3 until 39) menu.setItem(i, s.granite(64))
            menu.selectTrade(1)
            assertEquals(menu[0]?.count, 5)
            assertEquals(s.takeHex(), "34 01")
        }
        // Vectors 654, 717, 718, 762, 763, 789: beacon state & confirm packet
        run {
            val s = createSession()
            val menu = BeaconMenu(s, ContainerTestUtil.menuType("beacon"), null, 4)
            menu.setData(0, 1)
            val state = BeaconState(menu)
            assertTrue(state.isActive(0))
            assertFalse(state.isActive(1))
            assertFalse(state.confirmActive)
            // Level 4 secondary clearing rules (vectors 762, 763)
            menu.setData(0, 4)
            state.pollData()
            state.selectPrimary(minecraft("speed"))
            state.selectSecondary(minecraft("haste"))
            state.selectPrimary(minecraft("jump_boost"))
            assertEquals(state.primary, minecraft("jump_boost"))
            assertNull(state.secondary)
            state.selectPrimary(minecraft("haste"))
            state.selectSecondary(minecraft("speed"))
            state.selectPrimary(minecraft("speed"))
            assertEquals(state.primary, minecraft("speed"))
            assertEquals(state.secondary, minecraft("speed"))
            // Vector 789: data slot change resets unconfirmed selection
            menu.setData(0, 3)
            state.pollData()
            assertNull(state.primary)
            // Vector 654: confirm with speed sends 35 01 00 00
            menu.setData(0, 1)
            state.pollData()
            menu.setItem(0, s.item("iron_ingot", 1))
            state.selectPrimary(minecraft("speed"))
            s.player.items.opened = menu
            assertTrue(state.confirm())
            assertEquals(s.takeHex(), "35 01 00 00")
            assertEquals(s.takeHex(), "13 04")
        }
        // Vectors 655, 656: place recipe wire bytes
        run {
            val s = createSession()
            assertEquals(s.wireHex(CraftingRecipeC2SP(1, 7, false)), "27 01 07 00")
            assertEquals(s.wireHex(CraftingRecipeC2SP(1, 7, true)), "27 01 07 01")
        }
        // Vectors 691, 760, 781-784: anvil rename normalization & resize
        run {
            val s = createSession()
            val menu = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 2)
            menu.setItem(0, s.stone(1))
            // First normalization of default hover name sends empty string `31 00` (vector 782)
            assertTrue(menu.rename(menu[0]!!.getDisplayName(s.language).message))
            assertEquals(s.takeHex(), "31 00")
            // Clearing field afterwards sends nothing (vector 783)
            assertFalse(menu.rename(""))
            s.assertNoPacket()
            // Typing "H" then "Hi" (vector 781)
            assertTrue(menu.rename("H"))
            assertEquals(s.takeHex(), "31 01 48")
            assertTrue(menu.rename("Hi"))
            assertEquals(s.takeHex(), "31 02 48 69")
            // Resize sets "" then "Hi" (vector 691)
            assertTrue(menu.rename(""))
            assertTrue(menu.rename("Hi"))
            assertEquals(s.takeHex(), "31 00")
            assertEquals(s.takeHex(), "31 02 48 69")
            // Vector 760: cost 40 not takeable in survival
            menu.setData(0, 40)
            assertFalse(menu.takeable)
            s.player.testEntryGamemode(Gamemodes.CREATIVE)
            assertTrue(menu.takeable)
        }
        // Vectors 827, 828: brewing stand blaze powder shift-click
        run {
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
            // Now slot 4 is full -> all 64 move to ingredient slot 3
            menu.setItem(5, s.item("blaze_powder", 64))
            ContainerClicks.click(menu, 5, 0, Container.QUICK_MOVE)
            assertEquals(menu[3]?.count, 64)
            assertNull(menu[5])
        }
        // Vectors 754-759: bundle clicks & deselect wire bytes
        run {
            val s = createSession()
            val inv = s.player.items.inventory
            val emptyBundle = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to emptyList<ItemStack>())))
            // Vector 756: carried empty bundle left click slot holding stone 64
            inv.floating = emptyBundle
            inv.setItem(36, s.stone(64))
            inv.click(36, 0, Container.PICKUP)
            assertNull(inv[36])
            assertEquals(ItemRules.bundleContents(s, inv.floating!!).single().count, 64)
            // Vector 759: carried bundle with contents right click empty slot -> moves out & clears selection
            inv.carriedBundleSelection = 0
            inv.click(36, 1, Container.PICKUP)
            assertEquals(inv[36]?.count, 64)
            assertEquals(inv.carriedBundleSelection, -1)
            assertTrue(ItemRules.bundleContents(s, inv.floating!!).isEmpty())
            // Vector 757 & 758: carried stone 64 left click empty bundle, then full bundle
            inv.setItem(36, emptyBundle)
            inv.floating = s.stone(64)
            inv.click(36, 0, Container.PICKUP)
            assertNull(inv.floating)
            assertEquals(ItemRules.bundleContents(s, inv[36]!!).single().count, 64)
            inv.floating = s.stone(64)
            inv.click(36, 0, Container.PICKUP)
            assertEquals(inv.floating?.count, 64)
            // Vector 754: deselect bundle packet wire bytes `03 24 FF FF FF FF 0F`
            assertEquals(s.wireHex(org.libreblock.protocol.packets.c2s.play.item.BundleItemSelectedC2SP(36, -1)), "03 24 FF FF FF FF 0F")
        }
        // Vectors 673, 674, 779: creative locked placeholder, disabled item, hotbar load
        run {
            val s = createSession()
            s.player.testEntryGamemode(Gamemodes.CREATIVE)
            val creative = ContainerTestUtil.createCreative(s)
            // Vector 673: paper placeholder with creative_slot_lock
            val locked = s.item("paper", 1, ItemComponents(added = mapOf(ItemRules.CREATIVE_SLOT_LOCK to Unit)))
            creative.selectTab(CreativeTabs.HOTBAR, listOf(locked))
            creative.floating = s.stone(5)
            creative.creativeClick(creative.slots[0], 0, Container.PICKUP, false)
            assertEquals(creative.floating?.count, 5)
            s.assertNoPacket()
            // Vector 674: disabled item
            s.features = emptySet()
            creative.selectTab(CreativeTabs.BUILDING_BLOCKS, listOf(s.stone(1)))
            creative.floating = null
            creative.creativeClick(creative.slots[0], 2, Container.CLONE, false)
            creative.creativeClick(creative.slots[0], 0, Container.QUICK_MOVE, false)
            creative.creativeClick(creative.slots[0], 0, Container.THROW, false)
            assertNull(creative.floating)
            s.assertNoPacket()
            // Vector 779: creative hotbar load sends 9 ItemStackCreateC2SP for slots 36..44
            s.features = setOf(minecraft("vanilla"))
            s.player.abilities = Abilities(infiniteMaterials = true)
            val hotbars = SavedHotbars(Files.createTempDirectory("hotbars").resolve("hotbar.nbt"))
            s.player.items.inventory.setHotbarSlot(0, s.stone(1))
            s.player.items.creative.saveHotbar(0, hotbars)
            s.player.items.inventory.setHotbarSlot(0, null)
            s.player.items.creative.loadHotbar(0, hotbars)
            assertEquals(s.player.items.inventory.getHotbarSlot(0)?.item, s.stone().item)
            for (slot in 36..44) {
                val pkt = s.test().take() as ItemStackCreateC2SP
                assertEquals(pkt.slot, slot)
            }
            s.assertNoPacket()
        }
        // Vectors 780, 785, 844, 845: close client vs server, player inventory swallow flag, invalid ranges
        run {
            val s = createSession()
            val chest = ContainerTestUtil.createChest(s, id = 2)
            s.player.items.opened = chest
            chest.close(force = true) // server close -> no packet (vector 785)
            s.assertNoPacket()
            assertNull(s.player.items.opened)

            val anvil = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 3)
            s.player.items.opened = anvil
            anvil.floating = s.stone(1)
            anvil.close(force = false) // client close -> CloseContainerC2SP(3) (vector 780)
            assertEquals(s.takeHex(), "13 03")

            // Vector 844 & 845: swallowRelease
            val inv = s.player.items.inventory
            inv.floating = s.stone(2)
            val input = ContainerInput(inv)
            input.swallowRelease = true
            input.press(0, inv.slots[36], false, ContainerInput.Modifiers(), 100L)
            input.drag(inv.slots[36])
            input.drag(inv.slots[37])
            input.release(0, inv.slots[37], false, ContainerInput.Modifiers()) // swallowed!
            s.assertNoPacket()
            assertTrue(input.dragging)
            assertEquals(input.dragSlots.size, 2)
            input.press(0, inv.slots[37], false, ContainerInput.Modifiers(), 500L) // ignored while dragging
            input.release(0, inv.slots[37], false, ContainerInput.Modifiers()) // commits!
            assertEquals(inv[36]?.count, 1)
            assertEquals(inv[37]?.count, 1)
            repeat(4) { s.test().take() }

            // Button/slot range checks (Changed slots rule 3)
            assertThrows(IllegalArgumentException::class.java) { ContainerClicks.click(inv, 0, 128, 0) }
            assertThrows(IllegalArgumentException::class.java) { ContainerClicks.click(inv, 40000, 0, 0) }
        }
    }
}
