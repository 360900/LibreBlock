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
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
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
) : BlockEntityRenderer {
    private val shell = pass(BlockEntityModelRegistry.conduitShell(), BlockEntityModels.CONDUIT_SHELL)
    private val cage = pass(BlockEntityModelRegistry.conduitCage(), BlockEntityModels.CONDUIT_CAGE)
    private val wind = pass(BlockEntityModelRegistry.conduitWind(false), BlockEntityModels.CONDUIT_WIND)
    private val windVertical = pass(BlockEntityModelRegistry.conduitWind(true), BlockEntityModels.CONDUIT_WIND)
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
        val camera = context.camera.offset.offset
        val cameraPosition = Vec3f(entity.position.x - camera.x, entity.position.y - camera.y, entity.position.z - camera.z)
        val partial = BlockEntityRenderSystem.of(context).partial
        val rotation = BlockEntityRenderLogic.conduitRotation(entity.rotation, partial, entity.active)
        if (!entity.active) {
            val matrix = MMat4f()
            matrix.translateAssign(cameraPosition + Vec3f(0.5f, 0.5f, 0.5f))
            matrix.rotateYAssign(Math.toRadians(rotation.toDouble()).toFloat())
            draw(shell, matrix)
            return
        }

        val height = BlockEntityRenderLogic.conduitBob(entity.ticks.toLong(), partial)
        val phase = BlockEntityRenderLogic.conduitPhase(entity.ticks.toLong())

        val cageMatrix = MMat4f()
        cageMatrix.translateAssign(cameraPosition + Vec3f(0.5f, height, 0.5f))
        cageMatrix.rotateAxisAssign(Vec3f(0.5f, 1.0f, 0.5f), rotation)
        draw(cage, cageMatrix)

        val windMatrix = MMat4f()
        windMatrix.translateAssign(cameraPosition + Vec3f(0.5f, 0.5f, 0.5f))
        if (phase == 1) windMatrix.rotateXAssign(Math.toRadians(90.0).toFloat())
        if (phase == 2) windMatrix.rotateZAssign(Math.toRadians(90.0).toFloat())
        draw(if (phase == 1) windVertical else wind, windMatrix)

        val secondWind = MMat4f()
        secondWind.translateAssign(cameraPosition + Vec3f(0.5f, 0.5f, 0.5f))
        secondWind.scaleAssign(0.875f)
        secondWind.rotateXAssign(PI.toFloat())
        secondWind.rotateZAssign(PI.toFloat())
        draw(if (phase == 1) windVertical else wind, secondWind)

        val eyeMatrix = MMat4f()
        eyeMatrix.translateAssign(cameraPosition + Vec3f(0.5f, height, 0.5f))
        eyeMatrix.scaleAssign(0.5f)
        val cameraRotation = context.camera.view.view.rotation
        eyeMatrix.rotateXAssign(Math.toRadians(cameraRotation.pitch.toDouble()).toFloat())
        eyeMatrix.rotateYAssign(Math.toRadians(-cameraRotation.yaw.toDouble()).toFloat())
        eyeMatrix.rotateZAssign(PI.toFloat())
        eyeMatrix.rotateYAssign(PI.toFloat())
        eyeMatrix.scaleAssign(4.0f / 3.0f)
        draw(if (entity.hunting) eyeOpen else eyeClosed, eyeMatrix)
    }

    private fun draw(pass: Pass, matrix: MMat4f) {
        pass.instance.matrix.set(matrix.unsafe)
        pass.instance.updateModel(pass.definition)
        pass.instance.draw(light, ChatColors.WHITE.rgb())
    }

    private fun pass(name: org.libreblock.data.registries.identified.ResourceLocation, definition: BlockEntityModel): Pass {
        val baked = context.models.skeletal[name] ?: throw IllegalStateException("Missing conduit model $name")
        return Pass(baked.createInstance(context), definition)
    }

    private data class Pass(val instance: SkeletalInstance, val definition: BlockEntityModel)
}
