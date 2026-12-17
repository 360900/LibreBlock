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

package org.libreblock.data.entities.block.container.storage

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.entity.storage.ShulkerBoxBlock
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.shulker.ShulkerBoxBlockEntityRenderer
import org.libreblock.protocol.network.session.play.PlaySession

class ShulkerBoxBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : StorageBlockEntity(session, position, state, 27) {
    enum class Status { CLOSED, OPENING, OPENED, CLOSING }

    var status: Status = Status.CLOSED
        private set
    var openerCount = 0
        private set
    var progress: Float = 0.0f
        private set
    var previousProgress: Float = 0.0f
        private set

    override fun update(state: BlockState) {
        assert(state.block is ShulkerBoxBlock)
        super.update(state)
    }

    override fun createRenderer(context: RenderContext): BlockEntityRenderer? {
        return ShulkerBoxBlockEntityRenderer(this, context)
    }

    override fun applyOpenerCount(count: Int) {
        openerCount = count
        when (count) {
            0 -> onClose()
            1 -> onOpen()
        }
    }

    override fun onOpen() {
        super.onOpen()
        status = Status.OPENING
    }

    override fun onClose() {
        super.onClose()
        status = Status.CLOSING
    }

    override fun tick() {
        previousProgress = progress
        when (status) {
            Status.CLOSED -> progress = 0.0f
            Status.OPENING -> {
                progress += 0.1f
                if (previousProgress == 0.0f) neighbourUpdate()
                if (progress >= 1.0f) {
                    progress = 1.0f
                    status = Status.OPENED
                    neighbourUpdate()
                }
                push()
            }

            Status.OPENED -> progress = 1.0f
            Status.CLOSING -> {
                progress -= 0.1f
                if (previousProgress == 1.0f) neighbourUpdate()
                if (progress <= 0.0f) {
                    progress = 0.0f
                    status = Status.CLOSED
                    neighbourUpdate()
                }
            }
        }
    }

    private fun neighbourUpdate() {
        val world = session.world
        ShapeUpdates.direct(world, position, world[position] ?: state, since = world.chunks.revision)
        for (direction in Directions.VALUES) {
            val neighbour = position + direction
            val neighbourState = world[neighbour] ?: continue
            world.reactToNeighbourChange(neighbour, neighbourState)
        }
    }

    private fun push() {
        val world = session.world
        val facing = state.getOrNull(BlockProperties.FACING) ?: Directions.UP
        val a = 1.0 + previousProgress.toDouble()
        val b = 1.0 + progress.toDouble()
        val x = position.x.toDouble()
        val y = position.y.toDouble()
        val z = position.z.toDouble()
        val minX = when (facing.x) { 1 -> x + a; -1 -> x + 1.0 - b; else -> x }
        val maxX = when (facing.x) { 1 -> x + b; -1 -> x + 1.0 - a; else -> x + 1.0 }
        val minY = when (facing.y) { 1 -> y + a; -1 -> y + 1.0 - b; else -> y }
        val maxY = when (facing.y) { 1 -> y + b; -1 -> y + 1.0 - a; else -> y + 1.0 }
        val minZ = when (facing.z) { 1 -> z + a; -1 -> z + 1.0 - b; else -> z }
        val maxZ = when (facing.z) { 1 -> z + b; -1 -> z + 1.0 - a; else -> z + 1.0 }
        val box = AABB(Vec3d(minX, minY, minZ), Vec3d(maxX, maxY, maxZ))
        val extent = when (facing.axis) { Axes.X -> maxX - minX; Axes.Y -> maxY - minY; Axes.Z -> maxZ - minZ }
        val amount = extent + 0.01
        val candidates = world.entities.snapshot().filter { it.physics.aabb?.let(box::intersects) == true } +
            world.entities.dragonParts.filter { it.physics.aabb?.let(box::intersects) == true }
        for (entity in candidates) {
            if (entity is PlayerEntity && entity.gamemode == Gamemodes.SPECTATOR || PistonBlockEntity.ignoresPistons(entity)) continue
            entity.physics.move(Vec3d(facing.x * amount, facing.y * amount, facing.z * amount), true)
        }
    }

    private var liveState: BlockState? = null
    private var liveProgress = Float.NaN
    private var liveStatus: Status? = null
    private var cachedLiveFlags: StateFlags? = null

    /** State flags including this box's lid progress and animation state, cached until either changes. */
    fun liveFlags(blockState: BlockState = state): StateFlags? {
        if (liveState == blockState && liveProgress == progress && liveStatus == status) return cachedLiveFlags
        val flags = BlockFlags.state(blockState.block.identifier, blockState.shapeProperties(), lid = progress.toDouble(), closed = status == Status.CLOSED)
        liveState = blockState
        liveProgress = progress
        liveStatus = status
        cachedLiveFlags = flags
        return flags
    }

    private fun shape(context: ShapeContext): Shape? = BlockShapes[state.block.identifier]?.collision(state.shapeProperties(), context = context)

    private val context get() = ShapeContext(lid = progress.toDouble(), closed = status == Status.CLOSED)

    fun getCollisionShape(): Shape? = shape(context)
    fun getOutlineShape(): Shape? = BlockShapes[state.block.identifier]?.outline(state.shapeProperties(), context = context)

    companion object : BlockEntityFactory<ShulkerBoxBlockEntity> {
        override val identifier = minecraft("shulker_box")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = ShulkerBoxBlockEntity(session, position, state)
    }
}
