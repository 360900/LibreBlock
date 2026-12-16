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
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.container.storage.StorageBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel

class ChestBlockEntityRenderer(
    override val entity: StorageBlockEntity,
    context: RenderContext,
) : CodeModelRenderer<StorageBlockEntity>(entity, context, entity.position, BlockEntityRenderLogic.chestModel(type(entity)), model(context, entity)) {

    override fun buildMatrix(matrix: MMat4f) {
        matrix.translateAssign(cameraPosition() + Vec3f(0.5f, 0.0f, 0.5f))
        matrix.rotateYAssign(Math.toRadians(-BlockEntityRenderLogic.chestFacingY(entity.state.getFacing()).toDouble()).toFloat())
        matrix.translateAssign(Vec3f(-0.5f, 0.0f, -0.5f))
    }

    override fun texture() = SpecialModel.sprite(BlockEntityRenderLogic.chestSprite(material(entity), type(entity)))

    override fun partPoses() = mapOf(
        "lid" to PartPose(rotation = Vec3f(BlockEntityRenderLogic.chestAngle(openness(), true), 0.0f, 0.0f)),
    )

    override fun draw() {
        val other = neighbour()
        val light = this.light
        if (other != null) this.light = BlockEntityRenderLogic.combineLight(light, BlockEntityRenderSystem.of(context).light(other.position))
        super.draw()
        this.light = light
    }

    private fun openness(): Float {
        val own = openness(entity)
        return neighbour()?.let { maxOf(own, openness(it)) } ?: own
    }

    private fun openness(entity: StorageBlockEntity) = entity.previousOpenness + (entity.openness - entity.previousOpenness) * partial

    /** The other half of a double chest: a horizontal neighbour of the same block, facing and the opposite type. */
    private fun neighbour(): StorageBlockEntity? {
        val type = type(entity)
        if (type == ChestTypes.SINGLE) return null
        val facing = entity.state.getFacing()
        val world = entity.session.world
        for (direction in Directions.SIDES) {
            if (direction.axis == facing.axis) continue
            val other = world.getBlockEntity(entity.position + direction) as? StorageBlockEntity ?: continue
            if (other.state.block != entity.state.block || other.state.getFacing() != facing) continue
            val otherType = type(other)
            if (otherType != ChestTypes.SINGLE && otherType != type) return other
        }
        return null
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
                    else -> "unaffected"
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
