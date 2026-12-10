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

package org.libreblock.data.entities.block.container.storage

import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.ShapeContext
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.entity.storage.ShulkerBoxBlock
import org.libreblock.data.registries.blocks.types.properties.DyedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.shulker.ShulkerBoxRenderer
import org.libreblock.protocol.network.session.play.PlaySession

class ShulkerBoxBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : StorageBlockEntity(session, position, state, 27) {
    private var renderer: ShulkerBoxRenderer? = null

    enum class Status { CLOSED, OPENING, OPENED, CLOSING }

    var status: Status = Status.CLOSED
        private set
    var progress: Float = 0.0f
        private set
    var previousProgress: Float = 0.0f
        private set

    override fun update(state: BlockState) {
        assert(state.block is ShulkerBoxBlock)
        super.update(state)
    }

    override fun createRenderer(context: RenderContext): BlockEntityRenderer? {
        val block = state.block
        val name = when {
            block is DyedBlock -> ShulkerBoxRenderer.NAME_COLOR[block.color.ordinal]
            else -> ShulkerBoxRenderer.NAME
        }
        val model = context.models.skeletal[name] ?: return null
        this.renderer = ShulkerBoxRenderer(this, context, state, position, model)

        return this.renderer
    }

    override fun onOpen() {
        super.onOpen()
        status = Status.OPENING
    }

    override fun onClose() {
        super.onClose()
        status = Status.CLOSING
    }

    override fun tick() {
        previousProgress = progress
        when (status) {
            Status.CLOSED -> progress = 0.0f
            Status.OPENING -> {
                progress += 0.1f
                if (progress >= 1.0f) {
                    progress = 1.0f
                    status = Status.OPENED
                }
            }

            Status.OPENED -> progress = 1.0f
            Status.CLOSING -> {
                progress -= 0.1f
                if (progress <= 0.0f) {
                    progress = 0.0f
                    status = Status.CLOSED
                }
            }
        }
    }

    private fun shape(context: ShapeContext): Shape? = BlockShapes[state.block.identifier]?.collision(state.shapeProperties(), context = context)

    fun getCollisionShape(): Shape? = shape(ShapeContext(lid = progress.toDouble()))
    fun getOutlineShape(): Shape? = BlockShapes[state.block.identifier]?.outline(state.shapeProperties(), context = ShapeContext(lid = progress.toDouble()))

    companion object : BlockEntityFactory<ShulkerBoxBlockEntity> {
        override val identifier = minecraft("shulker_box")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = ShulkerBoxBlockEntity(session, position, state)
    }
}
