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
package org.libreblock.protocol.packets.s2c.play.entity.effect

import de.bixilon.kutil.bit.BitByte.isBitMask
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.Ticks
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityEffectS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readEntityId()
    val effect: StatusEffectInstance
    val isAmbient: Boolean
    val hideParticles: Boolean
    val showIcon: Boolean
    val blend: Boolean

    init {
        val effectId = buffer.readVarInt()
        val amplifier = buffer.readVarInt()
        val duration = Ticks(buffer.readVarInt())
        val flags = buffer.readByte().toInt()
        isAmbient = isBitMask(flags, 0x01)
        hideParticles = !isBitMask(flags, 0x02)
        showIcon = isBitMask(flags, 0x04)
        blend = isBitMask(flags, 0x08)
        effect = StatusEffectInstance(buffer.session.registries.statusEffect[effectId], amplifier, duration, isAmbient, showIcon)
    }

    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId]?.nullCast<LivingEntity>() ?: return // thanks mojang
        entity.effects += effect
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Entity effect (entityId=$entityId, effect=$effect, isAmbient=$isAmbient, hideParticles=$hideParticles, showIcon=$showIcon, blend=$blend)" }
    }
}
