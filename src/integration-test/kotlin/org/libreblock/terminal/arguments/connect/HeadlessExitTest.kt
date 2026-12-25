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

package org.libreblock.terminal.arguments.connect

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.text.ChatComponent
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.LogCapture
import org.libreblock.util.logging.LogOptions
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["connection"])
class HeadlessExitTest {

    /** The exit code and the warnings of a session without a window that [end]s. */
    private fun exit(end: (PlaySession, NetworkConnection) -> Unit): Pair<Int?, List<String>> {
        val session = createSession()
        val connection = NetworkConnection(ServerAddress("127.0.0.1", 1), false)
        session::connection.forceSet(connection)
        var code: Int? = null
        AutoConnectArgument(shutdown = { if (code == null) code = it.exitCode }) { null }.exitWith(session)
        val async = LogOptions.async
        LogOptions.async = false
        try {
            val warnings = LogCapture.warnings { end(session, connection) }
            return code to warnings
        } finally {
            LogOptions.async = async
        }
    }

    fun `a server that closes the connection without a reason is an error and is told`() {
        val result = exit { session, connection ->
            connection.ended = true
            session.state = PlaySessionStates.DISCONNECTED
        }
        assertEquals(result, 1 to listOf("Disconnected from server: the server closed the connection"))
    }

    fun `a kick is an error and tells its reason`() {
        val result = exit { session, _ ->
            session.events.fire(KickEvent(session, ChatComponent.of("Server is full")))
            session.state = PlaySessionStates.DISCONNECTED
        }
        assertEquals(result, 1 to listOf("Disconnected from server: Server is full"))
    }

    fun `leaving is no error`() {
        assertEquals(exit { session, _ -> session.state = PlaySessionStates.DISCONNECTED }, 0 to emptyList<String>())
    }

    fun `an error of the connection is an error`() {
        assertEquals(exit { session, _ -> session.error = java.io.EOFException() }.first, 1)
    }

    fun `a connection lost while the world is prepared is an error`() {
        assertEquals(exit { session, _ ->
            session.state = PlaySessionStates.ERROR // before the error's other observers
            session.state = PlaySessionStates.DISCONNECTED
        }.first, 1)
    }
}
