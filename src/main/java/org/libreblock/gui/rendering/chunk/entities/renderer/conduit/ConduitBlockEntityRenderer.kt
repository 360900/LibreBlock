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

package org.libreblock.gui.rendering.chunk.entities.renderer.conduit

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.block.ConduitBlockEntity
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
import org.libreblock.gui.rendering.chunk.entities.model.rotateAxisAssign
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import kotlin.math.PI

class ConduitBlockEntityRenderer(
    override val entity: ConduitBlockEntity,
    private val context: RenderContext,
) : BatchedBlockEntityRenderer {
    private val shell = pass(BlockEntityModelRegistry.conduitShell(), BlockEntityModels.CONDUIT_SHELL, solid = true)
    private val cage = pass(BlockEntityModelRegistry.conduitCage(), BlockEntityModels.CONDUIT_CAGE)
    private val wind = pass(BlockEntityModelRegistry.conduitWind(false), BlockEntityModels.CONDUIT_WIND)
    private val windVertical = pass(BlockEntityModelRegistry.conduitWind(true), BlockEntityModels.CONDUIT_WIND)
    private val innerWind = PackedInstance()
    private val eyeOpen = pass(BlockEntityModelRegistry.conduitEye(true), BlockEntityModels.CONDUIT_EYE)
    private val eyeClosed = pass(BlockEntityModelRegistry.conduitEye(false), BlockEntityModels.CONDUIT_EYE)
    private var light = LightLevel.MAX

    override fun update(light: LightLevel) {
        this.light = light
    }

    override fun load() = Unit
    override fun unload() = Unit
    override fun drop() = Unit

    override fun draw() {
        val cameraPosition = origin()
        val partial = BlockEntityRenderSystem.of(context).partial
        if (!entity.active) return draw(shell, MMat4f().apply { translateAssign(cameraPosition) } * shellMatrix(partial))
        val height = BlockEntityRenderLogic.conduitBob(entity.ticks.toLong(), partial)
        val phase = BlockEntityRenderLogic.conduitPhase(entity.ticks.toLong())
        draw(cage, MMat4f().apply { translateAssign(cameraPosition) } * cageMatrix(partial))
        val windMatrix = MMat4f()
        windMatrix.translateAssign(cameraPosition + Vec3f(0.5f, 0.5f, 0.5f))
        if (phase == 1) windMatrix.rotateXAssign(Math.toRadians(90.0).toFloat())
        if (phase == 2) windMatrix.rotateZAssign(Math.toRadians(90.0).toFloat())
        val wind = if (phase == 1) windVertical else wind
        draw(wind, windMatrix)

        val secondWind = MMat4f()
        secondWind.translateAssign(cameraPosition + Vec3f(0.5f, 0.5f, 0.5f))
        secondWind.scaleAssign(0.875f)
        secondWind.rotateXAssign(PI.toFloat())
        secondWind.rotateZAssign(PI.toFloat())
        draw(wind, secondWind, innerWind)

        val cameraRotation = context.camera.view.view.rotation
        draw(if (entity.hunting) eyeOpen else eyeClosed, eyeMatrix(cameraPosition + Vec3f(0.5f, height, 0.5f), cameraRotation.yaw, cameraRotation.pitch))
    }

    /** The inactive shell or the active cage, as drawn this frame. */
    override fun crumbling(): List<BlockEntityRenderer.Crumbling> {
        val partial = BlockEntityRenderSystem.of(context).partial
        return listOf(if (entity.active) BlockEntityRenderer.Crumbling(BlockEntityModels.CONDUIT_CAGE, cageMatrix(partial).unsafe) else BlockEntityRenderer.Crumbling(BlockEntityModels.CONDUIT_SHELL, shellMatrix(partial).unsafe))
    }

    private fun origin(): Vec3f {
        val camera = context.camera.offset.offset
        return Vec3f(entity.position.x - camera.x, entity.position.y - camera.y, entity.position.z - camera.z)
    }

    private fun rotation(partial: Float) = BlockEntityRenderLogic.conduitRotation(entity.rotation, partial, entity.active)

    private fun shellMatrix(partial: Float) = MMat4f().apply {
        translateAssign(Vec3f(0.5f, 0.5f, 0.5f))
        rotateYAssign(Math.toRadians(rotation(partial).toDouble()).toFloat())
    }

    private fun cageMatrix(partial: Float) = MMat4f().apply {
        translateAssign(Vec3f(0.5f, BlockEntityRenderLogic.conduitBob(entity.ticks.toLong(), partial), 0.5f))
        rotateAxisAssign(Vec3f(0.5f, 1.0f, 0.5f), rotation(partial))
    }

    private fun draw(pass: Pass, matrix: MMat4f, packed: PackedInstance = pass.packed) {
        pass.instance.matrix.set(matrix.unsafe)
        pass.instance.updateModel(pass.definition)
        val tint = ChatColors.WHITE.rgb()
        if (!context.skeletal.blockEntityBatch.submit(pass.material, pass.instance, packed, light, tint)) {
            pass.instance.draw(light, tint, solid = pass.material.solid)
        }
    }

    private fun pass(name: ResourceLocation, definition: BlockEntityModel, solid: Boolean = false): Pass {
        val baked = context.models.skeletal[name] ?: throw IllegalStateException("Missing conduit model $name")
        return Pass(baked.createInstance(context), definition, solid)
    }

    private class Pass(val instance: SkeletalInstance, val definition: BlockEntityModel, solid: Boolean) {
        val material = BlockEntitySkeletalBatch.material(instance, solid = solid)
        val packed = PackedInstance()
    }

    companion object {

        /** The eye at [position], turned to the camera of [yaw] and [pitch] (degrees), then by pi around Z and Y. */
        fun eyeMatrix(position: Vec3f, yaw: Float, pitch: Float) = MMat4f().apply {
            translateAssign(position)
            scaleAssign(0.5f)
            rotateYAssign(Math.toRadians(180.0 - yaw).toFloat())
            rotateXAssign(Math.toRadians(-pitch.toDouble()).toFloat())
            rotateZAssign(PI.toFloat())
            rotateYAssign(PI.toFloat())
            scaleAssign(4.0f / 3.0f)
        }
    }
}
