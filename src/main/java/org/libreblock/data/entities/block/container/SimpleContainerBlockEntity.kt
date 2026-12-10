/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.block.container

import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

open class SimpleContainerBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState, slots: Int) : ContainerBlockEntity(session, position, state, slots)

/** A container type whose only client state is the shared container data. */
class SimpleContainerFactory(
    override val identifier: ResourceLocation,
    private val slots: Int,
) : BlockEntityFactory<SimpleContainerBlockEntity> {
    override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SimpleContainerBlockEntity(session, position, state, slots)
}
