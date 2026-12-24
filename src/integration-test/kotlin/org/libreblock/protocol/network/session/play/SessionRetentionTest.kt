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

package org.libreblock.protocol.network.session.play

import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.modding.event.events.session.play.PlaySessionCreateEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.terminal.cli.CLI
import org.libreblock.test.IT
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.annotations.Test
import java.lang.ref.WeakReference
import java.net.ConnectException

/** Global state (the task scheduler, open editors) must not keep a session that nothing else uses. */
@Test(groups = ["network"], singleThreaded = true)
class SessionRetentionTest {

    private fun collected(reference: WeakReference<*>) {
        for (attempt in 0 until 50) {
            if (reference.get() == null) break
            System.gc()
            Thread.sleep(20)
        }
        assertNull(reference.get())
    }

    private fun loading(): WeakReference<PlaySession> {
        val session = createSession()
        session.load.start(WorldLoadReasons.OTHER)
        return WeakReference(session)
    }

    fun `a session dropped while it loads is collected`() {
        collected(loading())
    }

    private fun editing(): WeakReference<PlaySession> {
        val session = createSession()
        val state = IT.REGISTRIES.block["minecraft:command_block"]!!.states.default
        CommandBlockEditor.open(session, CommandBlockEntity(session, BlockPosition(3, 64, 3), state))
        return WeakReference(session)
    }

    fun `a session whose command block editor was not closed is collected`() {
        collected(editing())
    }

    private fun connecting() = createSession().let { PlaySession(NetworkConnection(ServerAddress("h"), false), it.account, it.version, it.profiles) }

    /** Ends a session the shell selected before its connection was open; the shell takes the next one. */
    private fun ended(end: (PlaySession) -> Unit) {
        val previous = CLI.session
        CLI.session = null
        try {
            val session = connecting()
            assertSame(CLI.session, session)
            end(session)
            assertNull(CLI.session)
            val next = connecting()
            assertSame(CLI.session, next)
            next.terminate()
        } finally {
            CLI.session = previous
        }
    }

    fun `the shell lets go of a session cancelled before it connected`() = ended { it.terminate() }

    fun `the shell lets go of a session that could not connect`() = ended { it.error = ConnectException("refused") }

    fun `the shell does not select a session that ended while it was made`() {
        val previous = CLI.session
        CLI.session = null
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { it.session.terminate() }
        try {
            connecting()
            assertNull(CLI.session)
        } finally {
            GlobalEventMaster.unregister(listener)
            CLI.session = previous
        }
    }
}
