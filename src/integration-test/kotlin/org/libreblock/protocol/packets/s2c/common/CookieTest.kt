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

package org.libreblock.protocol.packets.s2c.common

import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.client.server.ServerData
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.CookieStorage
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.common.CookieResponseC2SP
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["network"])
class CookieTest {
    private val CONNECTION = PlaySession::connection.field

    private fun request(session: PlaySession, key: String): CookieResponseC2SP {
        CookieRequestS2CP(PlayInByteBuffer(OutByteBuffer().apply { writeString(key) }.toArray(), session)).handle(session)
        return (session.connection as TestNetwork).take() as CookieResponseC2SP
    }

    private fun store(session: PlaySession, key: String, payload: ByteArray): StoreCookieS2CP {
        val body = OutByteBuffer().apply {
            writeString(key)
            writeVarInt(payload.size)
            writeBareByteArray(payload)
        }.toArray()
        return StoreCookieS2CP(PlayInByteBuffer(body, session))
    }

    private fun PlaySession.write(packet: CookieResponseC2SP): ByteArray {
        val buffer = PlayOutByteBuffer(this)
        packet.write(buffer)
        return buffer.toArray()
    }

    private fun transfer(session: PlaySession): TransferS2CP {
        return TransferS2CP(PlayInByteBuffer(OutByteBuffer().apply { writeString("h"); writeVarInt(25565); writeVarInt(0) }.toArray(), session))
    }

    fun `missing cookie`() {
        val session = createSession()
        val response = request(session, "example:k")
        assertNull(response.payload)
        assertEquals(session.write(response), byteArrayOf(0x09) + "example:k".toByteArray() + byteArrayOf(0x00))
    }

    fun `empty cookie is present`() {
        val session = createSession()
        store(session, "example:k", byteArrayOf()).handle(session)
        assertEquals(session.write(request(session, "example:k")), byteArrayOf(0x09) + "example:k".toByteArray() + byteArrayOf(0x01, 0x00))
    }

    fun `stored cookie overwrites`() {
        val session = createSession()
        store(session, "example:k", byteArrayOf(0x01)).handle(session)
        store(session, "example:k", byteArrayOf(0xAB.toByte(), 0xCD.toByte())).handle(session)
        assertEquals(session.write(request(session, "example:k")), byteArrayOf(0x09) + "example:k".toByteArray() + byteArrayOf(0x01, 0x02, 0xAB.toByte(), 0xCD.toByte()))
    }

    fun `key defaults to the minecraft namespace`() {
        val session = createSession()
        val packet = store(session, "foo", byteArrayOf(0xAA.toByte()))
        assertEquals(packet.key, ResourceLocation.of("minecraft:foo"))
        packet.handle(session)
        assertEquals(request(session, "minecraft:foo").payload, byteArrayOf(0xAA.toByte()))
        assertEquals(store(session, ":foo", byteArrayOf()).key, ResourceLocation.of("minecraft:foo"))
        assertEquals(store(session, "foo:", byteArrayOf()).key, ResourceLocation("foo", ""))
        assertEquals(store(session, ":", byteArrayOf()).key, ResourceLocation("minecraft", ""))
    }

    fun `invalid keys`() {
        val session = createSession()
        assertThrows { store(session, "..:foo", byteArrayOf(0)) }
        assertThrows { store(session, "Example:k", byteArrayOf(0)) }
        assertThrows { store(session, "example:K", byteArrayOf(0)) }
        assertThrows { store(session, "example:a b", byteArrayOf(0)) }
        assertThrows { CookieRequestS2CP(PlayInByteBuffer(OutByteBuffer().apply { writeString("..:foo") }.toArray(), session)) }
        assertEquals(store(session, "a.b-c_d:x/y.z_-", byteArrayOf()).key.toString(), "a.b-c_d:x/y.z_-")
    }

    fun `payload limits`() {
        val session = createSession()
        assertEquals(store(session, "example:k", ByteArray(5120)).payload.size, 5120)
        assertThrows { store(session, "example:k", ByteArray(5121)) }
        assertThrows { StoreCookieS2CP(PlayInByteBuffer(OutByteBuffer().apply { writeString("example:k"); writeVarInt(-1) }.toArray(), session)) }
        session.write(CookieResponseC2SP(ResourceLocation.of("example:k"), ByteArray(5120)))
        assertThrows { session.write(CookieResponseC2SP(ResourceLocation.of("example:k"), ByteArray(5121))) }
    }

    fun `fresh connections start empty`() {
        val first = createSession()
        store(first, "example:a", byteArrayOf(0x01)).handle(first)
        assertNull(request(createSession(), "example:a").payload)
    }

    fun `transfer carries the cookies`() {
        val session = createSession()
        store(session, "example:a", byteArrayOf(0x01)).handle(session)
        CONNECTION.set(session, NetworkConnection(ServerAddress("h"), false))
        session.server = ServerData("h", "h")
        var carried: CookieStorage? = null
        session.transferHandler = { _, _, _ -> carried = session.cookies.copy() }
        store(session, "example:a", byteArrayOf(0x02)).handle(session)
        transfer(session).handle(session)
        assertTrue(session.transferring)

        val destination = createSession()
        PlaySession::cookies.field.set(destination, carried)
        assertEquals(request(destination, "example:a").payload, byteArrayOf(0x02))
    }
}
