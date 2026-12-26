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

package org.libreblock.gui.rendering.chunk.entities.renderer.skull

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraUtil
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
import org.libreblock.gui.rendering.models.item.special.SpecialItemModels
import org.libreblock.gui.rendering.skeletal.SkeletalBatch
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState

class SkullBlockEntityRenderer(
    override val entity: SkullBlockEntity,
    private val context: RenderContext,
) : BatchedBlockEntityRenderer {
    private val path = entity.state.block.identifier.path
    private val wall = path.contains("_wall_")
    private val kind = when {
        path.startsWith("wither_skeleton") -> "wither_skeleton"
        path.startsWith("skeleton") -> "skeleton"
        path.startsWith("creeper") -> "creeper"
        path.startsWith("dragon") -> "dragon"
        path.startsWith("piglin") -> "piglin"
        path.startsWith("zombie") -> "zombie"
        else -> "player"
    }
    private val definition = when (kind) {
        "dragon" -> BlockEntityModels.DRAGON_HEAD
        "piglin" -> BlockEntityModels.PIGLIN_HEAD
        "zombie", "player" -> BlockEntityModels.HUMANOID_HEAD
        else -> BlockEntityModels.SKULL
    }
    private val profiled get() = kind == "player" && entity.profile != null
    private var instanceName: ResourceLocation? = null
    private var instance: SkeletalInstance? = null
    private var material: SkeletalBatch.Material? = null
    private val packed = PackedInstance()
    private val skin get() = if (profiled) ProfileSkins.resolve(context, entity.profile) else null
    private var light = LightLevel.MAX

    override fun update(light: LightLevel) {
        this.light = light
    }

    override fun load() = Unit

    override fun unload() = Unit

    override fun drop() = Unit

    override fun draw() {
        val camera = context.camera.offset.offset
        val matrix = MMat4f().apply { translateAssign(Vec3f(entity.position.x - camera.x, entity.position.y - camera.y, entity.position.z - camera.z)) } * blockMatrix()
        val instance = instance()
        val profiled = profiled
        if (usesZOffset(kind, profiled)) {
            val view = context.camera
            val layer = MMat4f(CameraUtil.layering(1.0f, Vec3f(view.view.view.eyePosition - view.offset.offset)))
            instance.matrix.set((layer * matrix).unsafe)
        } else {
            instance.matrix.set(matrix.unsafe)
        }
        instance.updateModel(definition, poses())
        val texture = skinOverride()
        val material = material(instance, profiled, texture)
        if (profiled) {
            BlockEntityRenderSystem.of(context).head(material, instance, packed, light)
        } else if (!context.skeletal.blockEntityBatch.submit(material, instance, packed, light, ChatColors.WHITE.rgb())) {
            instance.draw(light, ChatColors.WHITE.rgb())
        }
    }

    private fun material(instance: SkeletalInstance, profiled: Boolean, texture: SkeletalInstance.TextureOverride?): SkeletalBatch.Material {
        val previous = material
        if (previous != null && previous.mesh === instance.model.mesh && previous.blending == profiled &&
            previous.texture === texture?.texture && previous.scale == texture?.scale && previous.offset == texture?.offset) return previous
        val material = if (profiled) {
            SkeletalBatch.Material(instance, blending = true, glint = 0, texture = texture, decal = false, eyes = false, emissive = false, culled = false)
        } else BlockEntitySkeletalBatch.material(instance)
        this.material = material
        return material
    }

    /** The loaded skin of a player head with a profile, drawn by the same model, shading and pose as the default skin it replaces; null until it loads. */
    fun skinOverride(): SkeletalInstance.TextureOverride? = if (profiled) WornHead.profileSkin(context, WornHead.Skull(kind, entity.profile)) else null

    override fun crumbling(): List<BlockEntityRenderer.Crumbling> {
        val skin = this.skin?.takeIf { it.state == DynamicTextureState.LOADED }
        val texture = crumblingTexture(kind, if (profiled) entity.profile else null)
        return listOf(BlockEntityRenderer.Crumbling(definition, blockMatrix().unsafe, poses(), texture, skin, profiled))
    }

    /** The profile can arrive in a block entity data update after the renderer was created. */
    private fun instance(): SkeletalInstance {
        val name = if (kind == "player") BlockEntityModelRegistry.playerHead(if (profiled) BlockEntityRenderLogic.profileSkinIndex(entity.profile) else BlockEntityRenderLogic.DEFAULT_SKIN) else BlockEntityModelRegistry.skull(kind)
        instance?.takeIf { name == instanceName }?.let { return it }
        instanceName = name
        material = null
        return context.models.skeletal[name]!!.createInstance(context).also { instance = it }
    }

    private fun blockMatrix() = MMat4f().apply {
        if (wall) {
            val facing = entity.state.getFacing()
            val step = facing.vectorf
            translateAssign(Vec3f(0.5f - 0.25f * step.x, 0.25f, 0.5f - 0.25f * step.z))
            rotateYAssign(Math.toRadians(-BlockEntityRenderLogic.chestFacingY(facing.inverted).toDouble()).toFloat())
        } else {
            translateAssign(Vec3f(0.5f, 0.0f, 0.5f))
            rotateYAssign(-BlockEntityRenderLogic.skullGroundAngle(entity.state.getOrNull(BlockProperties.ROTATION) ?: 0))
        }
        scaleAssign(-1.0f, -1.0f, 1.0f)
    }

    private fun poses(): Map<String, CodeModelRenderer.PartPose> {
        val partial = BlockEntityRenderSystem.of(context).partial
        return when (kind) {
            "dragon" -> mapOf("head.jaw" to CodeModelRenderer.PartPose(rotation = Vec3f(entity.dragonJaw(partial), 0.0f, 0.0f)))
            "piglin" -> mapOf(
                "head.left_ear" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, 0.0f, entity.piglinLeftEar(partial))),
                "head.right_ear" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, 0.0f, entity.piglinRightEar(partial))),
            )

            else -> emptyMap()
        }
    }

    companion object {
        fun crumblingTexture(kind: String, profile: Any?): ResourceLocation =
            if (kind == "player") SpecialItemModels.playerHeadTexture(profile) else ResourceLocation.of(BlockEntityRenderLogic.skullTexture(kind))

        /** Entity cutout with Z offset for mob skulls and profiled-free player heads; translucent profiled player heads keep no Z offset. */
        fun usesZOffset(kind: String, profiled: Boolean) = kind != "player" || !profiled
    }
}
