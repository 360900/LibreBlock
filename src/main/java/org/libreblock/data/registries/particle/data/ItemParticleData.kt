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
package org.libreblock.data.registries.particle.data

import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.readItemStackTemplate

class ItemParticleData(val template: ItemStackTemplate, val stack: ItemStack?, type: ParticleType) : ParticleData(type) {

    override fun toString(): String {
        return "$type: $template"
    }

    companion object : ParticleDataFactory<ItemParticleData> {

        override fun read(buffer: PlayInByteBuffer, type: ParticleType) = fromTemplate(buffer.session, type, buffer.readItemStackTemplate())

        fun fromTemplate(session: PlaySession, type: ParticleType, template: ItemStackTemplate): ItemParticleData {
            val item = session.registries.item[template.item]
            val stack = if (template.count > 0) ItemStackUtil.of(item, template.count, session, template.components) else null
            return ItemParticleData(template, stack, type)
        }
    }
}
