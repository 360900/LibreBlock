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

package org.libreblock.protocol.packets.c2s.play

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** `minecraft:mod_list` custom payload, new in 26.4. */
class ModListC2SP(
    val mods: Map<ResourceLocation, Map<ResourceLocation, String>>,
) : PlayC2SPacket {

    override fun write(buffer: PlayOutByteBuffer) {
        require(mods.size <= 8192) { "Too many mods: ${mods.size}" }
        buffer.writeResourceLocation(CHANNEL)
        buffer.writeVarInt(mods.size)
        for ((mod, properties) in mods) {
            require(properties.size <= 32) { "Too many mod properties: ${properties.size}" }
            buffer.writeResourceLocation(mod)
            buffer.writeVarInt(properties.size)
            for ((key, value) in properties) {
                require(value.length <= 128) { "Mod property value too long: ${value.length}" }
                buffer.writeResourceLocation(key)
                buffer.writeString(value)
            }
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Mod list (mods=$mods)" }
    }

    companion object {
        val CHANNEL = ResourceLocation.of("minecraft:mod_list")
    }
}
