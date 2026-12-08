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

package org.libreblock.gui.rendering.models.block.state.render

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.camera.CameraDefinition
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

class BlockGUIConsumer(
    val gui: GUIRenderer,
    val offset: Vec2f,
    val consumer: GuiVertexConsumer,
    val options: GUIVertexOptions?,
    val display: ModelDisplay,
    val size: Vec2f,
) : BlockVertexConsumer {
    private val matrix = VIEW_MATRIX * display.matrix
    private val positions = FloatArray(PrimitiveTypes.QUAD.vertices * Vec2f.LENGTH)

    private fun transform(index: Int, positions: FaceVertexData) {
        val offset = index * Vec3f.LENGTH
        val xyz = Vec3f(positions[offset + 0], positions[offset + 1], positions[offset + 2])

        val out = matrix * xyz

        val x = ((out.x + 0.8f) * size.x) + this.offset.x + 1.0f
        val y = ((-out.y + 0.18f) * size.y) + this.offset.y
        // values fresh from my ass

        this.positions[index * Vec2f.LENGTH + 0] = x
        this.positions[index * Vec2f.LENGTH + 1] = y
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        transform(0, positions)
        transform(1, positions)
        transform(2, positions)
        transform(3, positions)
        consumer.addQuad(this.positions, uv, texture, tint.rgba(), this.options)
    }

    companion object {
        val VIEW_MATRIX = CameraUtil.lookAt(Vec3f(0.0f, 2.5f, -1.0f), Vec3f(0.0f, 0.0f, 1.0f), CameraDefinition.CAMERA_UP_VEC3)
    }
}
