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

package org.libreblock.gui.rendering.shader.pack

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.gui.rendering.camera.fog.FogState
import org.libreblock.gui.rendering.light.CardinalLights
import org.libreblock.gui.rendering.post.UniformType
import org.libreblock.gui.rendering.post.UniformValue
import java.nio.ByteBuffer

/** The contents of the uniform blocks */
object PackShaderBlocks {
    private const val NEAR = 1000.0f
    private const val FAR = 11000.0f

    /** The offset of everything in the interface along the view axis */
    const val INTERFACE_DEPTH = -11000.0f

    private val IDENTITY = Mat4f()

    fun matrix(matrix: Mat4f) = UniformValue(UniformType.MATRIX4X4, DoubleArray(16) { matrix[it / 4, it % 4].toDouble() })

    fun projection(matrix: Mat4f): ByteBuffer = UniformValue.pack(listOf(matrix(matrix)))

    fun lighting(lights: CardinalLights): ByteBuffer = UniformValue.pack(listOf(lights.light0, lights.light1).map { UniformValue.vec3(it.x, it.y, it.z) })

    fun transforms(modelView: Mat4f, textures: Mat4f = IDENTITY, color: EnvColor = EnvColor.WHITE, offset: Vec3f = Vec3f.EMPTY): ByteBuffer = UniformValue.pack(listOf(
        matrix(modelView),
        matrix(textures),
        UniformValue(UniformType.VEC4, doubleArrayOf(color.r.toDouble(), color.g.toDouble(), color.b.toDouble(), color.a.toDouble())),
        UniformValue.vec3(offset.x, offset.y, offset.z),
    ))

    fun terrain(modelView: Mat4f, size: Vec2i): ByteBuffer = UniformValue.pack(listOf(matrix(modelView), UniformValue(UniformType.IVEC2, doubleArrayOf(size.x.toDouble(), size.y.toDouble()))))

    fun fog(fog: FogState): ByteBuffer {
        val color = fog.uniformColor
        return UniformValue.pack(listOf(
            UniformValue(UniformType.VEC4, doubleArrayOf(color.x.toDouble(), color.y.toDouble(), color.z.toDouble(), color.w.toDouble())),
            UniformValue.float(fog.uniformStart),
            UniformValue.float(fog.uniformEnd),
            UniformValue.float(fog.uniformRenderStart),
            UniformValue.float(fog.uniformRenderEnd),
            UniformValue.float(fog.uniformSkyEnd),
            UniformValue.float(fog.uniformCloudEnd),
        ))
    }

    /** The orthographic projection of an interface of [size] GUI pixels: y down, the near plane at depth 1 */
    fun ortho(size: Vec2f, zeroToOne: Boolean): Mat4f {
        val range = FAR - NEAR
        val (scale, offset) = if (zeroToOne) Pair(1.0f / range, FAR / range) else Pair(2.0f / range, 2.0f * FAR / range - 1.0f)
        return Mat4f(
            2.0f / size.x, 0.0f, 0.0f, -1.0f,
            0.0f, -2.0f / size.y, 0.0f, 1.0f,
            0.0f, 0.0f, scale, offset,
            0.0f, 0.0f, 0.0f, 1.0f,
        )
    }
}
