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

package org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatRestrictionsScreen.Abilities
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatRestrictionsScreen.Permission
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ChatRestrictionsScreen.Restriction
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes

/** Statement 22 of spec ui/world-options-remote. */
class ChatRestrictionsTest {

    @Test
    fun hidden() {
        val abilities = Abilities.of(ChatModes.NOTHING)
        assertEquals(Restriction.CHAT_AND_COMMANDS, abilities.restriction)
        assertEquals(Permission.entries.toSet(), abilities.denied)
    }

    @Test
    fun `commands only`() {
        val abilities = Abilities.of(ChatModes.COMMANDS_ONLY)
        assertEquals(Restriction.CHAT, abilities.restriction)
        assertEquals(setOf(Permission.SEND_MESSAGES, Permission.RECEIVE_PLAYER_MESSAGES), abilities.denied)
    }

    @Test
    fun shown() {
        val abilities = Abilities.of(ChatModes.EVERYTHING)
        assertNull(abilities.restriction)
        assertEquals(emptySet<Permission>(), abilities.denied)
        assertEquals("restrictions_screen.permission.receive_system_messages.allowed", Permission.RECEIVE_SYSTEM_MESSAGES.key(true))
        assertEquals("restrictions_screen.permission.send_messages.denied", Permission.SEND_MESSAGES.key(false))
    }
}
