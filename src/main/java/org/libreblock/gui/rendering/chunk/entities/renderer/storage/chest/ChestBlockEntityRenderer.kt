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

package org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.time.DateUtil
import org.libreblock.data.entities.block.container.storage.StorageBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel

class ChestBlockEntityRenderer(
    override val entity: StorageBlockEntity,
    context: RenderContext,
) : CodeModelRenderer<StorageBlockEntity>(entity, context, entity.position, BlockEntityRenderLogic.chestModel(type(entity)), model(context, entity)) {

    override fun buildMatrix(matrix: MMat4f) {
        matrix.translateAssign(cameraPosition() + Vec3f(0.5f, 0.0f, 0.5f))
        matrix.rotateYAssign(Math.toRadians(-BlockEntityRenderLogic.chestFacingY(entity.state.getFacing()).toDouble()).toFloat())
    }

    override fun partPoses() = mapOf(
        "lid" to PartPose(rotation = Vec3f(BlockEntityRenderLogic.chestAngle(openness(), true), 0.0f, 0.0f)),
    )

    private fun openness(): Float {
        val partial = 0.0f
        return entity.previousOpenness + (entity.openness - entity.previousOpenness) * partial
    }

    companion object {
        fun type(entity: StorageBlockEntity): ChestTypes = entity.state.getOrNull(BlockProperties.CHEST_TYPE) ?: ChestTypes.SINGLE

        fun material(entity: StorageBlockEntity): BlockEntityRenderLogic.ChestMaterial {
            val path = entity.state.block.identifier.path
            if (path == "ender_chest") return BlockEntityRenderLogic.ChestMaterial.ENDER
            if (path.contains("copper_chest")) {
                val oxidation = when {
                    path.contains("oxidized") -> "oxidized"
                    path.contains("weathered") -> "weathered"
                    path.contains("exposed") -> "exposed"
                    else -> null
                }
                return BlockEntityRenderLogic.chestMaterial(oxidation, false, false, false)
            }
            return BlockEntityRenderLogic.chestMaterial(null, false, path == "trapped_chest", DateUtil.christmas)
        }

        fun model(context: RenderContext, entity: StorageBlockEntity): BakedSkeletalModel =
            context.models.skeletal[BlockEntityModelRegistry.chest(material(entity), type(entity))]
                ?: throw IllegalStateException("Missing chest model for ${entity.state.block.identifier}")
    }
}
