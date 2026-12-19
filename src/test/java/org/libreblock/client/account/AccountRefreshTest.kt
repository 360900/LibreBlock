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

package org.libreblock.client.account

import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.registries.identified.Namespaces.libreblock
import java.util.*
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class AccountRefreshTest {
    private val now = Instant.fromEpochSeconds(1_000_000)

    /** Runs nothing by itself: the test runs the queued and scheduled tasks. */
    private class ManualExecutor : ScheduledThreadPoolExecutor(1) {
        val scheduled = mutableListOf<Pair<Long, Runnable>>()
        val futures = mutableListOf<ScheduledFuture<*>>()
        val queued = mutableListOf<Runnable>()

        override fun schedule(command: Runnable, delay: Long, unit: TimeUnit): ScheduledFuture<*> {
            scheduled += unit.toMillis(delay) to command
            return super.schedule({}, 1, TimeUnit.DAYS).also { futures += it }
        }

        override fun execute(command: Runnable) {
            queued += command
        }

        fun runScheduled() = scheduled.removeLast().second.run()
    }

    private class TokenAccount(var expires: Instant?, val renewed: Instant?, val result: AccountStates = AccountStates.WORKING) : Account("Test", null) {
        var refreshes = 0
        var onRefresh: () -> Unit = {}
        override val id = "token"
        override val type = libreblock("token_account")
        override val properties: PlayerProperties? = null
        override val uuid = UUID(0, 2)
        override val capabilities = AccountCapabilities.set(AccountCapabilities.ENCRYPTION)
        override val sessionExpires get() = expires
        override fun join(serverId: String) = Unit
        override fun logout() = Unit
        override fun check(latch: AbstractLatch?) = Unit

        override fun refreshSession(): Boolean {
            refreshes++
            onRefresh()
            state = result
            if (result != AccountStates.WORKING) return false
            expires = renewed
            return true
        }
    }

    private val executor = ManualExecutor()
    private val refresh = AccountRefresh(executor, margin = 10.minutes, retry = 5.minutes, now = { now })

    @AfterEach
    fun shutdown() {
        executor.shutdownNow()
    }

    @Test
    fun `an expired token is refreshed right away and again before the renewed one runs out`() {
        val account = TokenAccount(now - 1.hours, now + 24.hours)
        refresh.watch(account)

        assertEquals(listOf(0L), executor.scheduled.map { it.first })
        assertEquals(0, account.refreshes)
        executor.runScheduled()

        assertEquals(1, account.refreshes)
        assertEquals(AccountStates.WORKING, account.state)
        assertEquals(listOf((24.hours - 10.minutes).inWholeMilliseconds), executor.scheduled.map { it.first })
    }

    @Test
    fun `a fresh token is only refreshed shortly before it runs out`() {
        val account = TokenAccount(now + 2.hours, now + 26.hours)
        refresh.watch(account)

        assertEquals(listOf((2.hours - 10.minutes).inWholeMilliseconds), executor.scheduled.map { it.first })
        assertEquals(0, account.refreshes)
    }

    @Test
    fun `an offline refresh is retried`() {
        val offline = TokenAccount(now - 1.hours, null, AccountStates.OFFLINE)
        refresh.watch(offline)
        executor.runScheduled()

        assertEquals(1, offline.refreshes)
        assertEquals(listOf(5.minutes.inWholeMilliseconds), executor.scheduled.map { it.first })
    }

    @Test
    fun `a refused refresh is not retried`() {
        val refused = TokenAccount(now - 1.hours, null, AccountStates.EXPIRED)
        refresh.watch(refused)
        executor.runScheduled()

        assertEquals(1, refused.refreshes)
        assertTrue(executor.scheduled.isEmpty())
    }

    @Test
    fun `a renewal that keeps an old expiry does not refresh in a loop`() {
        val account = TokenAccount(now - 1.hours, now - 1.hours)
        refresh.watch(account)
        executor.runScheduled()

        assertEquals(listOf(5.minutes.inWholeMilliseconds), executor.scheduled.map { it.first })
    }

    @Test
    fun `an account without a session token is never refreshed`() {
        refresh.watch(TokenAccount(null, null))

        assertTrue(executor.scheduled.isEmpty())
    }

    @Test
    fun `selecting another account cancels the previous refresh`() {
        val first = TokenAccount(now + 2.hours, now + 26.hours)
        refresh.watch(first)
        val pending = executor.futures.single()
        refresh.watch(TokenAccount(now + 3.hours, now + 27.hours))

        assertTrue(pending.isCancelled)
        executor.scheduled.first().second.run()
        assertEquals(0, first.refreshes)
    }

    @Test
    fun `a refresh asked for runs once at a time and reports its outcome`() {
        val account = TokenAccount(now + 2.hours, now + 26.hours, AccountStates.EXPIRED)
        val outcomes = mutableListOf<Boolean>()

        assertTrue(refresh.refreshNow(account) { outcomes += it })
        assertFalse(refresh.refreshNow(account) { outcomes += it })
        executor.queued.removeFirst().run()

        assertEquals(listOf(false), outcomes)
        assertEquals(1, account.refreshes)
        assertTrue(refresh.refreshNow(account) { outcomes += it })
    }

    @Test
    fun `a refresh asked for reschedules the watched account`() {
        val account = TokenAccount(now - 1.hours, now + 24.hours)
        refresh.watch(account)
        val pending = executor.futures.single()
        executor.scheduled.clear()

        refresh.refreshNow(account) {}
        executor.queued.removeFirst().run()

        assertTrue(pending.isCancelled)
        assertEquals(listOf((24.hours - 10.minutes).inWholeMilliseconds), executor.scheduled.map { it.first })
    }

    @Test
    fun `a refresh asked for during a background refresh is refused until it ends`() {
        val account = TokenAccount(now - 1.hours, now + 24.hours)
        val during = mutableListOf<Boolean>()
        account.onRefresh = { during += refresh.refreshNow(account) {} }
        refresh.watch(account)

        executor.runScheduled()

        assertEquals(listOf(false), during)
        assertTrue(executor.queued.isEmpty())
        account.onRefresh = {}
        assertTrue(refresh.refreshNow(account) {})
    }

    @Test
    fun `a background refresh waits out a refresh asked for and the account is released after it`() {
        val account = TokenAccount(now - 1.hours, now + 24.hours)
        refresh.watch(account)
        val background = executor.scheduled.removeLast().second

        assertTrue(refresh.refreshNow(account) {})
        background.run()
        assertEquals(0, account.refreshes)

        executor.queued.removeFirst().run()
        assertEquals(1, account.refreshes)
        assertTrue(refresh.refreshNow(account) {})
    }
}
