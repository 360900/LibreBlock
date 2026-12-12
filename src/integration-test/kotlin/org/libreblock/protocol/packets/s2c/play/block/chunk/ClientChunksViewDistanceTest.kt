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

package org.libreblock.protocol.packets.s2c.play.block.chunk

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.view.ViewDistanceChangeEvent
import org.libreblock.data.world.view.WorldView
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.settings.ClientSettingsManager
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["client-chunks"])
class ClientChunksViewDistanceTest {

    private fun session() = ChunkFormatTestUtil.session().apply {
        world::view.forceSet(WorldView(this))
    }

    fun `render distance option defaults and heap cap`() {
        assertEquals(BlockProfile.DEFAULT_VIEW_DISTANCE, 12)
        assertEquals(ClientSettingsManager.MIN_VIEW_DISTANCE, 2)
        assertEquals(ClientSettingsManager.maxViewDistance(999_999_999L), 16)
        assertEquals(ClientSettingsManager.maxViewDistance(1_000_000_000L), 32)
        assertEquals(BlockProfile().viewDistance, 12)
    }

    fun `login with d 10 sets E 10 and r 13`() {
        val session = session()
        session.world.view.viewDistance = 12
        session.world.view.serverViewDistance = 10
        session.world.chunks.setRadius(10)

        assertEquals(session.world.view.viewDistance, 10)
        assertEquals(session.world.chunks.radius, 13)
    }

    fun `radius packet 62 20 raises E to V and r to 35`() {
        val session = session()
        session.world.view.viewDistance = 12
        session.world.view.serverViewDistance = 10
        session.world.chunks.setRadius(10)

        val changes = mutableListOf<Int>()
        session.events.listen<ViewDistanceChangeEvent> { changes += it.viewDistance }

        val packet = bytes("62 20")
        assertEquals(packet[0].toInt() and 0xFF, 98)
        ViewDistanceS2CP(ChunkFormatTestUtil.buffer(session, packet.copyOfRange(1, packet.size))).handle(session)

        assertEquals(session.world.view.viewDistance, 12)
        assertEquals(session.world.chunks.radius, 35)
        assertEquals(changes, listOf(12))
    }

    fun `non-positive radius keeps E equal to V and r 5`() {
        val session = session()
        session.world.view.viewDistance = 12

        for (d in listOf(0, -5)) {
            ViewDistanceS2CP(ChunkFormatTestUtil.buffer(session, ChunkFormatTestUtil.varInt(d))).handle(session)
            assertEquals(session.world.view.viewDistance, 12)
            assertEquals(session.world.chunks.radius, 5)
        }
    }

    fun `radius 9 with V 8 and d 8 keeps E 8 without change event and sets r 12`() {
        val session = session()
        session.world.view.viewDistance = 8
        session.world.view.serverViewDistance = 8
        session.world.chunks.setRadius(8)

        val changes = mutableListOf<Int>()
        session.events.listen<ViewDistanceChangeEvent> { changes += it.viewDistance }

        ViewDistanceS2CP(ChunkFormatTestUtil.buffer(session, ChunkFormatTestUtil.varInt(9))).handle(session)

        assertEquals(session.world.view.viewDistance, 8)
        assertEquals(session.world.chunks.radius, 12)
        assertEquals(changes, emptyList<Int>())
    }

    fun `center packet 61 05 FD FF FF FF 0F sets center to 5 -3`() {
        val session = session()
        val packet = bytes("61 05 FD FF FF FF 0F")
        assertEquals(packet[0].toInt() and 0xFF, 97)
        ChunkCenterS2CP(ChunkFormatTestUtil.buffer(session, packet.copyOfRange(1, packet.size))).handle(session)

        assertEquals(session.world.chunks.center, ChunkPosition(5, -3))
    }
}
