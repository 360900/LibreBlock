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
package org.libreblock.protocol.packets.s2c.play.recipes

import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.Codecs.IdSet
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.RecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.readRecipeDisplay
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class RecipeBookAddS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val recipes = try {
        buffer.readArray {
            Recipe(
                id = buffer.readVarInt(),
                display = buffer.readRecipeDisplay(),
                groupId = buffer.readVarInt(),
                categoryId = buffer.readVarInt(),
                ingredients = buffer.readOptional { buffer.readArray { Codecs.ID_SET.read(buffer) }.toList() },
                flags = buffer.readByte().toInt(),
                replace = buffer.readBoolean(),
            )
        }.toList()
    } catch (error: Exception) {
        if (warned.compareAndSet(false, true)) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Unsupported recipe book data, skipping: $error" }
        }
        buffer.offset = buffer.data.offset + buffer.size
        emptyList()
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipe book add (recipes=${recipes.size})" }
        } else {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipe book add (recipes=$recipes)" }
        }
    }

    data class Recipe(
        val id: Int,
        val display: RecipeDisplay,
        val groupId: Int,
        val categoryId: Int,
        val ingredients: List<IdSet>?,
        val flags: Int,
        val replace: Boolean,
    )

    companion object {
        private val warned = java.util.concurrent.atomic.AtomicBoolean()
    }
}
