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

package org.libreblock.gui.rendering.system.opengl.shader

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.shader.NativeShader.Companion.shader
import org.libreblock.gui.rendering.system.base.shader.ShaderManagement
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramSource
import org.lwjgl.opengl.GL30.glUseProgram

class OpenGlShaderManagement(val system: OpenGlRenderSystem) : ShaderManagement {
    private val shaders: MutableSet<Shader> = mutableSetOf()

    override var shader: Shader? = null
        set(value) {
            if (value == null) {
                gl { glUseProgram(0) }
                field = null
                bound = null
                return
            }
            val native = value.native

            check(native is OpenGlNativeShader) { "Can not use non OpenGL shader in OpenGL render system!" }
            check(native.loaded) { "Shader not loaded!" }
            check(system === native.system) { "Shader not part of this context!" }

            field = value
            val transparency = system.transparency
            val program = native.variant(transparency?.stage ?: 0)
            if (program === bound) return
            program.unsafeUse()
            bound = program
            if (native.transparent) native.sync(program)
            if (program !== native) transparency?.uniforms(program)
        }

    /** The program in use: the native shader of [shader] or, in a stage of the improved transparency pass, its variant */
    var bound: OpenGlNativeShader? = null
        private set


    override fun create(vertex: ResourceLocation, geometry: ResourceLocation?, fragment: ResourceLocation): OpenGlNativeShader {
        return OpenGlNativeShader(system, vertex.shader(), geometry?.shader(), fragment.shader())
    }

    override fun plusAssign(shader: Shader) {
        this.shaders += shader
    }

    override fun minusAssign(shader: Shader) {
        this.shaders -= shader
    }

    override fun iterator() = shaders.iterator()

    override fun remember(shaders: Collection<Shader>) {
        val programs = LinkedHashMap<Int, ProgramSource>()
        for (shader in shaders) {
            val native = shader.native as? OpenGlNativeShader ?: continue
            if (native.loaded) programs[native.program] = native.source ?: continue
        }
        system.programs.remember(programs)
    }

    override fun prepare(warm: Boolean) = system.programs.frame(warm)
}
