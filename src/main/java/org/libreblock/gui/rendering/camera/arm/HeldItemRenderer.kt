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

package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.block.BlockShader
import org.libreblock.gui.rendering.glint.GlintVertexConsumer.Companion.glint
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.util.mesh.Mesh
import java.util.*

/** First-person held items while not using them (rendering/camera rules 45, 54, 55 and 62), drawn in the hand projection. */
class HeldItemRenderer(private val context: RenderContext) {
    private val shader = context.system.shader.create(libreblock("entities/features/block"), ::BlockShader)
    private val meshes = EnumMap<Arms, Pair<Any, Mesh>>(Arms::class.java)

    fun load() = shader.load()

    fun draw(arm: Arms, stack: ItemStack, perspective: Mat4f, swing: Float, light: RGBColor) {
        val model = stack.item.getModel(context.session ?: return) ?: return
        val mesh = mesh(arm, stack) ?: return
        val display = model.getDisplay(if (arm == Arms.RIGHT) DisplayPositions.FIRST_PERSON_RIGHT_HAND else DisplayPositions.FIRST_PERSON_LEFT_HAND)

        context.system.reset(faceCulling = false, depthTest = true, blending = true, depthMask = true)
        shader.use()
        shader.viewProjectionMatrix = perspective
        shader.cameraPosition = Vec3f.EMPTY
        shader.matrix = HeldItemPose.matrix(if (arm == Arms.RIGHT) 1.0f else -1.0f, swing, 0.0f, display)
        shader.tint = light
        mesh.draw()
    }

    private fun mesh(arm: Arms, stack: ItemStack): Mesh? {
        val key = Pair(stack.item, stack.components)
        meshes[arm]?.let { (cached, mesh) ->
            if (cached == key) return mesh
            mesh.unload()
            meshes -= arm
        }
        val model = stack.item.getModel(context.requireSession()) ?: return null
        val builder = BlockMeshBuilder(context)
        model.render(Vec3f.EMPTY, builder.glint(model.glint(stack, context.session?.tags)), stack, context.tints.getItemTint(stack, context.session?.player))
        if (builder.data.isEmpty) return builder.drop().let { null }
        val mesh = builder.bake().apply { load() }
        meshes[arm] = Pair(key, mesh)
        return mesh
    }

    fun clear(arm: Arms) {
        meshes.remove(arm)?.second?.unload()
    }
}
