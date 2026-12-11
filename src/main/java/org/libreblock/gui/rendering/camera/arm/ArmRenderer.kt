/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.primitive.FloatUtil.rad
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Arms.Companion.opposite
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraDefinition.FALLBACK_FAR_PLANE
import org.libreblock.gui.rendering.camera.CameraDefinition.NEAR_PLANE
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer.Companion.SKIN
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer.Companion.SLIM
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer.Companion.WIDE
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes

class ArmRenderer(override val context: RenderContext) : Renderer, Drawable {
    private var perspective = Mat4f()
    private var itemPerspective = Mat4f()
    override val framebuffer get() = context.framebuffer.gui
    val shader = context.system.shader.create(libreblock("entities/player/arm")) { ArmShader(it) }
    private val items = HeldItemRenderer(context)

    override fun init(latch: AbstractLatch) {
        registerModels()
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        items.load()
        context.window::size.observe(this, true) {
            perspective = CameraUtil.perspective(60.0f.rad, it.x.toFloat() / it.y, NEAR_PLANE, FALLBACK_FAR_PLANE)
            itemPerspective = CameraUtil.perspective(HAND_FOV.rad, it.x.toFloat() / it.y, HAND_NEAR_PLANE, FALLBACK_FAR_PLANE)
        }
    }

    private fun registerModels() {
        val skeletal = context.models.skeletal
        val override = mapOf(SKIN to context.textures.debugTexture) // disable textures, they all dynamic

        skeletal.register(LEFT_ARM_WIDE, WIDE, override) { ArmMeshBuilder(context, Arms.LEFT) }
        skeletal.register(RIGHT_ARM_WIDE, WIDE, override) { ArmMeshBuilder(context, Arms.RIGHT) }

        skeletal.register(LEFT_ARM_SLIM, SLIM, override) { ArmMeshBuilder(context, Arms.LEFT) }
        skeletal.register(RIGHT_ARM_SLIM, SLIM, override) { ArmMeshBuilder(context, Arms.RIGHT) }
    }


    private fun getModel(arm: Arms, model: SkinModel): BakedSkeletalModel? {
        val name = when {
            arm == Arms.LEFT && model == SkinModel.WIDE -> LEFT_ARM_WIDE
            arm == Arms.RIGHT && model == SkinModel.WIDE -> RIGHT_ARM_WIDE
            arm == Arms.LEFT && model == SkinModel.SLIM -> LEFT_ARM_SLIM
            arm == Arms.RIGHT && model == SkinModel.SLIM -> RIGHT_ARM_SLIM
            else -> Broken()
        }

        return context.models.skeletal[name]
    }

    override fun draw() {
        if (!context.camera.view.view.renderArm) return
        if (BlockEntityRenderSystem.of(context).scoping) return
        val entity = context.requireSession().camera.entity.nullCast<PlayerEntity>() ?: return
        val renderer = entity.renderer?.nullCast<PlayerRenderer<*>>() ?: return
        val arm = entity.mainArm
        val main = entity.equipment[EquipmentSlots.MAIN_HAND]
        val off = entity.equipment[EquipmentSlots.OFF_HAND]

        context.system.clear(IntegratedBufferTypes.DEPTH_BUFFER)

        val swing = renderer.model?.arm
        if (main == null) {
            items.clear(arm)
            drawArm(arm, renderer)
        } else {
            items.draw(arm, main, itemPerspective, swing?.progress(arm) ?: 0.0f, renderer.light.value)
        }
        if (off == null) items.clear(arm.opposite) else items.draw(arm.opposite, off, itemPerspective, swing?.progress(arm.opposite) ?: 0.0f, renderer.light.value)
    }

    private fun drawArm(arm: Arms, renderer: PlayerRenderer<*>) {
        val skin = renderer.model?.type ?: return
        val model = getModel(arm, skin) ?: return

        context.system.reset(faceCulling = true, depthTest = true, blending = true, depthMask = true)

        shader.use()
        shader.skinParts = renderer.model?.skinParts ?: 0xFF
        shader.texture = renderer.skin?.shaderId ?: context.textures.debugTexture.shaderId
        shader.tint = ChatColors.WHITE.rgb()

        val pivot = Vec3f((if (arm == Arms.RIGHT) 6f else -6f) / 16f, 24 / 16f, 0f)

        // TODO: arm animation
        val matrix = MMat4f().apply {
            translateAssign(Vec3f((if (arm == Arms.RIGHT) 23f / 16f else -23f / 16f), -17 / 16f, -0.7f))
            rotateXAssign(120.0f.rad)
            rotateYAssign((if (arm == Arms.RIGHT) -20.0f else 20.0f).rad)

            translateAssign(-pivot)
        }


        shader.transform = perspective * matrix


        model.mesh.draw()
    }


    companion object : RendererBuilder<ArmRenderer> {
        private val LEFT_ARM_WIDE = libreblock("left_arm_wide")
        private val RIGHT_ARM_WIDE = libreblock("right_arm_wide")
        private val LEFT_ARM_SLIM = libreblock("left_arm_slim")
        private val RIGHT_ARM_SLIM = libreblock("right_arm_slim")
        private const val HAND_FOV = 70.0f
        private const val HAND_NEAR_PLANE = 0.05f

        override fun build(context: RenderContext) = ArmRenderer(context)
    }
}
