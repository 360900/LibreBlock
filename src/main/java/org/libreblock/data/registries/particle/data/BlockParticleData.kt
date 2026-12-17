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
package org.libreblock.data.registries.particle.data

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

class BlockParticleData(val blockState: BlockState?, type: ParticleType) : ParticleData(type) {
    override fun toString(): String {
        return "$type: $blockState"
    }

    companion object : ParticleDataFactory<BlockParticleData> {
        override fun read(buffer: PlayInByteBuffer, type: ParticleType): BlockParticleData {
            val id = buffer.readVarInt()
            val registry = buffer.session.registries.blockState
            val state = registry.strict(id)
            val blockState = if (id == ProtocolDefinition.AIR_ID) null else state ?: registry.forceGet(id)
            return BlockParticleData(blockState, type)
        }
    }
}
