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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.protocol.network.session.play.PlaySession

/** Predicted block changes and their acknowledgement (combat/interaction, Prediction and acknowledgement; block/client-prediction 24 to 28). */
class BlockPredictions(private val session: PlaySession) {
    private val pending: MutableMap<BlockPosition, Entry> = HashMap()
    var sequence = 0
        private set
    var lastTeleport = -1
        private set
    private var predicting = false

    /** [unknown]: the server sent an unknown state id (block/client-prediction 26). */
    class Entry(var state: BlockState?, val position: Vec3d, var sequence: Int, var unknown: Boolean = false)

    /** Statement 46: increments the sequence and runs [action] (the local change, then the packet) with it. */
    fun predict(action: (Int) -> Unit) = synchronized(this) {
        val sequence = ++this.sequence
        predicting = true
        try {
            action(sequence)
        } finally {
            predicting = false
        }
    }

    /** Statement 47: a local block change, recorded while predicting. Returns whether the block changed. */
    fun set(position: BlockPosition, state: BlockState?): Boolean = synchronized(this) {
        val world = session.world
        val previous = world[position]
        if (previous == state || !world.isValidPosition(position) || world.chunks[position.chunkPosition] == null) return false
        world[position] = state
        if (predicting) {
            val entry = pending[position]
            if (entry == null) pending[position] = Entry(previous, session.player.physics.position, sequence) else entry.sequence = sequence
        }
        return true
    }

    operator fun get(position: BlockPosition) = synchronized(this) { pending[position] }

    /** Statement 48: stores a server state for a pending position instead of applying it. */
    fun intercept(position: BlockPosition, state: BlockState?, unknown: Boolean = false): Boolean = synchronized(this) {
        val entry = pending[position] ?: return false
        entry.state = state
        entry.unknown = unknown
        return true
    }

    /** Statement 49; a flushed unknown state fails the packet. */
    fun acknowledge(sequence: Int) = synchronized(this) {
        val iterator = pending.iterator()
        while (iterator.hasNext()) {
            val (position, entry) = iterator.next()
            if (entry.sequence > sequence) continue
            iterator.remove()
            if (entry.unknown) throw NullPointerException("Unknown block state at $position")
            if (session.world[position] == entry.state) continue
            session.world[position] = entry.state
            if (sequence > lastTeleport && collides(position, entry.state)) {
                session.player.physics.snap(Vec3d(entry.position.x.coerceIn(-LIMIT, LIMIT), entry.position.y, entry.position.z.coerceIn(-LIMIT, LIMIT)))
            }
        }
    }

    private fun collides(position: BlockPosition, state: BlockState?): Boolean {
        val player = session.player
        val aabb = player.physics.aabb ?: return false
        val block = state?.block as? CollidableBlock ?: return false
        val shape = block.getCollisionShape(session, EntityCollisionContext(player, player.physics, aabb), position, state) ?: return false
        return (shape + position).intersects(aabb)
    }

    /** Statement 50 (the break stop is done by the caller). */
    fun teleport() = synchronized(this) {
        lastTeleport = sequence
    }

    /** A new client level (block/client-prediction 24). */
    fun reset() = synchronized(this) {
        pending.clear()
        sequence = 0
        lastTeleport = -1
        predicting = false
    }

    private companion object {
        const val LIMIT = 30000000.0
    }
}
