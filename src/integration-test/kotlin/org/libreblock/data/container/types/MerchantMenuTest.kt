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

import org.libreblock.data.Trade
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.gui.rendering.gui.gui.screen.container.Draw
import org.libreblock.gui.rendering.gui.gui.screen.container.MerchantScreen
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The merchant test vectors of spec other/gaps-10, Part 3. */
@Test(groups = ["container"])
class MerchantMenuTest {

    private fun menu(): MerchantMenu {
        val s = createSession()
        val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6)
        s.player.items.containers[6] = menu
        s.player.items.opened = menu
        return menu
    }

    private fun MerchantMenu.stack(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY) = ItemStack(session.registries.item[minecraft(name)]!!, count, components = components)

    private fun MerchantMenu.offer(cost: Int, result: String, count: Int = 1, uses: Int = 0, maxUses: Int = 12, xp: Int = 1, enabled: Boolean = true, output: ItemStack? = null) =
        Trade(stack("emerald", cost), output ?: stack(result, count), null, enabled, uses, maxUses, xp, 0, 0.0f, 0)

    private fun MerchantMenu.send(slot: Int, button: Int, mode: Int) {
        ContainerClicks.click(this, slot, button, mode)
        (session.connection as TestNetwork).take() as ContainerClickC2SP?
    }

    private fun MerchantMenu.count(name: String) = (3 until 39).sumOf { index -> this[index]?.takeIf { it.item.identifier == minecraft(name) }?.count ?: 0 }

    private fun MerchantMenu.fillInventory(except: Int, at: ItemStack?) {
        for (index in 3 until 39) setItem(index, if (index == except) at else stack("cobblestone", 64))
    }

    private fun cost(base: Int, demand: Int, multiplier: Float, special: Int = 0): Int {
        val menu = menu()
        return MerchantMenu.discountedCount(Trade(menu.stack("emerald", base), menu.stack("bread"), null, true, 0, 12, 1, special, multiplier, demand))
    }

    fun `current cost A count`() {
        assertEquals(cost(3, 2, 0.1f), 3)
        assertEquals(cost(5, 0, 0.05f, special = -2), 3)
        assertEquals(cost(32, 4, 0.05f), 38)
        assertEquals(cost(1, -3, 0.05f), 1)
        assertEquals(cost(10, -3, 0.05f), 10)
        assertEquals(cost(60, 10, 0.2f), 64)
    }

    fun `quick move repeats while the new result is the same item`() {
        val menu = menu()
        val offers = listOf(menu.offer(2, "bread"), menu.offer(1, "bread"))
        menu.update(offers, 1, 0, true, false)
        menu.setItem(0, menu.stack("emerald", 3))
        assertSame(menu.active, offers[0])
        menu.send(2, 0, Container.QUICK_MOVE)
        assertNull(menu[0])
        assertNull(menu[2])
        assertEquals(menu.count("bread"), 2)
        assertEquals(offers.map { it.uses }, listOf(1, 1))
    }

    fun `quick move stops at a different item`() {
        val menu = menu()
        menu.update(listOf(menu.offer(2, "bread"), menu.offer(1, "apple")), 1, 0, true, false)
        menu.setItem(0, menu.stack("emerald", 3))
        menu.send(2, 0, Container.QUICK_MOVE)
        assertEquals(menu[0]!!.count, 1)
        assertEquals(menu[2]!!.item.identifier, minecraft("apple"))
        assertEquals(menu.count("bread"), 1)
    }

    fun `an offer used up locally blocks later offers`() {
        val menu = menu()
        val offers = listOf(menu.offer(1, "bread", maxUses = 1), menu.offer(1, "bread"))
        menu.update(offers, 1, 0, true, false)
        menu.setItem(0, menu.stack("emerald", 3))
        menu.send(2, 0, Container.QUICK_MOVE)
        assertEquals(menu[0]!!.count, 2)
        assertNull(menu[2])
        assertTrue(MerchantMenu.outOfStock(offers[0]))
        assertEquals(offers[1].uses, 0)
    }

    fun `taking the last use shows the offer out of stock`() {
        val menu = menu()
        val offers = listOf(menu.offer(1, "apple"), menu.offer(3, "bread", uses = 11, xp = 2))
        menu.update(offers, 1, 20, true, false)
        menu.setItem(0, menu.stack("emerald", 10))
        menu.selectTrade(1)
        (menu.session.connection as TestNetwork).take()
        assertEquals(menu[0]!!.count, 10)
        assertEquals(menu.futureXp, 2)
        menu.send(2, 0, Container.PICKUP)
        assertEquals(menu.floating!!.item.identifier, minecraft("bread"))
        assertEquals(menu[0]!!.count, 7)
        assertEquals(offers[1].uses, 12)
        assertTrue(MerchantMenu.outOfStock(offers[1]))
        assertEquals(MerchantScreen.buttonPlan(offers[1], 0, 0, false).filterIsInstance<Draw.Sprite>()[1].path, "container/villager/trade_arrow_out_of_stock")
        assertNull(menu[2])
        assertEquals(menu.experience, 22)
        assertEquals(menu.futureXp, 0)
    }

    fun `quick move trades until the offer is used up`() {
        val menu = menu()
        val offers = listOf(menu.offer(1, "apple"), menu.offer(3, "bread", uses = 10, xp = 2))
        menu.update(offers, 1, 20, true, false)
        menu.setItem(0, menu.stack("emerald", 30))
        menu.selectTrade(1)
        (menu.session.connection as TestNetwork).take()
        menu.send(2, 0, Container.QUICK_MOVE)
        assertEquals(menu[0]!!.count, 24)
        assertEquals(offers[1].uses, 12)
        assertNull(menu[2])
        assertEquals(menu.experience, 24)
    }

    fun `the hint picks the offer`() {
        val menu = menu()
        menu.update(listOf(menu.offer(1, "bread", enabled = false), menu.offer(1, "apple")), 1, 0, true, false)
        menu.setItem(0, menu.stack("emerald"))
        assertNull(menu[2])
        assertNotNull(menu.active)
        menu.hint = 1
        menu.derive()
        assertEquals(menu[2]!!.item.identifier, minecraft("apple"))
    }

    fun `a partial quick move still counts a full trade`() {
        val menu = menu()
        val offer = menu.offer(1, "bread", count = 4)
        menu.update(listOf(offer), 1, 0, true, false)
        menu.fillInventory(except = 20, at = menu.stack("bread", 63))
        menu.setItem(0, menu.stack("emerald", 5))
        menu.send(2, 0, Container.QUICK_MOVE)
        assertEquals(menu[20]!!.count, 64)
        assertEquals(menu[0]!!.count, 4)
        assertEquals(offer.uses, 1)
        assertEquals(menu[2]!!.count, 4)
    }

    fun `a merchant offers packet replaces the local counts`() {
        val menu = menu()
        val used = menu.offer(1, "bread", uses = 12)
        menu.update(listOf(used), 1, 0, true, false)
        assertTrue(MerchantMenu.outOfStock(used))
        val fresh = menu.offer(1, "bread")
        menu.update(listOf(fresh), 1, 0, true, false)
        assertFalse(MerchantMenu.outOfStock(menu.offers[0]))
        assertEquals(MerchantScreen.buttonPlan(menu.offers[0], 0, 0, false).filterIsInstance<Draw.Sprite>()[1].path, "container/villager/trade_arrow")
    }

    private fun replacedOffer(mode: Int): Pair<MerchantMenu, Trade> {
        val menu = menu()
        val old = menu.offer(2, "bread", xp = 3)
        menu.update(listOf(old), 1, 10, true, false)
        menu.setItem(0, menu.stack("emerald", 5))
        val new = menu.offer(4, "apple", xp = 7)
        menu.update(listOf(new), 1, 10, true, false)
        assertSame(menu.active, old)
        menu.send(2, 0, mode)
        assertEquals(old.uses, 1)
        assertEquals(new.uses, 0)
        assertEquals(menu[0]!!.count, 3)
        assertEquals(menu.experience, 13)
        assertNull(menu[2])
        return Pair(menu, new)
    }

    fun `a take after a merchant offers packet trades the replaced offer`() {
        val (menu, new) = replacedOffer(Container.PICKUP)
        assertEquals(menu.floating!!.item.identifier, minecraft("bread"))
        menu.setItem(0, menu.stack("emerald", 4))
        assertSame(menu.active, new)
    }

    fun `a quick move after a merchant offers packet trades the replaced offer`() {
        assertEquals(replacedOffer(Container.QUICK_MOVE).first.count("bread"), 1)
    }

    /** Project decision for statement 12 and the spec's open question: a click that is not sent also undoes the use count and the villager xp. */
    fun `a take that fails to hash is undone with its use and xp`() {
        val menu = menu()
        val map = menu.stack("filled_map", components = ItemComponents(mapOf(minecraft("map_id") to 5, minecraft("map_post_processing") to 0)))
        val offer = menu.offer(1, "filled_map", xp = 3, output = map)
        menu.update(listOf(offer), 1, 10, true, false)
        val payment = menu.stack("emerald", 4)
        menu.setItem(0, payment)
        val result = menu[2]
        ContainerClicks.click(menu, 2, 0, Container.PICKUP)
        menu.session.assertNoPacket()
        assertSame(menu[0], payment)
        assertSame(menu[2], result)
        assertNull(menu.floating)
        assertEquals(offer.uses, 0)
        assertEquals(menu.experience, 10)
        assertSame(menu.active, offer)
        assertEquals(menu.futureXp, 3)
    }

    fun `merchant title uses merchant title key with level name`() {
        val s = createSession().also { it.language = CreativeTestUtil.language }
        val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), TextComponent("Bob"), 6)
        val offers = listOf(menu.offer(1, "bread"))
        menu.update(offers, 1, 0, true, false)
        assertEquals(MerchantScreen.title(menu).message, "Bob, Novice")
        menu.update(offers, 2, 0, true, false)
        assertEquals(MerchantScreen.title(menu).message, "Bob, Apprentice")
        menu.update(offers, 5, 0, true, false)
        assertEquals(MerchantScreen.title(menu).message, "Bob, Master")
        menu.update(offers, 6, 0, true, false)
        assertEquals(MerchantScreen.title(menu).message, "Bob")
        menu.update(offers, 1, 0, false, false)
        assertEquals(MerchantScreen.title(menu).message, "Bob")
        val untitled = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 7)
        untitled.update(listOf(untitled.offer(1, "bread")), 1, 0, true, false)
        assertEquals(MerchantScreen.title(untitled).message, "Villager, Novice")
    }

    fun `derived result is a copy of the offer output`() {
        val menu = menu()
        val offer = menu.offer(1, "bread")
        menu.update(listOf(offer), 1, 0, true, false)
        menu.setItem(0, menu.stack("emerald"))
        assertNotNull(menu[2])
        assertNotSame(menu[2], offer.output)
        assertEquals(menu[2]!!.item, offer.output!!.item)
        assertEquals(menu[2]!!.count, offer.output!!.count)
    }
}
