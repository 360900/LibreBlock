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

package org.libreblock.data.registries.blocks.entites

import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.DefaultBlockDataFactory
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

data class BlockEntityType<T : BlockEntity>(
    override val identifier: ResourceLocation,
    val factory: BlockEntityFactory<T>,
) : RegistryItem() {

    fun build(session: PlaySession, position: BlockPosition, state: BlockState): T? {
        return factory.build(session, position, state)
    }

    companion object : IdentifierCodec<BlockEntityType<*>> {

        /** Registers the 26.4 types with their fixed ids (block/entities, Data and identifiers). */
        fun registerDefaults(registry: org.libreblock.data.registries.registries.registry.Registry<BlockEntityType<*>>) {
            var id = 0
            for (factory in DefaultBlockDataFactory) {
                registry.add(id++, BlockEntityType(factory.identifier, factory))
            }
        }

        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): BlockEntityType<*>? {
            val factory = DefaultBlockDataFactory[identifier] ?: return null

            return BlockEntityType(
                identifier = identifier,
                factory = factory,
            )
        }
    }
}
