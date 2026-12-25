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

import org.libreblock.protocol.packets.c2s.play.entity.move.ConfirmTeleportC2SP

/**
 * Paces the answers to a server older than 26.4: its translated answer holds a full move, which the server takes for a too quick one until its next tick, and teleports again.
 * Answered at once, that repeats a hundred times in one tick. So the first teleport of a client tick is answered at once, the others with the next tick.
 */
class TeleportAnswers(private val sender: (ConfirmTeleportC2SP) -> Unit) {
    private val waiting = ArrayDeque<ConfirmTeleportC2SP>()
    private var answered = false

    /** [ticking]: whether a [tick] will follow. */
    @Synchronized
    fun send(packet: ConfirmTeleportC2SP, ticking: Boolean) {
        waiting += packet
        if (ticking && answered) return
        flush()
        answered = true
    }

    @Synchronized
    fun tick() {
        answered = waiting.isNotEmpty()
        flush()
    }

    /** What waits belongs to the phase it was received in. */
    @Synchronized
    fun clear() {
        waiting.clear()
        answered = false
    }

    private fun flush() {
        while (true) sender(waiting.removeFirstOrNull() ?: return)
    }
}
