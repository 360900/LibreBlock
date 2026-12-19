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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.schedule.RepeatedTask
import de.bixilon.kutil.concurrent.schedule.TaskScheduler
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.entities.visibility.VisibilityManager
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.network.session.play.tick.TickUtil
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import java.lang.ref.WeakReference
import kotlin.math.floor

/** Keeps the session spawning until the client is loaded, then sends player_loaded. */
class ClientLoad(private val session: PlaySession) {
    @Volatile
    var tracker: ClientLoadTracker? = null
        private set
    @Volatile
    var reason = WorldLoadReasons.OTHER
        private set

    /** The close delay of the next load only: 500 ms when the world was just created. */
    @Volatile
    var nextCloseDelay = 0L

    private val task = task(this)

    @Synchronized
    fun start(reason: WorldLoadReasons) {
        this.reason = reason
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

    private fun cameraPosition(context: RenderContext?): Vec3d {
        context?.cameraOrNull?.let { return it.view.view.eyePosition }
        val entity: Entity? = session.camera.entity
        return entity?.renderInfo?.eyePosition ?: session.player.physics.let { Vec3d(it.position.x, it.eyeY, it.position.z) }
    }

    private fun escape(): Boolean {
        val player = session.player
        val context = Rendering.current?.takeIf { it.session === session }
        val camera = cameraPosition(context)
        val y = floor(camera.y).toInt()
        val dimension = session.world.dimension
        if (y < dimension.minY || y > dimension.maxY) return true
        if (player.gamemode == Gamemodes.SPECTATOR) return true
        if (player.health <= 0.0) return true
        val x = floor(camera.x).toInt()
        val z = floor(camera.z).toInt()
        if (context != null) {
            val renderer = context.renderer[ChunkRenderer] ?: return false
            val block = BlockPosition(x, y, z)
            return VisibilityManager.sectionGate(false, renderer.sections.hasMesh(block.sectionPosition), renderer.getSectionVisibility(block))
        }
        return session.world.chunks[ChunkPosition(x shr 4, z shr 4)] != null
    }

    companion object {
        fun millis() = System.nanoTime() / 1_000_000L

        /** The scheduler outlives sessions: its task holds the load weakly and leaves once a session that never closed is gone. */
        private fun task(load: ClientLoad): RepeatedTask {
            val reference = WeakReference(load)
            lateinit var task: RepeatedTask
            task = RepeatedTask(TickUtil.INTERVAL) {
                val load = reference.get()
                if (load == null) TaskScheduler -= task else load.tick()
            }
            return task
        }
    }
}
