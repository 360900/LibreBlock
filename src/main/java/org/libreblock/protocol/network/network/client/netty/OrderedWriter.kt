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

package org.libreblock.protocol.network.network.client.netty

import io.netty.channel.Channel
import java.util.concurrent.ConcurrentLinkedQueue

/** Writes messages in send order from any thread. Netty writes at once inside the event loop but queues writes from other threads, so a teleport confirmation sent while handling a packet could overtake an earlier movement packet of the tick (physics/movement 138 and 141). */
class OrderedWriter {
    private val queue = ConcurrentLinkedQueue<Any>()

    fun write(channel: Channel, message: Any) {
        queue += message
        val loop = channel.eventLoop()
        if (loop.inEventLoop()) drain(channel) else loop.execute { drain(channel) }
    }

    /** Writes what other threads queued but the event loop has not written yet; call it inside the event loop. */
    fun drain(channel: Channel) {
        while (true) channel.write(queue.poll() ?: break)
        channel.flush()
    }
}
