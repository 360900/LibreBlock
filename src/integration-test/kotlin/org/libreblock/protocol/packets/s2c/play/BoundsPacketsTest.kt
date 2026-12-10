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

import org.libreblock.protocol.packets.s2c.common.ChannelS2CP
import org.libreblock.protocol.packets.s2c.common.CustomReportDetailsS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVectorError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkBiomeS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkS2CP
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class BoundsPacketsTest {
    private val session = session()

    fun `custom payload`() {
        val test = "19 0E 6D 69 6E 65 63 72 61 66 74 3A 74 65 73 74"
        assertEquals(readVector(session, "$test ${repeat("00", 1048576)}", ::ChannelS2CP).data.size, 1048576)
        readVectorError(session, "$test ${repeat("00", 1048577)}", ::ChannelS2CP)
        readVector(session, "19 0F 6D 69 6E 65 63 72 61 66 74 3A 62 72 61 6E 64 00", ::ChannelS2CP)
    }

    fun `chunks biomes`() {
        val prefix = "0E 01 00 00 00 00 00 00 00 00"
        assertEquals(readVector(session, "$prefix 80 80 80 01 ${repeat("00", 2097152)}", ::ChunkBiomeS2CP).data.size, 1)
        readVectorError(session, "$prefix 81 80 80 01 ${repeat("00", 2097152)}", ::ChunkBiomeS2CP)
    }

    fun `chunk with light`() {
        val prefix = "2F 00 00 00 00 00 00 00 00 00"
        readVector(session, "$prefix 80 80 80 01 ${repeat("00", 2097152)} ${repeat("00", 7)}", ::ChunkS2CP)
        readVectorError(session, "$prefix 81 80 80 01 ${repeat("00", 2097152)} ${repeat("00", 7)}", ::ChunkS2CP)
    }

    fun `custom report details`() {
        val key = repeat("61", 128)
        val value = repeat("62", 4096)
        readVector(session, "8C 01 01 80 01 $key 80 20 $value", ::CustomReportDetailsS2CP)
        readVectorError(session, "8C 01 01 81 01 ${repeat("61", 129)}", ::CustomReportDetailsS2CP)
        readVectorError(session, "8C 01 01 80 01 $key 81 20 ${repeat("62", 4097)}", ::CustomReportDetailsS2CP)
        readVectorError(session, "8C 01 21 ${repeat("00 00", 33)}", ::CustomReportDetailsS2CP)
        assertEquals(readVector(session, "8C 01 02 01 61 01 78 01 61 01 79", ::CustomReportDetailsS2CP).details, mapOf("a" to "y"))
    }
}
