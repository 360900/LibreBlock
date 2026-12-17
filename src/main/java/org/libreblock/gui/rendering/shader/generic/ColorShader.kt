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

package org.libreblock.gui.rendering.shader.generic

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader

class ColorShader(
    native: NativeShader,
) : Shader(native), ViewProjectionShader {
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()
    var colorModulator by uniform("uColorModulator", Vec4f(1.0f, 1.0f, 1.0f, 1.0f))

    /** Standard Z-offset layering (+1) between projection and view, keeping gizmo boxes and lines in front of coplanar block faces. */
    fun useLayered(context: RenderContext, bias: Float = LAYER_BIAS, perspective: Boolean = true) {
        val matrix = context.camera.matrix
        use()
        viewProjectionMatrix = matrix.projectionMatrix * CameraUtil.layering(bias, perspective) * matrix.viewMatrix
    }

    companion object {
        const val LAYER_BIAS = 1.0f
    }
}
