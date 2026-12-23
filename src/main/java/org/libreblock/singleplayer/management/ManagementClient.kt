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

import com.fasterxml.jackson.databind.JsonNode
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.net.http.WebSocketHandshakeException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.time.toJavaDuration

/** Client side of the management API: websocket on `/`, bearer secret, no subprotocol (spec protocol/server-management C, D). */
class ManagementClient private constructor(
    private val notifications: (ManagementMessage.Notification) -> Unit,
) : AutoCloseable {
    private val pending = ConcurrentHashMap<Long, CompletableFuture<JsonNode>>()
    private val ids = AtomicLong()
    private val events = ProfilingSources.newSingleThreadExecutor("management-notifications") { Thread(it, "management-notifications").apply { isDaemon = true } }
    private val closed = CompletableFuture<Unit>()
    private lateinit var socket: WebSocket
    private val sending = ReentrantLock()
    private var lastSend: CompletableFuture<*> = CompletableFuture.completedFuture(null)

    val isOpen get() = !closed.isDone
    internal val notificationsFinished get() = events.isTerminated

    fun onClose(action: () -> Unit) {
        closed.whenComplete { _, _ -> action() }
    }

    fun request(method: String, params: Map<String, Any?>? = null, timeout: Duration = TIMEOUT): JsonNode = request(method, params, TimeSource.Monotonic.markNow() + timeout)

    /** Waiting for the send lock, sending and waiting for the answer all end at [deadline]. */
    fun request(method: String, params: Map<String, Any?>?, deadline: TimeSource.Monotonic.ValueTimeMark): JsonNode {
        if (!isOpen) throw ManagementClosedException()
        val id = ids.incrementAndGet()
        val text = ManagementMessages.request(id, method, params)
        require(text.encodeToByteArray().size <= ManagementMessages.MAX_MESSAGE) { "Request $method is larger than ${ManagementMessages.MAX_MESSAGE} bytes" }
        val future = CompletableFuture<JsonNode>()
        pending[id] = future
        try {
            if (!isOpen) throw ManagementClosedException()
            if (!sending.tryLock(remaining(deadline), TimeUnit.NANOSECONDS)) throw TimeoutException()
            try {
                // the socket takes one send at a time, so a send an earlier request gave up on is waited for first
                try {
                    lastSend.get(remaining(deadline), TimeUnit.NANOSECONDS)
                } catch (_: ExecutionException) {
                }
                lastSend = socket.sendText(text, true)
                lastSend.get(remaining(deadline), TimeUnit.NANOSECONDS)
            } finally {
                sending.unlock()
            }
            return future.get(remaining(deadline), TimeUnit.NANOSECONDS)
        } catch (error: ExecutionException) {
            throw error.cause ?: error
        } catch (error: TimeoutException) {
            throw ManagementProtocolException("No answer to $method in time", error)
        } finally {
            pending.remove(id)
        }
    }

    private fun remaining(deadline: TimeSource.Monotonic.ValueTimeMark) = (-deadline.elapsedNow()).inWholeNanoseconds.coerceAtLeast(0L)

    override fun close() {
        if (closed.isDone) return
        try {
            socket.sendClose(WebSocket.NORMAL_CLOSURE, "").get(1, TimeUnit.SECONDS)
        } catch (_: Exception) {
        }
        socket.abort()
        finish()
    }

    private fun finish() {
        if (!closed.complete(Unit)) return
        for (future in pending.values) future.completeExceptionally(ManagementClosedException())
        events.shutdown()
    }

    private fun receive(text: String) {
        val messages = try {
            ManagementMessages.decode(text)
        } catch (error: ManagementProtocolException) {
            Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Management: ${error.message}" }
            return
        }
        for (message in messages) when (message) {
            is ManagementMessage.Result -> message.id?.takeIf { it.canConvertToLong() }?.let { pending[it.asLong()] }?.complete(message.result)
            is ManagementMessage.Error -> {
                val future = message.id?.takeIf { it.canConvertToLong() }?.let { pending[it.asLong()] }
                if (future == null) Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Management: ${message.error.message}" } else future.completeExceptionally(message.error)
            }

            is ManagementMessage.Notification -> events.execute {
                try {
                    notifications(message)
                } catch (error: Throwable) {
                    Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Management: notification ${message.name} failed: $error" }
                }
            }
        }
    }

    private inner class Listener : WebSocket.Listener {
        private val buffer = StringBuilder()

        override fun onText(socket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
            buffer.append(data)
            if (last) {
                val text = buffer.toString()
                buffer.setLength(0)
                receive(text)
            }
            socket.request(1)
            return null
        }

        override fun onClose(socket: WebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
            finish()
            return null
        }

        override fun onError(socket: WebSocket, error: Throwable) {
            finish()
        }
    }

    companion object {
        const val PATH = "/"
        const val BEARER = "Bearer "
        val TIMEOUT = 30.seconds
        private val HTTP: HttpClient by lazy { HttpClient.newHttpClient() }

        fun uri(host: String, port: Int): URI = URI("ws", null, host, port, PATH, null, null)

        fun connect(host: String, port: Int, secret: String, timeout: Duration = 10.seconds, notifications: (ManagementMessage.Notification) -> Unit = {}): ManagementClient {
            val client = ManagementClient(notifications)
            val listener = client.Listener()
            try {
                client.socket = HTTP.newWebSocketBuilder()
                    .connectTimeout(timeout.toJavaDuration())
                    .header("Authorization", BEARER + secret)
                    .buildAsync(uri(host, port), listener)
                    .get(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            } catch (error: Exception) {
                client.events.shutdown()
                val cause = (error as? ExecutionException ?: error as? CompletionException)?.cause ?: error
                if (cause is WebSocketHandshakeException) throw ManagementRejectedException(cause.response.statusCode(), reason(cause.response.body()), cause)
                throw ManagementProtocolException("Could not connect to the management server on $host:$port: ${cause.message ?: cause}", cause)
            }
            return client
        }

        /** The reason of a rejected upgrade (statement 14); null when the body names none. */
        fun reason(body: Any?): String? = try {
            when (body) {
                is String -> body
                is ByteArray -> body.decodeToString()
                else -> null
            }?.let { ManagementMessages.MAPPER.readTree(it)?.get("message")?.asText() }
        } catch (_: Exception) {
            null
        }
    }
}

class ManagementClosedException : ManagementProtocolException("The management connection is closed")

class ManagementRejectedException(val status: Int, val reason: String?, cause: Throwable? = null) : ManagementProtocolException("The management server rejected the connection: HTTP $status (${reason ?: cause?.cause?.message ?: cause?.message})", cause)
