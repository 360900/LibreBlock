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
import org.libreblock.data.registries.blocks.types.properties.DyedBlock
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
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance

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
    private val layers = entity.patterns.take(16).mapNotNull { layer ->
        val pass = passOrNull(BlockEntityModelRegistry.bannerFlag(wall, BlockEntityRenderLogic.bannerPatternAsset(layer.pattern)), flagDefinition) ?: return@mapNotNull null
        TintedPass(pass, BlockEntityRenderLogic.rgb(BlockEntityRenderLogic.dyeTint(layer.color)))
    }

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
        matrix.translateAssign(Vec3f(entity.position.x - camera.x, entity.position.y - camera.y, entity.position.z - camera.z) + Vec3f(0.5f, 0.0f, 0.5f))
        val angle = if (wall) BlockEntityRenderLogic.bannerWallAngle(entity.state.getFacing()) else BlockEntityRenderLogic.bannerAngle(entity.state.getOrNull(BlockProperties.ROTATION) ?: 0)
        matrix.rotateYAssign(-angle)
        matrix.scaleAssign(0.6666667f, -0.6666667f, -0.6666667f)

        val phase = BlockEntityRenderLogic.bannerPhase(entity.position.x, entity.position.y, entity.position.z, entity.session.world.time.age, BlockEntityRenderSystem.of(context).partial)
        val poses = mapOf("flag" to CodeModelRenderer.PartPose(rotation = Vec3f(BlockEntityRenderLogic.bannerFlagXRotation(phase), 0.0f, 0.0f)))

        draw(body, matrix, emptyMap(), ChatColors.WHITE.rgb())
        draw(flag, matrix, poses, ChatColors.WHITE.rgb())
        val baseColor = (entity.state.block as? DyedBlock)?.color ?: DyeColors.WHITE
        draw(baseLayer, matrix, poses, BlockEntityRenderLogic.rgb(BlockEntityRenderLogic.dyeTint(baseColor)))
        for (layer in layers) {
            draw(layer.pass, matrix, poses, layer.tint)
        }
    }

    private fun draw(pass: Pass, matrix: MMat4f, poses: Map<String, CodeModelRenderer.PartPose>, tint: RGBColor) {
        pass.instance.matrix.set(matrix.unsafe)
        pass.instance.updateModel(pass.definition, poses)
        pass.instance.draw(light, tint)
    }

    private fun pass(name: ResourceLocation, definition: BlockEntityModel): Pass =
        passOrNull(name, definition) ?: throw IllegalStateException("Missing banner model $name")

    private fun passOrNull(name: ResourceLocation, definition: BlockEntityModel): Pass? {
        val baked = context.models.skeletal[name] ?: return null
        return Pass(baked.createInstance(context), definition)
    }

    private data class Pass(val instance: SkeletalInstance, val definition: BlockEntityModel)
    private data class TintedPass(val pass: Pass, val tint: RGBColor)
}
