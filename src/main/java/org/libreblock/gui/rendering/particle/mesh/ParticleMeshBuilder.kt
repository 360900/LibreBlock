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

package org.libreblock.gui.rendering.particle.mesh

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.collections.primitive.floats.FloatList
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.MeshUtil.buffer
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.builder.MeshBuilder
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV

class ParticleMeshBuilder(context: RenderContext, data: FloatList) : MeshBuilder(context, ParticleMeshStruct, PrimitiveTypes.POINT, -1, data = data) {
    override val reused get() = true

    fun addVertex(x: Float, y: Float, z: Float, rightX: Float, rightY: Float, rightZ: Float, upX: Float, upY: Float, upZ: Float, minUV: PackedUV, maxUV: PackedUV, texture: ShaderTexture, color: Int, light: Int) {
        data.add(x, y, z)
        data.add(rightX, rightY, rightZ)
        data.add(upX, upY, upZ)
        data.add(minUV.raw, maxUV.raw)
        data.add(texture.shaderId.buffer(), color.buffer(), light.buffer())
    }

    data class ParticleMeshStruct(
        val position: Vec3f,
        val right: Vec3f,
        val up: Vec3f,
        val minUV: PackedUV,
        val maxUV: PackedUV,
        val texture: ShaderTexture,
        val tint: RGBColor,
        val light: Int,
    ) {
        companion object : MeshStruct(ParticleMeshStruct::class)
    }
}
