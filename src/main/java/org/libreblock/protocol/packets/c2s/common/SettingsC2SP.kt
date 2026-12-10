/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.c2s.common

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class SettingsC2SP(
    val locale: String,
    var chatColors: Boolean,
    val viewDistance: Int,
    val chatMode: ChatModes,
    val skinParts: Array<SkinParts>,
    val mainArm: Arms,
    val disableTextFiltering: Boolean,
    val allowListing: Boolean,
    val particleStatus: ParticleStatuses = ParticleStatuses.ALL,
) : PlayC2SPacket {

    constructor(buffer: PlayInByteBuffer) : this(
        locale = buffer.readStringLimit(16),
        viewDistance = buffer.readByte().toInt(),
        chatMode = ChatModes.VALUES[Math.floorMod(buffer.readVarInt(), ChatModes.VALUES.size)],
        chatColors = buffer.readBoolean(),
        skinParts = readSkinParts(buffer),
        mainArm = Arms.VALUES.getOrElse(buffer.readVarInt()) { Arms.LEFT },
        disableTextFiltering = buffer.readBoolean(),
        allowListing = buffer.readBoolean(),
        particleStatus = ParticleStatuses.VALUES[Math.floorMod(buffer.readVarInt(), ParticleStatuses.VALUES.size)],
    )

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeString(locale) // locale
        buffer.writeByte(viewDistance) // render Distance
        buffer.writeVarInt(chatMode.ordinal) // chat settings
        buffer.writeBoolean(chatColors) // chat colors
        var skinParts = 0
        for (skinPart in this.skinParts) {
            skinParts = skinParts or skinPart.bitmask
        }
        buffer.writeByte(skinParts)
        buffer.writeVarInt(mainArm.ordinal)
        buffer.writeBoolean(disableTextFiltering)
        buffer.writeBoolean(allowListing)
        buffer.writeVarInt(particleStatus.ordinal)
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Settings (locale=$locale, viewDistance=$viewDistance, chatMode=$chatMode, chatColors=$chatColors, skinParts=${skinParts.contentToString()}, mainHand=$mainArm, disableTextFiltering=$disableTextFiltering, allowListing=$allowListing, particleStatus=$particleStatus)" }
    }

    companion object {
        private fun readSkinParts(buffer: PlayInByteBuffer): Array<SkinParts> {
            val bits = buffer.readByte().toInt()
            return SkinParts.VALUES.filter { bits and it.bitmask != 0 }.toTypedArray()
        }
    }

    enum class ParticleStatuses {
        ALL,
        DECREASED,
        MINIMAL,
        ;

        companion object : ValuesEnum<ParticleStatuses> {
            override val VALUES: Array<ParticleStatuses> = values()
            override val NAME_MAP: Map<String, ParticleStatuses> = EnumUtil.getEnumValues(VALUES)
        }
    }

    enum class ChatModes {
        EVERYTHING,
        COMMANDS_ONLY,
        NOTHING,
        ;

        companion object : ValuesEnum<ChatModes> {
            override val VALUES: Array<ChatModes> = values()
            override val NAME_MAP: Map<String, ChatModes> = EnumUtil.getEnumValues(VALUES)
        }
    }
}
