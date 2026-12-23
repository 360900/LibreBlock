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

import com.sun.net.httpserver.Headers
import com.sun.net.httpserver.HttpServer
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.client.server.ServerData
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.data.chat.signature.SigningChoices
import org.libreblock.data.entities.entities.player.local.ProfileKeyManager
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostOptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostedWorld
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.test.ITUtil.allocate
import org.libreblock.test.LogCapture
import org.libreblock.util.account.AccountUtil
import org.libreblock.util.account.minecraft.MinecraftTokens
import org.libreblock.util.logging.LogOptions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.time.Duration
import java.util.*
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Instant

/** When the account's block list is asked for, how the request looks, and what a failed one does. */
@Test(groups = ["protocol"])
class AccountBlockListTest {
    private val alice = UUID(0L, 7L)

    private class Setup(val session: PlaySession) {
        val asked = LinkedBlockingQueue<Account>()

        /** Every request asked for so far; they run on another thread. */
        fun count(expected: Int) {
            repeat(expected) { assertEquals(asked.poll(5, TimeUnit.SECONDS), session.account) }
            assertNull(asked.poll(100, TimeUnit.MILLISECONDS))
        }
    }

    private fun setup(signing: Boolean = false): Setup {
        val session = createSession()
        session::util.forceSet(SessionUtil(session))
        session.server = ServerData("Test", "test").apply { signChat = signing }
        session.player.keyManagement.manager = ProfileKeyManager({ null }, null, executor = Runnable::run)
        return Setup(session).apply { session.social.manager.fetch = { asked += it; emptySet() } }
    }

    fun `nothing is asked while signing is off`() = with(setup()) {
        repeat(3) { session.secureChat.tick() }
        HostedWorld.publish(session, HostOptionsSpec.Scope(false, 25565))
        count(0)
    }

    fun `switching signing on asks once`() = with(setup()) {
        session.secureChat.tick()
        repeat(3) {
            session.server!!.signChat = true
            repeat(3) { session.secureChat.tick() }
            session.server!!.signChat = false
            session.secureChat.tick()
        }
        count(1)
    }

    fun `answering the prompt with signing asks once`() = with(setup()) {
        session.secureChat.choose(SigningChoices.OFF)
        count(0)
        session.secureChat.choose(SigningChoices.SESSION)
        session.secureChat.tick()
        count(1)
    }

    fun `a connection that asked at its start does not ask again`() = with(setup(signing = true)) {
        session.social.requestBlocked(session.account)
        repeat(3) { session.secureChat.tick() }
        count(1)
    }

    fun `a hosted world asks at every attempt to publish it, not before and not after its relaunch`() = with(setup(signing = true)) {
        val manager = SingleplayerManager::class.java.allocate()
        SingleplayerSessions.attach(session, manager)
        session.secureChat.tick()
        count(0)
        HostedWorld.publish(session, HostOptionsSpec.Scope(false, 25565))
        session.secureChat.tick()
        count(1)
        HostedWorld.publish(session, HostOptionsSpec.Scope(false, 25565))
        count(1)
        with(setup(signing = true)) {
            SingleplayerSessions.attach(session, manager)
            session.secureChat.tick()
            count(0)
        }
    }

    /** The services as a local server, which answers everything with [status] and [body]. */
    private class Services(var status: Int = 200, var body: String = "{}") : AutoCloseable {
        val requests = LinkedBlockingQueue<Request>()
        private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        val url = "http://127.0.0.1:${server.address.port}"

        class Request(val method: String, val path: String, val headers: Headers, val payload: ByteArray)

        init {
            server.createContext("/") {
                requests += Request(it.requestMethod, it.requestURI.toString(), it.requestHeaders, it.requestBody.readAllBytes())
                val bytes = body.toByteArray()
                it.sendResponseHeaders(status, if (bytes.isEmpty()) -1L else bytes.size.toLong())
                it.responseBody.use { stream -> stream.write(bytes) }
            }
            server.start()
        }

        fun fetch() = AccountUtil.fetchBlockList(TOKENS, url)

        override fun close() = server.stop(0)
    }

    private fun parse(status: Int, body: String) = Services(status, body).use { it.fetch() }

    fun `the request is a get with the token and no payload`() = Services().use {
        it.fetch()
        val request = it.requests.single()
        assertEquals(request.method, "GET")
        assertEquals(request.path, "/privacy/blocklist")
        assertEquals(request.headers["Authorization"], listOf("Bearer $TOKEN"))
        assertEquals(request.payload.size, 0)
    }

