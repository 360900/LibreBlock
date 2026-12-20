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
package org.libreblock.gui.rendering.chunk.entities.renderer.piston

import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.PistonTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer

class MovingPistonRenderer(entity: PistonBlockEntity, context: RenderContext) : MeshBlockEntityRenderer<PistonBlockEntity>(entity, context) {

    override fun draw(system: BlockEntityRenderSystem) {
        val motion = entity.motion
        val moved = motion.movedState ?: return
        if (moved.isAir()) return
        val progress = BlockEntityRenderLogic.pistonProgress(motion.previousProgress, motion.progress, system.partial)
        val movement = motion.direction
        val source = entity.position - movement
        val plan = BlockEntityRenderLogic.pistonPlan(progress, moved.block.identifier.path == "piston_head", motion.source, motion.extending)

        val drawn = when {
            plan.head -> head(moved, plan.short!!) ?: return
            plan.short != null -> moved.withProperties(BlockProperties.PISTON_SHORT to plan.short)
            else -> moved
        }
        val matrix = cameraMatrix()
        matrix.translateAssign(BlockEntityRenderLogic.pistonOffset(motion.facing, progress, motion.extending))
        blockMesh("moved", drawn, source)?.let { drawBlock(it, matrix.unsafe, BlockEntityRenderLogic.pistonLight(source, system::light), drawn.settings, drawn.cutout) }

        if (!plan.base) return
        val base = moved.withProperties(BlockProperties.PISTON_EXTENDED to true)
        val lookup = source + movement
        blockMesh("base", base, lookup, source)?.let { drawBlock(it, cameraMatrix().unsafe, BlockEntityRenderLogic.pistonLight(lookup, system::light), base.settings, base.cutout) }
    }

    private val BlockState.settings get() = BlockEntityRenderLogic.pistonSettings(block.model ?: model)
    private val BlockState.cutout get() = BlockEntityRenderLogic.pistonCutout(block.model ?: model)

    private fun head(moved: BlockState, short: Boolean): BlockState? {
        val block = context.requireSession().registries.block[HEAD] ?: return null
        val type = if (moved.block.identifier.path == "sticky_piston") PistonTypes.STICKY else PistonTypes.NORMAL
        return block.states.withProperties(
            BlockProperties.PISTON_TYPE to type,
            BlockProperties.FACING to moved[BlockProperties.FACING],
            BlockProperties.PISTON_SHORT to short,
        )
    }

    private companion object {
        val HEAD = org.libreblock.data.registries.identified.Namespaces.minecraft("piston_head")
    }
}
