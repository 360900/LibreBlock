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

package org.libreblock.terminal.arguments.connect

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.LibreBlockSIT
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.modding.event.events.session.status.StatusSessionCreateEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.net.ConnectException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.channels.ClosedChannelException

@Test(groups = ["network"])
class ConnectArgumentTest {

    @BeforeMethod
    fun setup() {
        LibreBlockSIT.setup()
        OtherProfileManager.selected = OtherProfile()
    }

    private class Command : CliktCommand() {
        val connect by ConnectArgument()
        override fun run() = Unit
    }

    /** The error of a join to [port] when the listeners of the failed ping are slow. */
    private fun failure(port: Int): Throwable {
        val address = "127.0.0.1:$port"
        val listener = GlobalEventMaster.listen<StatusSessionCreateEvent> {
            if (it.session.hostname == address) it.session::error.observe(this) { error -> if (error != null) Thread.sleep(300) }
        }
        try {
            val command = Command().apply { parse(listOf("--address", address)) }
            return expectThrows(Throwable::class.java) { command.connect.create(Versions.AUTOMATIC, OfflineAccount("Tester", null)) }
        } finally {
            GlobalEventMaster.unregister(listener)
        }
    }

    fun `a server that closes the version ping is reported as closed`() {
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { socket ->
            val thread = Thread({ runCatching { socket.accept().use { it.getInputStream().read() } } }, "Fake closing server").apply { isDaemon = true; start() }
            val error = failure(socket.localPort)
            assertTrue(error is ClosedChannelException || error.cause is ClosedChannelException, "$error")
            thread.join(1000)
        }
    }

    fun `a server that refuses the version ping is reported as refused`() {
        val port = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { it.localPort }
        val error = failure(port)
        assertTrue(generateSequence(error) { it.cause }.any { it is ConnectException }, "$error")
    }
}
