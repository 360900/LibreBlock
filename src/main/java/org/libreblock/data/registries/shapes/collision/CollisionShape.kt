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
import de.bixilon.kutil.math.simple.DoubleMath.floor
import de.bixilon.kutil.memory.allocator.LongAllocator
import de.bixilon.kutil.memory.allocator.TemporaryAllocator
import org.libreblock.data.Axes
import org.libreblock.data.entities.entities.properties.FluidWalker
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.shapes.FixedCollision
import org.libreblock.data.registries.blocks.shapes.collision.CollisionPredicate
import org.libreblock.data.registries.blocks.shapes.collision.context.CollisionContext
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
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

/** The collision boxes in the area [aabb] sweeps by [movement]; with a [path] only those that box can touch. */
class CollisionShape(
    val world: World,
    context: CollisionContext,
    aabb: AABB,
    movement: Vec3d,
    chunk: Chunk?,
    predicate: CollisionPredicate? = null,
    borderQueryBox: AABB? = null,
    path: AABB? = null,
) : Shape {
    @PublishedApi internal var count: Int
    @PublishedApi internal val positions: LongArray
    @PublishedApi internal val shapes: Array<Shape>
    private val borderShape: WorldBorderShape?
    @PublishedApi internal val entityBoxes: List<AABB>

    private val offset = MVec3d()


    /** Cells of the collision query over the box swept by [movement], one cell beyond it on every side. A server can send an endless movement: of a longer one only the part at its start collides. */
    private fun iterator(aabb: AABB, movement: Vec3d): AABBIterator {
        val cells = cells(aabb, movement)
        if (cells.count <= MAX_CELLS) return cells
        var near = Vec3d(movement.x.bounded(), movement.y.bounded(), movement.z.bounded())
        for (i in 0 until MAX_HALVINGS) {
            near *= 0.5
            val cells = cells(aabb, near)
            if (cells.count <= MAX_CELLS) return cells
        }
        return cells(aabb, Vec3d.EMPTY)
    }

    private fun Double.bounded() = if (isNaN()) 0.0 else coerceIn(-MAX_MOVEMENT, MAX_MOVEMENT)

    private val AABBIterator.count get() = (max.x - min.x + 1L) * (max.y - min.y + 1L) * (max.z - min.z + 1L)

    private fun cells(aabb: AABB, movement: Vec3d): AABBIterator {
        val area = aabb.extend(movement)
        val min = BlockPosition(((area.min.x - 1.0E-7).floor - 1).clampX(), ((area.min.y - 1.0E-7).floor - 1).clampY(), ((area.min.z - 1.0E-7).floor - 1).clampZ())
        val max = BlockPosition(((area.max.x + 1.0E-7).floor + 1).clampX(), ((area.max.y + 1.0E-7).floor + 1).clampY(), ((area.max.z + 1.0E-7).floor + 1).clampZ())

        return AABBIterator(min, max)
    }

    private fun AABBIterator.faces(position: BlockPosition) =
        (if (position.x == min.x || position.x == max.x) 1 else 0) + (if (position.y == min.y || position.y == max.y) 1 else 0) + (if (position.z == min.z || position.z == max.z) 1 else 0)

    init {
        val aabbs = iterator(aabb, movement)
        val looked = if (path == null) aabbs else cells(path, Vec3d.EMPTY)
        val positions = POSITIONS.allocate(looked.size)
        val shapes: Array<Shape?> = SHAPES.allocate(looked.size)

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
            for (other in EntityPushPhysics.candidates(entityContext.entity, world.entities, queryBox)) {
                val otherBox = other.physics.aabb ?: continue
                if (queryBox.intersects(otherBox) && EntityPushPhysics.isCandidate(entityContext.entity, other)) entityBoxes += otherBox
            }
        }
        this.entityBoxes = entityBoxes

        val fluidWalker = entityContext?.entity is FluidWalker

        for ((position, state, chunk) in WorldIterator(looked, world, chunk)) {
            val block = state.block
            val faces = aabbs.faces(position)
            if (faces == 3 || faces == 2 && !state.isMovingPiston()) continue
            if (entityContext != null && entityContext.isMinecartBlocked(position)) continue
            if (faces == 0 && fluidWalker && block is FluidBlock) {
                val liquidShape = block.getCollisionShape(world, context, position, state)
                if (liquidShape != null) {
                    if (!(position in aabb && liquidShape.intersects(aabb, -position))) {
                        positions[index] = position.raw
                        shapes[index] = liquidShape
                        index++
                    }
                    continue
                }
            }
            if (BlockStateFlags.COLLISIONS !in state.flags || block !is CollidableBlock) continue
            if (predicate != null && !predicate.invoke(state)) continue

            val entity = chunk.getBlockEntity(position.inChunkPosition)

            val shape = if (BlockStateFlags.FULL_COLLISION in state.flags) Shape.FULL else block.getCollisionShape(world.session, context, position, state, entity) ?: continue
            if (faces == 1 && !shape.outside()) continue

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
        const val FREE_CELLS = 100

        /** Asks for the name last, it is slow to compare. */
        private fun BlockState.isMovingPiston() = fixedCollision === FixedCollision.NONE && block.identifier == MinecraftBlocks.MOVING_PISTON

        private fun Shape.outside(): Boolean = when (this) {
            is AABB -> min.x < 0.0 || min.y < 0.0 || min.z < 0.0 || max.x > 1.0 || max.y > 1.0 || max.z > 1.0
            is AABBList -> any { it.outside() }
            else -> true
        }

        /**
         * Whether no block can stop a box without an entity that moves by ([x], [y], [z]). Allocates nothing and may answer false where the shape turns out empty.
         * The cells are those of the shape: of the outermost ones only blocks reaching out of their own cell count.
         * With [near] it collects the shapes in the way instead of ending at the first.
         */
        fun isFree(world: World, box: AABB, x: Double, y: Double, z: Double, near: NearShapes? = null): Boolean {
            near?.clear()
            val minX = ((box.min.x + minOf(x, 0.0) - 1.0E-7).floor - 1).clampX()
            val minY = ((box.min.y + minOf(y, 0.0) - 1.0E-7).floor - 1).clampY()
            val minZ = ((box.min.z + minOf(z, 0.0) - 1.0E-7).floor - 1).clampZ()
            val maxX = ((box.max.x + maxOf(x, 0.0) + 1.0E-7).floor + 1).clampX()
            val maxY = ((box.max.y + maxOf(y, 0.0) + 1.0E-7).floor + 1).clampY()
            val maxZ = ((box.max.z + maxOf(z, 0.0) + 1.0E-7).floor + 1).clampZ()
            if ((maxX - minX + 1L) * (maxY - minY + 1L) * (maxZ - minZ + 1L) !in 1L..FREE_CELLS) return false

            val bottom = maxOf(minY, world.dimension.minY)
            val top = minOf(maxY, world.dimension.maxY)
            var chunk: Chunk? = null
            for (blockZ in minZ..maxZ) for (blockX in minX..maxX) {
                val sides = (if (blockX == minX || blockX == maxX) 1 else 0) + (if (blockZ == minZ || blockZ == maxZ) 1 else 0)
                val chunkPosition = BlockPosition(blockX, bottom, blockZ).chunkPosition
                if (chunk == null || chunk.position != chunkPosition) chunk = world.chunks[chunkPosition]
                if (chunk == null) continue
                for (blockY in bottom..top) {
                    val faces = sides + if (blockY == minY || blockY == maxY) 1 else 0
                    if (faces == 3) continue
                    val state = chunk[BlockPosition(blockX, blockY, blockZ).inChunkPosition] ?: continue
                    if (BlockStateFlags.COLLISIONS !in state.flags) continue
                    if (faces == 2 && !state.isMovingPiston()) continue
                    val shape = if (BlockStateFlags.FULL_COLLISION in state.flags) {
                        if (faces == 1) continue
                        Shape.FULL
                    } else {
                        val fixed = state.fixedCollision
                        if (fixed === FixedCollision.NONE) return false
                        fixed.shape ?: continue
                    }
                    if (!shape.touches(box, x, y, z, blockX, blockY, blockZ)) continue
                    if (faces == 1 && !shape.outside()) continue
                    if (near == null) return false
                    near.add(box, BlockPosition(blockX, blockY, blockZ), shape)
                }
            }
            near?.complete = true
            return near == null || near.count == 0
        }

        /** Whether the shape at the block ([blockX], [blockY], [blockZ]) reaches into the area [box] sweeps by ([x], [y], [z]). */
        private fun Shape.touches(box: AABB, x: Double, y: Double, z: Double, blockX: Int, blockY: Int, blockZ: Int): Boolean = when (this) {
            is AABB -> min.x + blockX <= box.max.x + maxOf(x, 0.0) + TOUCH && max.x + blockX >= box.min.x + minOf(x, 0.0) - TOUCH &&
                min.y + blockY <= box.max.y + maxOf(y, 0.0) + TOUCH && max.y + blockY >= box.min.y + minOf(y, 0.0) - TOUCH &&
                min.z + blockZ <= box.max.z + maxOf(z, 0.0) + TOUCH && max.z + blockZ >= box.min.z + minOf(z, 0.0) - TOUCH
            is AABBList -> aabbs.any { it.touches(box, x, y, z, blockX, blockY, blockZ) }
            else -> true
        }

        private const val TOUCH = 1.0E-7
        private const val MAX_CELLS = 1L shl 20
        private const val MAX_MOVEMENT = 6.0E7
        private const val MAX_HALVINGS = 32
        private val POSITIONS = LongAllocator()
        private val SHAPES = object : TemporaryAllocator<Array<Shape?>>() {
            override fun getSize(value: Array<Shape?>) = value.size
            override fun create(size: Int): Array<Shape?> = arrayOfNulls(size)
        }
    }
}
