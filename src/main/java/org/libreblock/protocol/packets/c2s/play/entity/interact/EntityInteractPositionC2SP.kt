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

package org.libreblock.protocol.packets.c2s.play.entity.interact

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityInteractPositionC2SP(
    entityId: Int,
    val position: Vec3f,
    val hand: Hands,
    override val sneaking: Boolean,
) : EntityInteractC2SP(entityId, EntityInteractionActions.POSITION) {

    constructor(session: PlaySession, entity: Entity, position: Vec3f, hand: Hands, sneaking: Boolean) : this(session.world.entities.getId(entity)!!, position, hand, sneaking)

    override fun write(buffer: PlayOutByteBuffer) {
        super.write(buffer)

        if (buffer.versionId >= ProtocolVersions.V_14W32A) {
            // position
            buffer.writeVec3f(position)

            if (buffer.versionId >= ProtocolVersions.V_15W31A) {
                buffer.writeVarInt(hand.ordinal)
            }

            if (buffer.versionId >= ProtocolVersions.V_1_16_PRE3) {
                buffer.writeBoolean(sneaking)
            }
        }

    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Entity interaction (entityId=$entityId, position=$position, hand=$hand, sneaking=$sneaking)" }
    }
}
