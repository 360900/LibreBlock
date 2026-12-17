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

import de.bixilon.kutil.buffer.arbitrary.ArbitraryByteArray
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.statistics.Statistic
import org.libreblock.data.registries.statistics.StatisticUnits
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.protocol.packets.s2c.common.TransferS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.quotaComponent
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readBytes
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVectorError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.StatisticsS2CP
import org.libreblock.protocol.packets.s2c.play.block.TestInstanceBlockStatusS2CP
import org.libreblock.protocol.packets.s2c.play.border.InitializeWorldBorderS2CP
import org.libreblock.protocol.packets.s2c.play.border.InterpolateWorldBorderS2CP
import org.libreblock.protocol.packets.s2c.play.map.MapS2CP
import org.libreblock.protocol.packets.s2c.play.sign.SignEditorS2CP
import org.libreblock.protocol.packets.s2c.play.world.DifficultyS2CP
import org.libreblock.protocol.packets.s2c.play.world.GameRuleValuesS2CP
import org.libreblock.protocol.packets.s2c.play.world.TimeS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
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
        assertEquals(packet.dimensionNames.size, 1)
    }

    fun `login dimension names are a set`() {
        val packet = readVector(session, "33 00 00 00 01 00 02 $overworld $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP)
        assertEquals(packet.dimensionNames.map { it.toString() }, listOf("minecraft:overworld"))
        readVectorError(session, "33 00 00 00 01 00 FF FF FF FF 0F 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP)
    }

    fun `test instance block status`() {
        val size = readVector(session, "82 01 ${text("ok")} 01 03 04 05", ::TestInstanceBlockStatusS2CP)
        assertEquals(size.size!!.x, 3)
        assertEquals(size.size!!.y, 4)
        assertEquals(size.size!!.z, 5)
        assertNull(readVector(session, "82 01 ${text("ok")} 00", ::TestInstanceBlockStatusS2CP).size)
    }

    fun `test instance block status quota`() {
        assertNull(readBytes(session, quotaComponent(2096906) + byteArrayOf(0), ::TestInstanceBlockStatusS2CP).size)
        assertThrows(Throwable::class.java) { readBytes(session, quotaComponent(2096907) + byteArrayOf(0), ::TestInstanceBlockStatusS2CP) }

        fun nested(levels: Int): ByteArray { // a valid text component: levels - 1 lists nested in lists, the innermost holding the string "a"
            var data = byteArrayOf(0x09)
            repeat(levels - 2) { data += byteArrayOf(0x09, 0, 0, 0, 1) }
            return data + byteArrayOf(0x08, 0, 0, 0, 1, 0, 1, 'a'.code.toByte(), 0)
        }

        readBytes(session, nested(513), ::TestInstanceBlockStatusS2CP)
        assertThrows(Throwable::class.java) { readBytes(session, nested(514), ::TestInstanceBlockStatusS2CP) }
    }

    fun `map item data display name quota`() {
        val prefix = bytes("00 00 00 01 01 00 00 00 00 01")
        assertTrue(readBytes(session, prefix + quotaComponent(2096906) + byteArrayOf(0), ::MapS2CP).decorations!!.single().displayName != null)
        assertThrows(Throwable::class.java) { readBytes(session, prefix + quotaComponent(2096907) + byteArrayOf(0), ::MapS2CP) }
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
        assertEquals(readVector(session, "3E $position 81 00", ::SignEditorS2CP).side, SignSides.FRONT)
        assertEquals(readVector(session, "3E $position 82 00", ::SignEditorS2CP).side, SignSides.BACK)
        readVectorError(session, "3E $position 81", ::SignEditorS2CP)
    }

    fun `map item data`() {
        val decoration = readVector(session, "35 00 00 00 01 01 23 00 00 00 00 00", ::MapS2CP)
        assertEquals(decoration.id, 0)
        assertEquals(decoration.decorations!!.single().type, MapPinTypes.ABANDONED_CAMP)
        assertEquals(decoration.decorations!!.single().rotation, 0)
        assertNull(decoration.decorations!!.single().displayName)

        val patch = readVector(session, "35 01 02 01 00 01 01 02 03 01 04", ::MapS2CP)
        assertEquals(patch.scale, 2)
        assertTrue(patch.locked)
        assertNull(patch.decorations)
        assertEquals(patch.columns, 1)
        assertEquals(patch.rows, 1)
        assertEquals(patch.xOffset, 2)
        assertEquals(patch.yOffset, 3)
        assertEquals(patch.colors.toList(), listOf<Byte>(0x04))

        readVectorError(session, "35 00 00 00 01 01 28 00 00 00 00 00", ::MapS2CP)
    }

    /** A packet as the decoder hands it over: the body starts after the packet id, not at array offset 0. */
    private fun decoded(frame: ByteArray): MapS2CP {
        val buffer = PlayInByteBuffer(ArbitraryByteArray(1, frame.size - 1, frame), session)
        val packet = MapS2CP(buffer)
        assertEquals(buffer.remaining, 0)
        return packet
    }

    fun `map item data patch after the packet id`() {
        assertEquals(decoded(bytes("35 01 02 01 00 01 01 02 03 01 04")).colors.toList(), listOf<Byte>(0x04))

        val full = decoded(bytes("35 07 00 00 00 80 80 00 00 80 80 01") + ByteArray(16384) { it.toByte() })
        assertEquals(full.columns, 128)
        assertEquals(full.rows, 128)
        assertEquals(full.colors.size, 16384)
        assertEquals(full.colors[16383], 0xFF.toByte())

        assertThrows(Throwable::class.java) { decoded(bytes("35 01 02 01 00 01 01 02 03 02 04")) }
    }

    fun `game rule values`() {
        val a = "0B 6D 69 6E 65 63 72 61 66 74 3A 61"
        assertEquals(readVector(session, "29 02 $a 01 78 $a 01 79", ::GameRuleValuesS2CP).rules, mapOf(ResourceLocation("minecraft", "a") to "y"))
        readVectorError(session, "29 FF FF FF FF 0F", ::GameRuleValuesS2CP)
    }

    fun `set time`() {
        session.registries.worldClock.addItem(minecraft("overworld"), 0)
        val clocks = readVector(session, "74 00 00 00 00 00 00 00 00 02 00 01 00 00 00 00 3F 80 00 00 00 02 00 00 00 00 3F 80 00 00", ::TimeS2CP).clocks
        assertEquals(clocks.size, 1)
        assertEquals(clocks.values.single().total, 2L)
        assertEquals(clocks.values.single().rate, 1.0f)
    }

    fun `border durations keep all 64 bits of the varlong`() {
        val sizes = "40 59 00 00 00 00 00 00 40 69 00 00 00 00 00 00"
        assertEquals(read(session, "$sizes 80 80 80 80 80 20", ::InterpolateWorldBorderS2CP).duration, 1L shl 40)
        val initialize = read(session, "00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 $sizes FF FF FF FF FF FF FF FF FF 01 01 05 0F", ::InitializeWorldBorderS2CP)
        assertEquals(initialize.duration, -1L)
    }

    fun `award stats`() {
        session.registries.statistic.add(0, Statistic(minecraft("custom"), null, StatisticUnits.CUSTOM))
        session.registries.customStatistic.addItem(minecraft("play_time"), 1)
        val statistics = readVector(session, "04 02 00 01 05 00 01 07", ::StatisticsS2CP).statistics

        assertEquals(statistics.values.single(), mapOf<Any, Int>(1 to 7))
        readVectorError(session, "04 FF FF FF FF 0F", ::StatisticsS2CP)
    }
}
