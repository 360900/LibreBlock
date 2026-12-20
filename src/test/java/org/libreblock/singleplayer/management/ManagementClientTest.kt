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


package org.libreblock.singleplayer.management

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Spec protocol/server-management C and D as the client sees them. */
class ManagementClientTest {
    private val server = FakeManagementServer()
    private var client: ManagementClient? = null

    @AfterEach
    fun teardown() {
        client?.close()
        server.close()
    }

    private fun answer(id: String, result: String) = """{"jsonrpc":"2.0","id":$id,"result":$result}"""

    private fun id(text: String) = ManagementMessages.MAPPER.readTree(text)["id"].toString()

    private fun connect(secret: String = FakeManagementServer.SECRET, notifications: (ManagementMessage.Notification) -> Unit = {}) =
        ManagementClient.connect("127.0.0.1", server.port, secret, 5.seconds, notifications).also { client = it }

    @Test
    fun `authenticates with the bearer secret on the root path without a subprotocol`() {
        connect()

        val request = server.requests.single()
        assertEquals("/", request["path"])
        assertEquals("Bearer ${FakeManagementServer.SECRET}", request["authorization"])
        assertNull(request["sec-websocket-protocol"])
        assertEquals("ws://127.0.0.1:25585/", ManagementClient.uri("127.0.0.1", 25585).toString())
    }

    @Test
    fun `reports a rejected secret`() {
        val error = assertFailsWith<ManagementRejectedException> { connect("wrong") }

        assertEquals(401, error.status)
        assertFalse(server.requests.isEmpty())
    }

    @Test
    fun `reads the reason of a rejected upgrade`() {
        assertEquals("Missing API key", ManagementClient.reason("""{"error":"Unauthorized","message":"Missing API key"}"""))
        assertEquals("Invalid API key", ManagementClient.reason("""{"error":"Unauthorized","message":"Invalid API key"}""".encodeToByteArray()))
        assertEquals("Origin Not Allowed", ManagementClient.reason("""{"error":"Unauthorized","message":"Origin Not Allowed"}"""))
        assertNull(ManagementClient.reason(null))
        assertNull(ManagementClient.reason("not json"))
    }

    @Test
    fun `matches answers to requests by id`() {
        server.handler = { text -> listOf(answer(id(text), if ("max_players" in text) "8" else "[]")) }
        val client = connect()

        assertEquals("[]", client.request("players").toString())
        assertEquals("""{"jsonrpc":"2.0","id":1,"method":"minecraft:players"}""", server.next())
        assertEquals(8, client.request("serversettings/max_players/set", mapOf("max" to 8)).asInt())
        assertEquals("""{"jsonrpc":"2.0","id":2,"method":"minecraft:serversettings/max_players/set","params":{"max":8}}""", server.next())
    }

    @Test
    fun `raises error answers as management exceptions`() {
        server.handler = { text -> listOf("""{"jsonrpc":"2.0","id":${id(text)},"error":{"code":-32602,"message":"Invalid params","data":"Expected no params, or an empty array"}}""") }
        val client = connect()

        val error = assertFailsWith<ManagementException> { client.request("players", mapOf()) }
        assertEquals(ManagementException.INVALID_PARAMS, error.code)
        assertEquals("Expected no params, or an empty array", error.data)
        assertTrue(client.isOpen)
    }

    @Test
    fun `delivers notifications after the answer that caused them`() {
        val events = LinkedBlockingQueue<ManagementMessage.Notification>()
        server.handler = { text ->
            listOf(
                answer(id(text), """{"type":"boolean","value":true,"key":"minecraft:keep_inventory"}"""),
                """{"jsonrpc":"2.0","method":"minecraft:notification/gamerules/updated","params":[{"type":"boolean","value":true,"key":"minecraft:keep_inventory"}]}""",
            )
        }
        val client = connect { events += it }

        val result = client.request("gamerules/update", mapOf("gamerule" to mapOf("key" to "keep_inventory", "value" to true)))
        val event = events.poll(5, TimeUnit.SECONDS)!!

        assertEquals("minecraft:keep_inventory", result["key"].asText())
        assertEquals("gamerules/updated", event.name)
        assertEquals(result, event.params)
        server.push("""{"jsonrpc":"2.0","method":"minecraft:notification/server/started"}""")
        assertEquals(ManagementMessage.Notification("server/started", null), events.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun `a request ends at its deadline, counting the time spent before it`() {
        server.handler = { emptyList() }
        val client = connect()
        val deadline = TimeSource.Monotonic.markNow() + 1.seconds
        Thread.sleep(600)
        val started = TimeSource.Monotonic.markNow()

        assertFailsWith<ManagementProtocolException> { client.request("players", null, deadline) }
        assertTrue(started.elapsedNow() < 900.milliseconds, "waited ${started.elapsedNow()}")
        assertTrue(deadline.hasPassedNow())
        assertTrue(client.isOpen)
    }

    @Test
    fun `keeps messages within the size limit`() {
        val client = connect()

        assertFailsWith<IllegalArgumentException> { client.request("serversettings/motd/set", mapOf("message" to "x".repeat(ManagementMessages.MAX_MESSAGE))) }
    }

    @Test
    fun `fails pending requests when the connection closes`() {
        val closed = CountDownLatch(1)
        server.handler = { server.disconnect(); emptyList() }
        val client = connect()
        client.onClose { closed.countDown() }

        assertFailsWith<ManagementClosedException> { client.request("server/status") }
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        assertFalse(client.isOpen)
        assertFailsWith<ManagementClosedException> { client.request("server/status") }
    }
}
