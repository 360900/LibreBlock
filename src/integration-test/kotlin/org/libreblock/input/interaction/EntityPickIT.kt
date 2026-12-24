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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.Container
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.creative
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.press
import org.libreblock.input.interaction.InteractionSpecUtil.spawn
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.protocol.packets.c2s.play.item.PickItemFromEntityC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Picking an entity on a server that does not pick for the client; the slots are those of the parity tests. */
@Test(groups = ["interaction"])
class EntityPickIT {

    /** The item ids of these tests are not the client's: a near release has them all. */
    private fun player(creative: Boolean = true, protocol: Int = 768): LocalPlayerEntity {
        val player = create()
        if (creative) player.creative()
        (player.session.connection as TestNetwork).serverProtocol = protocol
        return player
    }

    private fun LocalPlayerEntity.stack(name: String, count: Int = 1, vararg components: Pair<String, Any?>) =
        ItemStack(item(session, name), count, components = ItemComponents(added = components.associate { (type, value) -> minecraft(type) to value }))

    private fun LocalPlayerEntity.put(slot: Int, name: String, count: Int = 1, vararg components: Pair<String, Any?>) = items.inventory.setInventoryItem(slot, stack(name, count, *components))
    private fun LocalPlayerEntity.at(slot: Int) = items.inventory.getInventoryItem(slot)?.let { "${it.item.identifier.path} ${it.count}" }

    private fun LocalPlayerEntity.drain() = generateSequence<C2SPacket> { (session.connection as TestNetwork).take() }.toList()

    private fun LocalPlayerEntity.pick(): List<C2SPacket> {
        drain()
        session.camera.interactions.pick.local.take(stack("pig_spawn_egg"))
        return drain()
    }

    private fun aim(protocol: Int): LocalPlayerEntity {
        val player = player(protocol = protocol)
        player.session.spawn(Pig, Vec3d(0.5, 64.8, 2.5))
        player.drain()
        player.press(Keys.PICK)
        return player
    }

    fun `middle click on a pig of an old server gives its egg`() {
        val player = aim(768)
        assertTrue(player.clientTick().none { it is PickItemFromEntityC2SP })
        assertEquals(player.at(0), "pig_spawn_egg 1")
    }

    fun `a server that picks is asked`() {
        val player = aim(769)
        assertEquals(player.clientTick().filterIsInstance<PickItemFromEntityC2SP>().single().entityId, 10)
        assertNull(player.at(0))
    }

    fun `a framed item is given with its components, an empty frame itself`() {
        val player = player()
        val frame = player.session.spawn(ItemFrame, Vec3d(0.5, 64.5, 2.5))
        val picks = player.session.camera.interactions.pick.local
        assertEquals(picks.stack(frame)!!.item.identifier, minecraft("item_frame"))
        val stone = player.stack("stone", 1, "custom_name" to "A")
        frame.data.set(generateSequence(player.session.registries) { it.parent }.firstNotNullOf { registries -> registries.entityDataIndexMap.entries.firstOrNull { "ITEM_FRAME_ITEM" in it.key.names } }.value, stone)
        assertEquals(picks.stack(frame), stone)
    }

    fun `creative takes the next empty slot`() {
        val player = player()
        player.items.hotbar = 1
        player.put(1, "stone")
        val packet = player.pick().filterIsInstance<ItemStackCreateC2SP>().single()
        assertEquals(packet.slot, 38)
        assertEquals(player.items.hotbar, 2)
        assertEquals(player.at(2), "pig_spawn_egg 1")
        assertEquals(player.pick(), emptyList<C2SPacket>())
    }

    fun `creative with a full hotbar moves the held item away and spares enchanted ones`() {
        val player = player()
        for (slot in 0 until 9) player.put(slot, "stone", slot + 1)
        player.items.hotbar = 2
        player.put(2, "iron_sword", 1, "enchantments" to mapOf(0 to 1))
        assertEquals(player.pick().filterIsInstance<ItemStackCreateC2SP>().map { it.slot }, listOf(9, 39))
        assertEquals(player.items.hotbar, 3)
        assertEquals(player.at(2), "iron_sword 1")
        assertEquals(player.at(3), "pig_spawn_egg 1")
        assertEquals(player.at(9), "stone 4")
    }

    fun `creative with a full inventory replaces the item`() {
        val player = player()
        for (slot in 0 until 36) player.put(slot, "stone", 5)
        player.items.hotbar = 3
        assertEquals(player.pick().filterIsInstance<ItemStackCreateC2SP>().map { it.slot }, listOf(39))
        assertEquals(player.at(3), "pig_spawn_egg 1")
    }

    fun `an egg in the hotbar is selected`() {
        for (creative in listOf(true, false)) {
            val player = player(creative)
            player.put(6, "pig_spawn_egg", 5)
            assertEquals(player.pick(), emptyList<C2SPacket>())
            assertEquals(player.items.hotbar, 6)
        }
    }

    fun `an egg with other components is not the same`() {
        val player = player()
        player.items.hotbar = 6
        player.put(7, "pig_spawn_egg", 1, "custom_name" to "A")
        player.pick()
        assertEquals(player.items.hotbar, 6)
        assertEquals(player.at(6), "pig_spawn_egg 1")
    }

    fun `what the translation adds to an egg does not matter`() {
        val shown = "tooltip_display" to mapOf("split_lines" to false, "hide_tooltip" to false, "hidden_components" to emptyList<Int>())
        val range = "attack_range" to mapOf("max_reach" to 3.0f)
        val notes = mapOf<String, Any?>("VV|custom_data" to 1.toByte(), "VV|original_hashes" to mapOf("id" to 5))
        val player = player(creative = false)
        player.put(4, "pig_spawn_egg", 1, shown, range, "custom_data" to notes + ("own" to 1))
        player.put(5, "pig_spawn_egg", 1, "tooltip_display" to mapOf("hide_tooltip" to true, "hidden_components" to emptyList<Int>()))
        player.put(6, "pig_spawn_egg", 5, shown, range, "custom_data" to notes)
        assertEquals(player.pick(), emptyList<C2SPacket>())
        assertEquals(player.items.hotbar, 6)
    }

    fun `an egg in the inventory is swapped into the hotbar`() {
        for (creative in listOf(true, false)) {
            val player = player(creative)
            for (slot in 0 until 9) player.put(slot, "stone", slot + 1)
            player.put(12, "pig_spawn_egg", 5)
            player.items.hotbar = 5
            val click = player.pick().single() as ContainerClickC2SP
            assertEquals(listOf(click.slot, click.button, click.mode), listOf(12, 5, Container.SWAP))
            assertEquals(player.items.hotbar, 5)
            assertEquals(player.at(5), "pig_spawn_egg 5")
            assertEquals(player.at(12), "stone 6")
        }
    }

    fun `survival without the egg changes nothing`() {
        val player = player(creative = false)
        player.put(0, "stone")
        assertEquals(player.pick(), emptyList<C2SPacket>())
        assertEquals(player.items.hotbar, 0)
        assertEquals(player.at(0), "stone 1")
    }
}
