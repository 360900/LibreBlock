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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import org.libreblock.data.entities.event.EntityEvents
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVectorError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.NbtResponseS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugBlockValueS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugChunkValueS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugEntityValueS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugEventS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugSampleS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityEventS2CP
import org.libreblock.protocol.packets.s2c.play.world.GameTestHighlightPosS2CP
import org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class DebugOverlayPacketsTest {
    private val session = session()

    fun `tick time sample longer than 4 values is a packet error`() {
        val four = read(session, "04 ${repeat("00 00 00 00 00 00 00 01", 4)} 00", ::DebugSampleS2CP)
        four.handle(session)
        assertEquals(session.debugSamples.ticks.size, 1)
        readError(session, "05 ${repeat("00 00 00 00 00 00 00 01", 5)} 00", ::DebugSampleS2CP)
    }

    fun `unknown debug sample type is a packet error`() {
        readVectorError(session, "1F 01 00 00 00 00 00 00 00 01 01", ::DebugSampleS2CP)
    }

    fun `out of range block intersection is a packet error`() {
        val update = readVector(session, "1D 05 06 01 02", ::DebugEntityValueS2CP).update
        assertEquals(update.type, 6)
        assertEquals((update.data as DebugSubscriptionData.EntityBlockIntersection).id, 2)
        readVectorError(session, "1D 05 06 01 03", ::DebugEntityValueS2CP)
    }

    fun `out of range path node types decode as blocked`() {
        val header = "1D 07 05 01 00 00 00 00 01 ${repeat("00", 8)} 01"
        val node = "00 00 00 01 00 00 00 02 00 00 00 03 ${repeat("00", 8)} 00"
        val tail = "00 00 00 00 00 00 00 41 80 00 00 00"
        for ((type, expected) in listOf("1A" to 26, "1B" to 0, "FF FF FF FF 0F" to 0)) {
            val packet = readVector(session, "$header $node $type $tail", ::DebugEntityValueS2CP)
            val path = packet.update.data as DebugSubscriptionData.EntityPath
            assertEquals(path.nodes.single().type, expected, "path node type $type")
        }
    }

    fun `unknown and sample-only debug subscriptions are packet errors`() {
        readVectorError(session, "1D 05 00 00", ::DebugEntityValueS2CP)
        readError(session, "${repeat("00", 8)} 00 00", ::DebugChunkValueS2CP)
        readError(session, "${repeat("00", 8)} 00 00", ::DebugBlockValueS2CP)
        readError(session, "00", ::DebugEventS2CP)
        readError(session, "10", ::DebugEventS2CP)
    }

    fun `entity events 22 and 23 set reduced debug info and 24 to 28 set permission level`() {
        EntityEvents.load()
        session.world.entities.add(41, null, session.player)
        session.player.id = 41
        read(session, "00 00 00 29 16", ::EntityEventS2CP).handle(session)
        assertTrue(session.player.reducedDebugInfo)
        read(session, "00 00 00 29 17", ::EntityEventS2CP).handle(session)
        assertFalse(session.player.reducedDebugInfo)
        read(session, "00 00 00 29 1A", ::EntityEventS2CP).handle(session)
        assertEquals(session.player.permissionLevel, 2)
        read(session, "00 00 00 29 18", ::EntityEventS2CP).handle(session)
        assertEquals(session.player.permissionLevel, 0)
    }

    fun `game test highlight pos stores markers and clears on reset`() {
        read(session, "${repeat("00", 16)}", ::GameTestHighlightPosS2CP).handle(session)
        assertEquals(session.debugSubscriber.highlights().size, 1)
        session.debugSubscriber.clear()
        assertTrue(session.debugSubscriber.highlights().isEmpty())
    }

    fun `tag query response invokes registered callback`() {
        var received: Any? = null
        val tx = session.debugSubscriber.registerTagQuery { received = it }
        read(session, String.format("%02X 0A 00", tx), ::NbtResponseS2CP).handle(session)
        assertEquals(received, emptyMap<String, Any>())
    }

    fun `only the newest tag query is answered`() {
        val session = createSession()
        val received = mutableListOf<String>()
        assertEquals(session.debugSubscriber.registerTagQuery { received += "a" }, 0)
        assertEquals(session.debugSubscriber.registerTagQuery { received += "b" }, 1)
        for (id in listOf(0, 2, 1, 1)) session.debugSubscriber.completeTagQuery(id, null)
        assertEquals(received, listOf("b"))
    }
}
