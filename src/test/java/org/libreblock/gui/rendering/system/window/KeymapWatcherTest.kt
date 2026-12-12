/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.system.window

import org.junit.jupiter.api.Test
import org.libreblock.config.key.KeyCodes
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ui/controls statement 78: a keymap change refreshes the displayed key names. */
class KeymapWatcherTest {
    private var layout = mapOf(KeyCodes.KEY_Q to "q", KeyCodes.KEY_W to "w")
    private val watcher = KeymapWatcher { layout[it] }

    @Test
    fun `an unchanged layout starts no revision`() {
        assertEquals("q", watcher.read(KeyCodes.KEY_Q))
        assertFalse(watcher.poll())
        assertEquals(0, watcher.revision)
        assertEquals("q", watcher.last(KeyCodes.KEY_Q))
    }

    @Test
    fun `a layout change renames the keys handed out`() {
        watcher.read(KeyCodes.KEY_Q)
        layout = mapOf(KeyCodes.KEY_Q to "a", KeyCodes.KEY_W to "z")
        assertEquals("q", watcher.last(KeyCodes.KEY_Q))
        assertTrue(watcher.poll())
        assertEquals(1, watcher.revision)
        assertEquals("a", watcher.last(KeyCodes.KEY_Q))
        assertFalse(watcher.poll())
        assertEquals(1, watcher.revision)
    }

    @Test
    fun `a key asked on another thread is read by the next poll`() {
        assertNull(watcher.last(KeyCodes.KEY_W))
        assertTrue(watcher.poll())
        assertEquals("w", watcher.last(KeyCodes.KEY_W))
    }

    @Test
    fun `a key gaining or losing its name is a change`() {
        assertNull(watcher.read(KeyCodes.KEY_SEMICOLON))
        layout = layout + (KeyCodes.KEY_SEMICOLON to "ö")
        assertTrue(watcher.poll())
        assertEquals("ö", watcher.last(KeyCodes.KEY_SEMICOLON))
        layout = layout - KeyCodes.KEY_SEMICOLON
        assertTrue(watcher.poll())
        assertNull(watcher.last(KeyCodes.KEY_SEMICOLON))
        assertEquals(2, watcher.revision)
    }
}
