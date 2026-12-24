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

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.shader.ShaderManagement
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem

class DummyShaderManagement(val system: DummyRenderSystem) : ShaderManagement {
    private val shaders: MutableSet<Shader> = mutableSetOf()

    override var shader: Shader? = null
        set(value) {
            if (value?.native === field?.native) return

            if (value == null) {
                field = null
                return
            }
            val native = value.native

            assert(native is DummyNativeShader)

            field = value
        }


    override fun create(vertex: ResourceLocation, geometry: ResourceLocation?, fragment: ResourceLocation): DummyNativeShader {
        return DummyNativeShader(system.context, onLoad = { onLoad?.invoke(it) }).also { created += it }
    }

    override fun plusAssign(shader: Shader) {
        this.shaders += shader
    }

    override fun minusAssign(shader: Shader) {
        this.shaders -= shader
    }

    private val created = ArrayList<DummyNativeShader>()
    var onLoad: ((DummyNativeShader) -> Unit)? = null
    var onCompile: ((NativeShader) -> Unit)? = null
    var onCompiling: (() -> Boolean)? = null

    override fun takeUnloaded(): List<NativeShader> = created.filter { it.loads == 0 }.also { created.clear() }

    override fun compile(shader: NativeShader) {
        onCompile?.invoke(shader)
    }

    override val compiling get() = onCompiling?.invoke() ?: false

    var onStages: (() -> Boolean)? = null

    override fun prepareStages(targets: TransparencyTargets) = onStages?.invoke() ?: true

    var onCancel: (() -> Unit)? = null

    override fun cancel() {
        created.clear()
        onCancel?.invoke()
    }

    override var stagesFailed = false

    override fun cancelStages() {
        stagesFailed = false
    }

    var onRecompile: ((NativeShader) -> Unit)? = null

    override fun recompile(shader: NativeShader) {
        onRecompile?.invoke(shader)
    }

    var onRemember: (() -> Unit)? = null

    override fun remember(shaders: Collection<Shader>) {
        onRemember?.invoke()
    }

    override fun iterator() = shaders.iterator()
}
