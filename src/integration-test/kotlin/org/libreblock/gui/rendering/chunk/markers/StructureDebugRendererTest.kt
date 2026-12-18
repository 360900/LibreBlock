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

package org.libreblock.gui.rendering.chunk.markers

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.debug.DebugSubscriber
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.packets.c2s.play.DebugSubscriptionRequestC2SP
import org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData
import org.libreblock.protocol.protocol.buffers.play.DebugStructureInfo
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class StructureDebugRendererTest {
    @Test
    fun `structure boxes follow the debug flag and subscription`() {
        val context = EntityRendererTestUtil.createContext()
        context::thread.forceSet(Thread.currentThread())
        context::window.forceSet(DummyWindow(context))
        val session = context.requireSession()
        val connection = session.connection as TestNetwork
        val renderer = StructureDebugRenderer(context)
        renderer.registerLayers()
        val info = DebugStructureInfo(
            BlockPosition(10, 64, -5),
            BlockPosition(15, 70, -1),
            listOf(DebugStructureInfo.Piece(BlockPosition(10, 64, -5), BlockPosition(15, 70, -1), true)),
        )
        session.debugSubscriber.chunk(DebugSubscriber.STRUCTURES, ChunkPosition(0, 0), DebugSubscriptionData.Structure(listOf(info)))

        renderer.prePrepareDraw()
        assertTrue(renderer.layers.elements.single().skipped())
        assertNull(connection.take())

        context.debug[DebugEntries.STRUCTURES] = DebugEntryStatus.ALWAYS_ON
        renderer.prePrepareDraw()
        val request = connection.take() as DebugSubscriptionRequestC2SP
        assertEquals(request.subscriptions.toList(), listOf(12))
        assertFalse(renderer.layers.elements.single().skipped())
        val dummy = context.system as DummyRenderSystem
        var drawn = 0
        dummy.onDraw = { drawn++ }
        renderer.layers.elements.single().draw(context)
        assertEquals(drawn, 1)

        context.debug[DebugEntries.STRUCTURES] = DebugEntryStatus.NEVER
        renderer.prePrepareDraw()
        assertEquals((connection.take() as DebugSubscriptionRequestC2SP).subscriptions.toList(), emptyList<Int>())
        assertTrue(renderer.layers.elements.single().skipped())
        renderer.unload()
    }
}
