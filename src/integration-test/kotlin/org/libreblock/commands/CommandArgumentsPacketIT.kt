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

package org.libreblock.commands

import org.libreblock.commands.arguments.*
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.chat.CommandsS2CP
import org.libreblock.protocol.packets.s2c.play.chat.CommandSuggestionsS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityEventS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["protocol", "command"])
class CommandArgumentsPacketIT {

    fun `commands packet builds 26_4 tree with restricted flag and custom suggestions`() {
        val session = session()
        // Root -> literal "gm" (flags=0x25: literal|executable|restricted) -> arg "x" bool (flags=0x12: arg|customSuggestions) literal ["foo"]
        // Node 0: root (00) with child [1]
        // Node 1: literal "gm" (flags 0x25 = 1|4|32) with child [2]
        // Node 2: arg "x" (flags 0x16 = 2|4|16), type 4 (bool), suggestion type 4 (literal) ["foo"]
        val hex = "11 03 00 01 01 25 01 02 02 67 6D 16 00 01 78 04 04 01 03 66 6F 6F 00"
        val packet = readVector(session, hex, ::CommandsS2CP)
        packet.handle(session)

        val dispatcher = session.commandDispatcher
        val gmNode = dispatcher.root.children.single() as CommandNode26.Literal
        assertEquals(gmNode.name, "gm")
        assertTrue(gmNode.restricted)
        assertTrue(gmNode.executable)

        val argNode = gmNode.children.single() as CommandNode26.Argument
        assertEquals(argNode.name, "x")
        assertEquals(argNode.customSuggestion, CustomSuggestionSpec.Literal(listOf("foo")))

        // Normal context holds restricted permission; restricted context does not
        assertTrue(dispatcher.parse("gm", CommandParseContext.normal({ 0 }), 0).isValid())
        assertFalse(dispatcher.parse("gm", CommandParseContext.restricted(), 0).isValid())
    }

    fun `entity events 24 to 28 update local player permission level`() {
        val session = session()
        val player = session.player
        player.id = 42
        session.world.entities.add(42, null, player)

        // EntityEventS2CP: packet id (dummy 00), entityId (int 42 = 00 00 00 2A), eventId (ubyte 26 = 1A -> level 2)
        val gained = readVector(session, "00 00 00 00 2A 1A", ::EntityEventS2CP)
        assertTrue(gained.renderInBatch, "gaining game master waits for the render thread")
        gained.handle(session)
        assertEquals(player.permissionLevel, 2)
        assertTrue(session.createCommandContext().canUseSelectors())

        // Event 25 -> level 1 -> no selectors
        val lost = readVector(session, "00 00 00 00 2A 19", ::EntityEventS2CP)
        assertTrue(lost.renderInBatch, "losing game master waits for the render thread")
        lost.handle(session)
        assertEquals(player.permissionLevel, 1)
        assertFalse(session.createCommandContext().canUseSelectors())

        val unchanged = readVector(session, "00 00 00 00 2A 19", ::EntityEventS2CP)
        assertFalse(unchanged.renderInBatch, "an unchanged game master status does not wait for the render thread")
        val other = readVector(session, "00 00 00 00 2B 1A", ::EntityEventS2CP)
        assertFalse(other.renderInBatch, "another entity's permission event does not wait for the render thread")
    }

    fun `unexpected command suggestions id -1 throws handling error`() {
        val session = session()
        val manager = ServerSuggestionManager { _, _ -> }
        // id = -1 (varint FF FF FF FF 0F), start = 0, length = 0, matches = []
        val packet = readVector(session, "10 FF FF FF FF 0F 00 00 00", ::CommandSuggestionsS2CP)
        assertThrows(IllegalStateException::class.java) {
            manager.onResponse(packet.id, packet.start, packet.length, emptyList())
        }
    }
}
