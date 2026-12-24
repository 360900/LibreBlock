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

package org.libreblock.gui.rendering.system.dummy.shader

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.buffer.uniform.UniformBuffer
import org.libreblock.gui.rendering.system.base.shader.NativeShader

class DummyNativeShader(
    override val context: RenderContext,
    private val onLoad: (DummyNativeShader) -> Unit = {},
) : NativeShader {
    override var loaded: Boolean = true
        private set
    var unloads = 0
        private set
    override val defines: MutableMap<String, Any> = mutableMapOf()
    override var optionalUniforms = false
    val samplers: MutableMap<String, Int> = mutableMapOf()
    var onSampler: ((String, Int) -> Unit)? = null
    val uints: MutableMap<String, Int> = mutableMapOf()
    val booleans: MutableMap<String, Boolean> = mutableMapOf()
    val vec4s: MutableMap<String, Vec4f> = mutableMapOf()

    var loads = 0
        private set
    var prepares = 0
        private set

    override fun prepare() {
        prepares++
    }

    override fun load() {
        onLoad(this)
        loads++
        loaded = true
    }

    override fun unload() {
        unloads++
        check(loaded) { "Not loaded!" }
        loaded = false
    }

    override fun reload() = Unit

    override fun setFloat(uniform: String, value: Float) = Unit

    override fun setInt(uniform: String, value: Int) = Unit

    override fun setUInt(uniform: String, value: Int) {
        uints[uniform] = value
    }

    override fun setMat4f(uniform: String, mat4: Mat4f) = Unit

    override fun setVec2f(uniform: String, vec2: Vec2f) = Unit

    override fun setVec3f(uniform: String, vec3: Vec3f) = Unit

    override fun setVec4f(uniform: String, vec4: Vec4f) {
        vec4s[uniform] = vec4
    }

    override fun setRGBColor(uniform: String, color: RGBColor) = Unit
    override fun setRGBAColor(uniform: String, color: RGBAColor) = Unit

    override fun setBoolean(uniform: String, boolean: Boolean) {
        booleans[uniform] = boolean
    }

    override fun setTexture(uniform: String, textureId: Int) {
        samplers[uniform] = textureId
        onSampler?.invoke(uniform, textureId)
    }

    override fun setUniformBuffer(uniform: String, buffer: UniformBuffer) = Unit
}
