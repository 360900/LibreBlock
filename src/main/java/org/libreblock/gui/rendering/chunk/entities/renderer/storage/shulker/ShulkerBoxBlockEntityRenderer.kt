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

package org.libreblock.gui.rendering.chunk.entities.renderer.storage.shulker

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.types.properties.DyedBlock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel

class ShulkerBoxBlockEntityRenderer(
    override val entity: ShulkerBoxBlockEntity,
    context: RenderContext,
) : CodeModelRenderer<ShulkerBoxBlockEntity>(
    entity, context, entity.position, BlockEntityModels.SHULKER,
    model(context, entity),
) {
    private var progress = Float.NaN
    private var poses: Map<String, PartPose> = emptyMap()

    override fun buildMatrix(matrix: MMat4f) {
        matrix.translateAssign(cameraPosition() + Vec3f(0.5f, 0.5f, 0.5f))
        matrix.scaleAssign(0.9995f)
        val orientation = BlockEntityRenderLogic.shulkerFacing(entity.state.getFacing())
        matrix.rotateXAssign(orientation.x)
        matrix.rotateYAssign(orientation.y)
        matrix.rotateZAssign(orientation.z)
        matrix.scaleAssign(1.0f, -1.0f, -1.0f)
        matrix.translateAssign(0.0f, -1.0f, 0.0f)
    }

    override fun texture() = SpecialModel.sprite(BlockEntityRenderLogic.shulkerSprite(color(entity)))

    /** Kept while the lid does not move. */
    override fun partPoses(): Map<String, PartPose> {
        val progress = entity.animation.let { BlockEntityRenderLogic.shulkerProgress(it.previousProgress, it.progress, partial) }
        if (progress.toRawBits() != this.progress.toRawBits()) {
            this.progress = progress
            poses = mapOf(
                "lid" to PartPose(
                    rotation = Vec3f(0.0f, Math.toRadians((270.0f * progress).toDouble()).toFloat(), 0.0f),
                    translation = Vec3f(0.0f, -8.0f * progress, 0.0f),
                ),
            )
        }
        return poses
    }

    companion object {
        fun color(entity: ShulkerBoxBlockEntity): DyeColors? = (entity.state.block as? DyedBlock)?.color

        fun model(context: RenderContext, entity: ShulkerBoxBlockEntity): BakedSkeletalModel =
            context.models.skeletal[BlockEntityModelRegistry.shulker(color(entity))]
                ?: throw IllegalStateException("Missing shulker model")
    }
}
