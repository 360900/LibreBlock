/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.login

import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.registry.PacketMapping
import org.libreblock.protocol.protocol.PacketDirections
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import org.testng.Assert.assertEquals
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

@Test(groups = ["network"])
class LoginPacketTest {
    private val VERSION = PlaySession::version.field

    private fun session(protocol: Int = 778): PlaySession {
        val session = createSession()
        val version = Version("test-$protocol", protocol, protocol, VersionTypes.RELEASE, PacketMapping(PacketDirections.SERVER_TO_CLIENT), PacketMapping(PacketDirections.CLIENT_TO_SERVER))
        VERSION.set(session, version)
        return session
    }

    private fun buffer(protocol: Int = 778, write: OutByteBuffer.() -> Unit): PlayInByteBuffer {
        val data = OutByteBuffer().apply(write).toArray()
        return PlayInByteBuffer(data, session(protocol))
    }

    fun `negative property count reads no properties`() {
        val properties = buffer { writeVarInt(-1) }.readPlayerProperties()
        assertEquals(properties, org.libreblock.data.entities.entities.player.properties.PlayerProperties())
    }

    fun `more than sixteen properties is a decode error`() {
        assertThrows(IllegalArgumentException::class.java) {
            buffer { writeVarInt(17) }.readPlayerProperties()
        }
    }

    fun `login key longer than 384 bytes is a decode error`() {
        assertThrows(IllegalArgumentException::class.java) {
            EncryptionS2CP(buffer {
                writeLong(0)
                writeString("server")
                writeVarInt(385)
                writeBareByteArray(ByteArray(385))
                writeBoolean(true)
            })
        }
    }

    fun `transfer properties`() {
        val transfer = org.libreblock.protocol.packets.s2c.common.TransferS2CP(buffer {
            writeString("h")
            writeVarInt(25565)
            writeVarInt(1)
            writeString("k")
            writeString("v")
        })
        assertEquals(transfer.host, "h")
        assertEquals(transfer.port, 25565)
        assertEquals(transfer.properties, mapOf("k" to "v"))
    }

    fun `transfer with no properties`() {
        val transfer = org.libreblock.protocol.packets.s2c.common.TransferS2CP(buffer {
            writeString("h")
            writeVarInt(25565)
            writeVarInt(0)
        })
        assertEquals(transfer.properties, emptyMap<String, String>())
    }

    fun `transfer with negative property count`() {
        assertThrows(IllegalArgumentException::class.java) {
            org.libreblock.protocol.packets.s2c.common.TransferS2CP(buffer {
                writeString("h")
                writeVarInt(25565)
                writeVarInt(-1)
            })
        }
    }
}
