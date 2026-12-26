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

package org.libreblock.gui.rendering.chunk.entities.renderer.banner

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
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
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.skeletal.SkeletalBatch
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType

class BannerBlockEntityRenderer(
    override val entity: BannerBlockEntity,
    private val context: RenderContext,
) : BatchedBlockEntityRenderer {
    private val wall = entity.state.getOrNull(BlockProperties.ROTATION) == null
    private val bodyDefinition = if (wall) BlockEntityModels.BANNER_WALL else BlockEntityModels.BANNER_STANDING
    private val flagDefinition = if (wall) BlockEntityModels.BANNER_FLAG_WALL else BlockEntityModels.BANNER_FLAG_STANDING
    private val body = pass(BlockEntityModelRegistry.bannerBody(wall), bodyDefinition)
    private val flag = pass(BlockEntityModelRegistry.bannerFlagBase(wall), flagDefinition)
    private val baseLayer = pass(BlockEntityModelRegistry.bannerFlag(wall, "base"), flagDefinition)
    private var patterns: List<BannerBlockEntity.Layer>? = null
    private var layers = emptyList<TintedPass>()

    private var light = LightLevel.MAX

    override fun update(light: LightLevel) {
        this.light = light
    }

    override fun load() = Unit
    override fun unload() = Unit
    override fun drop() = Unit

    override fun draw() {
        val batch = context.skeletal.blockEntityBatch
        val matrix = MMat4f().apply { translateAssign(origin()) } * blockMatrix()
        val poses = poses()
        body.instance.matrix.set(matrix.unsafe)
        body.instance.updateModel(bodyDefinition, emptyMap())
        if (!batch.submit(solidMaterial(body), body.instance, body.packed, light, ChatColors.WHITE.rgb())) {
            body.instance.draw(light, ChatColors.WHITE.rgb(), perFace = false, solid = true)
        }
        flag.instance.matrix.set(matrix.unsafe)
        flag.instance.updateModel(flagDefinition, poses)
        if (!batch.submit(solidMaterial(flag), flag.instance, flag.packed, light, ChatColors.WHITE.rgb())) {
            flag.instance.draw(light, ChatColors.WHITE.rgb(), perFace = false, solid = true)
        }
        val baseColor = BlockEntityRenderLogic.bannerColor(entity.state.block.identifier.path) ?: DyeColors.WHITE
        val baseTint = BlockEntityRenderLogic.rgb(BlockEntityRenderLogic.dyeTint(baseColor))
        val baseSource = if (batch.active) flagPose(baseLayer, matrix, poses) else null
        if (baseSource == null || !batch.submit(patternMaterial(baseLayer), baseSource, baseLayer.packed, light, baseTint)) {
            drawPattern(baseLayer, matrix, poses, baseTint)
        }
        for ((index, layer) in layers().withIndex()) {
            val material = layerMaterial(layer) ?: continue
            val pass = layer.pass ?: baseLayer
            val source = if (!batch.active) null else if (pass === baseLayer) baseSource else flagPose(pass, matrix, poses)
            if (source == null || !batch.submit(material, source, layer.packed, light, layer.tint, order = index + 1)) {
                val texture = material.texture?.let { SkeletalInstance.TextureOverride(it, material.scale!!, material.offset!!) }
                drawPattern(pass, matrix, poses, layer.tint, texture)
            }
        }
    }

    private fun flagPose(pass: Pass, matrix: MMat4f, poses: Map<String, CodeModelRenderer.PartPose>): SkeletalInstance {
        val model = pass.instance.model
        val flag = flag.instance.model
        if (model.transformCount == flag.transformCount && model.transform == flag.transform) return this.flag.instance
        pass.instance.matrix.set(matrix.unsafe)
        pass.instance.updateModel(pass.definition, poses)
        return pass.instance
    }

    private fun drawPattern(pass: Pass, matrix: MMat4f, poses: Map<String, CodeModelRenderer.PartPose>, tint: RGBColor, texture: SkeletalInstance.TextureOverride? = null) {
        pass.instance.matrix.set(matrix.unsafe)
        pass.instance.updateModel(pass.definition, poses)
        pass.instance.draw(light, tint, texture = texture, perFace = false, pattern = true)
    }

    /** Patterns can arrive in a block entity data update after the renderer was created. */
    private fun layers(): List<TintedPass> {
        val patterns = entity.patterns.take(16)
        if (patterns == this.patterns) return layers
        this.patterns = patterns
        layers = patterns.map { layer ->
            val pass = passOrNull(BlockEntityModelRegistry.bannerFlag(wall, layer.pattern), flagDefinition)
            TintedPass(pass, BlockEntityRenderLogic.bannerPatternSprite(layer.pattern), BlockEntityRenderLogic.rgb(BlockEntityRenderLogic.dyeTint(layer.color)))
        }
        return layers
    }

    /** The body and the flag, with the swaying flag of this frame. */
    override fun crumbling(): List<BlockEntityRenderer.Crumbling> {
        val matrix = blockMatrix().unsafe
        val order = minOf(entity.patterns.size, 16) + 2
        return listOf(BlockEntityRenderer.Crumbling(bodyDefinition, matrix, order = order), BlockEntityRenderer.Crumbling(flagDefinition, matrix, poses(), order = order))
    }

    private fun origin(): Vec3f {
        val camera = context.camera.offset.offset
        return Vec3f(entity.position.x - camera.x, entity.position.y - camera.y, entity.position.z - camera.z)
    }

    private fun blockMatrix() = MMat4f().apply {
        translateAssign(Vec3f(0.5f, 0.0f, 0.5f))
        val angle = if (wall) BlockEntityRenderLogic.bannerWallAngle(entity.state.getFacing()) else BlockEntityRenderLogic.bannerAngle(entity.state.getOrNull(BlockProperties.ROTATION) ?: 0)
        rotateYAssign(-angle)
        scaleAssign(0.6666667f, -0.6666667f, -0.6666667f)
    }

    private fun poses(): Map<String, CodeModelRenderer.PartPose> {
        val phase = BlockEntityRenderLogic.bannerPhase(entity.position.x, entity.position.y, entity.position.z, entity.session.world.time.age, BlockEntityRenderSystem.of(context).partial)
        return mapOf("flag" to CodeModelRenderer.PartPose(rotation = Vec3f(BlockEntityRenderLogic.bannerFlagXRotation(phase), 0.0f, 0.0f)))
    }

    private fun pass(name: ResourceLocation, definition: BlockEntityModel): Pass =
        passOrNull(name, definition) ?: throw IllegalStateException("Missing banner model $name")

    private fun passOrNull(name: ResourceLocation, definition: BlockEntityModel): Pass? {
        val baked = context.models.skeletal[name] ?: return null
        return Pass(baked.createInstance(context), definition)
    }

    private fun solidMaterial(pass: Pass): SkeletalBatch.Material =
        pass.solid ?: BlockEntitySkeletalBatch.material(pass.instance, solid = true).also { pass.solid = it }

    private fun patternMaterial(pass: Pass): SkeletalBatch.Material =
        pass.pattern ?: BlockEntitySkeletalBatch.material(pass.instance, pattern = true).also { pass.pattern = it }

    private fun layerMaterial(layer: TintedPass): SkeletalBatch.Material? {
        val pass = layer.pass
        if (pass != null) return layer.material ?: patternMaterial(pass).also { layer.material = it }
        val textures = context.textures.static
        val atlas = TextureAtlasType.BANNER_PATTERNS
        val base = textures.spriteOrMissing(atlas, BANNER_PATTERN_BASE) ?: return null
        val sprite = textures.spriteOrMissing(atlas, layer.sprite) ?: return null
        val texture = WornHead.skinOverride(sprite, base)
        val cached = layer.material
        if (cached != null && cached.texture === texture.texture && cached.scale == texture.scale && cached.offset == texture.offset) return cached
        return BlockEntitySkeletalBatch.material(baseLayer.instance, texture, pattern = true).also { layer.material = it }
    }

    private class Pass(val instance: SkeletalInstance, val definition: BlockEntityModel) {
        var solid: SkeletalBatch.Material? = null
        var pattern: SkeletalBatch.Material? = null
        val packed = PackedInstance()
    }

    private class TintedPass(val pass: Pass?, val sprite: ResourceLocation, val tint: RGBColor) {
        var material: SkeletalBatch.Material? = null
        val packed = PackedInstance()
    }
}

private val BANNER_PATTERN_BASE = minecraft("entity/banner/base")
