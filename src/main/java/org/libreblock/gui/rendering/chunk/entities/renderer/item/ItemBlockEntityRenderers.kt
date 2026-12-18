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
package org.libreblock.gui.rendering.chunk.entities.renderer.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BrushableBlockEntity
import org.libreblock.data.entities.block.CampfireBlockEntity
import org.libreblock.data.entities.block.ShelfBlockEntity
import org.libreblock.data.entities.block.vault.VaultBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.MeshBlockEntityRenderer
import org.libreblock.gui.rendering.models.item.ShelfItemOwner
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions

private fun rad(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()

private fun MeshBlockEntityRenderer.ItemMesh.place(matrix: MMat4f) = (matrix * placement).unsafe

private fun ItemStack?.present() = this != null && count > 0

class CampfireBlockEntityRenderer(entity: CampfireBlockEntity, context: RenderContext) : MeshBlockEntityRenderer<CampfireBlockEntity>(entity, context) {

    override fun draw(system: BlockEntityRenderSystem) {
        val facing = entity.state.getFacing()
        for ((slot, stack) in entity.items.withIndex()) {
            if (!stack.present()) continue
            val item = item(slot, stack!!, DisplayPositions.FIXED, seed = BlockEntityRenderLogic.campfireSeed(entity.position, slot)) ?: continue
            val direction = BlockEntityRenderLogic.campfireDirection(slot, facing)
            val matrix = cameraMatrix()
            matrix.translateAssign(Vec3f(0.5f, 0.44921875f, 0.5f))
            matrix.rotateYAssign(rad(-BlockEntityRenderLogic.chestFacingY(direction)))
            matrix.rotateXAssign(rad(90.0f))
            matrix.translateAssign(Vec3f(-0.3125f, -0.3125f, 0.0f))
            matrix.scaleAssign(0.375f)
            drawItem(item, item.place(matrix), light)
        }
    }
}

class BrushableBlockEntityRenderer(entity: BrushableBlockEntity, context: RenderContext) : MeshBlockEntityRenderer<BrushableBlockEntity>(entity, context) {

    override fun draw(system: BlockEntityRenderSystem) {
        val dust = entity.dusted()
        val hit = entity.hitDirection ?: return
        val stack = entity.item
        if (dust <= 0 || !stack.present()) return
        val item = item("item", stack!!, DisplayPositions.FIXED) ?: return
        val matrix = cameraMatrix()
        matrix.translateAssign(Vec3f(0.0f, 0.5f, 0.0f))
        matrix.translateAssign(BlockEntityRenderLogic.brushableOffset(dust, hit))
        matrix.rotateYAssign(rad(BlockEntityRenderLogic.brushableRotation(hit)))
        matrix.scaleAssign(0.5f)
        drawItem(item, item.place(matrix), BlockEntityRenderLogic.brushableLight(entity.state, system.light(entity.position + hit)))
    }
}

class ShelfBlockEntityRenderer(entity: ShelfBlockEntity, context: RenderContext) : MeshBlockEntityRenderer<ShelfBlockEntity>(entity, context) {
    private val owner = ShelfItemOwner(entity)

    override fun draw(system: BlockEntityRenderSystem) {
        val yaw = BlockEntityRenderLogic.shelfYaw(entity.state.getFacing())
        for ((slot, stack) in entity.items.withIndex()) {
            if (!stack.present()) continue
            val item = item(slot, stack!!, DisplayPositions.ON_SHELF, owner, BlockEntityRenderLogic.shelfSeed(entity.position, slot)) ?: continue
            val matrix = cameraMatrix()
            matrix.translateAssign(Vec3f(0.5f, 0.5f, 0.5f))
            matrix.rotateYAssign(rad(yaw))
            matrix.translateAssign(BlockEntityRenderLogic.shelfOffset(slot, entity.alignToBottom))
            matrix.scaleAssign(0.25f)
            matrix.translateAssign(Vec3f(0.0f, BlockEntityRenderLogic.shelfItemY(entity.alignToBottom, item.min.y, item.max.y), 0.0f))
            drawItem(item, item.place(matrix), light)
        }
    }
}

class VaultBlockEntityRenderer(entity: VaultBlockEntity, context: RenderContext) : MeshBlockEntityRenderer<VaultBlockEntity>(entity, context) {

    override fun draw(system: BlockEntityRenderSystem) {
        val stack = entity.shared.displayItem
        if (!stack.present()) return
        val item = item("item", stack!!, DisplayPositions.GROUND) ?: return
        val base = cameraMatrix()
        base.translateAssign(Vec3f(0.5f, 0.4f, 0.5f))
        base.rotateYAssign(rad(entity.drawn(system.partial)))
        val offsets = BlockEntityRenderLogic.clusterOffsets(BlockEntityRenderLogic.vaultAmount(stack.count), item.max.z - item.min.z, entity.jitterSeed().toLong())
        for (offset in offsets) {
            val matrix = MMat4f(base)
            matrix.translateAssign(offset)
            drawItem(item, item.place(matrix), light)
        }
    }
}

