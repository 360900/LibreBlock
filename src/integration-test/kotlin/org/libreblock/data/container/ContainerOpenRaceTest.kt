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

package org.libreblock.data.container

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.container.types.AnvilMenu
import org.libreblock.data.container.types.LoomMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.container.AnvilScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.LoomScreen
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.container.OpenContainerS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** The server opens a menu, on the network thread, while the client is busy with the previous one. */
@Test(groups = ["container"])
class ContainerOpenRaceTest {
    private fun PlaySession.openPacket(id: Int, menu: String): OpenContainerS2CP {
        val registry = registries.containerType
        val out = PlayOutByteBuffer(this).apply {
            writeVarInt(id)
            writeVarInt(registry.getId(registry[minecraft(menu)]!!))
            writeNBT("Box")
        }
        return OpenContainerS2CP(PlayInByteBuffer(out.toArray(), this))
    }

    fun `a menu opened before the previous screen shows is not replaced by it`() {
        val session = CreativeTestUtil.session()
        while (session.test().take() != null) Unit
        session.withGui {
            ContainerGUIManager.register(this)
            session.openPacket(1, "anvil").handle(session)
            val anvil = AnvilScreen(this, session.player.items.opened as AnvilMenu)
            session.openPacket(2, "loom").handle(session)
            val loom = session.player.items.opened as LoomMenu

            gui.push(anvil)
            context.queue.work()
            context.queue.work()
            assertSame(session.player.items.opened, loom)
            assertSame((gui.screens.single() as LoomScreen).container, loom)
            session.assertNoPacket()
        }
    }

    fun `closing a menu never closes the one the server opens meanwhile`() {
        val session = CreativeTestUtil.session()
        val items = session.player.items
        val started = AtomicInteger(-1)
        val handled = AtomicInteger(-1)
        var lost = 0
        val anvilPacket = session.openPacket(1, "anvil")
        val loomPacket = session.openPacket(2, "loom")
        val network = thread(isDaemon = true) {
            for (round in 0 until ROUNDS) {
                while (started.get() != round) Thread.onSpinWait()
                loomPacket.handle(session)
                handled.set(round)
            }
        }
        for (round in 0 until ROUNDS) {
            anvilPacket.handle(session)
            val anvil = items.opened!!
            started.set(round)
            repeat(round % SPREAD) { Thread.onSpinWait() }
            anvil.close()
            while (handled.get() != round) {
                check(network.isAlive) { "the open packet failed" }
                Thread.onSpinWait()
            }
            if (items.opened !is LoomMenu) lost++
            while (session.test().take() != null) Unit
        }
        network.join(30_000)
        assertTrue(!network.isAlive)
        assertEquals(lost, 0, "menus lost in $ROUNDS rounds")
    }

    private companion object {
        const val ROUNDS = 300_000
        const val SPREAD = 100
    }
}
