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
package org.libreblock.protocol.packets.s2c.play.entity.move

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.math.sqrt

class PlayerFaceS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val face: PlayerFaces = PlayerFaces[buffer.readVarInt()]
    val position: Vec3d = buffer.readVec3d()
    var entityId: Int? = null
        private set
    var entityFace: PlayerFaces? = null
        private set

    init {
        if (buffer.readBoolean()) {
            // entity present
            entityId = buffer.readVarInt()
            entityFace = PlayerFaces[buffer.readVarInt()]
        }
    }

    /** The forced look-at of other/gaps-7 Part 6. */
    override fun handle(session: PlaySession) {
        val player = session.player
        val target = entityId?.let { session.world.entities[it] }?.let { anchor(it, entityFace!!) } ?: position
        val origin = anchor(player, face)
        val current = player.physics.rotation
        val rotation = rotation(target.x - origin.x, target.y - origin.y, target.z - origin.z, current)
        val physics = player.physics()
        physics.forceSetRotation(rotation)
        physics.oldRotation = rotation
        physics.forceSetHeadYaw(rotation.yaw)
        player.oldHeadYaw = rotation.yaw
        player.bodyYaw = rotation.yaw
        player.oldBodyYaw = rotation.yaw
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Face player (face=$face, position=$position, entityId=$entityId, entityFace=$entityFace)" }
    }

    companion object {
        private const val PI_F = 3.1415927410125732

        fun anchor(entity: Entity, face: PlayerFaces): Vec3d {
            val position = entity.physics.position
            return if (face == PlayerFaces.EYES) Vec3d(position.x, position.y + entity.eyeHeight.toDouble(), position.z) else position
        }

        /** Statement 36: a non-finite angle keeps the [current] one. */
        fun rotation(dx: Double, dy: Double, dz: Double, current: EntityRotation): EntityRotation {
            val horizontal = sqrt(dx * dx + dz * dz)
            val pitch = (VanillaMath.wrapDegrees((-(HudSpec.fastAtan2(dy, horizontal) * 180.0 / PI_F)).toFloat()) % 360.0f).coerceIn(-90.0f, 90.0f)
            val yaw = VanillaMath.wrapDegrees((HudSpec.fastAtan2(dz, dx) * 180.0 / PI_F).toFloat() - 90.0f)
            return EntityRotation(if (yaw.isFinite()) yaw else current.yaw, if (pitch.isFinite()) pitch else current.pitch)
        }
    }

    enum class PlayerFaces {
        FEET,
        EYES,
        ;

        companion object : ValuesEnum<PlayerFaces> {
            override val VALUES: Array<PlayerFaces> = values()
            override val NAME_MAP: Map<String, PlayerFaces> = EnumUtil.getEnumValues(VALUES)
        }
    }

}
