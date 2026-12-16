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

package org.libreblock.gui.rendering.chunk.entities.renderer.golem

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.block.CopperGolemStatueBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel

class CopperGolemStatueRenderer(
    override val entity: CopperGolemStatueBlockEntity,
    context: RenderContext,
) : CodeModelRenderer<CopperGolemStatueBlockEntity>(entity, context, entity.position, BlockEntityModelRegistry.poseDefinition(pose(entity), oxidation(entity)), model(context, entity)) {
    override fun buildMatrix(matrix: MMat4f) {
        matrix.translateAssign(cameraPosition() + Vec3f(0.5f, 0.0f, 0.5f))
        matrix.rotateYAssign(BlockEntityRenderLogic.golemAngle(entity.state.getFacing()))
    }

    override fun texture() = BlockStateForms.golemTexture(entity.state.block.identifier.path)

    companion object {
        fun oxidation(entity: CopperGolemStatueBlockEntity): String {
            val path = entity.state.block.identifier.path
            return when {
                path.contains("oxidized") -> "oxidized"
                path.contains("weathered") -> "weathered"
                path.contains("exposed") -> "exposed"
                else -> "unaffected"
            }
        }

        const val POSE = "copper_golem_pose"

        fun pose(entity: CopperGolemStatueBlockEntity) = pose(entity.state)

        /** The statue pose of the 26.4 `copper_golem_pose` property (data/block-states, Property domains; rendering/block-entity-models behavior 92). */
        fun pose(state: BlockState) = state.properties.entries.firstOrNull { it.key.name == POSE }?.value?.toString()?.lowercase() ?: "standing"

        fun model(context: RenderContext, entity: CopperGolemStatueBlockEntity): BakedSkeletalModel =
            context.models.skeletal[BlockEntityModelRegistry.golem(pose(entity), oxidation(entity))]
                ?: throw IllegalStateException("Missing copper golem statue model")
    }
}
