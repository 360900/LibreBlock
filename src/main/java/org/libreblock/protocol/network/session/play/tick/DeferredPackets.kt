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

package org.libreblock.protocol.network.session.play.tick

import org.libreblock.gui.rendering.system.window.EventPolling
import org.libreblock.protocol.packets.c2s.C2SPacket

/** Holds responses back while the render thread is stuck polling window events, and sends or drops them on connection ticks */
class DeferredPackets(
    private val stalled: (Long) -> Boolean = EventPolling::stalled,
    private val sender: (C2SPacket) -> Unit,
) {
    private val entries = ArrayList<Pair<C2SPacket, Long>>()

    val size: Int @Synchronized get() = entries.size

    @Synchronized
    fun send(packet: C2SPacket, now: Long = EventPolling.millis()) {
        if (!stalled(now)) return sender(packet)
        entries += packet to now + EXPIRY
    }

    @Synchronized
    fun tick(now: Long = EventPolling.millis()) {
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val (packet, expiry) = iterator.next()
            if (!stalled(now)) {
                sender(packet)
                iterator.remove()
            } else if (expiry <= now) {
                iterator.remove()
            }
        }
    }

    /** The responses belong to the session phase they were received in. */
    @Synchronized
    fun clear() = entries.clear()

    companion object {
        const val EXPIRY = 60000L
    }
}
