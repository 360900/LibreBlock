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
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockActionEntity
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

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

    override fun setBlockActionData(type: Int, data: Int) = Unit

    fun setMovement(moved: BlockState?, facing: Directions, extending: Boolean, source: Boolean, progress: Float) {
        this.movedState = moved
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
        remove()
        val world = session.world
        if (world[position]?.block?.identifier?.path != "moving_piston") return
        world.setBlock(position, if (source) null else movedState?.let { ShapeUpdates.settle(world, position, it) }, playerCaused = false, updateNeighbors = true)
    }

    private fun finish() {
        remove()
        val world = session.world
        val moved = movedState
        if (world[position]?.block?.identifier?.path != "moving_piston") return
        val settled = moved?.let { ShapeUpdates.settle(world, position, it) }
        if (settled == null) {
            world.setBlock(position, moved, playerCaused = false, updateNeighbors = false)
            return
        }
        world.setBlock(position, if (BlockStateFlags.WATERLOGGED in settled.flags) settled.withProperties(BlockProperties.WATERLOGGED to false) else settled, playerCaused = false, updateNeighbors = true)
    }

    private fun remove() {
        val chunk = session.world.chunks[position.chunkPosition] ?: return
        val section = chunk[position.sectionHeight] ?: return
        section.entities[position.inSectionPosition] = null
    }

    private fun push(delta: Float) {
        val moved = movedState ?: return
        if (BlockStateFlags.FULL_COLLISION !in moved.flags) return
        val direction = movement
        val old = offset
        val min = Vec3d(position.x + old.x, position.y + old.y, position.z + old.z)
        val max = Vec3d(min.x + 1.0, min.y + 1.0, min.z + 1.0)
        val areaMin: Vec3d
        val areaMax: Vec3d
        when (direction) {
            Directions.EAST -> {
                areaMin = Vec3d(max.x, min.y, min.z); areaMax = Vec3d(max.x + delta, max.y, max.z)
            }

            Directions.WEST -> {
                areaMin = Vec3d(min.x - delta, min.y, min.z); areaMax = Vec3d(min.x, max.y, max.z)
            }

            Directions.UP -> {
                areaMin = Vec3d(min.x, max.y, min.z); areaMax = Vec3d(max.x, max.y + delta, max.z)
            }

            Directions.DOWN -> {
                areaMin = Vec3d(min.x, min.y - delta, min.z); areaMax = Vec3d(max.x, min.y, max.z)
            }

            Directions.SOUTH -> {
                areaMin = Vec3d(min.x, min.y, max.z); areaMax = Vec3d(max.x, max.y, max.z + delta)
            }

            Directions.NORTH -> {
                areaMin = Vec3d(min.x, min.y, min.z - delta); areaMax = Vec3d(max.x, max.y, min.z)
            }
        }
        val search = AABB(
            Vec3d(minOf(min.x, areaMin.x), minOf(min.y, areaMin.y), minOf(min.z, areaMin.z)),
            Vec3d(maxOf(max.x, areaMax.x), maxOf(max.y, areaMax.y), maxOf(max.z, areaMax.z)),
        )
        val box = AABB(Vec3d(min.x, min.y, min.z), Vec3d(max.x, max.y, max.z))
        for (entity in entities(search)) {
            if (ignoresPistons(entity) || entity is PlayerEntity && entity.gamemode == org.libreblock.data.abilities.Gamemodes.SPECTATOR) continue
            val aabb = entity.physics.aabb ?: continue
            if (!areaIntersects(box, areaMin, areaMax, aabb, direction)) continue
            val d = when (direction) {
                Directions.EAST -> areaMax.x - aabb.min.x
                Directions.WEST -> aabb.max.x - areaMin.x
                Directions.UP -> areaMax.y - aabb.min.y
                Directions.DOWN -> aabb.max.y - areaMin.y
                Directions.SOUTH -> areaMax.z - aabb.min.z
                Directions.NORTH -> aabb.max.z - areaMin.z
            }
            if (d <= 0.0) continue
            val move = minOf(d, delta.toDouble()) + 0.01
            entity.physics.move(Vec3d(direction.x * move, direction.y * move, direction.z * move), pushed = true)
        }
    }

    private fun areaIntersects(box: AABB, areaMin: Vec3d, areaMax: Vec3d, entity: AABB, direction: Directions): Boolean {
        val area = AABB(areaMin, areaMax)
        return area.intersects(entity)
    }

    private fun drag(delta: Float) {
        val moved = movedState ?: return
        if (moved.block.identifier.path != "honey_block") return
        val direction = movement
        if (direction.axis == org.libreblock.data.Axes.Y) return
        val min = Vec3d(position.x.toDouble(), position.y + 1.0, position.z.toDouble())
        val box = AABB(min, Vec3d(position.x + 1.0, 1.5000010000000001, position.z + 1.0))
        for (entity in entities(box)) {
            if (ignoresPistons(entity)) continue
            val aabb = entity.physics.aabb ?: continue
            if (!box.intersects(aabb) || !entity.physics.onGround) continue
            val insideX = aabb.min.x >= box.min.x && aabb.max.x <= box.max.x
            val insideZ = aabb.min.z >= box.min.z && aabb.max.z <= box.max.z
            if (!insideX || !insideZ) continue
            val move = delta.toDouble()
            entity.physics.move(Vec3d(direction.x * move, 0.0, direction.z * move), pushed = true)
        }
    }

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
        return list
    }

    private fun ignoresPistons(entity: Entity): Boolean {
        val path = entity.type.identifier.path
        if (path in IGNORED) return true
        return entity is PlayerEntity && entity.gamemode == org.libreblock.data.abilities.Gamemodes.SPECTATOR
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
        private val IGNORED = setOf(
            "area_effect_cloud", "marker", "interaction", "block_display", "item_display", "text_display", "ominous_item_spawner",
        )

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = PistonBlockEntity(session, position, state)
    }
}
