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

package org.libreblock.gui.rendering.system.window

import de.bixilon.kutil.os.OSTypes
import org.junit.jupiter.api.Test
import org.libreblock.client.server.ServerData
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.input.key.GlobalHotkeyGuard
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowLifecycleTest {

    @Test
    fun `window title appends the translated connection status`() {
        val translations = mapOf(
            "title.singleplayer" to "Singleplayer",
            "title.multiplayer.realms" to "Realms",
            "title.multiplayer.lan" to "Local Network",
            "title.multiplayer.other" to "Other",
        )
        val tr: (String) -> String = { translations.getValue(it) }

        assertEquals("LibreBlock 0.1", WindowTitle.format(name = "LibreBlock 0.1"))
        assertEquals("LibreBlock 0.1 - Singleplayer", WindowTitle.format(WindowTitle.ConnectionType.SINGLEPLAYER, "LibreBlock 0.1", tr))
        assertEquals("LibreBlock 0.1 - Realms", WindowTitle.format(WindowTitle.ConnectionType.REALMS, "LibreBlock 0.1", tr))
        assertEquals("LibreBlock 0.1 - Local Network", WindowTitle.format(WindowTitle.ConnectionType.LAN, "LibreBlock 0.1", tr))
        assertEquals("LibreBlock 0.1 - Other", WindowTitle.format(WindowTitle.ConnectionType.OTHER, "LibreBlock 0.1", tr))
    }

    @Test
    fun `window title classifies the connection`() {
        assertEquals(WindowTitle.ConnectionType.SINGLEPLAYER, WindowTitle.connection(local = true, published = false, server = null))
        assertEquals(WindowTitle.ConnectionType.LAN, WindowTitle.connection(local = true, published = true, server = null))
        assertEquals(WindowTitle.ConnectionType.REALMS, WindowTitle.connection(local = false, published = false, server = ServerData("Realm", "realm.example", ServerData.Kinds.REALM)))
        assertEquals(WindowTitle.ConnectionType.LAN, WindowTitle.connection(local = false, published = false, server = ServerData("LAN", "192.168.0.2:25565", ServerData.Kinds.LAN)))
        assertEquals(WindowTitle.ConnectionType.OTHER, WindowTitle.connection(local = false, published = false, server = ServerData("Server", "example.org")))
        assertEquals(WindowTitle.ConnectionType.OTHER, WindowTitle.connection(local = false, published = false, server = null))
    }

    @Test
    fun `window title name carries the modified marker and the version`() {
        assertEquals("LibreBlock* 26.4", WindowTitle.name(true, "26.4", "LibreBlock"))
        assertEquals("LibreBlock 26.4", WindowTitle.name(false, "26.4", "LibreBlock"))
        assertEquals("LibreBlock* 26.4 - Other", WindowTitle.format(WindowTitle.ConnectionType.OTHER, WindowTitle.name(true, "26.4", "LibreBlock")) { "Other" })
    }

    @Test
    fun `global hotkey guard suppresses f3 keybind grace and mouse overlay`() {
        assertTrue(GlobalHotkeyGuard.canTrigger(f3Down = false, controlsScreenOpen = false, lastSelectionMs = 0L, nowMs = 100L))
        assertFalse(GlobalHotkeyGuard.canTrigger(f3Down = true, controlsScreenOpen = false, lastSelectionMs = 0L, nowMs = 100L))

        // Within 20 ms grace window (lastSelectionMs > nowMs - 20)
        assertFalse(GlobalHotkeyGuard.canTrigger(f3Down = false, controlsScreenOpen = true, lastSelectionMs = 1000L, nowMs = 1019L))
        assertTrue(GlobalHotkeyGuard.canTrigger(f3Down = false, controlsScreenOpen = true, lastSelectionMs = 1000L, nowMs = 1020L))
        // The grace window applies to keyboard events only
        assertTrue(GlobalHotkeyGuard.canTrigger(f3Down = false, controlsScreenOpen = true, lastSelectionMs = 1000L, nowMs = 1019L, isMouse = true))
        assertTrue(GlobalHotkeyGuard.canTrigger(f3Down = false, controlsScreenOpen = true, lastSelectionMs = 1000L, nowMs = 1020L, isMouse = true))

        // Mouse-bound hotkeys blocked while overlay is open
        assertFalse(GlobalHotkeyGuard.canTrigger(f3Down = false, controlsScreenOpen = false, lastSelectionMs = 0L, nowMs = 100L, isMouse = true, overlayOpen = true))
        assertTrue(GlobalHotkeyGuard.canTrigger(f3Down = false, controlsScreenOpen = false, lastSelectionMs = 0L, nowMs = 100L, isMouse = true, overlayOpen = false))
        assertTrue(GlobalHotkeyGuard.canTrigger(f3Down = false, controlsScreenOpen = false, lastSelectionMs = 0L, nowMs = 100L, isMouse = false, overlayOpen = true))
    }

    @Test
    fun `quit shortcut detection matches platform`() {
        val macKeys = setOf(KeyCodes.KEY_LEFT_SUPER, KeyCodes.KEY_Q)
        val linuxKeys = setOf(KeyCodes.KEY_LEFT_ALT, KeyCodes.KEY_F4)

        assertTrue(GlobalHotkeyGuard.isQuitShortcutHeld(OSTypes.MAC) { it in macKeys })
        assertFalse(GlobalHotkeyGuard.isQuitShortcutHeld(OSTypes.MAC) { it in linuxKeys })
        assertTrue(GlobalHotkeyGuard.isQuitShortcutHeld(OSTypes.LINUX) { it in linuxKeys })
        assertFalse(GlobalHotkeyGuard.isQuitShortcutHeld(OSTypes.LINUX) { it in macKeys })
    }
}
