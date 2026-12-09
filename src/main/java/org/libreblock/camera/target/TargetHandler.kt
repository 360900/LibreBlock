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

package org.libreblock.camera.target

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import org.libreblock.camera.SessionCamera
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.camera.target.targets.FluidTarget
import org.libreblock.camera.target.targets.GenericTarget
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.types.properties.offset.OffsetBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.ShapeRaycastHit
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.raycastDistance

class TargetHandler(
    private val camera: SessionCamera,
) {
    var target: GenericTarget? by observed(null)
        private set
    var fluidTarget: FluidTarget? by observed(null)
        private set


    fun update() {
        val entity = camera.entity
        val rendered = Rendering.current?.session === camera.session
        val position = if (!rendered) entity.physics.position + Vec3d(0.0f, entity.eyeHeight, 0.0f) else entity.renderInfo.eyePosition
        val front = (if (entity is LocalPlayerEntity || !rendered) entity.physics.rotation else entity.renderInfo.rotation).front.let { Vec3d(it) }

        val (target, fluid) = this.raycast(position, front)
        this.target = target
        this.fluidTarget = fluid
    }

    fun raycast(origin: Vec3d, front: Vec3d): Pair<GenericTarget?, FluidTarget?> {
        val (block: BlockTarget?, fluid) = raycastBlock(origin, front)
        val entity = raycastEntity(origin, front, block?.distance ?: Double.MAX_VALUE)

        val target = when {
            entity == null -> block
            block == null -> entity
            entity.distance < block.distance -> entity
            else -> block
        }
        return Pair(target, fluid)
    }

    private fun raycastEntity(origin: Vec3d, front: Vec3d, maxDistance: Double): EntityTarget? {
        var target: EntityTarget? = null

        val world = camera.session.world

        world.entities.lock.acquire()
        for (entity in world.entities) {
            if (!entity.canRaycast) continue
            if (Vec3dUtil.distance2(entity.renderInfo.position, origin) > MAX_ENTITY_DISTANCE) {
                continue
            }
            val aabb = entity.renderInfo.cameraAABB ?: continue
            val (distance, direction) = aabb.raycast(origin, front) ?: continue

            if (distance > maxDistance) continue // other target is already closer

            if (target != null && target.distance <= distance) continue // previous target is closer

            target = EntityTarget(origin + front * distance, distance, direction, entity)
        }
        world.entities.lock.release()

        return target
    }

    private fun raycast(origin: Vec3d, front: Vec3d, state: BlockState, position: BlockPosition): ShapeRaycastHit? {
        val block = state.block
        if (BlockStateFlags.OUTLINE !in state.flags || block !is OutlinedBlock) {
            // no block, continue going into that direction
            return null
        }
        var shape = when {
            BlockStateFlags.FULL_OUTLINE in state.flags -> AABB.BLOCK
            else -> block.outlineShape ?: block.getOutlineShape(state)
                ?: camera.session.world.getBlockEntity(position)?.let { block.getOutlineShape(camera.session, position, state, it) }
                ?: block.getOutlineShape(camera.session, position, state)
        }
        if (shape == null) return null
        if (BlockStateFlags.OFFSET in state.flags && block is OffsetBlock) {
            shape += block.getShapeOffset(position)
        }

        shape += position

        val hit = shape.raycast(origin, front) ?: return null
        val interaction = BlockShapes[block.identifier]?.interaction(state.shapeProperties(), position)?.plus(position)
        val interactionHit = interaction?.raycast(origin, front)
        return if (interactionHit != null && interactionHit.distance < hit.distance) hit.copy(direction = interactionHit.direction) else hit
    }

    fun raycastBlock(origin: Vec3d, front: Vec3d): Pair<BlockTarget?, FluidTarget?> {
        val position = MVec3d(origin)
        var chunk: Chunk? = camera.entity.physics.positionInfo.chunk

        var fluid: FluidTarget? = null



        for (step in 0..MAX_STEPS) {
            if (step > 0) {
                val distance = position.raycastDistance(front) // TODO 2 steps if diagonal
                position.x += front.x * distance; position.y += front.y * distance; position.z += front.z * distance
            }

            val blockPosition = position.blockPosition
            val chunkPosition = blockPosition.chunkPosition
            if (chunk == null) {
                chunk = camera.session.world.chunks[chunkPosition] ?: break
            } else if (chunk.position != chunkPosition) {
                chunk = chunk.neighbours.traceChunk(chunkPosition - chunk.position) ?: break
            }
            val state = chunk[blockPosition.inChunkPosition] ?: continue

            if (state.block is FluidBlock) {
                if (fluid == null) {
                    val hit = raycast(origin, front, state, blockPosition)
                    if (hit != null) {
                        fluid = FluidTarget(origin + front * hit.distance, hit.distance, hit.direction, state, blockPosition, state.block.fluid)
                    }
                }
                continue
            }
            val hit = raycast(origin, front, state, blockPosition) ?: continue
            val entity = chunk.getBlockEntity(blockPosition.inChunkPosition)
            val target = BlockTarget(origin + front * hit.distance, hit.distance, hit.direction, state, entity, blockPosition, hit.inside)
            return Pair(target, fluid)
        }

        return Pair(null, fluid)
    }

    companion object {
        private const val MAX_STEPS = 100
        private const val MAX_ENTITY_DISTANCE = 30.0f * 30.0f // length2 is not doing square root
    }
}
