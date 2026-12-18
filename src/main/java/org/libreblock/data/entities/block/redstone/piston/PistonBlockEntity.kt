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

package org.libreblock.data.entities.block.redstone.piston

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockActionEntity
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.properties.PistonTypes
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.MovingPiston
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.abs

open class PistonBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), BlockActionEntity {
    var movedState: BlockState? = null
    var facing: Directions = Directions.DOWN
    var progress = 0.0f
    var previousProgress = 0.0f
        private set
    var extending = false
    var source = false
    private var linger = 0

    val movement: Directions get() = if (extending) facing else facing.inverted
    val offset: Vec3d
        get() = if (extending) {
            Vec3d(facing.x * (progress - 1.0), facing.y * (progress - 1.0), facing.z * (progress - 1.0))
        } else {
            Vec3d(facing.x * (1.0 - progress), facing.y * (1.0 - progress), facing.z * (1.0 - progress))
        }

    private var liveState: BlockState? = null
    private var liveMoved: BlockState? = null
    private var liveFacing: Directions? = null
    private var liveExtending = false
    private var liveSource = false
    private var liveProgress = Float.NaN
    private var cachedLiveFlags: StateFlags? = null

    /** State flags including this moving piston's block entity data, cached until any input changes. */
    fun liveFlags(blockState: BlockState = state): StateFlags? {
        val moved = movedState
        if (liveState == blockState && liveMoved == moved && liveFacing == facing && liveExtending == extending && liveSource == source && liveProgress == progress) return cachedLiveFlags
        val moving = moved?.let { MovingPiston(it.block.identifier, it.shapeProperties(), facing.name.lowercase(), extending, source, progress.toDouble()) }
        val flags = BlockFlags.state(blockState.block.identifier, blockState.shapeProperties(), moving = moving)
        liveState = blockState
        liveMoved = moved
        liveFacing = facing
        liveExtending = extending
        liveSource = source
        liveProgress = progress
        cachedLiveFlags = flags
        return flags
    }

    override fun setBlockActionData(type: Int, data: Int) = Unit

    fun setMovement(moved: BlockState?, facing: Directions, extending: Boolean, source: Boolean, progress: Float) {
        this.movedState = moved?.takeIf { BlockPlacement.featureEnabled(it.block, session.features) }
        this.facing = facing
        this.extending = extending
        this.source = source
        this.progress = progress
        this.previousProgress = progress
        this.linger = 0
    }

    override fun tick() {
        previousProgress = progress
        if (previousProgress >= 1.0f) {
            if (++linger <= 5) return
            finish()
            return
        }
        val next = progress + 0.5f
        val delta = next - progress
        push(delta)
        drag(delta)
        progress = minOf(next, 1.0f)
    }

    /** Finishing of block/entities, Piston: an early finish requested by a block event. */
    fun finishNow() {
        progress = 1.0f
        previousProgress = 1.0f
        finish(early = true)
    }

    private fun finish(early: Boolean = false): Boolean = synchronized(session.world.chunks) {
        if (!isPlaced()) return false
        val world = session.world
        val moved = if (early && source) null else movedState
        val settled = moved?.let { ShapeUpdates.settle(world, position, it) }
        // Settlement reads neighbours, which may run nested writes over this block.
        if (!isPlaced()) return false
        val placed = when {
            early -> settled
            settled == null -> moved
            BlockStateFlags.WATERLOGGED in settled.flags -> settled.withProperties(BlockProperties.WATERLOGGED to false)
            else -> settled
        }
        world.setBlock(position, placed, playerCaused = false, updateNeighbors = early || settled != null)
        if (early || settled != null) {
            if (REDSTONE_EXPERIMENTS in session.features) world.random.nextInt(48)
            if (placed != null) world.reactToNeighbourChange(position, placed)
        }
        true
    }

    /** A packet or a later event may have replaced this moving block; replacing it clears the slot. */
    private fun isPlaced() = session.world.let { it[position]?.block?.identifier?.path == "moving_piston" && it.getBlockEntityOrNull(position) === this }

