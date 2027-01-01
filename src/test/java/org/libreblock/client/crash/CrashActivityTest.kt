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

package org.libreblock.client.crash

import org.junit.jupiter.api.Test
import org.libreblock.client.ClientStates
import org.libreblock.gui.eros.window.WindowTexts
import org.libreblock.protocol.network.session.play.PlaySessionStates
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CrashActivityTest {

    @Test
    fun `the sentence names what the client did`() {
        fun of(state: ClientStates?, session: PlaySessionStates? = null, local: Boolean? = null, reloading: Boolean = false) =
            CrashActivity.of(state, session, local, reloading)
        assertEquals(CrashActivity.STARTING, of(null))
        assertEquals(CrashActivity.STARTING, of(ClientStates.BOOTING, reloading = true))
        assertEquals(CrashActivity.MENU, of(ClientStates.TITLE))
        assertEquals(CrashActivity.PACKS, of(ClientStates.TITLE, reloading = true))
        assertEquals(CrashActivity.JOINING, of(ClientStates.CONNECTING))
        assertEquals(CrashActivity.LOADING_WORLD, of(ClientStates.CONNECTING, PlaySessionStates.LOADING, true))
        assertEquals(CrashActivity.JOINING_SERVER, of(ClientStates.CONNECTING, PlaySessionStates.LOGGING_IN, false))
        assertEquals(CrashActivity.LOADING_WORLD, of(ClientStates.PLAYING, PlaySessionStates.SPAWNING, true))
        assertEquals(CrashActivity.WORLD, of(ClientStates.PLAYING, PlaySessionStates.PLAYING, true))
        assertEquals(CrashActivity.SERVER, of(ClientStates.PLAYING, PlaySessionStates.DEAD, false))
        assertEquals(CrashActivity.PACKS, of(ClientStates.PLAYING, PlaySessionStates.PLAYING, false, true))
        assertEquals(CrashActivity.LEAVING, of(ClientStates.DISCONNECTED))
        assertEquals(CrashActivity.CLOSING, of(ClientStates.QUITTING))
        assertEquals("LibreBlock crashed while loading a world.", WindowTexts.ENGLISH[CrashActivity.LOADING_WORLD.sentence])
        assertEquals("LibreBlock can't write to its folder.", WindowTexts.ENGLISH[CrashActivity.UNWRITABLE.sentence])
        for (key in CrashActivity.entries.map { it.sentence } + CrashActivity.MEMORY) assertNotEquals(key, WindowTexts.ENGLISH[key])
    }

    @Test
    fun `memory is named wherever it was missing`() {
        assertTrue(CrashActivity.memory(OutOfMemoryError()))
        assertTrue(CrashActivity.memory(IllegalStateException(RuntimeException(OutOfMemoryError()))))
        assertFalse(CrashActivity.memory(IllegalStateException("OutOfMemoryError")))
        assertFalse(CrashActivity.memory(null))
        val first = IllegalStateException()
        first.initCause(IllegalStateException(first))
        assertFalse(CrashActivity.memory(first))
    }
}
