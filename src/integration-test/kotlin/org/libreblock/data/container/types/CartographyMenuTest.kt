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
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.annotations.Test

/** The cartography table test vectors of spec other/gaps-10, Part 2. */
@Test(groups = ["container"])
class CartographyMenuTest {
    private val mapId = minecraft("map_id")
    private val postProcessing = CartographyMenu.MAP_POST_PROCESSING

    private fun menu(): CartographyMenu {
        val s = createSession()
        val menu = CartographyMenu(s, ContainerTestUtil.menuType("cartography_table"), null, 2)
        s.player.items.containers[2] = menu
        s.player.items.opened = menu
        return menu
    }

    private fun CartographyMenu.stack(name: String, count: Int = 1, id: Int? = null, locked: Boolean = false): ItemStack {
        val added = LinkedHashMap<org.libreblock.data.registries.identified.ResourceLocation, Any?>()
        if (id != null) added[mapId] = id
        if (locked) added[postProcessing] = 0
        return ItemStack(session.registries.item[minecraft(name)]!!, count, components = ItemComponents(added))
    }

    private fun CartographyMenu.map(count: Int = 1, locked: Boolean = false) = stack("filled_map", count, 5, locked)

    private fun CartographyMenu.put(map: ItemStack?, addition: ItemStack?, result: ItemStack?) {
        setItem(0, map)
        setItem(1, addition)
        setItem(2, result)
    }

    private fun CartographyMenu.send(slot: Int, button: Int, mode: Int): ContainerClickC2SP? {
        ContainerClicks.click(this, slot, button, mode)
        return (session.connection as TestNetwork).take() as ContainerClickC2SP?
    }

    private fun CartographyMenu.fillInventory(except: Int? = null, at: ItemStack? = null) {
        for (index in 3 until 39) setItem(index, if (index == except) at else stack("cobblestone", 64))
    }

    private fun ItemStack?.assertStack(name: String, count: Int, locked: Boolean = false) {
        assertEquals(this?.item?.identifier, minecraft(name))
        assertEquals(this!!.count, count)
        assertEquals(postProcessing in components.added, locked)
    }

    private fun ContainerClickC2SP.changed() = changes.mapValues { (_, stack) -> stack?.let { "${it.item.identifier.path} ${it.count}${if (postProcessing in it.components.added) " locked" else ""}" } }

    fun `taking a lock result strips the component and uses both inputs`() {
        val menu = menu()
        menu.put(menu.map(), menu.stack("glass_pane", 3), menu.map(locked = true))
        val packet = menu.send(2, 0, Container.PICKUP)!!
        menu.floating.assertStack("filled_map", 1)
        assertEquals(menu.floating!!.components[mapId], 5)
        assertNull(menu[0])
        menu[1].assertStack("glass_pane", 2)
        assertNull(menu[2])
        assertEquals(packet.changed(), mapOf(0 to null, 1 to "glass_pane 2", 2 to null))

        val more = menu()
        more.put(more.map(2), more.stack("glass_pane", 3), more.map(locked = true))
        more.send(2, 0, Container.PICKUP)
        more[0].assertStack("filled_map", 1)
        assertNull(more[2])
    }

    fun `a secondary click takes the whole duplication result`() {
        val menu = menu()
        menu.put(menu.map(), menu.stack("map", 4), menu.map(2))
        menu.send(2, 1, Container.PICKUP)
        menu.floating.assertStack("filled_map", 2)
        assertNull(menu[0])
        menu[1].assertStack("map", 3)
    }

    fun `quick move strips in place even when nothing fits`() {
        val menu = menu()
        menu.put(menu.map(), menu.stack("glass_pane", 3), menu.map(locked = true))
        menu.fillInventory()
        val packet = menu.send(2, 0, Container.QUICK_MOVE)!!
        menu[2].assertStack("filled_map", 1)
        menu[0].assertStack("filled_map", 1)
        menu[1].assertStack("glass_pane", 3)
        assertEquals(packet.changed(), mapOf(2 to "filled_map 1"))
    }

    fun `quick move of a duplication into one empty slot`() {
        val menu = menu()
        menu.put(menu.map(), menu.stack("map", 4), menu.map(2))
        menu.fillInventory(except = 20)
        menu.send(2, 0, Container.QUICK_MOVE)
        menu[20].assertStack("filled_map", 2)
        assertNull(menu[2])
        assertNull(menu[0])
        menu[1].assertStack("map", 3)
    }

    fun `quick move with room for one keeps or clears the rest`() {
        val menu = menu()
        menu.put(menu.map(2), menu.stack("map", 4), menu.map(2))
        menu.fillInventory(except = 20, at = menu.map(63))
        menu.send(2, 0, Container.QUICK_MOVE)
        menu[20].assertStack("filled_map", 64)
        menu[0].assertStack("filled_map", 1)
        menu[1].assertStack("map", 3)
        menu[2].assertStack("filled_map", 1)

        val last = menu()
        last.put(last.map(1), last.stack("map", 4), last.map(2))
        last.fillInventory(except = 20, at = last.map(63))
        last.send(2, 0, Container.QUICK_MOVE)
        last[20].assertStack("filled_map", 64)
        assertNull(last[0])
        last[1].assertStack("map", 3)
        assertNull(last[2])
    }

    fun `a number key and a creative clone strip the result`() {
        val menu = menu()
        menu.put(menu.map(), menu.stack("glass_pane", 3), menu.map(locked = true))
        menu.send(2, 0, Container.SWAP)
        menu[30].assertStack("filled_map", 1)
        assertNull(menu[0])
        menu[1].assertStack("glass_pane", 2)

        val creative = menu()
        creative.session.player.testEntryGamemode(Gamemodes.CREATIVE)
        creative.put(creative.map(), creative.stack("glass_pane", 3), creative.map(locked = true))
        val packet = creative.send(2, 2, Container.CLONE)!!
        creative.floating.assertStack("filled_map", 64)
        creative[2].assertStack("filled_map", 1, locked = true)
        creative[0].assertStack("filled_map", 1)
        assertEquals(packet.changes.size, 0)
    }

    fun `a click whose stacks fail to hash is undone and not sent`() {
        val menu = menu()
        val map = menu.map()
        val pane = menu.stack("glass_pane", 3)
        val result = menu.map(locked = true)
        val carried = menu.map(locked = true)
        menu.put(map, pane, result)
        menu.floating = carried
        ContainerClicks.click(menu, 2, 0, Container.PICKUP)
        menu.session.assertNoPacket()
        assertSame(menu[0], map)
        assertSame(menu[1], pane)
        assertSame(menu[2], result)
        assertSame(menu.floating, carried)

        val paper = menu()
        val input = paper.stack("paper", 1, 5)
        val glass = paper.stack("glass_pane")
        val locked = paper.stack("paper", 1, 5, locked = true)
        paper.put(input, glass, locked)
        ContainerClicks.click(paper, 2, 0, Container.PICKUP)
        paper.session.assertNoPacket()
        assertSame(paper[0], input)
        assertSame(paper[1], glass)
        assertSame(paper[2], locked)
        assertNull(paper.floating)
    }

    fun `the result is cleared when an input becomes empty`() {
        val menu = menu()
        menu.put(menu.map(), menu.stack("glass_pane", 3), menu.map(locked = true))
        val packet = menu.send(0, 0, Container.PICKUP)!!
        assertNull(menu[2])
        assertEquals(packet.changed(), mapOf(0 to null, 2 to null))

        val empty = menu()
        empty.put(null, empty.stack("glass_pane"), empty.map(locked = true))
        assertNull(empty[2])
    }
}