    fun `ids are read with and without hyphens`() {
        val list = parse(200, """{"blockedProfiles": ["01234567-89ab-cdef-0123-456789abcdef", "fedcba9876543210fedcba9876543210"]}""")
        assertEquals(list, setOf(UUID.fromString("01234567-89ab-cdef-0123-456789abcdef"), UUID.fromString("fedcba98-7654-3210-fedc-ba9876543210")))
    }

    fun `no content, no field and an empty field are an empty list`() {
        assertEquals(parse(204, ""), emptySet<UUID>())
        for (body in listOf("{}", """{"other": 1}""", """{"blockedProfiles": []}""")) assertEquals(parse(200, body), emptySet<UUID>(), body)
    }

    fun `an unreadable entry is skipped`() {
        for (entry in listOf("\"$TOKEN\"", "\"\"", "\"zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz\"", "1", "null", "{}", "[]")) {
            assertEquals(parse(200, """{"blockedProfiles": [$entry, "$alice"]}"""), setOf(alice), entry)
        }
    }

    fun `tests have no request by default`() = assertNull(SocialManager.CLIENT.fetch)

    /** The single warning line of a refresh against a server that answers [status] and [body]; the list has to stay. */
    private fun failure(status: Int, body: String): String = Services(200, """{"blockedProfiles": ["$alice"]}""").use {
        val manager = SocialManager(Runnable::run)
        manager.fetch = { _ -> it.fetch() }
        assertTrue(warnings { manager.refresh(TestAccount) }.isEmpty())
        assertEquals(manager.accountBlocked, setOf(alice))
        it.status = status
        it.body = body
        val warnings = warnings { manager.refresh(TestAccount) }
        assertEquals(manager.accountBlocked, setOf(alice))
        warnings.single()
    }

    /** A server that sends [start] and then nothing more must not hold up the next request. */
    private fun stalled(start: String) {
        val open = LinkedBlockingQueue<Socket>()
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                try {
                    while (true) open += server.accept().apply { getOutputStream().write(start.toByteArray()) }
                } catch (_: IOException) {
                }
            }
            val manager = SocialManager(Runnable::run)
            manager.fetch = { setOf(alice) }
            manager.refresh(TestAccount)
            manager.fetch = { AccountUtil.fetchBlockList(TOKENS, "http://127.0.0.1:${server.localPort}", Duration.ofMillis(500)) }
            val begin = System.nanoTime()
            assertEquals(warnings { manager.refresh(TestAccount) }, listOf("Could not fetch the account's block list (HttpTimeoutException)"))
            assertTrue(System.nanoTime() - begin < TimeUnit.SECONDS.toNanos(10))
            assertEquals(manager.accountBlocked, setOf(alice))
            manager.fetch = { emptySet() }
            manager.refresh(TestAccount)
            assertTrue(manager.accountBlocked.isEmpty())
        }
        open.forEach(Socket::close)
    }

    fun `no reply times out`() = stalled("")

    fun `a reply that stops midway times out`() = stalled("HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\n{\"blockedProfiles\": [")

    /** Printed on this thread, so that they are captured. */
    private fun warnings(run: () -> Unit): List<String> {
        val async = LogOptions.async
        LogOptions.async = false
        try {
            return LogCapture.warnings(run = run)
        } finally {
            LogOptions.async = async
        }
    }

    fun `a refused or failing service keeps the list and logs only the status`() {
        for (status in listOf(401, 429, 500, 503)) {
            assertEquals(failure(status, """{"errorMessage": "$TOKEN ${TestAccount.uuid} ${TestAccount.username}"}"""), "Could not fetch the account's block list (status $status)")
        }
    }

    fun `an unreadable reply keeps the list and is not quoted`() {
        for (body in listOf("<html>$TOKEN</html>", "{\"blockedProfiles\": \"$TOKEN", """{"blockedProfiles": "$TOKEN"}""", """{"blockedProfiles": 1}""", "")) {
            val line = failure(200, body)
            assertTrue(Regex("Could not fetch the account's block list \\(\\w+\\)").matches(line), line)
        }
    }

    fun `no network keeps the list`() {
        val port = ServerSocket(0).use { it.localPort }
        val manager = SocialManager(Runnable::run)
        manager.fetch = { setOf(alice) }
        manager.refresh(TestAccount)
        manager.fetch = { AccountUtil.fetchBlockList(TOKENS, "http://127.0.0.1:$port") }
        assertEquals(warnings { manager.refresh(TestAccount) }, listOf("Could not fetch the account's block list (ConnectException)"))
        assertEquals(manager.accountBlocked, setOf(alice))
    }

    private companion object {
        const val TOKEN = "fake-token"
        val TOKENS = MinecraftTokens(TOKEN, Instant.DISTANT_FUTURE)
    }
}
