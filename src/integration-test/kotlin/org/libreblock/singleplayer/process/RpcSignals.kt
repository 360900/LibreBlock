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

package org.libreblock.singleplayer.process

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The test's end of [FakeServer]'s `--signals` channel: the management requests the fake received, in order, and releasing those it holds. */
class RpcSignals : AutoCloseable {
    private val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
    private val connection = CompletableFuture<Socket>()
    private val unread = LinkedBlockingQueue<String>()

    /** Every request so far, by method. */
    val requests: MutableList<String> = CopyOnWriteArrayList()

    /** The fake's option that connects it here. */
    val option get() = "--signals=${server.localPort}"

    init {
        thread(isDaemon = true, name = "rpc-signals") {
            runCatching {
                val socket = server.accept()
                connection.complete(socket)
                socket.getInputStream().bufferedReader().forEachLine {
                    requests += it
                    unread.put(it)
                }
            }
        }
    }

    /** Waits for the next request of [method], passing over the others; false when none came within [timeout]. */
    fun await(method: String, timeout: Duration = 30.seconds): Boolean {
        val deadline = TimeSource.Monotonic.markNow() + timeout
        while (true) {
            val left = (-deadline.elapsedNow()).inWholeMilliseconds
            if (left <= 0) return false
            if ((unread.poll(left, TimeUnit.MILLISECONDS) ?: return false) == method) return true
        }
    }

    /** Lets the fake answer one held request of [method]. */
    fun release(method: String) {
        val output = connection.get(10, TimeUnit.SECONDS).getOutputStream()
        synchronized(output) {
            output.write("${FakeServer.RELEASE}$method\n".encodeToByteArray())
            output.flush()
        }
    }

    fun count(method: String) = requests.count { it == method }

    override fun close() {
        server.close()
        connection.getNow(null)?.close()
    }
}
