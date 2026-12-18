/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.terminal.commands

import org.libreblock.commands.nodes.RootNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.stack.print.StringPrintTarget
import org.libreblock.commands.util.CommandReader
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.terminal.commands.rendering.ReloadCommand
import org.libreblock.terminal.commands.session.ItemCommand
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Terminal commands report failures as command errors instead of throwing. */
@Test(groups = ["command"])
class TerminalCommandsTest {

    private fun execute(command: Command, line: String, session: PlaySession? = null): String {
        val print = StringPrintTarget()
        RootNode().addChild(command.node!!).execute(CommandReader(line), CommandStack(session, print))
        return print.toString()
    }

    fun `reload without rendering`() {
        for (type in arrayOf("shaders", "textures")) {
            assertTrue("Rendering is not loaded!" in execute(ReloadCommand, "reload $type"))
        }
    }

    fun `item create outside of creative`() {
        val session = createSession()
        session.player.testEntryGamemode(Gamemodes.SURVIVAL)
        assertTrue("Not in creative mode!" in execute(ItemCommand, "item create minecraft:stone", session))
        session.assertNoPacket()
    }

    fun `item create unknown item`() {
        val session = createSession()
        session.player.testEntryGamemode(Gamemodes.CREATIVE)
        assertTrue("Item type not found: minecraft:no_such_item" in execute(ItemCommand, "item create minecraft:no_such_item", session))
        session.assertNoPacket()
    }

    fun `item create in creative`() {
        val session = createSession()
        session.player.testEntryGamemode(Gamemodes.CREATIVE)
        assertEquals(execute(ItemCommand, "item create minecraft:stone", session), "")
        val packet = session.test().take() as ItemStackCreateC2SP
        assertEquals(packet.item!!.item, session.registries.item[minecraft("stone")])
        assertEquals(packet.item!!.count, 64)
    }
}
