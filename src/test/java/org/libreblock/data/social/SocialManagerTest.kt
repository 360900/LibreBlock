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
import org.libreblock.data.accounts.types.microsoft.MicrosoftAccount
import org.libreblock.data.accounts.types.microsoft.MicrosoftTokens
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.entities.entities.player.local.ProfileKeyManager
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.util.account.minecraft.MinecraftTokens
import java.util.*
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ForkJoinTask
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class SocialManagerTest {
    private val account: Account = account(1L)
    private val other: Account = account(2L)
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
        manager.fetch = { setOf(alice) }
        manager.refresh(account)
        tasks.poll().run()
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

    @Test
    fun `an account switch drops the list at once, the same account keeps it`() {
        manager.fetch = { setOf(alice) }
        manager.refresh(account)
        tasks.poll().run()
        manager.use(account(1L))
        assertEquals(setOf(alice), manager.accountBlocked)
        manager.use(other)
        assertTrue(manager.accountBlocked.isEmpty())
    }

    @Test
    fun `a late reply for the old account is thrown away`() {
        manager.fetch = {
            if (it === account) manager.use(other) // switched while the request runs
            setOf(if (it === account) alice else bob)
        }
        manager.refresh(account)
        tasks.poll().run()
        assertTrue(manager.accountBlocked.isEmpty())
        manager.refresh(other)
        tasks.poll().run()
        assertEquals(setOf(bob), manager.accountBlocked)
    }

    @Test
    fun `a request still waiting at an account switch is not sent`() {
        val asked = ArrayList<Account>()
        manager.fetch = { asked += it; emptySet() }
        manager.refresh(account)
        manager.refresh(other)
        while (tasks.isNotEmpty()) tasks.poll().run()
        assertEquals(listOf(other), asked)
    }

    @Test
    fun `an offline account never asks and has no list`() {
        manager.fetch = { setOf(alice) }
        manager.refresh(account)
        tasks.poll().run()
        manager.refresh(OfflineAccount("Tester", null))
        assertTrue(tasks.isEmpty())
        assertTrue(manager.accountBlocked.isEmpty())
    }

    /** Textures are decoded there while the render thread waits, and with two processors it has a single worker. */
    @Test
    fun `account requests stay off the common pool`() {
        val blockList = CompletableFuture<Boolean>()
        SocialManager().apply { fetch = { blockList.complete(ForkJoinTask.inForkJoinPool()); emptySet() } }.refresh(account)
        assertEquals(false, blockList.get(30, TimeUnit.SECONDS))
        val key = CompletableFuture<Boolean>()
        ProfileKeyManager({ key.complete(ForkJoinTask.inForkJoinPool()); null }, null).prepare()
        assertEquals(false, key.get(30, TimeUnit.SECONDS))
    }

    private fun account(id: Long) = Instant.fromEpochSeconds(1_000_000).let { MicrosoftAccount(UUID(1L, id), null, "Tester", MicrosoftTokens("msa", "refresh", it), MinecraftTokens("fake", it), PlayerProperties()) }
}
