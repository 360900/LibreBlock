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

package org.libreblock.physics.parts

import de.bixilon.kutil.math.simple.DoubleMath.floor
import de.bixilon.kutil.math.simple.IntMath.clamp
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics

object OutOfBlockPusher {


    private fun LocalPlayerPhysics.wouldCollidePushable(position: BlockPosition): Boolean {
        val aabb = aabb ?: return false
        val box = AABB(position.x + 0.0, aabb.min.y, position.z + 0.0, position.x + 1.0, aabb.max.y, position.z + 1.0).shrink(1.0E-7)
        val world = entity.session.world
        val iterator = WorldIterator(box, world, positionInfo.chunk)
        val context = EntityCollisionContext(entity, aabb = box)
        for ((at, state) in iterator) {
            val flags = BlockFlags.live(world, at, state) ?: continue
            if (!flags.suffocates(entity.session.tags, state.block)) continue
            val shape = iterator.getCollisionShape(at, state, context) ?: continue
            if ((shape + at).intersects(box)) return true
        }
        return false
    }

    private val ORDER = arrayOf(Directions.WEST, Directions.EAST, Directions.NORTH, Directions.SOUTH)

    private fun LocalPlayerPhysics.pushOutOfBlocks(x: Double, z: Double) {
        val position = BlockPosition(x.floor.clampX(), this.position.y.floor.clamp(BlockPosition.MIN_Y, BlockPosition.MAX_Y), z.floor.clampZ())
        if (!wouldCollidePushable(position)) {
            return
        }

        val fractionX = x - position.x
        val fractionZ = z - position.z

        var pushed: Directions? = null
        var distance = Double.MAX_VALUE

        for (side in ORDER) {
            val fraction = if (side.axis == Axes.X) fractionX else fractionZ
            val normed = if (side.vector[side.axis] > 0) 1.0 - fraction else fraction
            if (normed < distance && !wouldCollidePushable(position + side)) {
                distance = normed
                pushed = side
            }
        }
        if (pushed == null) return

        if (pushed.axis == Axes.X) {
            this.velocity.x = 0.1 * pushed.vectord.x
        } else {
            this.velocity.z = 0.1 * pushed.vectord.z
        }
    }

    fun LocalPlayerPhysics.tryPushOutOfBlock() {
        if (movesAsSpectator || entity.attachment.vehicle != null) {
            return
        }
        val offset = entity.dimensions.x * 0.35

        pushOutOfBlocks(position.x - offset, position.z + offset)
        pushOutOfBlocks(position.x - offset, position.z - offset)
        pushOutOfBlocks(position.x + offset, position.z - offset)
        pushOutOfBlocks(position.x + offset, position.z + offset)
    }
}
