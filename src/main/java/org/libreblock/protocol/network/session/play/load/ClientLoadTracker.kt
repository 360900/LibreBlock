/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.session.play.load

/** Client load readiness after login or respawn, in monotonic milliseconds (spec ui/title-loading, statement 24). */
class ClientLoadTracker(start: Long, val closeDelay: Long = 0L) {
    val deadline = start + TIMEOUT
    var state = States.WAITING_FOR_SERVER
        private set
    var readyTime = -1L
        private set

    /** Clientbound game event 13, level chunks load start. */
    fun chunksLoadStart() {
        if (state == States.WAITING_FOR_SERVER) state = States.WAITING_FOR_PLAYER_CHUNK
    }

    /** Client tick; [escape] is true if the camera left the build height, the player spectates or died, or the camera chunk is loaded. */
    fun tick(now: Long, escape: Boolean) {
        if (state != States.WAITING_FOR_PLAYER_CHUNK || (now <= deadline && !escape)) return
        state = States.READY
        readyTime = now
    }

    fun ready(now: Long) = state == States.READY && now >= readyTime + closeDelay

    enum class States {
        WAITING_FOR_SERVER,
        WAITING_FOR_PLAYER_CHUNK,
        READY,
    }

    companion object {
        const val TIMEOUT = 30000L
    }
}
