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

package org.libreblock.data.container.types

import org.libreblock.data.container.Container
import org.libreblock.data.container.InventorySynchronizedContainer
import org.libreblock.data.container.PlayerSlots
import org.libreblock.data.container.sections.RangeSection
import org.libreblock.data.registries.containers.ContainerFactory
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession

@Deprecated("Its unknown")
class UnknownContainer(
    session: PlaySession,
    type: ContainerType,
    title: ChatComponent? = null,
    id: Int,
) : Container(session, type, title, id) {


    companion object : ContainerFactory<Container> {
        override val identifier = minecraft("container")

        override fun build(session: PlaySession, type: ContainerType, title: ChatComponent?, slots: Int, id: Int): Container {
            val base = PlayerSlots.base(type.identifier) ?: return UnknownContainer(session, type, title, id)
            return InventorySynchronizedContainer(session, type, title, RangeSection(base, PlayerInventory.MAIN_SLOTS), id = id)
        }
    }
}
