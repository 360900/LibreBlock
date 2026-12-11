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

package org.libreblock.client.server

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LANServerListenerTest {

    @Test
    fun `parse announcement`() {
        val listener = LANServerListener()
        listener.add("192.168.1.5", "[MOTD]Alice - World[/MOTD][AD]25565[/AD]")
        assertEquals(listOf(LANServerListener.LANServer("Alice - World", "192.168.1.5:25565")), listener.take())
    }

    @Test
    fun `missing motd start`() {
        val listener = LANServerListener()
        listener.add("127.0.0.1", "[/MOTD][AD]25565[/AD]")
        assertEquals(listOf(LANServerListener.LANServer("missing no", "127.0.0.1:25565")), listener.take())
    }

    @Test
    fun `duplicate motd end is ignored`() {
        assertNull(LANServerListener.parseAddress("[MOTD]A[/MOTD]B[/MOTD][AD]25565[/AD]"))
    }

    @Test
    fun `missing motd end is ignored`() {
        assertNull(LANServerListener.parseAddress("[AD]25565[/AD]"))
        assertNull(LANServerListener.parseAddress("[MOTD]A[/MOTD][AD]25565"))
        assertNull(LANServerListener.parseAddress("[AD]1[/AD][MOTD]A[/MOTD]"))
    }

    @Test
    fun `repeated announcements are deduplicated without updating the motd`() {
        val listener = LANServerListener()
        listener.add("10.0.0.2", "[MOTD]First[/MOTD][AD]4000[/AD]")
        assertTrue(listener.dirty)
        assertEquals(1, listener.take().size)
        assertFalse(listener.dirty)

        listener.add("10.0.0.2", "[MOTD]Second[/MOTD][AD]4000[/AD]")
        assertFalse(listener.dirty)
        assertEquals("First", listener.take().single().motd)

        listener.add("10.0.0.3", "[MOTD]Other[/MOTD][AD]4000[/AD]")
        assertTrue(listener.dirty)
        assertEquals(2, listener.take().size)
    }
}
