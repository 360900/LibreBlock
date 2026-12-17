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

package org.libreblock.physics.handlers.movement

import de.bixilon.kmath.vec.vec3.d.MVec3d
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.physics.handlers.general.AbstractEntityPhysics

interface SneakAdjuster : StepAdjuster, AbstractEntityPhysics {

    fun shouldAdjustForSneaking(movement: MVec3d): Boolean

    private fun checkValue(value: Double) = when {
        value <= SNEAK_CHECK && value >= -SNEAK_CHECK -> 0.0
        value > 0.0 -> value - SNEAK_CHECK
        else -> value + SNEAK_CHECK
    }

    fun hasFloor(x: Double, z: Double, depth: Double): Boolean {
        val aabb = aabb ?: return false
        val probe = AABB(aabb.min.x + 1.0E-7 + x, aabb.min.y - depth - 1.0E-7, aabb.min.z + 1.0E-7 + z, aabb.max.x - 1.0E-7 + x, aabb.min.y, aabb.max.z - 1.0E-7 + z)
        return !_entity.session.world.isSpaceEmpty(_entity, probe, positionInfo.chunk, entities = true)
    }

    fun adjustMovementForSneaking(movement: MVec3d) {
        if (!shouldAdjustForSneaking(movement)) return
        val step = stepHeight.toDouble()
        var x = movement.x
        var z = movement.z

        while (x != 0.0 && !hasFloor(x, 0.0, step)) x = checkValue(x)
        while (z != 0.0 && !hasFloor(0.0, z, step)) z = checkValue(z)
        while (x != 0.0 && z != 0.0 && !hasFloor(x, z, step)) {
            x = checkValue(x)
            z = checkValue(z)
        }

        movement.x = x
        movement.z = z
    }

    companion object {
        const val SNEAK_CHECK = 0.05
    }
}
