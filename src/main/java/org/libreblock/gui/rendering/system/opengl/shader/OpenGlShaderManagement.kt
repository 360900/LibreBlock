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

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader.Companion.shader
import org.libreblock.gui.rendering.system.base.shader.ShaderManagement
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.frame.OpenGlTransparencyTargets
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramSource
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL30.glUseProgram
import java.util.concurrent.CopyOnWriteArraySet

class OpenGlShaderManagement(val system: OpenGlRenderSystem) : ShaderManagement {
    private val shaders: MutableSet<Shader> = CopyOnWriteArraySet() // a reload copies it off the render thread

    /** Also added to by the workers that build the HUD while frames are drawn: only used while it is locked */
    private val created = ArrayList<OpenGlNativeShader>()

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
        return OpenGlNativeShader(system, vertex.shader(), geometry?.shader(), fragment.shader()).also { synchronized(created) { created += it } }
    }

    override fun plusAssign(shader: Shader) {
        this.shaders += shader
    }

    override fun minusAssign(shader: Shader) {
        this.shaders -= shader
    }

    override fun iterator() = shaders.iterator()

    override fun takeUnloaded(): List<NativeShader> = synchronized(created) {
        val unloaded = created.filter { !it.loaded }
        created.clear()
        return unloaded
    }

    override fun forget(shader: NativeShader) {
        synchronized(created) { created.removeIf { it === shader } }
    }

    override fun cancel() {
        synchronized(created) { created.clear() }
        cancelStages()
        system.programs.cancel()
    }

    override fun reload() {
        super.reload()
        cancelStages()
        system.programs.cancel()
    }

    override fun compile(shader: NativeShader) {
        system.programs.compile((shader as OpenGlNativeShader).code ?: return)
    }

    override fun recompile(shader: NativeShader) {
        ignoreAll { system.programs.compile((shader as OpenGlNativeShader).changed() ?: return) } // reloading reports the error
    }

    override val compiling get() = system.programs.busy

    private var preparing = false
    private val starting = ArrayDeque<OpenGlNativeShader.Stage>()
    private val loading = ArrayDeque<OpenGlNativeShader.Stage>()
    private val started = ArrayList<OpenGlNativeShader.Stage>()

    override fun startStages(shaders: List<NativeShader>, targets: TransparencyTargets): List<() -> Unit> {
        if (targets !is OpenGlTransparencyTargets) return emptyList()
        val stages = shaders.flatMap { (it as OpenGlNativeShader).missing(targets::defines) }
        for (stage in stages) ignoreAll { stage.variant.prepare() } // loading reports the error
        return stages.filter { it.variant.code != null }.map { stage -> { started += stage; system.programs.compile(stage.variant.code!!, draw = false) } }
    }

    override var stagesFailed = false
        private set

    /** [shader], or its variant for a stage, does not compile */
    fun failStages(shader: NativeShader, error: Exception) {
        cancelStages()
        stagesFailed = true
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Improved transparency is not available with these resource packs, $shader does not compile for it: $error" }
    }

    override fun prepareStages(targets: TransparencyTargets): Boolean {
        if (stagesFailed) return false
        if (targets !is OpenGlTransparencyTargets) return true
        if (!preparing) {
            preparing = true
            val own = synchronized(created) { created.filter { !it.loaded } }
            for (shader in own) ignoreAll { shader.prepare(); compile(shader) } // loading reports the error
            for (shader in targets.changedShaders()) if (shader !in own) recompile(shader)
            for (shader in LinkedHashSet(shaders.map { it.native as OpenGlNativeShader }.filter { it.loaded }) + own) {
                for (stage in shader.missing(targets::defines)) started.firstOrNull { it.matches(stage) }?.let { loading += it } ?: run { starting += stage }
            }
            started.clear()
        }
        if (starting.isNotEmpty() || loading.isNotEmpty()) return false // the frames go on with them
        preparing = false
        return true
    }

    private fun advanceStages(budget: Long) {
        val start = System.nanoTime()
        while (starting.isNotEmpty()) {
            if (System.nanoTime() - start > budget) return
            val stage = starting.removeFirst()
            ignoreAll {
                stage.variant.prepare()
                system.programs.compile(stage.variant.code!!, draw = false)
            }
            loading += stage
        }
        if (loading.isEmpty() || compiling) return
        while (loading.isNotEmpty() && System.nanoTime() - start < budget) {
            val stage = loading.removeFirst()
            try {
                stage.load()
            } catch (error: Exception) {
                return failStages(stage.variant, error)
            }
        }
    }

    override fun cancelStages() {
        stagesFailed = false
        preparing = false
        started.clear()
        starting.clear()
        loading.clear()
    }

    override fun remember(shaders: Collection<Shader>) {
        val programs = LinkedHashMap<Int, ProgramSource>()
        for (shader in shaders) {
            val native = shader.native as? OpenGlNativeShader ?: continue
            if (native.loaded) programs[native.program] = native.source ?: continue
        }
        system.programs.remember(programs)
        synchronized(created) { created.clear() }
    }

    override fun prepare(warm: Boolean) {
        advanceStages(if (warm) JOIN_BUDGET else FRAME_BUDGET)
        system.programs.frame(warm)
    }

    private companion object {
        const val FRAME_BUDGET = 8_000_000L
        const val JOIN_BUDGET = 16_000_000L // no world is drawn, the player waits for it
    }
}
