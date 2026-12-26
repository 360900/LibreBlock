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

package org.libreblock.gui.rendering.chunk.entities.renderer.pot

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BatchedBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.BlockEntitySkeletalBatch
import org.libreblock.gui.rendering.chunk.entities.PackedInstance
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.skeletal.SkeletalBatch
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.textures.TextureUtil.texture

class DecoratedPotBlockEntityRenderer(
    override val entity: DecoratedPotBlockEntity,
    private val context: RenderContext,
) : BatchedBlockEntityRenderer {
    private val base = pass(BlockEntityModelRegistry.potBase(), BlockEntityModels.POT_BASE)!!
    private val sides = arrayOfNulls<Pair<ResourceLocation, Pass>>(BlockEntityRenderLogic.POT_SIDES.size)
    private var light = LightLevel.MAX

    override fun update(light: LightLevel) {
        this.light = light
    }

    override fun load() = Unit
    override fun unload() = Unit
    override fun drop() = Unit

    override fun draw() {
        val camera = context.camera.offset.offset
        val matrix = MMat4f()
        matrix.translateAssign(Vec3f(entity.position.x - camera.x, entity.position.y - camera.y, entity.position.z - camera.z) + Vec3f(0.5f, 0.5f, 0.5f))
        matrix.rotateYAssign(BlockEntityRenderLogic.potFacingAngle(entity.state.getFacing()))
        matrix.translateAssign(Vec3f(-0.5f, -0.5f, -0.5f))
        val wobble = entity.wobbleTransform(entity.session.world.time.age, BlockEntityRenderSystem.of(context).partial)
        if (wobble != null) {
            matrix.translateAssign(Vec3f(0.5f, 0.0f, 0.5f))
            matrix.rotateXAssign(wobble.x)
            matrix.rotateYAssign(wobble.y)
            matrix.rotateZAssign(wobble.z)
            matrix.translateAssign(Vec3f(-0.5f, 0.0f, -0.5f))
        }

        draw(base, matrix)
        for ((index, name) in BlockEntityRenderLogic.potSides(entity).withIndex()) draw(side(index, name), matrix)
    }

    /** Decorations can arrive in a block entity data update after the renderer was created. */
    private fun side(index: Int, name: ResourceLocation): Pass {
        sides[index]?.takeIf { it.first == name }?.let { return it.second }
        val side = BlockEntityRenderLogic.POT_SIDES[index]
        val pass = pass(name, sideDefinition(side)) ?: pass(BlockEntityModelRegistry.potSide(null, side), sideDefinition(side))!!.copy(missing = true)
        sides[index] = Pair(name, pass)
        return pass
    }

    private fun draw(pass: Pass, matrix: MMat4f) {
        pass.instance.matrix.set(matrix.unsafe)
        pass.instance.updateModel(pass.definition)
        val batchMaterial = material(pass)
        if (!context.skeletal.blockEntityBatch.submit(batchMaterial, pass.instance, pass.packed, light, ChatColors.WHITE.rgb())) {
            val texture = batchMaterial.texture?.let { SkeletalInstance.TextureOverride(it, batchMaterial.scale!!, batchMaterial.offset!!) }
            pass.instance.draw(light, ChatColors.WHITE.rgb(), texture = texture, solid = true)
        }
    }

    private fun material(pass: Pass): SkeletalBatch.Material {
        val texture = if (pass.missing) missingTexture() else null
        val cached = pass.material
        if (cached != null && cached.texture === texture?.texture && cached.scale == texture?.scale && cached.offset == texture?.offset) return cached
        return BlockEntitySkeletalBatch.material(pass.instance, texture, solid = true).also { pass.material = it }
    }

    private fun pass(name: ResourceLocation, definition: BlockEntityModel): Pass? {
        val baked = context.models.skeletal[name] ?: return null
        return Pass(baked.createInstance(context), definition)
    }

    /** A pattern without a sprite in the atlas draws the missing texture. */
    private fun missingTexture() = context.textures.static[BlockEntityModelRegistry.BLANK_POT_SIDE.texture()]?.let { WornHead.skinOverride(context.textures.debugTexture, it) }

    private data class Pass(val instance: SkeletalInstance, val definition: BlockEntityModel, val missing: Boolean = false) {
        val packed = PackedInstance()
        var material: SkeletalBatch.Material? = null
    }

    private companion object {
        fun sideDefinition(side: String) = when (side) {
            "back" -> BlockEntityModels.POT_BACK
            "left" -> BlockEntityModels.POT_LEFT
            "right" -> BlockEntityModels.POT_RIGHT
            else -> BlockEntityModels.POT_FRONT
        }
    }
}