    /** Push of block/entities, Piston: every box of the pushing shape at the old offset sweeps its movement area. */
    private fun push(delta: Float) {
        val moved = movedState ?: return
        val direction = movement
        val shift = offset
        val boxes = collisionBoxes(pushingState(moved)).map { it + shift + position }
        if (boxes.isEmpty()) return
        val bounds = AABB(
            Vec3d(boxes.minOf { it.min.x }, boxes.minOf { it.min.y }, boxes.minOf { it.min.z }),
            Vec3d(boxes.maxOf { it.max.x }, boxes.maxOf { it.max.y }, boxes.maxOf { it.max.z }),
        )
        val reach = area(bounds, direction, delta.toDouble())
        val search = AABB(
            Vec3d(minOf(bounds.min.x, reach.min.x), minOf(bounds.min.y, reach.min.y), minOf(bounds.min.z, reach.min.z)),
            Vec3d(maxOf(bounds.max.x, reach.max.x), maxOf(bounds.max.y, reach.max.y), maxOf(bounds.max.z, reach.max.z)),
        )
        val slime = moved.block.identifier.path == "slime_block"
        for (entity in entities(search)) {
            if (entity is PlayerEntity && entity.gamemode == Gamemodes.SPECTATOR || ignoresPistons(entity)) continue
            if (slime && entity.isSimulated) entity.physics.velocity.let {
                when (direction.axis) {
                    Axes.X -> it.x = direction.x.toDouble()
                    Axes.Y -> it.y = direction.y.toDouble()
                    Axes.Z -> it.z = direction.z.toDouble()
                }
            }
            val aabb = entity.physics.aabb ?: continue
            var d = 0.0
            for (box in boxes) {
                val area = area(box, direction, delta.toDouble())
                if (!area.intersects(aabb)) continue
                d = maxOf(d, far(area, direction) - near(aabb, direction))
                if (d >= delta) break
            }
            if (d <= 0.0) continue
            entity.physics.pistonMove(step(direction, minOf(d, delta.toDouble()) + 0.01), direction)
            if (!source || extending) continue
            val after = entity.physics.aabb ?: continue
            val cell = AABB(Vec3d(position.x.toDouble(), position.y.toDouble(), position.z.toDouble()), Vec3d(position.x + 1.0, position.y + 1.0, position.z + 1.0))
            if (!cell.intersects(after)) continue
            val k = far(cell, facing) - near(after, facing)
            val clipped = far(cell, facing) - near(AABB(Vec3d(maxOf(after.min.x, cell.min.x), maxOf(after.min.y, cell.min.y), maxOf(after.min.z, cell.min.z)), Vec3d(minOf(after.max.x, cell.max.x), minOf(after.max.y, cell.max.y), minOf(after.max.z, cell.max.z))), facing)
            if (abs(k - clipped) < 0.01) entity.physics.pistonMove(step(facing, minOf(k + 0.01, delta.toDouble()) + 0.01), direction)
        }
    }

    /** Honey drag of block/entities, Piston: entities resting on a horizontally moving honey block move with it. */
    private fun drag(delta: Float) {
        val moved = movedState ?: return
        if (moved.block.identifier.path != "honey_block") return
        val direction = movement
        if (direction.axis == Axes.Y) return
        val top = collisionBoxes(moved).maxOfOrNull { it.max.y } ?: 0.0
        val shift = offset
        val box = AABB(Vec3d(position.x + shift.x, position.y + shift.y + top, position.z + shift.z), Vec3d(position.x + shift.x + 1.0, position.y + shift.y + HONEY_TOP, position.z + shift.z + 1.0))
        for (entity in entities(box)) {
            if (ignoresPistons(entity) || !entity.physics.onGround) continue
            val at = entity.physics.position
            if (entity.physics.supportingBlock != position && (at.x < box.min.x || at.x > box.max.x || at.z < box.min.z || at.z > box.max.z)) continue
            entity.physics.pistonMove(step(direction, delta.toDouble()), direction)
        }
    }

    private fun pushingState(moved: BlockState): BlockState {
        if (!source || extending) return moved
        val path = moved.block.identifier.path
        if (path != "piston" && path != "sticky_piston") return moved
        val head = session.registries.block[minecraft("piston_head")]?.states?.default ?: return moved
        val type = if (path == "sticky_piston") PistonTypes.STICKY else PistonTypes.NORMAL
        return head.withProperties(BlockProperties.FACING to moved[BlockProperties.FACING], BlockProperties.PISTON_TYPE to type, BlockProperties.PISTON_SHORT to (progress > 0.25f))
    }

