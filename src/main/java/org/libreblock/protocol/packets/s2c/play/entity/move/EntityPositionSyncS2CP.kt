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
package org.libreblock.protocol.packets.s2c.play.entity.move

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.interpolation.InterpolationPath
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityPositionSyncS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readEntityId()
    val pathType: PathTypes = PathTypes.VALUES.getOrNull(buffer.readVarInt()) ?: PathTypes.LINEAR
    val steps: List<PositionStep>
    val startImmediately: Boolean
    val rotation: EntityRotation
    val headRotation: Float
    val onGround: Boolean

    init {
        if (pathType == PathTypes.STEPPED) {
            steps = buffer.readArray { PositionStep(buffer.readVec3d(), buffer.readVarInt()) }.toList()
            check(steps.isNotEmpty()) { "Stepped position path with no steps" }
            startImmediately = buffer.readBoolean()
        } else {
            steps = listOf(PositionStep(buffer.readVec3d(), 0))
            startImmediately = false
        }
        rotation = EntityRotation(buffer.readFloat(), buffer.readFloat())
        headRotation = buffer.readFloat()
        onGround = buffer.readBoolean()
    }

    /** entity/interpolation-tracking 13. */
    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId] ?: return
        val path = InterpolationPath(steps.map { InterpolationPath.Step(it.position, it.tickOffset) }, pathType == PathTypes.STEPPED, startImmediately)
        entity.positionBase = path.end
        if (entity.isLocallyAuthoritative) return

        entity.lerpHeadTo(headRotation)
        if (entity.isTicking && !isFar(entity.physics.position, path.end)) {
            entity.moveOrInterpolate(path, rotation.yaw, rotation.pitch)
        } else {
            entity.snap(path.end, rotation.yaw, rotation.pitch)
        }
        if (entity.interpolator?.interpolating != true) entity.repositionPlayer()
        entity.setOnGround(onGround)
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Entity position sync (entityId=$entityId, pathType=$pathType, steps=${steps.size}, rotation=$rotation, onGround=$onGround)" }
    }

    enum class PathTypes {
        LINEAR,
        STEPPED,
        ;

        companion object : ValuesEnum<PathTypes> {
            override val VALUES: Array<PathTypes> = values()
            override val NAME_MAP: Map<String, PathTypes> = EnumUtil.getEnumValues(VALUES)
        }
    }

    class PositionStep(val position: Vec3d, val tickOffset: Int)

    companion object {
        const val SNAP_DISTANCE = 4096.0

        /** Whether a move is too far to interpolate; one from or to not-a-number is not. */
        fun isFar(from: Vec3d, to: Vec3d) = Vec3dUtil.distance2(from, to) > SNAP_DISTANCE
    }
}
