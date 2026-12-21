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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.debug.DebugSubscriber
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.DebugSubscriptionRequestC2SP
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

@Test(groups = ["gui"])
class DebugChartsSubscriptionTest {

    private class Fixture(hosted: Boolean) {
        val session = createSession()
        val debug = DebugEntryOptions()
        val charts: DebugChartsElement
        private val network = session.connection as TestNetwork

        init {
            val gui = GuiRenderTestUtil.create(session)
            gui.context::debug.forceSet(debug)
            if (hosted) SingleplayerSessions.attach(session, SingleplayerManager::class.java.allocate())
            charts = DebugChartsElement(gui)
            while (network.take() != null) Unit
        }

        /** The subscriptions requested by one tick, null if it requested none. */
        fun tick(): List<Int>? {
            charts.tick()
            val request = network.take() as DebugSubscriptionRequestC2SP?
            assertNull(network.take())
            return request?.subscriptions?.toList()
        }
    }

    private fun test(hosted: Boolean, test: Fixture.() -> Unit) {
        val fixture = Fixture(hosted)
        try {
            fixture.test()
        } finally {
            SingleplayerSessions.detach(fixture.session)
        }
    }

    fun `a hosted world streams tick times for an overlay entry only while the overlay is visible`() = test(hosted = true) {
        debug[DebugEntries.TPS] = DebugEntryStatus.IN_OVERLAY
        assertNull(tick())
        debug.overlayVisible = true
        assertEquals(tick(), listOf(DebugSubscriber.TICK_TIME))
        assertNull(tick())
        debug.overlayVisible = false
        assertEquals(tick(), emptyList<Int>())
        debug[DebugEntries.TPS] = DebugEntryStatus.NEVER
        debug.overlayVisible = true
        assertNull(tick())
    }

    fun `a hosted world streams tick times for an always on entry with the overlay closed`() = test(hosted = true) {
        debug[DebugEntries.TPS] = DebugEntryStatus.ALWAYS_ON
        assertEquals(tick(), listOf(DebugSubscriber.TICK_TIME))
        debug.overlayVisible = true
        assertNull(tick())
        debug.overlayVisible = false
        assertNull(tick())
        debug[DebugEntries.TPS] = DebugEntryStatus.NEVER
        assertEquals(tick(), emptyList<Int>())
    }

    fun `a remote world streams no tick times for an always on entry`() = test(hosted = false) {
        debug[DebugEntries.TPS] = DebugEntryStatus.ALWAYS_ON
        assertNull(tick())
        debug.overlayVisible = true
        assertNull(tick())
    }

    fun `the tick chart streams tick times only while the overlay is visible`() = test(hosted = false) {
        debug.overlayVisible = true
        assertNull(tick())
        charts.toggles.press(HudSpec.Chart.FPS, true)
        assertEquals(tick(), listOf(DebugSubscriber.TICK_TIME))
        debug.overlayVisible = false
        assertEquals(tick(), emptyList<Int>())
        assertNull(tick())
    }
}
