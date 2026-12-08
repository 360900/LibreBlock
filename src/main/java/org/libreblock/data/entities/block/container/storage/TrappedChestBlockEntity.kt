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

package org.libreblock.data.entities.block.container.storage

import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest.DoubleChestRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest.SingleChestRenderer
import org.libreblock.protocol.network.session.play.PlaySession

class TrappedChestBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : ChestBlockEntity(session, position, state) {

    override fun getSingleModel() = SingleChestRenderer.TrappedChest.NAME
    override fun getDoubleModel() = DoubleChestRenderer.TrappedChest.NAME

    companion object : BlockEntityFactory<TrappedChestBlockEntity> {
        override val identifier = minecraft("trapped_chest")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = TrappedChestBlockEntity(session, position, state)
    }
}
