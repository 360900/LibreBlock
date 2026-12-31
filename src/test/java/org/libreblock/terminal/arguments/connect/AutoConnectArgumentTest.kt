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

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import de.bixilon.kutil.latch.AbstractLatch
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.libreblock.client.account.AccountRefresh
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountCapabilities
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.util.json.Jackson
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

class AutoConnectArgumentTest {
    private val disabled = RenderingOptions.disabled
    private val executor = RecordingExecutor()
    private val argument = AutoConnectArgument(AccountRefresh(executor)) { null }

    @AfterEach
    fun restore() {
        RenderingOptions.disabled = disabled
        executor.shutdownNow()
    }

    @Test
    fun `an unknown protocol version is a usage error`() {
        val command = object : CliktCommand("test") {
            val connect by AutoConnectArgument { null }
            override fun run() = Unit
        }
        command.parse(arrayOf("--protocol-version", "nope"))
        assertFailsWith<UsageError> { command.connect.connect() }
    }

    private fun select(name: String, profile: AccountProfile) {
        val command = object : CliktCommand("test") {
            val connect by AutoConnectArgument { null }
            override fun run() = Unit
        }
        command.parse(arrayOf("--account", name))
        command.connect.select(profile)
    }

    @Test
    fun `the account of the command line is selected without joining, and the saved selection stays`() {
        val saved = OfflineAccount("Saved", null)
        val other = OfflineAccount("Other", null)
        val profile = AccountProfile().apply { entries[saved.id] = saved; entries[other.id] = other; selected = saved }
        for (name in listOf("Other", "Somebody")) {
            select(name, profile)
            assertEquals(name, profile.selected?.username)
            assertEquals(saved.id, Jackson.MAPPER.convertValue(profile, Map::class.java)["selected"])
        }
        assertEquals(setOf(saved.id, other.id), profile.entries.keys)
        profile.selected = other // chosen by hand
        assertEquals(other.id, Jackson.MAPPER.convertValue(profile, Map::class.java)["selected"])
    }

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

    /** Records every call that would reach the account service. */
    private class ServiceAccount(name: String = "Service") : Account(name, null) {
        val calls: MutableList<String> = Collections.synchronizedList(mutableListOf())
        override val id = name
        override val type = libreblock("service_account")
        override val properties: PlayerProperties? = null
        override val uuid = UUID(0, 4)
        override val capabilities = AccountCapabilities.setOfAll()
        override val sessionExpires: Instant = Clock.System.now() + 2.hours

        override fun join(serverId: String) {
            calls += "join"
        }

        override fun logout() = Unit

        override fun check(latch: AbstractLatch?) {
            calls += "check"
        }

        override fun tryCheck(latch: AbstractLatch?) {
            calls += "tryCheck"
        }

        override fun refreshSession(): Boolean {
            calls += "refresh"
            return true
        }
    }

    /** Holds every scheduled refresh instead of running it. */
    private class RecordingExecutor : ScheduledThreadPoolExecutor(1) {
        val scheduled: MutableList<ScheduledFuture<*>> = Collections.synchronizedList(mutableListOf())

        val live get() = scheduled.count { !it.isCancelled }

        override fun schedule(command: Runnable, delay: Long, unit: TimeUnit): ScheduledFuture<*> {
            assertTrue(delay > 0)
            return super.schedule({}, 1, TimeUnit.DAYS).also { scheduled += it }
        }
    }

    @Test
    fun `without a window the command-line account is refreshed in the background and nothing waits on the account service`() {
        RenderingOptions.disabled = true
        val account = ServiceAccount()
        val profile = AccountProfile().apply { entries[account.id] = account; selected = account }

        argument.watch(account, profile)

        assertEquals(1, executor.live)
        assertEquals(emptyList(), account.calls.toList())
    }

    @Test
    fun `with a window a command-line account that is not the selected one is refreshed in the background`() {
        RenderingOptions.disabled = false
        val account = ServiceAccount()
        val profile = AccountProfile().apply { selected = ServiceAccount("Selected") }

        argument.watch(account, profile)

        assertEquals(1, executor.live)
        assertEquals(emptyList(), account.calls.toList())
    }

    @Test
    fun `with a window the selected account is left to the client and watched again once another is selected`() {
        RenderingOptions.disabled = false
        val account = ServiceAccount()
        val other = ServiceAccount("Other")
        val profile = AccountProfile().apply { entries[account.id] = account; entries[other.id] = other; selected = account }

        argument.watch(account, profile)
        assertEquals(0, executor.live)

        profile.selected = other
        assertEquals(1, executor.live)

        profile.selected = account
        assertEquals(0, executor.live)
        assertFalse(executor.scheduled.isEmpty())
        assertEquals(emptyList(), account.calls.toList())
    }
}
