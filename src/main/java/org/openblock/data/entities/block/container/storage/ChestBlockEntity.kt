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
import org.openblock.data.registries.blocks.properties.BlockProperties
import org.openblock.data.registries.blocks.properties.ChestTypes
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.registries.identified.Namespaces.minecraft
import org.openblock.data.world.positions.BlockPosition
import org.openblock.gui.rendering.RenderContext
import org.openblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.openblock.gui.rendering.chunk.entities.renderer.storage.chest.ChestRenderer
import org.openblock.gui.rendering.chunk.entities.renderer.storage.chest.DoubleChestRenderer
import org.openblock.gui.rendering.chunk.entities.renderer.storage.chest.SingleChestRenderer
import org.openblock.protocol.network.session.play.PlaySession

open class ChestBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : StorageBlockEntity(session, position, state) {
    private var renderer: ChestRenderer? = null


    override fun createRenderer(context: RenderContext): BlockEntityRenderer? {
        val state = this.state

        val type = state.getOrNull(BlockProperties.CHEST_TYPE)
        this.renderer = when (type) {
            null, ChestTypes.SINGLE -> SingleChestRenderer(this, context, state, position, context.models.skeletal[getSingleModel()] ?: return null)
            ChestTypes.LEFT -> DoubleChestRenderer(this, context, state, position, context.models.skeletal[getDoubleModel()] ?: return null)
            ChestTypes.RIGHT -> null // Optimized: Only the left one is rendered
        }
        if (viewing > 0) {
            renderer?.open()
        }
        return this.renderer
    }

    protected open fun getSingleModel() = SingleChestRenderer.NormalChest.NAME
    protected open fun getDoubleModel() = DoubleChestRenderer.NormalChest.NAME

    override fun onOpen() {
        super.onOpen()
        renderer?.open()
    }

    override fun onClose() {
        super.onClose()
        renderer?.close()
    }

    companion object : BlockEntityFactory<ChestBlockEntity> {
        override val identifier = minecraft("chest")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = ChestBlockEntity(session, position, state)
    }
}
