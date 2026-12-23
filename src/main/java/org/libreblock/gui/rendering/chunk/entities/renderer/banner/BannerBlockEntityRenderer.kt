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
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType

class BannerBlockEntityRenderer(
    override val entity: BannerBlockEntity,
    private val context: RenderContext,
) : BlockEntityRenderer {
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
        val matrix = MMat4f().apply { translateAssign(origin()) } * blockMatrix()
        val poses = poses()
        draw(body, matrix, emptyMap(), ChatColors.WHITE.rgb())
        draw(flag, matrix, poses, ChatColors.WHITE.rgb())
        val baseColor = BlockEntityRenderLogic.bannerColor(entity.state.block.identifier.path) ?: DyeColors.WHITE
        draw(baseLayer, matrix, poses, BlockEntityRenderLogic.rgb(BlockEntityRenderLogic.dyeTint(baseColor)), pattern = true)
        for (layer in layers()) {
            val texture = if (layer.pass == null) {
                val textures = context.textures.static
                val atlas = TextureAtlasType.BANNER_PATTERNS
                val base = textures.spriteOrMissing(atlas, BANNER_PATTERN_BASE) ?: continue
                val sprite = textures.spriteOrMissing(atlas, layer.sprite) ?: continue
                WornHead.skinOverride(sprite, base)
            } else null
            draw(layer.pass ?: baseLayer, matrix, poses, layer.tint, pattern = true, texture = texture)
        }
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

    private fun draw(pass: Pass, matrix: MMat4f, poses: Map<String, CodeModelRenderer.PartPose>, tint: RGBColor, pattern: Boolean = false, texture: SkeletalInstance.TextureOverride? = null) {
        pass.instance.matrix.set(matrix.unsafe)
        pass.instance.updateModel(pass.definition, poses)
        pass.instance.draw(light, tint, texture = texture, perFace = false, pattern = pattern, solid = !pattern)
    }

    private fun pass(name: ResourceLocation, definition: BlockEntityModel): Pass =
        passOrNull(name, definition) ?: throw IllegalStateException("Missing banner model $name")

    private fun passOrNull(name: ResourceLocation, definition: BlockEntityModel): Pass? {
        val baked = context.models.skeletal[name] ?: return null
        return Pass(baked.createInstance(context), definition)
    }

    private data class Pass(val instance: SkeletalInstance, val definition: BlockEntityModel)
    private data class TintedPass(val pass: Pass?, val sprite: ResourceLocation, val tint: RGBColor)
}

private val BANNER_PATTERN_BASE = minecraft("entity/banner/base")
