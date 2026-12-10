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

import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVectorError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.chat.CommandsS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class CommandsPacketTest {
    private val session = session()

    private fun read(hex: String) = readVector(session, hex, ::CommandsS2CP)

    private fun handlingError(hex: String) {
        val packet = read(hex)
        assertThrows(Throwable::class.java) { packet.handle(session) }
    }

    fun `commands tree`() {
        assertEquals(read("11 02 00 01 01 05 00 01 61 00").nodes.size, 2)
        val redirect = read("11 04 00 01 01 09 01 02 03 01 61 05 00 01 62 05 00 01 63 00")
        assertEquals(redirect.nodes.size, 4)
        assertEquals(redirect.nodes[1].redirectNode, 3)
        assertEquals(redirect.nodes[1].children!!.toList(), listOf(2))
        readVectorError(session, "11 04 00 01 01 09 03 01 02 01 61 05 00 01 62 05 00 01 63 00", ::CommandsS2CP)
    }

    fun `command argument types`() {
        assertEquals(read("11 02 00 01 01 12 00 01 6E 04 04 01 01 78 00").nodes.size, 2)
        read("11 02 00 01 01 06 00 01 6E 18 03 00 00 00 00 00 00 00 0A 00")
        read("11 02 00 01 01 02 00 01 6E 2B 15 6D 69 6E 65 63 72 61 66 74 3A 65 6E 74 69 74 79 5F 74 79 70 65 00")

        for (body in listOf(
            "02 00 01 6E 0B 02 3F F8 00 00 00 00 00 00",
            "02 00 01 6E 1D 00",
            "02 00 01 6E 3A 01 00 00 00 00",
            "02 00 01 6E 0C 03",
            "02 00 01 6E 20 02",
            "02 00 01 6E 29 06 5B 61 2D 7A 5D 2B 00",
            "02 00 01 6E 3D 01",
            "02 00 01 6E 30 01",
        )) {
            assertEquals(read("11 01 $body 00").nodes.size, 1, body)
        }
    }

    fun `command flags and roots`() {
        read("11 02 C0 01 01 C5 00 01 61 00")
        read("11 01 2C 00 05 00")
        read("11 01 03 00 00")
    }

    fun `configuration commands`() {
        assertEquals(read("15 02 00 01 01 05 00 01 61 00").nodes.size, 2)
    }

    fun `score holder property`() {
        val node = read("11 02 00 01 01 02 00 01 6E 30 02 00").nodes[1]
        assertEquals((node.parser as org.libreblock.commands.parser.minecraft.score.holder.ScoreHolderParser).allowMultiple, true)
        assertEquals((read("11 02 00 01 01 02 00 01 6E 30 00 00").nodes[1].parser as org.libreblock.commands.parser.minecraft.score.holder.ScoreHolderParser).allowMultiple, false)
    }

    fun `command decode errors`() {
        readVectorError(session, "11 02 00 01 01 06 00 01 6E 29 01 5B 00", ::CommandsS2CP)
        readVectorError(session, "11 02 00 01 01 06 00 01 6E 20 20", ::CommandsS2CP)
        readVectorError(session, "11 01 08 00 00 00", ::CommandsS2CP)
        readVectorError(session, "11 01 00 05 00", ::CommandsS2CP)
        readVectorError(session, "11 01 00 01", ::CommandsS2CP)
        readVectorError(session, "11 01 00 FF FF FF FF 0F 00", ::CommandsS2CP)
        readVectorError(session, "11 FF FF FF FF 0F 00", ::CommandsS2CP)
        readVectorError(session, "11 01 00 01 00 00", ::CommandsS2CP)
    }

    fun `command handling errors`() {
        handlingError("11 01 00 00 05")
        handlingError("11 00 00")
        handlingError("11 01 00 01 05 00")
        handlingError("11 02 00 01 01 01 00 01 61 01")
        assertEquals(read("11 02 00 00 01 01 09 01 61 00").nodes.size, 2)
    }
}
