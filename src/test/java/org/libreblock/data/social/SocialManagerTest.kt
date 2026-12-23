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

package org.libreblock.data.social

import org.junit.jupiter.api.Test
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.types.offline.OfflineAccount
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SocialManagerTest {
    private val account: Account = OfflineAccount("Tester", null)
    private val tasks = ArrayDeque<Runnable>()
    private val manager = SocialManager(tasks::add)
    private val alice = UUID(0L, 1L)
    private val bob = UUID(0L, 2L)

    @Test
    fun `refreshes run in the background one after another`() {
        val replies = ArrayDeque(listOf(setOf(alice), setOf(bob)))
        manager.fetch = { assertEquals(account, it); replies.poll() }
        manager.refresh(account)
        manager.refresh(account)
        assertTrue(manager.accountBlocked.isEmpty())
        assertEquals(1, tasks.size)
        tasks.poll().run()
        assertEquals(setOf(alice), manager.accountBlocked)
        assertEquals(1, tasks.size)
        tasks.poll().run()
        assertEquals(setOf(bob), manager.accountBlocked)
    }

    @Test
    fun `a failed refresh keeps the list and later ones still run`() {
        manager.accountBlocked = setOf(alice)
        manager.fetch = { throw IllegalStateException("offline") }
        manager.refresh(account)
        tasks.poll().run()
        assertEquals(setOf(alice), manager.accountBlocked)
        manager.fetch = { setOf(bob) }
        manager.refresh(account)
        tasks.poll().run()
        assertEquals(setOf(bob), manager.accountBlocked)
    }

    @Test
    fun `nothing is requested without a request`() {
        manager.refresh(account)
        assertTrue(tasks.isEmpty())
    }
}
