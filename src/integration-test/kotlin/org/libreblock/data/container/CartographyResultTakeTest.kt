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

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CartographyMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.*
import org.testng.annotations.Test

/** Integration tests encoding the cartography result vectors of spec other/gaps-10, Part 2. */
@Test(groups = ["container"])
class CartographyResultTakeTest {
    private val mapId = minecraft("map_id")

    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY) = ItemStack(registries.item[minecraft(name)]!!, count = count, components = components)
    private fun PlaySession.map(count: Int = 1, post: Int? = null) = item("filled_map", count, ItemComponents(if (post == null) mapOf(mapId to 5) else mapOf(mapId to 5, CartographyMenu.MAP_POST_PROCESSING to post)))

    private fun menu(session: PlaySession, map: Int, addition: ItemStack, result: ItemStack): CartographyMenu {
        val menu = CartographyMenu(session, ContainerTestUtil.menuType("cartography_table"), null, 3)
        session.player.items.containers[3] = menu
        menu.setItem(0, session.map(map))
        menu.setItem(1, addition)
        menu.setItem(2, result)
        return menu
    }

    fun `left press takes a lock result without its post-processing and uses both inputs`() {
        val s = createSession()
        val menu = menu(s, 1, s.item("glass_pane", 3), s.map(post = 0))
        ContainerClicks.click(menu, 2, 0, Container.PICKUP)
        assertEquals(menu.floating, s.map())
        assertNull(menu[0])
        assertEquals(menu[1], s.item("glass_pane", 2))
        assertNull(menu[2])
        val click = s.test().take() as ContainerClickC2SP
        assertEquals(click.changes.keys.sorted(), listOf(0, 1, 2))
        assertNull(click.changes[0])
        assertEquals(click.changes[1], s.item("glass_pane", 2))
        assertNull(click.changes[2])
    }

    fun `a second map in the map slot keeps the result slot empty`() {
        val s = createSession()
        val menu = menu(s, 2, s.item("glass_pane", 3), s.map(post = 0))
        ContainerClicks.click(menu, 2, 0, Container.PICKUP)
        assertEquals(menu[0]?.count, 1)
        assertNull(menu[2])
    }

    fun `right press takes the whole duplication result`() {
        val s = createSession()
        val menu = menu(s, 1, s.item("map", 4), s.map(2))
        ContainerClicks.click(menu, 2, 1, Container.PICKUP)
        assertEquals(menu.floating?.count, 2)
        assertNull(menu[0])
        assertEquals(menu[1]?.count, 3)
    }

    fun `shift click into a full inventory only strips the result`() {
        val s = createSession()
        val menu = menu(s, 1, s.item("glass_pane", 3), s.map(post = 0))
        for (index in 3 until 39) menu.setItem(index, s.item("stone", 64))
        ContainerClicks.click(menu, 2, 0, Container.QUICK_MOVE)
        assertEquals(menu[2], s.map())
        assertEquals(menu[0], s.map())
        assertEquals(menu[1]?.count, 3)
        val click = s.test().take() as ContainerClickC2SP
        assertEquals(click.changes.keys.toList(), listOf(2))
    }

    fun `shift click moves a duplication into one empty slot`() {
        val s = createSession()
        val menu = menu(s, 1, s.item("map", 4), s.map(2))
        for (index in 3 until 38) menu.setItem(index, s.item("stone", 64))
        ContainerClicks.click(menu, 2, 0, Container.QUICK_MOVE)
        assertEquals(menu[38], s.map(2))
        assertNull(menu[2])
        assertNull(menu[0])
        assertEquals(menu[1]?.count, 3)
    }

    fun `shift click with room for one keeps the stripped rest unless the map slot empties`() {
        for ((maps, rest) in listOf<Pair<Int, Int?>>(2 to 1, 1 to null)) {
            val s = createSession()
            val menu = menu(s, maps, s.item("map", 4), s.map(2))
            for (index in 3 until 38) menu.setItem(index, s.item("stone", 64))
            menu.setItem(38, s.map(63))
            ContainerClicks.click(menu, 2, 0, Container.QUICK_MOVE)
            assertEquals(menu[38]?.count, 64)
            assertEquals(menu[0]?.count ?: 0, maps - 1)
            assertEquals(menu[1]?.count, 3)
            assertEquals(menu[2]?.count, rest)
            if (rest != null) assertEquals(menu[2], s.map())
        }
    }

    fun `number key takes the result into an empty hotbar slot`() {
        val s = createSession()
        val menu = menu(s, 1, s.item("glass_pane", 3), s.map(post = 0))
        ContainerClicks.click(menu, 2, 0, Container.SWAP)
        assertEquals(s.player.items.inventory.getInventoryItem(0), s.map())
        assertNull(menu[0])
        assertEquals(menu[1]?.count, 2)
        assertNull(menu[2])
    }

    fun `creative middle press clones a stripped stack without using inputs`() {
        val s = createSession()
        s.player.testEntryGamemode(Gamemodes.CREATIVE)
        val menu = menu(s, 1, s.item("glass_pane", 3), s.map(post = 0))
        ContainerClicks.click(menu, 2, 2, Container.CLONE)
        assertEquals(menu.floating, s.map(64))
        assertEquals(menu[0], s.map())
        assertEquals(menu[1]?.count, 3)
        assertEquals(menu[2], s.map(post = 0))
    }

    fun `a result without a map or addition is dropped`() {
        val s = createSession()
        val menu = CartographyMenu(s, ContainerTestUtil.menuType("cartography_table"), null, 3)
        menu.setItem(0, s.map())
        menu.setItem(2, s.map(post = 0))
        assertNull(menu[2])
        s.assertNoPacket()
    }
}
