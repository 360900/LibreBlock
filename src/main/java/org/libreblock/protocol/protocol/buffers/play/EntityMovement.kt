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

/** Properties followed by the deltas of `Update Entity Position` and `Update Entity Position and Rotation`. */
class EntityMovement(val onGround: Boolean, val startImmediately: Boolean, val steps: List<EntityMoveStep>)

/** One movement delta: the single linear one, or an entry of the stepped array relative to the previous step. */
class EntityMoveStep(val tickOffset: Int, val delta: Vec3d)

/** [trailingBytes] are bytes of the packet after this movement, which the step bound counts as available. */
fun PlayInByteBuffer.readEntityMovement(trailingBytes: Int = 0): EntityMovement {
    val properties = readVarInt()
    val stepCount = properties ushr 1
    val onGround = properties and 0x01 != 0
    if (stepCount == 0) return EntityMovement(onGround, false, listOf(EntityMoveStep(0, readPositionDelta())))

    val startImmediately = readBoolean()
    check(stepCount <= (remaining - trailingBytes) / STEP_SIZE) { "Entity movement with $stepCount steps above the bytes left" }
    return EntityMovement(onGround, startImmediately, List(stepCount) { EntityMoveStep(readVarInt(), readPositionDelta()) })
}

private const val STEP_SIZE = 7
