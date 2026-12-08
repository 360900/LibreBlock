/*
 * OpenBlock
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

package org.openblock.data.registries.blocks.entites

import org.openblock.data.entities.block.BlockEntity
import org.openblock.data.entities.block.BlockEntityFactory
import org.openblock.data.entities.block.DefaultBlockDataFactory
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.data.registries.registries.Registries
import org.openblock.data.registries.registries.registry.RegistryItem
import org.openblock.data.registries.registries.registry.codec.IdentifierCodec
import org.openblock.data.world.positions.BlockPosition
import org.openblock.protocol.network.session.play.PlaySession

data class BlockEntityType<T : BlockEntity>(
    override val identifier: ResourceLocation,
    val factory: BlockEntityFactory<T>,
) : RegistryItem() {

    fun build(session: PlaySession, position: BlockPosition, state: BlockState): T? {
        return factory.build(session, position, state)
    }

    companion object : IdentifierCodec<BlockEntityType<*>> {

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): BlockEntityType<*>? {
            val factory = DefaultBlockDataFactory[identifier] ?: return null

            return BlockEntityType(
                identifier = identifier,
                factory = factory,
            )
        }
    }
}
