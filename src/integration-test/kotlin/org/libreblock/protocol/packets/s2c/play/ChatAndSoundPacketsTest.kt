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

import org.libreblock.data.SoundCategories
import org.libreblock.data.chat.filter.PassFilter
import org.libreblock.data.chat.filter.SemiFilter
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVectorError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.block.chunk.light.ChunkLightS2CP
import org.libreblock.protocol.packets.s2c.play.chat.SignedChatMessageS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugEntityValueS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugEventS2CP
import org.libreblock.protocol.packets.s2c.play.sound.EntitySoundS2CP
import org.libreblock.protocol.packets.s2c.play.sound.SoundEventS2CP
import org.libreblock.protocol.packets.s2c.play.sound.StopSoundS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class ChatAndSoundPacketsTest {
    private val session = session()
    private val sound = "00 0B 6D 69 6E 65 63 72 61 66 74 3A 78 00"

    fun `sound packets`() {
        val entity = readVector(session, "77 $sound 0A 05 3F 80 00 00 3F 80 00 00 00 00 00 00 00 00 00 00", ::EntitySoundS2CP)
        assertEquals(entity.category, SoundCategories.UI)
        assertEquals(entity.entityId, 5)

        readVectorError(session, "77 $sound 0B 05 3F 80 00 00 3F 80 00 00 00 00 00 00 00 00 00 00", ::EntitySoundS2CP)
        readVectorError(session, "77 $sound FF FF FF FF 0F 05 3F 80 00 00 3F 80 00 00 00 00 00 00 00 00 00 00", ::EntitySoundS2CP)

        val positioned = readVector(session, "78 $sound 0A 00 00 00 00 00 00 00 00 00 00 00 00 3F 80 00 00 3F 80 00 00 00 00 00 00 00 00 00 00", ::SoundEventS2CP)
        assertEquals(positioned.category, SoundCategories.UI)
        readVectorError(session, "78 $sound 0B 00 00 00 00 00 00 00 00 00 00 00 00 3F 80 00 00 3F 80 00 00 00 00 00 00 00 00 00 00", ::SoundEventS2CP)
        readVectorError(session, "78 $sound FF FF FF FF 0F 00 00 00 00 00 00 00 00 00 00 00 00 3F 80 00 00 3F 80 00 00 00 00 00 00 00 00 00 00", ::SoundEventS2CP)

        assertEquals(readVector(session, "7A 01 0A", ::StopSoundS2CP).category, SoundCategories.UI)
        val stop = readVector(session, "7A 05 0A", ::StopSoundS2CP)
        assertEquals(stop.category, SoundCategories.UI)
        assertNull(stop.sound)
        readVectorError(session, "7A 01 0B", ::StopSoundS2CP)
        readVectorError(session, "7A 01 FF FF FF FF 0F", ::StopSoundS2CP)
    }

    fun `player chat filter`() {
        val pass = readVector(session, "43 00 ${repeat("00", 16)} 00 00 01 61 ${repeat("00", 8)} ${repeat("00", 8)} 00 00 00 01 ${text("n")} 00", ::SignedChatMessageS2CP)
        assertTrue(pass.filter is PassFilter)
        val fully = readVector(session, "43 00 ${repeat("00", 16)} 00 00 01 61 ${repeat("00", 8)} ${repeat("00", 8)} 00 00 01 01 ${text("n")} 00", ::SignedChatMessageS2CP)
        assertTrue(fully.filter !is PassFilter)
        val partial = readVector(session, "43 00 ${repeat("00", 16)} 00 00 01 61 ${repeat("00", 8)} ${repeat("00", 8)} 00 00 02 01 09 01 ${text("n")} 00", ::SignedChatMessageS2CP)
        assertTrue(partial.filter is SemiFilter)
        assertEquals((partial.filter as SemiFilter).bitset.get(0), true)
        assertEquals((partial.filter as SemiFilter).bitset.get(3), true)
        assertEquals((partial.filter as SemiFilter).bitset.get(1), false)
    }

    fun `chat content bound`() {
        val prefix = "43 00 ${repeat("00", 16)} 00 00"
        val suffix = "${repeat("00", 8)} ${repeat("00", 8)} 00 00 00 01 ${text("n")} 00"
        readVector(session, "$prefix 80 02 ${repeat("61", 256)} $suffix", ::SignedChatMessageS2CP)
        readVectorError(session, "$prefix 81 02 ${repeat("61", 257)} $suffix", ::SignedChatMessageS2CP)
    }

    fun `light update bit sets`() {
        val array = repeat("7F", 2048)
        val light = readVector(session, "32 00 00 01 02 00 00 00 01 80 10 $array 00", ::ChunkLightS2CP)
        assertEquals(light.light.skyMask.get(1), true)
        assertEquals(light.light.skyMask.get(0), false)
        assertTrue(light.light.skyArrays.single().size == 2048)

        assertTrue(readVector(session, "32 00 00 02 00 02 00 00 00 00 00", ::ChunkLightS2CP).light.skyMask.get(9))
        assertTrue(readVector(session, "32 00 00 00 00 00 00 00 00", ::ChunkLightS2CP).light.skyMask.isEmpty)
        assertEquals(readVector(session, "32 00 00 02 02 00 00 00 00 00 00", ::ChunkLightS2CP).light.skyMask.get(1), true)

        readVectorError(session, "32 00 00 02 00", ::ChunkLightS2CP)
        readVectorError(session, "32 00 00 01 02 00 00 00 01 81 10", ::ChunkLightS2CP)
    }

    fun `debug subscriptions`() {
        fun node(x: Int, y: Int, z: Int, type: Int) = "%08x %08x %08x %s 00 %02x %08x".format(x, y, z, repeat("00", 8), type, 0)
        val n1 = node(1, 2, 3, 1)
        val n2 = node(4, 5, 6, 2)
        val n3 = node(7, 8, 9, 3)
        val n4 = node(10, 11, 12, 0)
        val target = "00 00 00 00 00 00 00 00"
        val entityPath = readVector(session, "1D 07 05 01 00 00 00 00 01 $target 01 $n1 01 $n2 01 $n3 01 $n4 41 80 00 00 AC 02", ::DebugEntityValueS2CP)
        val data = entityPath.update.data as org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData.EntityPath
        assertEquals(data.reached, false)
        assertEquals(data.nextBlockIndex, 1)
        assertEquals(data.nodes.size, 1)
        assertEquals(data.openSet.size, 1)
        assertEquals(data.closedSet.size, 1)
        assertEquals(data.targetNodes.size, 1)
        assertEquals(data.maxNodeDistance, 16.0f)
        assertEquals(data.stuckCountdown, 300)

        readVector(session, "1E 05 ${repeat("00", 17)} 41 80 00 00 04", ::DebugEventS2CP)
        readVectorError(session, "1D 07 00 00", ::DebugEntityValueS2CP)
        readVectorError(session, "1E 00", ::DebugEventS2CP)

        val goals = readVector(session, "1D 07 04 01 02 01 01 06 61 74 74 61 63 6B 03 00 01 78", ::DebugEntityValueS2CP)
        val selectors = goals.update.data as org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData.GoalSelectors
        assertEquals(selectors.goals.size, 2)
        assertEquals(selectors.goals[0].name, "attack")
        assertEquals(selectors.goals[0].priority, 1)
        assertTrue(selectors.goals[0].running)
        assertEquals(selectors.goals[1].name, "x")
        assertEquals(selectors.goals[1].priority, 3)
        assertTrue(!selectors.goals[1].running)

        readVector(session, "1E 04 01 01 01 01 78", ::DebugEventS2CP)
        readVectorError(session, "1D 07 10", ::DebugEntityValueS2CP)
        readVectorError(session, "1D 07 04 01 02 01 01 01 61", ::DebugEntityValueS2CP)
        readVectorError(session, "1D 07 04 01 01 01 01 80 02 " + repeat("61", 256), ::DebugEntityValueS2CP)
        readVectorError(session, "1D 07 05 01 ${repeat("00", 17)} 41 80 00 00", ::DebugEntityValueS2CP)
    }
}
