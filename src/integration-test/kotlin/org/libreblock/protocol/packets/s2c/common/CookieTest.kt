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

import org.libreblock.data.registries.identified.ResourceLocation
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
import org.testng.annotations.Test

@Test(groups = ["network"])
class CookieTest {
    private val key = ResourceLocation.of("minecraft:k")

    private fun requestBytes(): ByteArray = OutByteBuffer().apply { writeResourceLocation(key) }.toArray()

    private fun take(session: PlaySession): CookieResponseC2SP {
        return (session.connection as TestNetwork).take() as CookieResponseC2SP
    }

    private fun PlaySession.write(packet: CookieResponseC2SP): ByteArray {
        val buffer = PlayOutByteBuffer(this)
        packet.write(buffer)
        return buffer.toArray()
    }

    fun `missing cookie`() {
        CookieStorage.clear()
        val session = createSession()
        val request = CookieRequestS2CP(PlayInByteBuffer(requestBytes(), session))
        request.handle(session)

        val response = take(session)
        assertNull(response.payload)
        assertEquals(session.write(response), byteArrayOf(0x0B) + "minecraft:k".toByteArray() + byteArrayOf(0x00))
    }

    fun `stored cookie`() {
        CookieStorage.clear()
        CookieStorage.set(key, byteArrayOf(0xAB.toByte(), 0xCD.toByte()))
        val session = createSession()
        val request = CookieRequestS2CP(PlayInByteBuffer(requestBytes(), session))
        request.handle(session)

        val response = take(session)
        assertEquals(session.write(response), byteArrayOf(0x0B) + "minecraft:k".toByteArray() + byteArrayOf(0x01, 0x02, 0xAB.toByte(), 0xCD.toByte()))
    }

    fun `store cookie`() {
        CookieStorage.clear()
        val session = createSession()
        val body = OutByteBuffer().apply {
            writeResourceLocation(key)
            writeByteArray(byteArrayOf(0xAB.toByte(), 0xCD.toByte()))
        }.toArray()
        StoreCookieS2CP(PlayInByteBuffer(body, session)).handle(session)

        val request = CookieRequestS2CP(PlayInByteBuffer(requestBytes(), session))
        request.handle(session)
        assertEquals(take(session).payload, byteArrayOf(0xAB.toByte(), 0xCD.toByte()))
    }
}
