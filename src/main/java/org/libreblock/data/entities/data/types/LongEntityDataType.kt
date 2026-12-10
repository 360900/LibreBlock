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

package org.libreblock.data.entities.data.types

import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

object LongEntityDataType : EntityDataType<Long> {

    override fun read(buffer: PlayInByteBuffer): Long {
        var result = 0L
        for (index in 0 until 10) {
            val read = buffer.readUnsignedByte()
            result = result or ((read and 0x7F).toLong() shl (7 * index))
            if (read and 0x80 == 0) return result
        }
        throw IllegalArgumentException("VarLong is too big")
    }
}
