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

package org.libreblock.protocol.network.session.play.tick

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.common.PongC2SP
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["network"], singleThreaded = true)
class SessionTickerTest {

    /** A paused singleplayer game does not tick the connection, so deferred packets wait. */
    fun `a paused game does not flush deferred packets`() {
        val session = createSession()
        var stalled = true
        val deferred = DeferredPackets({ stalled }) {}
        session::deferred.forceSet(deferred)
        deferred.send(PongC2SP(1), now = 0L)
        stalled = false
        val ticker = SessionTicker(session)
        val tick = SessionTicker::class.java.getDeclaredMethod("tick").apply { isAccessible = true }
        val init = SessionTicker::class.java.getDeclaredMethod("addDefault").apply { isAccessible = true }
        init.invoke(ticker)
        try {
            TickTimer.GAME.paused = true
            tick.invoke(ticker)
            assertEquals(deferred.size, 1)
            TickTimer.GAME.paused = false
            tick.invoke(ticker)
            assertEquals(deferred.size, 0)
        } finally {
            TickTimer.GAME.paused = false
        }
    }
}
