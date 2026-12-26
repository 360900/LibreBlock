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

package org.libreblock.data.registries.shapes.collision

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition

/** The few shapes [CollisionShape.isFree] found in the way of a box, to stop it without a second query. Used again for every box. */
class NearShapes {
    private val positions = LongArray(CollisionShape.FREE_CELLS)
    private val shapes = arrayOfNulls<Shape>(CollisionShape.FREE_CELLS)
    private val offset = MVec3d()

    var count = 0
        private set

    /** Whether these are all shapes in the way, not only those before a block that needs the full query. */
    var complete = false
        internal set

    fun clear() {
        count = 0
        complete = false
    }

    /** Leaves out a shape [box] is already in, it does not stop the box. */
    internal fun add(box: AABB, position: BlockPosition, shape: Shape) {
        if (position in box && shape.intersects(box, -position)) return
        positions[count] = position.raw
        shapes[count++] = shape
    }

    /** How far [box], moved by [offset], gets of [distance] along [axis]. */
    fun calculateMaxDistance(box: AABB, offset: Vec3d, distance: Double, axis: Axes): Double {
        var distance = distance
        for (index in 0 until count) {
            this.offset.invoke(offset)
            this.offset += -BlockPosition(positions[index])
            distance = shapes[index]!!.calculateMaxDistance(box, this.offset.unsafe, distance, axis)
        }
        return distance
    }
}
