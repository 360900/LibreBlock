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

package org.libreblock.gui.rendering.chunk.entities.renderer.bell

import org.libreblock.data.entities.block.BellBlockEntity
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel

class BellBlockEntityRenderer(
    override val entity: BellBlockEntity,
    context: RenderContext,
) : CodeModelRenderer<BellBlockEntity>(entity, context, entity.position, BlockEntityModels.BELL, model(context)) {
    override fun solid() = true

    override fun partPoses(): Map<String, PartPose> = mapOf(
        "body" to PartPose(rotation = BlockEntityRenderLogic.bellRotation(entity.ticks + partial, if (entity.shaking) entity.clickDirection else null)),
    )

    companion object {
        fun model(context: RenderContext): BakedSkeletalModel =
            context.models.skeletal[BlockEntityModelRegistry.bell()] ?: throw IllegalStateException("Missing bell model")
    }
}
