/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.entity

import org.libreblock.data.entities.EntityAnimations
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class SwingAnimationS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId = buffer.readVarInt()
    val hand = buffer.readVarInt()
    val animationType = buffer.readVarInt()
    val duration = buffer.readVarInt()

    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId] ?: return
        (entity as? LivingEntity)?.startSwing(if (hand == 0) Hands.MAIN else Hands.OFF, SwingTypes[animationType], duration)
        if (animationType == 0) return
        entity.handleAnimation(if (hand == 0) EntityAnimations.SWING_MAIN_ARM else EntityAnimations.SWING_OFF_ARM)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Swing animation (entityId=$entityId, hand=$hand, animationType=$animationType, duration=$duration)" }
    }
}
