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

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.protocol.packets.s2c.common.TransferS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.block.TestInstanceBlockStatusS2CP
import org.libreblock.protocol.packets.s2c.play.sign.SignEditorS2CP
import org.libreblock.protocol.packets.s2c.play.world.DifficultyS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class WorldPacketsTest {
    private val session = session()
    private val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"

    fun `change difficulty`() {
        val normal = readVector(session, "0B 02 01", ::DifficultyS2CP)
        assertEquals(normal.difficulty, Difficulties.NORMAL)
        assertTrue(normal.locked)
        assertEquals(readVector(session, "0B 05 00", ::DifficultyS2CP).difficulty, Difficulties.EASY)
        assertEquals(readVector(session, "0B FF FF FF FF 0F 00", ::DifficultyS2CP).difficulty, Difficulties.HARD)
    }

    fun `respawn spawn info`() {
        val respawn = readVector(session, "55 00 $overworld 00 00 00 00 00 3F 00", ::RespawnS2CP)
        assertEquals(respawn.gamemode, Gamemodes.SURVIVAL)
        assertEquals(respawn.world.toString(), "minecraft:overworld")
        assertEquals(respawn.seaLevel, 63)
        assertNull(respawn.lastDeathPosition)
        assertEquals(respawn.keepFlags, 0)

        val death = readVector(session, "55 00 $overworld 00 02 00 01 $overworld 00 00 00 00 00 00 00 00 00 3F 03", ::RespawnS2CP)
        assertEquals(death.world.toString(), "minecraft:overworld")
        assertEquals(death.keepFlags, 3)
        assertTrue(death.keepAttributes)
        assertEquals(death.previousGamemode, Gamemodes.CREATIVE)
        assertTrue(!death.isFlat)
        assertTrue(death.lastDeathPosition != null)

        assertEquals(readVector(session, "55 00 $overworld 00 05 00 00 00 3F 00", ::RespawnS2CP).previousGamemode, Gamemodes.SURVIVAL)
    }

    fun `login spawn info`() {
        val packet = readVector(session, "33 00 00 00 01 00 01 $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP)
        assertEquals(packet.entityId, 1)
        assertEquals(packet.viewDistance, 10)
        assertEquals(packet.simulationDistance, 10)
        assertEquals(packet.gamemode, Gamemodes.SURVIVAL)
        assertEquals(packet.world.toString(), "minecraft:overworld")
        assertEquals(packet.seaLevel, 63)
        assertTrue(packet.onlineMode)
        assertNull(packet.previousGamemode)
        assertTrue(!packet.isFlat)
    }

    fun `test instance block status`() {
        val size = readVector(session, "82 01 ${text("ok")} 01 03 04 05", ::TestInstanceBlockStatusS2CP)
        assertEquals(size.size!!.x, 3)
        assertEquals(size.size!!.y, 4)
        assertEquals(size.size!!.z, 5)
        assertNull(readVector(session, "82 01 ${text("ok")} 00", ::TestInstanceBlockStatusS2CP).size)
    }

    fun `transfer`() {
        val packet = readVector(session, "85 01 01 68 DD C7 01 01 01 6B 01 76", ::TransferS2CP)
        assertEquals(packet.host, "h")
        assertEquals(packet.port, 25565)
        assertEquals(packet.properties, mapOf("k" to "v"))
        assertTrue(readVector(session, "85 01 01 68 DD C7 01 00", ::TransferS2CP).properties.isEmpty())
        PlayPacketTestUtil.readVectorError(session, "85 01 01 68 DD C7 01 FF FF FF FF 0F", ::TransferS2CP)
    }

    fun `open sign editor`() {
        val position = "00 00 00 00 00 00 00 00"
        assertEquals(readVector(session, "3E $position 01", ::SignEditorS2CP).side, SignSides.FRONT)
        assertEquals(readVector(session, "3E $position 00", ::SignEditorS2CP).side, SignSides.BACK)
        assertEquals(readVector(session, "3E $position 02", ::SignEditorS2CP).side, SignSides.BACK)
    }
}
