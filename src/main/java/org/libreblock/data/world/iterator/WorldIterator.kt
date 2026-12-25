/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.iterator

import de.bixilon.kutil.exception.Broken
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.blocks.shapes.collision.CollisionPredicate
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBIterator
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition

class WorldIterator(
    private val iterator: AABBIterator,
    private val world: World,
    private var chunk: Chunk? = null,
) : Iterator<BlockPair> {
    private var pair: BlockPair? = null
    private var next: BlockPair? = null
    private var missing: ChunkPosition? = null
    private var revision = -1

    constructor(aabb: AABB, world: World, chunk: Chunk? = null) : this(aabb.positions(), world, chunk)

    private fun update(): Boolean {
        if (world.chunks.chunks.unsafe.isEmpty()) return false
        if (!iterator.hasNext()) return false

        var chunk = this.chunk
        val minY = world.dimension.minY
        val maxY = world.dimension.maxY

        while (iterator.hasNext()) {
            val position = iterator.advance()
            if (position.y !in minY..maxY) continue
            val chunkPosition = position.chunkPosition

            if (chunk == null) {
                val revision = world.chunks.revision
                if (this.revision == revision && missing == chunkPosition) continue // still not there
                chunk = world.chunks[chunkPosition]
                if (chunk == null) {
                    this.missing = chunkPosition
                    this.revision = revision
                    continue
                }
            } else if (chunk.position != chunkPosition) {
                chunk = chunk.neighbours.traceChunk(chunkPosition - chunk.position) ?: continue
            }
            if (this.chunk !== chunk) {
                this.chunk = chunk
            }
            // TODO: some fast skip? (if section is empty, can not be in section or chunk is null)

            val state = chunk[position.inChunkPosition] ?: continue

            val pair = pair ?: BlockPair(position, state, chunk)
            this.pair = pair

            pair.position = position
            pair.state = state
            pair.chunk = chunk
            this.next = pair

            return true
        }

        return false
    }

    override fun hasNext(): Boolean {
        if (next != null) {
            return true
        }
        return update()
    }

    override fun next(): BlockPair {
        var next = this.next
        if (next != null) {
            this.next = null
            return next
        }

        if (!update()) throw IllegalStateException("There is no future!")
        next = this.next ?: Broken("next is null")

        this.next = null
        return next
    }


    fun hasCollisions(entity: Entity, fluids: Boolean = true, predicate: CollisionPredicate? = null) = EntityCollisionContext.of(entity)?.let { hasCollisions(it.aabb, it, fluids, predicate) }
    fun hasCollisions(entity: Entity, aabb: AABB, fluids: Boolean = true, predicate: CollisionPredicate? = null) = hasCollisions(aabb, EntityCollisionContext(entity, aabb = aabb), fluids, predicate)

    fun hasCollisions(aabb: AABB, context: CollisionContext?, fluids: Boolean = true, predicate: CollisionPredicate? = null): Boolean {
        for ((position, state) in this) {
            if (context is EntityCollisionContext && context.isMinecartBlocked(position)) continue
            if (fluids && BlockStateFlags.FLUID in state.flags && position in aabb) {
                //   val height = state.block.fluid.getHeight(state)
                //   if (position.y + height > aabb.min.y) {
                return true
                //    }
            }
            if (predicate != null && !predicate.invoke(state)) continue
            val shape = getCollisionShape(position, state, context) ?: continue

            if ((shape + position).intersects(aabb)) {
                return true
            }
        }
        return false
    }

    fun getCollisionShape(position: BlockPosition, state: BlockState, context: CollisionContext?): Shape? {
        if (context is EntityCollisionContext && context.isMinecartBlocked(position)) return null
        (state.block as? FluidBlock)?.let { return it.getCollisionShape(world, context, position, state) }
        if (BlockStateFlags.COLLISIONS !in state.flags || state.block !is CollidableBlock) return null
        if (BlockStateFlags.FULL_COLLISION in state.flags) return Shape.FULL
        val block = state.block
        val entity = chunk?.getBlockEntity(position.inChunkPosition) ?: world.getBlockEntityOrNull(position)
        return block.getCollisionShape(world.session, context, position, state, entity)
    }

    inline fun forEachCollision(context: CollisionContext?, consumer: (BlockPosition, Shape) -> Unit) {
        for ((position, state) in this) {
            consumer(position, getCollisionShape(position, state, context) ?: continue)
        }
    }
}
