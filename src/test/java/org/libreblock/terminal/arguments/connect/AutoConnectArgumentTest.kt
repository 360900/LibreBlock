/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.terminal.arguments.connect

import org.junit.jupiter.api.Test
import org.libreblock.data.accounts.types.offline.OfflineAccount
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class AutoConnectArgumentTest {

    @Test
    fun `a stored account is used by its id`() {
        val stored = OfflineAccount("Stored", null)

        assertSame(stored, AutoConnectArgument.resolve(mapOf(stored.id to stored), "Stored"))
    }

    @Test
    fun `an unknown account becomes a temporary offline account with that name`() {
        val account = AutoConnectArgument.resolve(mapOf("Stored" to OfflineAccount("Stored", null)), "Tester")

        assertIs<OfflineAccount>(account)
        assertEquals("Tester", account.username)
    }
}
