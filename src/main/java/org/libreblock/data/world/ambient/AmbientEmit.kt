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

package org.libreblock.data.world.ambient

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.FaceShape
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import java.util.*

/** One visited block of a display tick with the emitter helpers of world/ambient, Notation. */
class AmbientEmit(
    val session: PlaySession,
    val position: BlockPosition,
    val state: BlockState?,
    val random: Random,
) {
    val shared: Random get() = session.world.random
    val x = position.x.toDouble()
    val y = position.y.toDouble()
    val z = position.z.toDouble()
    val cx get() = x + 0.5
    val cy get() = y + 0.5
    val cz get() = z + 0.5
    private var _properties: Map<String, Any>? = null
    val properties: Map<String, Any> get() = _properties ?: (state?.shapeProperties() ?: emptyMap()).also { _properties = it }

    fun neighbour(dx: Int, dy: Int, dz: Int) = state(session, BlockPosition(position.x + dx, position.y + dy, position.z + dz))
    fun neighbour(direction: Directions) = state(session, position + direction)

    fun particle(
        id: ResourceLocation,
        x: Double, y: Double, z: Double,
        vx: Double = 0.0, vy: Double = 0.0, vz: Double = 0.0,
        alwaysVisible: Boolean = false,
        data: ((ParticleType) -> ParticleData)? = null,
    ) {
        val type = session.registries.particleType[id] ?: return
        LevelEventHandler.insert(session, type, Vec3d(x, y, z), MVec3d(vx, vy, vz), data?.invoke(type) ?: type.default(), alwaysVisible)
    }

    /** A local sound: linear, no distance delay, seed drawn from the shared source after volume and pitch. */
    fun sound(id: ResourceLocation, x: Double, y: Double, z: Double, volume: Float = 1.0f, pitch: Float = 1.0f, category: SoundCategories = SoundCategories.BLOCK) {
        val seed = shared.nextLong()
        session.world.audio?.playLevel(id, Vec3d(x, y, z), category, volume, pitch, SoundAttenuation.LINEAR, 0, seed)
    }

    fun inTag(state: BlockState?, tag: ResourceLocation) = inTag(session, state, tag)

    companion object {
        private val AIR = minecraft("air")
        private val FACES = arrayOf("down", "up", "north", "south", "west", "east")

        fun state(session: PlaySession, position: BlockPosition): BlockState? {
            if (!session.world.isValidPosition(position)) return null
            return session.world[position]
        }

        fun fluid(state: BlockState?): FluidContent = state?.stateFlags?.fluid ?: FluidContent.EMPTY

        fun solidRender(state: BlockState?) = !state.isAir() && (state.stateFlags?.solid ?: (BlockStateFlags.FULL_OPAQUE in state.flags))

        fun fullCollision(state: BlockState?) = !state.isAir() && (state.stateFlags?.full ?: (BlockStateFlags.FULL_COLLISION in state.flags))

        fun canOcclude(state: BlockState?) = !state.isAir() && boxes(state.stateFlags?.occlusion).isNotEmpty()

        fun boxes(shape: Shape?): List<AABB> = when (shape) {
            is AABB -> listOf(shape)
            is AABBList -> shape.aabbs.toList()
            else -> emptyList()
        }

        fun collision(state: BlockState?, position: BlockPosition): List<AABB> {
            if (state.isAir()) return emptyList()
            return boxes(BlockShapes[state.block.identifier]?.collision(state.shapeProperties(), position) ?: state.stateFlags?.collision)
        }

        fun outline(state: BlockState?, position: BlockPosition): List<AABB> {
            if (state.isAir()) return emptyList()
            return boxes(BlockShapes[state.block.identifier]?.outline(state.shapeProperties(), position) ?: state.stateFlags?.outline)
        }

        fun top(boxes: List<AABB>) = boxes.maxOfOrNull { it.max.y } ?: Double.NEGATIVE_INFINITY

        /** The support shape covers the whole face, see Notation 4. */
        fun sturdy(session: PlaySession, state: BlockState?, position: BlockPosition, face: Int): Boolean {
            if (state.isAir()) return false
            val context = ShapeContext.EMPTY.with(session.world.getBlockEntityOrNull(position))
            val shape = BlockShapes[state.block.identifier]?.support(state.shapeProperties(), position, context) ?: return false
            return FaceShape.of(shape, FACES[face]).isFull
        }

        fun fullFace(boxes: List<AABB>, face: Int): Boolean = when (boxes.size) {
            0 -> false
            1 -> FaceShape.of(boxes[0], FACES[face]).isFull
            else -> FaceShape.of(AABBList(boxes.toTypedArray()), FACES[face]).isFull
        }

        fun inTag(session: PlaySession, state: BlockState?, tag: ResourceLocation): Boolean {
            return session.tags.isIn(MinecraftTagTypes.BLOCK, tag, state?.block ?: session.registries.block[AIR])
        }
    }
}
