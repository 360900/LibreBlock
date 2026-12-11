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
import org.libreblock.data.registries.effects.StatusEffectType
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.Ticks
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Update effect (entity/effects 3 to 6). */
class EntityEffectS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readEntityId()
    val type: StatusEffectType = buffer.session.registries.statusEffect[buffer.readVarInt()]
    val amplifier: Int = buffer.readVarInt()
    val duration: Int = buffer.readVarInt()
    private val flags = buffer.readByte().toInt()
    val isAmbient: Boolean get() = isBitMask(flags, 0x01)
    val showParticles: Boolean get() = isBitMask(flags, 0x02)
    val showIcon: Boolean get() = isBitMask(flags, 0x04)
    val blend: Boolean get() = isBitMask(flags, 0x08)

    val effect: StatusEffectInstance get() = StatusEffectInstance(type, amplifier.coerceIn(0, 255), Ticks(duration), isAmbient, showIcon, showParticles)

    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId]?.nullCast<LivingEntity>() ?: return
        entity.addEffect(effect, blend)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Entity effect (entityId=$entityId, type=$type, amplifier=$amplifier, duration=$duration, isAmbient=$isAmbient, showParticles=$showParticles, showIcon=$showIcon, blend=$blend)" }
    }
}
