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

package org.libreblock.data.world.prediction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition

/** Per-world table of client-predicted block changes settled by block_changed_ack (world/client-chunks 4.5 and 4.6; block/client-prediction 24 to 28). */
class BlockPredictionTable(private val world: World) {
    data class Entry(
        var sequence: Int,
        var state: BlockState?,
        val position: Vec3d,
        var unknown: Boolean = false,
        var updated: Boolean = false,
    )

    var sequence: Int = 0
        private set
    var lastTeleport: Int = -1
        private set
    private val entries = HashMap<BlockPosition, Entry>()
    private var activeDepth = 0
    @Volatile private var owner: Thread? = null

    val isPredicting: Boolean get() = owner === Thread.currentThread()
    val size: Int get() = synchronized(this) { entries.size }

    operator fun get(position: BlockPosition): Entry? = synchronized(this) { entries[position] }

    fun set(position: BlockPosition, state: BlockState?) = world.setBlock(position, state)

    fun <T> predict(action: (sequence: Int) -> T): T = synchronized(world.chunks) { synchronized(this) { scoped(++sequence, action) } }

    private inline fun <T> scoped(sequence: Int, action: (sequence: Int) -> T): T {
        activeDepth++
        owner = Thread.currentThread()
        try {
            return action(sequence)
        } finally {
            if (--activeDepth == 0) owner = null
        }
    }

    fun recordWrite(position: BlockPosition, previous: BlockState?, playerPosition: Vec3d) {
        synchronized(this) {
            if (!isPredicting) return
            val existing = entries[position]
            if (existing != null) {
                existing.sequence = sequence
            } else {
                entries[position] = Entry(sequence, previous, playerPosition)
            }
        }
    }

    /** Updates the remembered state if a prediction exists for [position], returning true so the world is left untouched; [unknown]: the server sent an unknown state id. */
    fun intercept(position: BlockPosition, state: BlockState?, unknown: Boolean = false): Boolean = synchronized(this) {
        val existing = entries[position] ?: return false
        existing.state = state
        existing.unknown = unknown
        existing.updated = true
        return true
    }

    fun teleport() = synchronized(this) {
        lastTeleport = sequence
    }

    /** For a server that never acknowledges: the predictions stay until it sends the block, except where it already did. */
    fun accept(sequence: Int) {
        synchronized(this) { entries.values.removeIf { it.sequence <= sequence && !it.updated } }
        acknowledge(sequence)
    }

    /** Under the lock a prediction holds: one between taking an entry out and writing its state would remember the state about to be replaced. */
    fun acknowledge(ackSequence: Int) = synchronized(world.chunks) { settle(ackSequence) }

    private fun settle(ackSequence: Int) {
        val settled: ArrayList<Pair<BlockPosition, Entry>>
        val allowSnap: Boolean
        synchronized(this) {
            if (entries.isEmpty()) return
            allowSnap = lastTeleport < ackSequence
            settled = ArrayList()
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.value.sequence <= ackSequence) {
                    settled += entry.key to entry.value
                    iterator.remove()
                }
            }
        }

        for ((position, entry) in settled) {
            if (entry.unknown) throw NullPointerException("Unknown block state at $position")
            val current = world[position]
            if (current == entry.state) continue
            world.setBlock(position, entry.state, playerCaused = false, updateNeighbors = false)
            if (!allowSnap) continue

            val session = world.session ?: continue
            if (session.world !== world) continue
            val player = session.player ?: continue
            val aabb = player.physics.aabb ?: continue
            val state = entry.state ?: continue

            val shape = collisionShape(position, state, EntityCollisionContext(player, aabb = aabb)) ?: continue
            if (!(shape + position).intersects(aabb)) continue

            val clamped = Vec3d(
                entry.position.x.coerceIn(-POSITION_CLAMP, POSITION_CLAMP),
                entry.position.y,
                entry.position.z.coerceIn(-POSITION_CLAMP, POSITION_CLAMP),
            )
            player.physics.snap(clamped)
            player.renderInfo?.sync()
        }
    }

    private fun collisionShape(position: BlockPosition, state: BlockState, context: EntityCollisionContext): Shape? {
        if (context.isMinecartBlocked(position)) return null
        if (BlockStateFlags.FULL_COLLISION in state.flags) return Shape.FULL
        if (BlockStateFlags.COLLISIONS !in state.flags) return null
        val block = state.block
        if (block !is CollidableBlock) return null
        return block.getCollisionShape(world.session, context, position, state, world.getBlockEntityOrNull(position))
    }

    fun reset() = synchronized(this) {
        entries.clear()
        sequence = 0
        lastTeleport = -1
        activeDepth = 0
        owner = null
    }

    companion object {
        const val POSITION_CLAMP = 30_000_000.0
    }
}
