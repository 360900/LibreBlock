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

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

object OptionalBlockStateEntityDataType : EntityDataType<BlockState> {

    /** `0` is absent; any other id is present, through the lenient lookup: an unknown one is the air state, never `null`. */
    override fun read(buffer: PlayInByteBuffer): BlockState? {
        val id = buffer.readVarInt()
        if (id == 0) return null
        val registry = buffer.session.registries.blockState
        return registry.getOrNull(id) ?: registry.forceGet(0)
    }
}
