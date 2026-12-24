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

package org.libreblock.parity

import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.input.interaction.LocalPick
import org.libreblock.parity.ParityUtil.await
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.via.ViaTranslation
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.DataProvider
import org.testng.annotations.Test

/** Servers that leave picking to the client: a stack they gave is found again. */
class OldServerPickParityTest {

    @DataProvider
    fun servers(): Array<Array<Any>> = arrayOf(
        arrayOf("1.16.5", 754, "pig_spawn_egg"),
        arrayOf("1.8.9", 47, "spawn_egg"),
    )

    @Test(dataProvider = "servers")
    fun ownedItemIsSelected(version: String, protocol: Int, egg: String) {
        // the native transport of 1.8.9 does not run on current Java
        val server = VanillaServer(ParityUtil.release(version), mapOf("use-native-transport" to "false"))
        val session = PlaySession(NetworkConnection(ServerAddress(server.host, server.port), false, serverProtocol = protocol), OfflineAccount("Parity", null), ParityClient.version(VersionLoader.VANILLA))
        try {
            session.connect()
            await(60_000L, { "no join: ${session.state} ${session.error}" }) { session.state == PlaySessionStates.PLAYING && session.world.loaded }
            server.command("gamemode survival Parity")
            server.command("give Parity stone 1")
            server.command("give Parity armor_stand 3")
            server.command(if (protocol == 47) "give Parity $egg 5 90" else "give Parity $egg 5")
            val items = session.registries.item
            for (name in listOf("pig_spawn_egg", "item_frame", "armor_stand")) assertTrue(ViaTranslation.hasItem(protocol, items.getId(items[minecraft(name)]!!)), name)
            for (name in listOf("glow_item_frame", "iron_golem_spawn_egg", "allay_spawn_egg")) assertFalse(ViaTranslation.hasItem(protocol, items.getId(items[minecraft(name)]!!)), name)
            val inventory = session.player.items.inventory
            await(10_000L, { "no items: ${(0..8).map { inventory.getHotbarSlot(it) }}" }) { inventory.getHotbarSlot(2) != null }
            val picks = LocalPick(session)
            for ((slot, name) in listOf(1 to "armor_stand", 2 to "pig_spawn_egg")) {
                val stack = ItemStack(items[minecraft(name)]!!)
                picks.take(stack)
                assertEquals(session.player.items.hotbar, slot, "$name: ${inventory.getHotbarSlot(slot)?.let { "$it ${it.components} ${it.nbt} ${it.hide} ${it.display}" }}")
            }
        } finally {
            session.terminate()
            server.close()
        }
    }
}
