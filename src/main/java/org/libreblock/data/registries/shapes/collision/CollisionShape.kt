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

package org.libreblock.data.registries.shapes.collision

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.i.Vec3i
import de.bixilon.kutil.array.ArrayUtil.cast
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.math.simple.DoubleMath.ceil
import de.bixilon.kutil.math.simple.DoubleMath.floor
import de.bixilon.kutil.memory.allocator.LongAllocator
import de.bixilon.kutil.memory.allocator.TemporaryAllocator
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.properties.FluidWalker
import org.libreblock.data.registries.blocks.shapes.collision.CollisionPredicate
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBIterator
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.ShapeRaycastHit
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.World
import org.libreblock.data.world.border.WorldBorderShape
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.physics.parts.EntityPushPhysics

class CollisionShape(
    val world: World,
    context: CollisionContext,
    aabb: AABB,
    movement: Vec3d,
    chunk: Chunk?,
    predicate: CollisionPredicate? = null,
    borderQueryBox: AABB? = null,
) : Shape {
    @PublishedApi internal var count: Int
    @PublishedApi internal val positions: LongArray
    @PublishedApi internal val shapes: Array<Shape>
    private val borderShape: WorldBorderShape?
    @PublishedApi internal val entityBoxes: List<AABB>

    private val offset = MVec3d()


    private fun iterator(aabb: AABB, movement: Vec3d): AABBIterator {
        var minX = aabb.min.x - 0.1
        var minY = aabb.min.y - 1.0 // only fences can have a higher box rn
        var minZ = aabb.min.z - 0.1

        var maxX = aabb.max.x + 0.1
        var maxY = aabb.max.y + 0.1
        var maxZ = aabb.max.z + 0.1


        if (movement.x < 0) minX += movement.x else maxX += movement.x
        if (movement.y < 0) minY += movement.y else maxY += movement.y
        if (movement.z < 0) minZ += movement.z else maxZ += movement.z

        val min = BlockPosition(minX.floor.clampX(), minY.floor.clampY(), minZ.floor.clampZ())
        val max = BlockPosition(maxX.ceil.clampX(), maxY.ceil.clampY(), maxZ.ceil.clampZ())

        return AABBIterator(min, max)
    }

    init {
        val aabbs = iterator(aabb, movement)
        val positions = POSITIONS.allocate(aabbs.size)
        val shapes: Array<Shape?> = SHAPES.allocate(aabbs.size)

        var index = 0

        borderShape = if (context is EntityCollisionContext && borderQueryBox != null) {
            val pos = context.physics.position
            try {
                if (world.border.isClose(pos.x, pos.z, borderQueryBox)) world.border.shape else null
            } catch (error: IllegalArgumentException) {
                world.failBorder(error)
                null
            }
        } else {
            null
        }

        val entityContext = context as? EntityCollisionContext
        val area = aabb.extend(movement)
        val queryBox = area.grow(1.0E-7)
        val entityBoxes = ArrayList<AABB>(0)
        if (entityContext != null && EntityPushPhysics.hasArea(area)) {
            for (other in world.entities) {
                val otherBox = other.physics.aabb ?: continue
                if (queryBox.intersects(otherBox) && EntityPushPhysics.isCandidate(entityContext.entity, other)) entityBoxes += otherBox
            }
        }
        this.entityBoxes = entityBoxes

        val fluidWalker = entityContext?.entity as? FluidWalker

        for ((position, state, chunk) in WorldIterator(aabbs, world, chunk)) {
            val block = state.block
            if (fluidWalker != null && block is FluidBlock && fluidWalker.canWalkOnFluid(block.fluid, state)) {
                if (state[FluidBlock.LEVEL] == 0 && !entityContext.descending) {
                    if (entityContext.aabb.min.y > position.y + 0.5 - 9.999999747378752E-6) {
                        val above = world[position + Directions.UP]
                        if (above == null || !block.fluid.matches(above)) {
                            val liquidShape = LAVA_WALK_SHAPE
                            if (!(position in aabb && liquidShape.intersects(aabb, -position))) {
                                positions[index] = position.raw
                                shapes[index] = liquidShape
                                index++
                            }
                            continue
                        }
                    }
                }
            }
            if (BlockStateFlags.COLLISIONS !in state.flags || block !is CollidableBlock) continue
            if (predicate != null && !predicate.invoke(state)) continue

            val entity = chunk.getBlockEntity(position.inChunkPosition)

            val shape = when {
                BlockStateFlags.FULL_COLLISION in state.flags -> Shape.FULL
                BlockStateFlags.OFFSET in state.flags -> block.getCollisionShape(world.session, context, position, state)
                else -> block.collisionShape ?: block.getCollisionShape(state) ?: block.getCollisionShape(world.session, context, position, state) ?: entity?.let { block.getCollisionShape(world.session, context, position, state, it) }
            } ?: continue

            if (position in aabb && shape.intersects(aabb, -position)) {
                continue
            }
            positions[index] = position.raw
            shapes[index] = shape
            index++
        }
        this.shapes = shapes.cast()
        this.count = index
        this.positions = positions
    }

    override fun intersects(other: AABB): Boolean {
        if (borderShape?.intersects(other) == true) return true
        for (box in entityBoxes) {
            if (box.intersects(other)) return true
        }
        for (index in 0 until count) {
            val position = BlockPosition(this.positions[index])
            val shape = this.shapes[index]

            if (shape.intersects(other, -position)) return true
        }
        return false
    }

    override fun intersects(other: AABB, offset: BlockPosition) = Broken()

    override fun plus(offset: Vec3d) = Broken()
    override fun plus(offset: Vec3i) = Broken()

    override fun plus(offset: BlockPosition) = Broken()
    override fun plus(offset: InChunkPosition) = Broken()
    override fun plus(offset: InSectionPosition) = Broken()

    override fun calculateMaxDistance(other: AABB, offset: Vec3d, maxDistance: Double, axis: Axes): Double {
        var distance = maxDistance
        borderShape?.let { distance = it.calculateMaxDistance(other, offset, distance, axis) }

        for (box in entityBoxes) {
            distance = box.calculateMaxDistance(other, offset, distance, axis)
        }

        for (index in 0 until count) {
            this.offset.invoke(offset)
            this.offset += -BlockPosition(this.positions[index])

            val shape = this.shapes[index]

            distance = shape.calculateMaxDistance(other, this.offset.unsafe, distance, axis)
            // TODO: short circuit if distance is already 0.0?
        }

        return distance
    }

    inline fun forEachAABB(consumer: (AABB) -> Unit) {
        for (box in entityBoxes) {
            consumer(box)
        }
        for (index in 0 until count) {
            val position = BlockPosition(this.positions[index])
            val shape = this.shapes[index]
            for (aabb in if (shape is AABBList) shape.aabbs else arrayOf(shape as? AABB ?: continue)) {
                consumer(aabb + position)
            }
        }
    }

    fun forEachY(region: AABB, consumer: (Double) -> Unit) = forEachAABB {
        if (it.intersects(region)) {
            consumer(it.min.y)
            consumer(it.max.y)
        }
    }

    override fun raycast(position: Vec3d, direction: Vec3d) = Broken("This is for collisions only.")

    fun free() {
        POSITIONS.free(this.positions)
        SHAPES.free(this.shapes.unsafeCast())
    }


    companion object {
        private val LAVA_WALK_SHAPE = AABB(0.0, 0.0, 0.0, 1.0, 0.5, 1.0)
        private val POSITIONS = LongAllocator()
        private val SHAPES = object : TemporaryAllocator<Array<Shape?>>() {
            override fun getSize(value: Array<Shape?>) = value.size
            override fun create(size: Int): Array<Shape?> = arrayOfNulls(size)
        }
    }
}
