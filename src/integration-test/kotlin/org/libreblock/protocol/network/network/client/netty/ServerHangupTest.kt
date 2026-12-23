/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.network.client.netty

import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.login.ConfigureC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@Test(groups = ["network"])
class ServerHangupTest {
    private val CONNECTION = PlaySession::connection.field

    private fun waitFor(condition: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            check(System.nanoTime() < end) { "Timed out" }
            Thread.sleep(5)
        }
    }

    /** The server sends [bytes] and hangs up while the client is busy; the client's replies fail before it reads again. */
    private fun hangup(native: Boolean, bytes: ByteArray): Pair<PlaySession, List<String>> {
        val session = createSession()
        val kicks: MutableList<String> = mutableListOf()
        session.events.listen<KickEvent> { kicks += it.reason.message }
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            val connection = NetworkConnection(ServerAddress("127.0.0.1", server.localPort), native)
            CONNECTION.set(session, connection)
            connection.connect(session)
            val socket = server.accept()
            waitFor { connection.state == ProtocolStates.HANDSHAKE }
            connection.state = ProtocolStates.LOGIN

            val client = connection.client!!
            val busy = CountDownLatch(1)
            client.execute { busy.await(10, TimeUnit.SECONDS) }
            for (i in 0 until 3) client.execute { client.forceSend(ConfigureC2SP()) }
            socket.setSoLinger(true, 0)
            socket.getOutputStream().apply { write(bytes); flush() }
            Thread.sleep(50) // the reset must not overtake the packet
            socket.close()
            Thread.sleep(50)
            busy.countDown()
            waitFor { !connection.active }
        }
        return session to kicks
    }

    private fun kick(): ByteArray {
        val reason = "\"Server closed\"".toByteArray()
        return byteArrayOf((reason.size + 2).toByte(), 0x00, reason.size.toByte()) + reason
    }

    fun `a failed reply keeps the reason the server sent before hanging up`() {
        for (native in listOf(false, true)) {
            val (session, kicks) = hangup(native, kick())
            assertEquals(kicks, listOf("Server closed"), "native=$native")
            assertNull(session.error, "native=$native")
        }
    }

    fun `a failed reply without a reason still ends the connection`() {
        for (native in listOf(false, true)) {
            val (_, kicks) = hangup(native, ByteArray(0))
            assertTrue(kicks.isEmpty())
        }
    }
}
