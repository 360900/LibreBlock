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

package org.libreblock.gui.rendering.system.base.shader

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.util.KUtil.toResourceLocation

interface ShaderManagement : Iterable<Shader> {
    var shader: Shader?


    fun create(vertex: ResourceLocation, geometry: ResourceLocation? = null, fragment: ResourceLocation): NativeShader

    fun create(path: ResourceLocation) = create(
        vertex = "$path.vsh".toResourceLocation(),
        geometry = "$path.gsh".toResourceLocation(),
        fragment = "$path.fsh".toResourceLocation(),
    )


    fun <T : Shader> create(path: ResourceLocation, creator: (native: NativeShader) -> T): T {
        return creator.invoke(create(path))
    }

    operator fun plusAssign(shader: Shader)
    operator fun minusAssign(shader: Shader)


    fun reload() {
        for (shader in this) {
            if (!shader.separate) shader.reload()
        }
    }

    /** Remembers [shaders] as the ones a world needs, to have them ready before the next join */
    fun remember(shaders: Collection<Shader>) = Unit

    /** The shaders created since the last call that are not loaded yet */
    fun takeUnloaded(): List<NativeShader> = emptyList()

    /** [shader] is not used any more and was never loaded */
    fun forget(shader: NativeShader) = Unit

    /** The join that created and [compile]d shaders was undone */
    fun cancel() = Unit

    /** Starts compiling [shader], which is [prepared][NativeShader.prepare], without waiting for the driver */
    fun compile(shader: NativeShader) = Unit

    /** [compile]s the changed code of [shader], for a reload that does not wait for the driver; an unchanged one keeps its program */
    fun recompile(shader: NativeShader) = Unit

    /** Whether the driver still works on shaders of [compile]; loading them now would wait for it */
    val compiling: Boolean get() = false

    /** Builds the code of the variants [shaders], which are [prepared][NativeShader.prepare], need for the stages of [targets], off the render thread; the steps it returns start compiling them, ahead of [prepareStages] */
    fun startStages(shaders: List<NativeShader>, targets: TransparencyTargets): List<() -> Unit> = emptyList()

    /** Compiles the variants the loaded shaders need for the stages of [targets], a part of them in every frame's [prepare]; true once they are loaded */
    fun prepareStages(targets: TransparencyTargets) = true

    /** Whether a shader has no variant for a stage because it does not compile; no stage is drawn until the shaders reload or [cancelStages] */
    val stagesFailed: Boolean get() = false

    /** Forgets what [prepareStages] did not finish or could not, the next one tries again */
    fun cancelStages() = Unit

    /** The work of one frame: while [warm], gets the next remembered shader ready */
    fun prepare(warm: Boolean) = Unit
}
