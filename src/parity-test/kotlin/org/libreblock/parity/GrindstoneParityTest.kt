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

package org.libreblock.parity

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.GrindstoneMenu
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.parity.ParityUtil.await
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.versions.VersionLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterClass
import org.testng.annotations.BeforeClass
import org.testng.annotations.Test

/** The grindstone result the client computes is the one the server holds. */
class GrindstoneParityTest {
    private lateinit var server: VanillaServer
    private lateinit var client: ParityClient
    private lateinit var menu: GrindstoneMenu

    @BeforeClass
    fun setup() {
        server = VanillaServer(ParityUtil.release(VersionLoader.VANILLA))
        client = ParityClient(server)
        server.command("tp Parity 0.5 -59 0.5")
        server.command("setblock 0 -59 2 minecraft:grindstone[face=floor]")
        Thread.sleep(2000)
        client.session.connection.send(BlockInteractC2SP(BlockPosition(0, -59, 2), Directions.NORTH, Vec3d(0.5, 0.5, 0.5), null, Hands.MAIN, false))
        await(10_000L, { "Grindstone did not open" }) { client.session.player.items.opened is GrindstoneMenu }
        menu = client.session.player.items.opened as GrindstoneMenu
    }

    @AfterClass(alwaysRun = true)
    fun teardown() {
        if (::client.isInitialized) client.close()
        if (::server.isInitialized) server.close()
    }

    private fun describe(stack: ItemStack?) = stack?.let { "${it.item.identifier.path} x${it.count} +${it.components.added} -${it.components.removed}" } ?: "nothing"

    private fun replace(slot: Int, item: String) = assertTrue("Replaced" in server.command("item replace entity Parity hotbar.$slot with $item"), item)

    /** Puts [first] and [second] into the inputs; the client's result must be [expected] and stay it, as the server corrects a wrong one. */
    private fun assertResult(first: String?, second: String?, expected: String?) {
        for (slot in 0..1) if (menu[slot] != null) ContainerClicks.click(menu, slot, 1, Container.THROW)
        server.command("clear Parity")
        server.command("kill @e[type=minecraft:item]")
        await(10_000L, { "Inventory was not cleared" }) { menu.slots.all { it.stack == null } }
        val inputs = listOf(first, second)
        for ((slot, input) in inputs.withIndex()) if (input != null) replace(slot, input)
        if (expected != null) replace(2, expected)
        await(10_000L, { "Items did not arrive" }) { (inputs + expected).withIndex().all { (slot, item) -> item == null || menu[30 + slot] != null } }
        for ((slot, input) in inputs.withIndex()) {
            if (input == null) continue
            ContainerClicks.click(menu, 30 + slot, 0, Container.PICKUP)
            ContainerClicks.click(menu, slot, 0, Container.PICKUP)
        }
        val case = "$first and $second"
        val wanted = menu[32]
        for ((slot, input) in inputs.withIndex()) assertEquals(menu[slot] != null, input != null, "$case, input $slot")
        val local = menu[2]
        Thread.sleep(300)
        val message = "$case: client ${describe(local)}, server ${describe(menu[2])}, expected ${describe(wanted)}"
        assertTrue(ContainerClicks.same(menu[2], wanted), message)
        assertTrue(ContainerClicks.same(local, wanted), message)
    }

    @Test
    fun oneInput() {
        assertResult("iron_sword[damage=100]", null, null)
        assertResult("iron_sword[damage=100,repair_cost=7]", null, null)
        assertResult("iron_sword[damage=100,enchantments={sharpness:3},repair_cost=7]", null, "iron_sword[damage=100]")
        assertResult(null, "iron_sword[damage=100,enchantments={sharpness:3},repair_cost=7]", "iron_sword[damage=100]")
        assertResult("iron_sword[enchantments={vanishing_curse:1}]", null, "iron_sword[enchantments={vanishing_curse:1},repair_cost=1]")
        assertResult("iron_sword[enchantments={sharpness:3,vanishing_curse:1,binding_curse:1},repair_cost=7]", null, "iron_sword[enchantments={vanishing_curse:1,binding_curse:1},repair_cost=3]")
        assertResult("iron_sword[unbreakable={},enchantments={sharpness:1},damage=100,custom_name=\"A\"]", null, "iron_sword[unbreakable={},damage=100,custom_name=\"A\"]")
        assertResult("stone[enchantments={sharpness:1}]", null, "stone")
        assertResult("stone[enchantments={sharpness:1}] 2", null, null)
        assertResult("stone[stored_enchantments={smite:1,vanishing_curse:1}]", null, "stone[stored_enchantments={smite:1,vanishing_curse:1}]")
        assertResult("stone[!enchantments,stored_enchantments={smite:1}]", null, "stone[!enchantments,stored_enchantments={smite:1}]")
    }

