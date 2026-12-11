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

package org.libreblock.gui.rendering.sky.clouds

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.ViewProjectionShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader

class CloudShader(
    native: NativeShader,
) : Shader(native), ViewProjectionShader {
    override var viewProjectionMatrix: Mat4f by viewProjectionMatrix()

    var camera by uniform("uCamera", Vec3f.EMPTY)
    var origin by uniform("uOrigin", Vec3f.EMPTY)
    var color by uniform("uCloudsColor", Vec4f(0.0f))
    var fogEnd by uniform("uFogEnd", 2048.0f)
}
