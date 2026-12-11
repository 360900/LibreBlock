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

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.network.session.play.load.ClientLoadTracker
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class GameEventTest {

    private fun packet(session: PlaySession, id: Int) = GameEventS2CP(PlayInByteBuffer(byteArrayOf(id.toByte(), 0, 0, 0, 0), session))

    private fun session() = SessionTestUtil.createSession().apply { world.loaded = true }

    fun `unknown game events are ignored`() {
        val session = session()
        val packet = packet(session, 200)
        assertNull(packet.event)
        packet.handle(session)
    }

    fun `level chunks load start makes the client wait for its chunk`() {
        val session = session()
        session.registries.gameEvent.addItem(minecraft("level_chunks_load_start"), 13)
        val packet = packet(session, 13)
        assertEquals(packet.event, minecraft("level_chunks_load_start"))
        session.load.start(WorldLoadReasons.OTHER)
        try {
            assertEquals(session.load.tracker?.state, ClientLoadTracker.States.WAITING_FOR_SERVER)
            packet.handle(session)
            assertNotEquals(session.load.tracker?.state ?: ClientLoadTracker.States.READY, ClientLoadTracker.States.WAITING_FOR_SERVER)
        } finally {
            session.load.stop()
        }
    }
}