    @Suppress("DEPRECATION")
    private fun collisionBoxes(state: BlockState): List<AABB> {
        val shape = if (BlockStateFlags.FULL_COLLISION in state.flags) Shape.FULL else BlockShapes[state.block.identifier]?.collision(state.shapeProperties(), position) ?: (state.block as? CollidableBlock)?.getCollisionShape(state) ?: state.collisionShape
        return when (shape) {
            is AABB -> listOf(shape)
            is AABBList -> shape.aabbs.asList()
            else -> emptyList()
        }
    }

    private fun area(box: AABB, direction: Directions, delta: Double): AABB = when (direction) {
        Directions.EAST -> AABB(Vec3d(box.max.x, box.min.y, box.min.z), Vec3d(box.max.x + delta, box.max.y, box.max.z))
        Directions.WEST -> AABB(Vec3d(box.min.x - delta, box.min.y, box.min.z), Vec3d(box.min.x, box.max.y, box.max.z))
        Directions.UP -> AABB(Vec3d(box.min.x, box.max.y, box.min.z), Vec3d(box.max.x, box.max.y + delta, box.max.z))
        Directions.DOWN -> AABB(Vec3d(box.min.x, box.min.y - delta, box.min.z), Vec3d(box.max.x, box.min.y, box.max.z))
        Directions.SOUTH -> AABB(Vec3d(box.min.x, box.min.y, box.max.z), Vec3d(box.max.x, box.max.y, box.max.z + delta))
        Directions.NORTH -> AABB(Vec3d(box.min.x, box.min.y, box.min.z - delta), Vec3d(box.max.x, box.max.y, box.min.z))
    }

    /** Coordinate of [box]'s face toward [direction], measured along [direction]. */
    private fun far(box: AABB, direction: Directions): Double = when (direction) {
        Directions.EAST -> box.max.x
        Directions.WEST -> -box.min.x
        Directions.UP -> box.max.y
        Directions.DOWN -> -box.min.y
        Directions.SOUTH -> box.max.z
        Directions.NORTH -> -box.min.z
    }

    /** Coordinate of [box]'s face away from [direction], measured along [direction]. */
    private fun near(box: AABB, direction: Directions): Double = when (direction) {
        Directions.EAST -> box.min.x
        Directions.WEST -> -box.max.x
        Directions.UP -> box.min.y
        Directions.DOWN -> -box.max.y
        Directions.SOUTH -> box.min.z
        Directions.NORTH -> -box.max.z
    }

    private fun step(direction: Directions, amount: Double) = Vec3d(direction.x * amount, direction.y * amount, direction.z * amount)

    private fun entities(box: AABB): List<Entity> {
        val list = mutableListOf<Entity>()
        session.world.entities.lock.acquire()
        try {
            for (entity in session.world.entities) {
                val aabb = entity.physics.aabb ?: continue
                if (box.intersects(aabb)) list += entity
            }
        } finally {
            session.world.entities.lock.release()
        }
        session.world.entities.dragonParts.filterTo(list) { it.physics.aabb?.let(box::intersects) == true }
        return list
    }

    fun drawnOffset(partial: Float): Vec3d {
        val p = previousProgress + (progress - previousProgress) * partial.coerceIn(0.0f, 1.0f)
        return if (extending) {
            Vec3d(facing.x * (p - 1.0), facing.y * (p - 1.0), facing.z * (p - 1.0))
        } else {
            Vec3d(facing.x * (1.0 - p), facing.y * (1.0 - p), facing.z * (1.0 - p))
        }
    }

    companion object : BlockEntityFactory<PistonBlockEntity> {
        override val identifier = minecraft("piston")
        private const val HONEY_TOP = 1.5000010000000001
        private val REDSTONE_EXPERIMENTS = minecraft("redstone_experiments")
        private val IGNORED = setOf(
            "area_effect_cloud", "marker", "interaction", "block_display", "item_display", "text_display", "ominous_item_spawner",
        )

        fun ignoresPistons(entity: Entity) = entity.type.identifier.path in IGNORED || entity is ArmorStand && entity.isMarker

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = PistonBlockEntity(session, position, state)
    }
}
