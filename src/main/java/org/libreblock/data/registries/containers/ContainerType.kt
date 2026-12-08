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
package org.libreblock.data.registries.containers

import org.libreblock.data.container.Container
import org.libreblock.data.container.types.UnknownContainer
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.registry.codec.IdentifierCodec

data class ContainerType(
    override val identifier: ResourceLocation,
    val factory: ContainerFactory<out Container>,
) : RegistryItem() {

    override fun toString() = identifier.toString()

    companion object : IdentifierCodec<ContainerType> {
        override fun deserialize(registries: Registries?, identifier: ResourceLocation, data: Map<String, Any>): ContainerType {
            return ContainerType(
                identifier = identifier,
                factory = DefaultContainerFactories[identifier] ?: UnknownContainer,
            )
        }
    }
}
