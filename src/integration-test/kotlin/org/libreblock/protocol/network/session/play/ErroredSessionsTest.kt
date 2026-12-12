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

package org.libreblock.protocol.network.session.play

import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.ref.WeakReference

@Test(groups = ["network"], singleThreaded = true)
class ErroredSessionsTest {

    private fun error(): WeakReference<PlaySession> {
        val session = createSession()
        PlaySession.ERRORED_CONNECTIONS += session
        assertTrue(session in PlaySession.collectSessions())
        return WeakReference(session)
    }

    /** An ended session with an error stays listed for crash reports only while something else still uses it, so rejoining after kicks and timeouts does not pile up worlds. */
    fun `errored sessions do not keep ended sessions alive`() {
        val sessions = List(3) { error() }
        for (attempt in 0 until 50) {
            if (sessions.all { it.get() == null }) break
            System.gc()
            Thread.sleep(20)
        }
        assertTrue(sessions.all { it.get() == null })
        assertFalse(PlaySession.collectSessions().any { session -> sessions.any { it.get() === session } })
    }
}
