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

package org.openblock.data.entities.block.container.storage

import org.openblock.data.entities.block.BlockEntityFactory
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.registries.blocks.types.entity.storage.EnderChestBlock
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.data.world.positions.BlockPosition
import org.openblock.gui.rendering.RenderContext
import org.openblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.openblock.gui.rendering.chunk.entities.renderer.storage.chest.SingleChestRenderer
import org.openblock.protocol.network.session.play.PlaySession

class EnderChestBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : StorageBlockEntity(session, position, state) {
    private var renderer: SingleChestRenderer? = null

    override fun update(state: BlockState) {
        assert(state.block is EnderChestBlock)
        super.update(state)
    }

    override fun createRenderer(context: RenderContext): BlockEntityRenderer? {
        val model = context.models.skeletal[SingleChestRenderer.EnderChest.NAME] ?: return null
        this.renderer = SingleChestRenderer(this, context, state, position, model)

        if (viewing > 0) {
            renderer?.open()
        }

        return renderer
    }

    override fun onOpen() {
        super.onOpen()
        renderer?.open()
    }

    override fun onClose() {
        super.onClose()
        renderer?.close()
    }

    companion object : BlockEntityFactory<EnderChestBlockEntity> {
        override val identifier = minecraft("ender_chest")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = EnderChestBlockEntity(session, position, state)
    }
}
