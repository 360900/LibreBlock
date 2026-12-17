/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.entity.player

import de.bixilon.kutil.bit.BitByte.isBit
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class PlayerAbilitiesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val invulnerable: Boolean
    val flying: Boolean
    val allowFly: Boolean
    val creative: Boolean

    val flyingSpeed: Float
    val fovModifier: Float

    init {
        val flags = buffer.readUnsignedByte()
        invulnerable = flags.isBit(0)
        flying = flags.isBit(1)
        allowFly = flags.isBit(2)
        creative = flags.isBit(3)
        flyingSpeed = buffer.readFloat()
        fovModifier = buffer.readFloat()
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, level = LogLevels.VERBOSE) { "Player abilities (invulnerable=$invulnerable, flying=$flying, allowFly=$allowFly, creative=$creative, flyingSpeed=$flyingSpeed, fovModifier=$fovModifier)" }
    }

    override fun handle(session: PlaySession) {
        session.player.abilities = Abilities(invulnerable = invulnerable, flying = flying, allowFly = allowFly, infiniteMaterials = creative, mayBuild = session.player.abilities.mayBuild, flyingSpeed = flyingSpeed, walkingSpeed = fovModifier)
        session.player.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = fovModifier.toDouble()
        session.player.physics().sender.flying = flying
    }
}
