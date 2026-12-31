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

import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.AttackC2SP
import org.libreblock.protocol.packets.c2s.play.entity.interact.EntityInteractPositionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.util.MonotonicClock

/**
 * Holds the answers to a server before 26.3 back until it ran a tick of its own. The translation adds a full move to them, and read in the tick that teleported it goes wrong:
 * the server takes it for too quick a move and teleports again, up to a hundred times in one tick; a 1.8 server unloads the chunks around the old place together with the player, which then gets no chunk and no damage any more, for good.
 *
 * All that is sent meanwhile waits behind them in its order: the server refuses to use an item on a block before the answer (measured on 1.8.9 and 1.12.2), and the translation adds a move to each use, too.
 */
class TeleportAnswers(private val write: (C2SPacket) -> Unit) {
    private class Waiting(val packet: C2SPacket, val due: Long)

    private val waiting = ArrayDeque<Waiting>()
    private val followers = ArrayDeque<() -> C2SPacket?>()

    /** The server must not see another place of the player before the answer that waits: it takes that for the answer. */
    @Volatile var holding = false
        private set

    /** Sends [packet] with the first [tick] after [wait] milliseconds; without a wait at once, but never before an earlier one. */
    @Synchronized
    fun confirm(packet: ConfirmTeleportC2SP, wait: Long) {
        if (wait <= 0L && !holding) return write(packet)
        waiting += Waiting(packet, MonotonicClock.millis + wait)
        holding = true
    }

    /** Sends [packet] after all that waits by now. */
    fun send(packet: C2SPacket) {
        if (!holding) return write(packet)
        synchronized(this) { if (holding) waiting += Waiting(packet, 0L) else write(packet) }
    }

    /** Sends the place or view [packet] gives by then, if any, once no confirmation waits, also none of a later teleport. */
    @Synchronized
    fun follow(packet: () -> C2SPacket?) {
        if (holding) followers += packet else packet()?.let(write)
    }

    @Synchronized
    fun tick() = release(MonotonicClock.millis)

    /** Sends all that waits: the phase it belongs to ends. */
    @Synchronized
    fun flush() = release(Long.MAX_VALUE)

    /** The player enters another world: what was meant for the old one is dropped, the rest sent. A confirmation goes out if the server [confirms] by a number; without one it is just a place in the old world. */
    @Synchronized
    fun leave(confirms: Boolean) {
        followers.clear()
        waiting.removeAll {
            when (it.packet) {
                is ConfirmTeleportC2SP -> !confirms
                is PlayerActionC2SP, is BlockInteractC2SP, is UseItemC2SP, is AttackC2SP, is EntityInteractPositionC2SP, is PlayerLoadedC2SP -> true
                else -> false
            }
        }
        flush()
    }

    private fun release(now: Long) {
        while (true) {
            val next = waiting.firstOrNull() // sending may add more
            if (next == null) (followers.removeFirstOrNull() ?: break)()?.let(write) else {
                if (next.due > now) return
                waiting.removeFirst()
                write(next.packet)
            }
        }
        holding = false
    }

    companion object {
        /** Milliseconds, a server tick. */
        const val WAIT = 50L

        /** Milliseconds, for servers before 1.9. Not enough for one that stalls longer right after the teleport: it loses the player until they join again. */
        const val LONG_WAIT = 100L
    }
}
