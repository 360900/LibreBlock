/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.protocol.buffers.play

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.interpolation.InterpolationPath
import kotlin.math.floor

/** Properties followed by the deltas of `Update Entity Position` and `Update Entity Position and Rotation`. */
class EntityMovement(val onGround: Boolean, val startImmediately: Boolean, val steps: List<EntityMoveStep>, val stepped: Boolean = false) {

    /** Decodes the steps against [base], each against the previous one; [floors] for a server that rounds down. */
    fun decode(base: Vec3d, floors: Boolean = false): InterpolationPath {
        var previous = base
        return InterpolationPath(steps.map { previous = it.decode(previous, floors); InterpolationPath.Step(previous, it.tickOffset) }, stepped, startImmediately)
    }
}

/** One movement delta in 1/4096 blocks: the single linear one, or an entry of the stepped array relative to the previous step. */
class EntityMoveStep(val tickOffset: Int, val x: Int, val y: Int, val z: Int) {
    val delta: Vec3d get() = Vec3d(x / QUANTUM, y / QUANTUM, z / QUANTUM)

    fun decode(base: Vec3d, floors: Boolean = false): Vec3d {
        if (x == 0 && y == 0 && z == 0) return base
        return Vec3d(decode(base.x, x, floors), decode(base.y, y, floors), decode(base.z, z, floors))
    }

    private fun decode(base: Double, delta: Int, floors: Boolean): Double {
        if (delta == 0) return base
        val quanta = base * QUANTUM
        return ((if (floors) floor(quanta).toLong() else Math.round(quanta)) + delta) / QUANTUM
    }

    private companion object {
        const val QUANTUM = 4096.0
    }
}

fun PlayInByteBuffer.readEntityMovement(): EntityMovement {
    val properties = readVarInt()
    val stepCount = properties ushr 1
    val onGround = properties and 0x01 != 0
    if (stepCount == 0) return EntityMovement(onGround, false, listOf(readMoveStep(0)), false)

    val startImmediately = readBoolean()
    check(stepCount <= remaining / STEP_SIZE) { "Entity movement with $stepCount steps above the bytes left" }
    return EntityMovement(onGround, startImmediately, List(stepCount) { readMoveStep(readVarInt()) }, true)
}

private fun PlayInByteBuffer.readMoveStep(offset: Int) = EntityMoveStep(offset, readShort().toInt(), readShort().toInt(), readShort().toInt())

private const val STEP_SIZE = 7