    @Test
    fun enchantedBook() {
        assertResult("enchanted_book[stored_enchantments={sharpness:3},custom_name=\"N\",repair_cost=5]", null, "book[custom_name=\"N\"]")
        assertResult("enchanted_book[stored_enchantments={sharpness:3,vanishing_curse:1}]", null, "enchanted_book[stored_enchantments={vanishing_curse:1},repair_cost=1]")
        assertResult("enchanted_book[stored_enchantments={sharpness:3}]", "enchanted_book[stored_enchantments={sharpness:3}]", null)
        assertResult("enchanted_book[stored_enchantments={sharpness:3},rarity=common,max_stack_size=64]", null, "book")
        assertResult("enchanted_book[stored_enchantments={sharpness:3},!rarity]", null, "book[!rarity]")
        assertResult("enchanted_book[stored_enchantments={sharpness:3},!enchantment_glint_override]", null, "book")
    }

    @Test
    fun durability() {
        assertResult("iron_sword[damage=100]", "iron_sword[damage=50]", "iron_sword")
        assertResult("iron_sword[damage=200]", "iron_sword[damage=240]", "iron_sword[damage=178]")
        assertResult("golden_sword[damage=30]", "golden_sword[damage=31]", "golden_sword[damage=28]")
        assertResult("iron_sword[damage=100]", "diamond_sword[damage=50]", null)
        assertResult("iron_sword[max_damage=500,damage=400]", "iron_sword[max_damage=1000,damage=900]", "iron_sword[max_damage=1000,damage=750]")
        assertResult("stone[max_damage=100,damage=50,max_stack_size=1]", "stone[max_damage=100,damage=60,max_stack_size=1]", "stone[max_damage=100,damage=5,max_stack_size=1]")
        assertResult("iron_sword[damage=200]", "iron_sword[unbreakable={},enchantments={sharpness:1},damage=240]", "iron_sword[damage=178]")
        assertResult("iron_sword[unbreakable={},enchantments={sharpness:1},damage=100]", "iron_sword[damage=100]", null)
        assertResult("iron_sword[damage=200]", "iron_sword[!max_damage,enchantments={sharpness:1}]", "iron_sword[damage=188]")
    }

    @Test
    fun components() {
        assertResult("iron_sword[damage=240,enchantments={sharpness:3},custom_name=\"A\",repair_cost=7]", "iron_sword[damage=240,custom_name=\"B\",lore=[\"y\"],repair_cost=15]", "iron_sword[damage=218,custom_name=\"A\"]")
        assertResult("iron_sword[enchantments={vanishing_curse:1}]", "iron_sword[enchantments={binding_curse:1}]", "iron_sword[enchantments={vanishing_curse:1,binding_curse:1},repair_cost=3]")
        assertResult("iron_sword", "iron_sword[enchantments={sharpness:2,vanishing_curse:3}]", "iron_sword[enchantments={vanishing_curse:3},repair_cost=1]")
        assertResult("iron_sword[enchantments={vanishing_curse:1}]", "iron_sword[enchantments={vanishing_curse:3}]", "iron_sword[enchantments={vanishing_curse:1},repair_cost=1]")
        assertResult("iron_sword[!enchantments]", "iron_sword[enchantments={vanishing_curse:3}]", "iron_sword[!enchantments]")
        assertResult("iron_sword[enchantments={vanishing_curse:3}]", "iron_sword[enchantments={vanishing_curse:2}]", "iron_sword[enchantments={vanishing_curse:3},repair_cost=1]")
    }

    @Test
    fun stackable() {
        assertResult("stone[enchantments={sharpness:1}]", "stone[enchantments={sharpness:1}]", "stone 2")
        assertResult("stone[enchantments={vanishing_curse:1}]", "stone[enchantments={vanishing_curse:1}]", "stone[enchantments={vanishing_curse:1},repair_cost=1] 2")
        assertResult("stone[enchantments={sharpness:1}]", "stone[enchantments={sharpness:2}]", null)
        assertResult("stone[enchantments={sharpness:1}] 2", "stone[enchantments={sharpness:1}]", null)
        assertResult("stone[enchantments={sharpness:1}]", "stone[enchantments={sharpness:1}] 2", null)
        assertResult("stone[enchantments={sharpness:1},max_stack_size=1]", "stone[enchantments={sharpness:1},max_stack_size=1]", null)
    }
}
