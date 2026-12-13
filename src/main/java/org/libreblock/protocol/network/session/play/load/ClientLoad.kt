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

import de.bixilon.kutil.concurrent.schedule.RepeatedTask
import de.bixilon.kutil.concurrent.schedule.TaskScheduler
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.network.session.play.tick.TickUtil
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import kotlin.math.floor

/** Keeps the session spawning until the client is loaded, then sends player_loaded (spec ui/title-loading, statement 24). */
class ClientLoad(private val session: PlaySession) {
    @Volatile
    var tracker: ClientLoadTracker? = null
        private set
    @Volatile
    var reason = WorldLoadReasons.OTHER
        private set

    /** If the server placed the player since the load started; LibreBlock only builds chunk meshes after loading. */
    @Volatile
    var positioned = false

    /** The close delay of the next load only: 500 ms when the world was just created (spec ui/lan-host statement 41 item 4). */
    @Volatile
    var nextCloseDelay = 0L

    private val task = RepeatedTask(TickUtil.INTERVAL) { tick() }

    @Synchronized
    fun start(reason: WorldLoadReasons) {
        this.reason = reason
        positioned = false
        if (tracker == null) TaskScheduler += task
        tracker = ClientLoadTracker(millis(), nextCloseDelay)
        nextCloseDelay = 0L
    }

    fun chunksLoadStart() = tracker?.chunksLoadStart()

    @Synchronized
    fun tick() {
        val tracker = tracker ?: return
        if (session.closed || session.state.disconnected) return stop()
        val now = millis()
        tracker.tick(now, escape())
        if (!tracker.ready(now)) return
        stop()
        session.connection.send(PlayerLoadedC2SP())
        if (session.state == PlaySessionStates.SPAWNING) session.state = PlaySessionStates.PLAYING
    }

    @Synchronized
    fun stop() {
        if (tracker == null) return
        tracker = null
        TaskScheduler -= task
    }

    private fun escape(): Boolean {
        val player = session.player
        val position = player.physics.position
        val y = floor(player.physics.eyeY).toInt()
        val dimension = session.world.dimension
        if (y < dimension.minY || y > dimension.maxY) return true
        if (player.gamemode == Gamemodes.SPECTATOR) return true
        if (player.health <= 0.0) return true
        return positioned && session.world.chunks[ChunkPosition(floor(position.x).toInt() shr 4, floor(position.z).toInt() shr 4)] != null
    }

    companion object {
        fun millis() = System.nanoTime() / 1_000_000L
    }
}
