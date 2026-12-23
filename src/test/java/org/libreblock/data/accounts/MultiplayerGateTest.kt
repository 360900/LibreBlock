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

package org.libreblock.data.accounts

import org.libreblock.data.accounts.AccountProperties.Ban
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** other/gaps-5 test vectors, Part 5. */
class MultiplayerGateTest {
    private val allowed = AccountProperties(serversAllowed = true)
    private val temporary = AccountProperties(true, mapOf(AccountProperties.MULTIPLAYER to Ban(expires = true)))
    private val permanent = AccountProperties(true, mapOf(AccountProperties.MULTIPLAYER to Ban(expires = false)))
    private val threads = Executor { thread(isDaemon = true) { it.run() } }

    @Test
    fun `allowed without a flag, ban or name ban`() {
        assertNull(MultiplayerGate.tooltip(false, allowed, false))
    }

    @Test
    fun `the launch flag or a missing permission give the generic text`() {
        assertEquals("title.multiplayer.disabled", MultiplayerGate.tooltip(true, allowed, false))
        assertEquals("title.multiplayer.disabled", MultiplayerGate.tooltip(false, AccountProperties(serversAllowed = false), false))
    }

    @Test
    fun `ban entries with and without an expiry`() {
        assertEquals("title.multiplayer.disabled.banned.temporary", MultiplayerGate.tooltip(false, temporary, false))
        assertEquals("title.multiplayer.disabled.banned.permanent", MultiplayerGate.tooltip(false, permanent, false))
        assertEquals("title.multiplayer.disabled.banned.temporary", MultiplayerGate.tooltip(true, temporary.copy(serversAllowed = false), false))
        assertNull(MultiplayerGate.tooltip(false, AccountProperties(true, mapOf("OTHER" to Ban(expires = false))), false))
    }

    @Test
    fun `the name ban wins`() {
        assertEquals("title.multiplayer.disabled.banned.name", MultiplayerGate.tooltip(false, temporary, true))
        assertEquals("title.multiplayer.disabled.banned.name", MultiplayerGate.tooltip(false, allowed, true))
    }

    @Test
    fun `property set of the documented reply`() {
        val reply = mapOf(
            "privileges" to mapOf("onlineChat" to mapOf("enabled" to true), "multiplayerServer" to mapOf("enabled" to true)),
            "banStatus" to mapOf("bannedScopes" to mapOf("MULTIPLAYER" to mapOf("banId" to "0", "expires" to "9999-01-01T00:00:00Z", "reason" to "r"))),
        )
        assertEquals(temporary, AccountProperties.of(reply))
        assertEquals(permanent, AccountProperties.of(mapOf("privileges" to mapOf("multiplayerServer" to mapOf("enable" to true)), "banStatus" to mapOf("bannedScopes" to mapOf("MULTIPLAYER" to mapOf("banId" to "0"))))))
        assertEquals(allowed, AccountProperties.of(mapOf("privileges" to mapOf("multiplayerServer" to mapOf("enabled" to true)), "banStatus" to mapOf("bannedScopes" to emptyMap<String, Any>()))))
        assertFalse(AccountProperties.of(mapOf("privileges" to mapOf("multiplayerServer" to mapOf("enabled" to false)))).serversAllowed)
        assertFalse(AccountProperties.of(emptyMap()).serversAllowed)
        assertTrue(AccountProperties.OFFLINE.serversAllowed)
        assertTrue(AccountProperties.OFFLINE.bans.isEmpty())
    }

    @Test
    fun `an expired ban in the reply still disables multiplayer`() {
        val reply = mapOf(
            "privileges" to mapOf("multiplayerServer" to mapOf("enabled" to true)),
            "banStatus" to mapOf("bannedScopes" to mapOf("MULTIPLAYER" to mapOf("banId" to "0", "expires" to "2020-01-01T00:00:00Z"))),
        )
        val access = AccountAccess({ AccountProperties.of(reply) }, { emptySet() }, Runnable::run)
        assertEquals(MultiplayerGate.BANNED_TEMPORARY, access.tooltip(false))
    }

    /** Statements 35 and 36: one request, whose ban still counts after its expiry passed. */
    @Test
    fun `the property set is requested once`() {
        val requests = AtomicInteger()
        val access = AccountAccess({ requests.incrementAndGet(); temporary }, { emptySet() }, threads)
        access.await()
        repeat(3) { assertEquals("title.multiplayer.disabled.banned.temporary", access.tooltip(false)) }
        assertEquals(1, requests.get())
    }

    /** LibreBlock decision: before the reply multiplayer is allowed without a ban. */
    @Test
    fun `no reply yet allows multiplayer`() {
        val reply = CountDownLatch(1)
        val access = AccountAccess({ reply.await(); permanent }, { emptySet() }, threads)
        assertEquals(AccountProperties.OFFLINE, access.current)
        assertNull(access.tooltip(false))
        reply.countDown()
        access.await()
        assertEquals(permanent, access.current)
        assertEquals("title.multiplayer.disabled.banned.permanent", access.tooltip(false))
    }

    @Test
    fun `the name ban test does not wait`() {
        val reply = CountDownLatch(1)
        val access = AccountAccess({ allowed }, { reply.await(); setOf("USING_BANNED_SKIN", AccountProperties.FORCED_NAME_CHANGE) }, threads)
        assertFalse(access.nameBan)
        assertNull(access.tooltip(false))
        reply.countDown()
        access.await()
        assertTrue(access.nameBan)
        assertEquals("title.multiplayer.disabled.banned.name", access.tooltip(false))
        assertFalse(AccountAccess({ allowed }, { setOf("USING_BANNED_SKIN") }, threads).also { it.await() }.nameBan)
    }

    @Test
    fun `a failed or late request gives the offline replies`() {
        val failed = AccountAccess({ throw IllegalStateException("401") }, { throw IllegalStateException("offline") }, threads)
        failed.await()
        assertEquals(AccountProperties.OFFLINE, failed.current)
        assertFalse(failed.nameBan)
        val late = AccountAccess({ Thread.sleep(5000); permanent }, { emptySet() }, threads, timeout = 50)
        late.await()
        assertEquals(AccountProperties.OFFLINE, late.current)
    }

    @Test
    fun `no account and the offline developer option ask no service`() {
        assertSame(AccountAccess.OFFLINE, AccountAccess.of(null))
        assertNull(AccountAccess.OFFLINE.tooltip(false))
        assertFalse(AccountAccess.OFFLINE.nameBan)
        assertEquals("title.multiplayer.disabled", AccountAccess.OFFLINE.tooltip(true))
    }
}
