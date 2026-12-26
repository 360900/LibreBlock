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

package org.libreblock.gui.rendering.chunk.entities.renderer.book

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.EnchantingTableBlockEntity
import org.libreblock.data.entities.block.container.LecternBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BatchedBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntitySkeletalBatch
import org.libreblock.gui.rendering.chunk.entities.PackedInstance
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance

abstract class BookBlockEntityRenderer(
    override val entity: BlockEntity,
    protected val context: RenderContext,
) : BatchedBlockEntityRenderer {
    private val instance: SkeletalInstance = context.models.skeletal[BlockEntityModelRegistry.book()]!!.createInstance(context)
    private val packed = PackedInstance()
    private val material = BlockEntitySkeletalBatch.material(instance, solid = true)
    private var light = LightLevel.MAX

    protected abstract fun buildMatrix(matrix: MMat4f)

    protected abstract val openness: Float
    protected abstract val flip1: Float
    protected abstract val flip2: Float

    override fun update(light: LightLevel) {
        this.light = light
    }

    override fun load() = Unit
    override fun unload() = Unit
    override fun drop() = Unit

    protected open val visible get() = true

    override fun draw() {
        if (!visible) return
        val matrix = MMat4f()
        buildMatrix(matrix)
        instance.matrix.set(matrix.unsafe)
        instance.updateModel(BlockEntityModels.BOOK, poses())
        if (!context.skeletal.blockEntityBatch.submit(material, instance, packed, light, ChatColors.WHITE.rgb())) {
            instance.draw(light, ChatColors.WHITE.rgb(), solid = true)
        }
    }

    protected open fun poses(): Map<String, CodeModelRenderer.PartPose> = BlockEntityRenderLogic.bookPoses(openness, flip1, flip2)

    override fun crumbling(): List<BlockEntityRenderer.Crumbling> {
        if (!visible) return emptyList()
        val matrix = MMat4f().apply { buildMatrix(this) }
        return listOf(BlockEntityRenderer.Crumbling(BlockEntityModels.BOOK, BlockEntityRenderer.Crumbling.blockSpace(matrix, positionVector()), BlockEntityRenderLogic.bookPoses(openness, flip1, flip2)))
    }

    protected val partial get() = BlockEntityRenderSystem.of(context).partial

    protected fun positionVector(): Vec3f {
        val camera = context.camera.offset.offset
        return Vec3f(entity.position.x - camera.x, entity.position.y - camera.y, entity.position.z - camera.z)
    }
}

class EnchantingTableBookRenderer(entity: EnchantingTableBlockEntity, context: RenderContext) : BookBlockEntityRenderer(entity, context) {
    override fun buildMatrix(matrix: MMat4f) {
        val time = (entity as EnchantingTableBlockEntity).time + partial
        matrix.translateAssign(positionVector() + Vec3f(0.5f, 0.75f, 0.5f))
        matrix.translateYAssign(BlockEntityRenderLogic.bookHeight(time))
        matrix.rotateYAssign((entity as EnchantingTableBlockEntity).bookY(partial))
        matrix.rotateZAssign(Math.toRadians(80.0).toFloat())
    }

    override val openness get() = (entity as EnchantingTableBlockEntity).bookOpenness(partial)
    override val flip1 get() = (entity as EnchantingTableBlockEntity).pageFlip(partial, false)
    override val flip2 get() = (entity as EnchantingTableBlockEntity).pageFlip(partial, true)
}

class LecternBookRenderer(entity: LecternBlockEntity, context: RenderContext) : BookBlockEntityRenderer(entity, context) {
    override fun buildMatrix(matrix: MMat4f) {
        val facing = (entity as LecternBlockEntity).state.getFacing()
        val clockwise = when (facing) {
            org.libreblock.data.direction.Directions.NORTH -> 270.0f
            org.libreblock.data.direction.Directions.EAST -> 0.0f
            org.libreblock.data.direction.Directions.SOUTH -> 90.0f
            else -> 180.0f
        }
        matrix.translateAssign(positionVector() + Vec3f(0.5f, 1.0625f, 0.5f))
        matrix.rotateYAssign(Math.toRadians(-clockwise.toDouble()).toFloat())
        matrix.rotateZAssign(Math.toRadians(67.5).toFloat())
        matrix.translateYAssign(-0.125f)
    }

    override val visible get() = (entity as LecternBlockEntity).state.getOrNull(BlockProperties.LECTERN_BOOK) == true
    override val openness get() = 1.5f
    override val flip1 get() = 0.1f
    override val flip2 get() = 0.9f
    override fun poses() = LECTERN_POSES

    companion object {
        private val LECTERN_POSES = BlockEntityRenderLogic.bookPoses(1.5f, 0.1f, 0.9f)
    }
}
