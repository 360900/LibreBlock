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
package org.libreblock.data.registries.particle.data

import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

class ItemParticleData(val stack: ItemStack?, type: ParticleType) : ParticleData(type) {

    override fun toString(): String {
        return "$type: $stack"
    }

    companion object : ParticleDataFactory<ItemParticleData> {

        override fun read(buffer: PlayInByteBuffer, type: ParticleType): ItemParticleData {
            val itemId = if (buffer.versionId < ProtocolVersions.V_17W45A) (buffer.readVarInt() shl 16) or buffer.readVarInt() else buffer.readVarInt()
            val item = buffer.session.registries.item[itemId]

            return ItemParticleData(ItemStackUtil.of(item), type)
        }
    }
}
