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

package org.libreblock.protocol.network.session.play.tick

import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.util.MonotonicClock

/**
 * Holds the answers to a server before 26.3 back until it ran a tick of its own. The translation adds a full move to them, and read in the tick that teleported it goes wrong:
 * the server takes it for too quick a move and teleports again, up to a hundred times in one tick; a 1.8 server unloads the chunks around the old place together with the player, which then gets no chunk and no damage any more, for good.
 */
class TeleportAnswers(private val sender: (PlayC2SPacket) -> Unit) {
    private class Waiting(val packet: ConfirmTeleportC2SP, val due: Long)

    private val waiting = ArrayDeque<Waiting>()
    private val followers = ArrayDeque<() -> PlayC2SPacket>()

    /** The server must not see another place of the player before the answer that waits: it takes that for the answer. */
    @Volatile var holding = false
        private set

    /** Sends [packet] with the first [tick] after [wait] milliseconds; without a wait at once, but never before an earlier one. */
    @Synchronized
    fun confirm(packet: ConfirmTeleportC2SP, wait: Long) {
        if (wait <= 0L && waiting.isEmpty()) return sender(packet)
        waiting += Waiting(packet, MonotonicClock.millis + wait)
        holding = true
    }

    /** Sends [packet], as it is by then, once no confirmation waits, also none of a later teleport. */
    @Synchronized
    fun follow(packet: () -> PlayC2SPacket) {
        if (waiting.isEmpty()) return sender(packet())
        followers += packet
    }

    @Synchronized
    fun tick() = release(MonotonicClock.millis)

    /** Sends all that waits: the phase it belongs to ends. */
    @Synchronized
    fun flush() = release(Long.MAX_VALUE)

    private fun release(now: Long) {
        while (waiting.isNotEmpty() && waiting.first().due <= now) sender(waiting.removeFirst().packet)
        holding = waiting.isNotEmpty()
        if (holding) return
        while (followers.isNotEmpty()) sender(followers.removeFirst()())
    }

    companion object {
        /** Milliseconds, a server tick. */
        const val WAIT = 50L

        /** Milliseconds, for servers before 1.9. Not enough for one that stalls longer right after the teleport: it loses the player until they join again. */
        const val LONG_WAIT = 100L
    }
}
