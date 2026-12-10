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
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.data.text.formatting.color.ChatColors

class SkullBlockEntityRenderer(
    override val entity: SkullBlockEntity,
    private val context: RenderContext,
) : BlockEntityRenderer {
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
    private val instance: SkeletalInstance = context.models.skeletal[if (kind == "player") BlockEntityModelRegistry.playerHead(6) else BlockEntityModelRegistry.skull(kind)]!!.createInstance(context)
    private var light = LightLevel.MAX

    override fun update(light: LightLevel) {
        this.light = light
    }

    override fun load() = Unit
    override fun unload() = Unit
    override fun drop() = Unit

    override fun draw() {
        val camera = context.camera.offset.offset
        val position = Vec3f(entity.position.x - camera.x, entity.position.y - camera.y, entity.position.z - camera.z)
        val matrix = MMat4f()
        if (wall) {
            val facing = entity.state.getFacing()
            val step = facing.vectorf
            matrix.translateAssign(position + Vec3f(0.5f - 0.25f * step.x, 0.25f, 0.5f - 0.25f * step.z))
            matrix.rotateYAssign(Math.toRadians(-BlockEntityRenderLogic.chestFacingY(facing.inverted).toDouble()).toFloat())
        } else {
            val segment = entity.state.getOrNull(BlockProperties.ROTATION) ?: 0
            matrix.translateAssign(position + Vec3f(0.5f, 0.0f, 0.5f))
            matrix.rotateYAssign(-BlockEntityRenderLogic.skullGroundAngle(segment))
        }
        matrix.scaleAssign(-1.0f, -1.0f, 1.0f)

        instance.matrix.set(matrix.unsafe)
        val poses = when (kind) {
            "dragon" -> mapOf("head.jaw" to CodeModelRenderer.PartPose(rotation = Vec3f(entity.dragonJaw(0.0f), 0.0f, 0.0f)))
            "piglin" -> mapOf(
                "head.left_ear" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, 0.0f, entity.piglinLeftEar(0.0f))),
                "head.right_ear" to CodeModelRenderer.PartPose(rotation = Vec3f(0.0f, 0.0f, entity.piglinRightEar(0.0f))),
            )
            else -> emptyMap()
        }
        instance.updateModel(definition, poses)
        instance.draw(light, ChatColors.WHITE.rgb(), kind == "player")
    }
}
