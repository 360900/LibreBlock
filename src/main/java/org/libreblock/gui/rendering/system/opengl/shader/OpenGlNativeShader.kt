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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.session.packRevision
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.system.base.buffer.uniform.UniformBuffer
import org.libreblock.gui.rendering.system.base.driver.DriverHacks
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.shader.code.glsl.GLSLShaderCode
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.buffer.uniform.OpenGlUniformBuffer
import org.libreblock.gui.rendering.system.opengl.shader.cache.ProgramSource
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap
import org.lwjgl.opengl.GL43.*
import java.io.FileNotFoundException

class OpenGlNativeShader(
    val system: OpenGlRenderSystem,
    private val vertex: ResourceLocation,
    private val geometry: ResourceLocation?,
    private val fragment: ResourceLocation,
    private val parent: OpenGlNativeShader? = null,
) : NativeShader {
    override val context get() = system.context
    override var loaded: Boolean = false
        private set
    override val defines: MutableMap<String, Any> = mutableMapOf()
    override var optionalUniforms = false
    private var handler = -1
    val program get() = handler
    var source: ProgramSource? = null
        private set
    private val uniformLocations: Object2IntOpenHashMap<String> = Object2IntOpenHashMap<String>().apply { defaultReturnValue(UNKNOWN) }

    /** The fragment stage includes libreblock:transparency: the stages of the improved transparency pass draw with its [variant]s, which get every uniform set on this shader */
    var transparent = false
        private set
    private var variants: Array<OpenGlNativeShader?> = EMPTY
    private var warned = false
    private val values = HashMap<String, Value>()
    private val versions = Object2IntOpenHashMap<String>()

    private class Value(var version: Int, var apply: (OpenGlNativeShader) -> Unit, var matrix: FloatArray? = null)

    private fun stage(file: ResourceLocation, type: ShaderType, code: String?): ProgramSource.Stage {
        val code = GLSLShaderCode(context.environment.assets, code ?: context.environment.assets[file].readAsString(), file)
        system.log { "Compiling shader $file" }

        code.defines[system.vendor.define] = ""
        // Only stages using CLIP_Z need the define; adding it everywhere changes every shader's cache key and recompiles them all on llvmpipe.
        if (system.zeroToOneDepth && code.usesClip) code.defines["ZERO_TO_ONE_DEPTH"] = ""
        code.defines += system.textureUnits.defines()
        code.defines += defines
        code.defines["SHADER_TYPE_${type.name}"] = ""
        for (hack in system.vendor.hacks) {
            code.defines[hack.name] = ""
        }
        if (type == ShaderType.FRAGMENT && "TERRAIN_SAMPLING" in defines && system.llvmpipe) code.defines["LLVMPIPE"] = ""
        if (type == ShaderType.FRAGMENT) {
            system.samplerIndexingExtension?.let {
                code.extensions += it
                code.defines[DriverHacks.UNIFORM_ARRAY_AS_ARRAY.name] = ""
            }
        }
        return ProgramSource.Stage(type.native, code.code)
    }

    /** The built code, valid while the defines and the assets are the same */
    private class Code(val assets: AssetsManager, val revision: Any?, val defines: Map<String, Any>, val source: ProgramSource, val files: List<ResourceLocation>, val transparent: Boolean)

    @Volatile
    private var prepared: Code? = null

    /** The code of [prepare] until it is loaded */
    val code: ProgramSource? get() = prepared?.source

    private fun build(): Code {
        val assets = context.environment.assets
        val revision = assets.packRevision
        val geometryCode = geometry?.let { catchAll { context.environment.assets[it].readAsString() } }
        if (geometryCode != null) {
            defines["HAS_GEOMETRY_SHADER"] = " "
        }
        val files = ArrayList<ResourceLocation>(3)
        val stages = ArrayList<ProgramSource.Stage>(3)

        stages += stage(vertex, ShaderType.VERTEX, null); files += vertex
        try {
            geometry?.let { stages += stage(it, ShaderType.GEOMETRY, geometryCode); files += it }
        } catch (_: FileNotFoundException) {
        }
        val fragmentCode = context.environment.assets[fragment].readAsString()
        stages += stage(fragment, ShaderType.FRAGMENT, fragmentCode); files += fragment

        return Code(assets, revision, defines.toMap(), ProgramSource(stages), files, parent == null && TRANSPARENCY in fragmentCode)
    }

    override fun prepare() {
        prepared = build().also { it.source.key }
    }

    /** The code of [prepare] if it is still valid, else built now */
    private fun code(): Code {
        val assets = context.environment.assets
        return prepared?.takeIf { it.defines == defines && it.assets === assets && it.revision == assets.packRevision } ?: build()
    }

    /** The code to compile ahead of a [load] or [reload], null when that keeps the program */
    fun changed(): ProgramSource? {
        val code = code().also { prepared = it }
        return code.source.takeIf { !loaded || it != source }
    }

    private fun link(code: Code) = system.programs.link(code.source, code.files, "$vertex with $geometry with $fragment")

    private fun take(code: Code, program: Int) {
        transparent = code.transparent
        handler = program
        source = code.source
        loaded = true
    }

    override fun load() {
        val code = code()
        prepared = null
        take(code, link(code))
    }

    override fun unload() {
        check(loaded) { "Not loaded!" }
        system.shader.forget(this)
        for (variant in variants) if (variant != null && variant.loaded) variant.unload()
        variants = EMPTY
        versions.clear()
        uniformLocations.clear()
        system.programs.release(handler)
        gl { glDeleteProgram(this.handler) }
        loaded = false
        this.handler = -1
    }

    /** Only a changed code is another program: most packs have no shaders, and linking all of them again stops the frame. One that does not link leaves the program in use, to draw with until the packs are recovered */
    override fun reload() {
        val code = code()
        prepared = null
        if (loaded && code.source == source) return
        val program = link(code)
        if (loaded) unload()
        take(code, program)
    }

    /** The program to draw with in improved transparency [stage] (1 to 3, 0 outside of the pass), compiled on first use */
    fun variant(stage: Int): OpenGlNativeShader {
        if (stage == 0) return this
        if (!transparent) {
            if (!warned) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "$this is drawn in the improved transparency pass without its stages" }
            warned = true
            return this
        }
        variants.getOrNull(stage - 1)?.let { return it }
        if (system.shader.stagesFailed) return this // the rest of the frame
        val variant = createVariant(system.transparency?.defines(stage) ?: return this)
        try {
            load(stage, variant)
        } catch (error: Exception) {
            system.shader.failStages(this, error)
            return this
        }
        return variant
    }

    private fun createVariant(stage: Map<String, Any>): OpenGlNativeShader {
        val variant = OpenGlNativeShader(system, vertex, geometry, fragment, this)
        variant.defines += defines
        variant.defines += stage
        variant.optionalUniforms = true
        return variant
    }

    private fun load(stage: Int, variant: OpenGlNativeShader) {
        variant.load()
        if (variants.isEmpty()) variants = arrayOfNulls(ImprovedTransparency.STAGES)
        variants[stage - 1] = variant
    }

    /** A [variant] to compile before its first use */
    class Stage(private val shader: OpenGlNativeShader, private val stage: Int, val variant: OpenGlNativeShader) {
        /** Whether this is [other] with the same defines */
        fun matches(other: Stage) = shader === other.shader && stage == other.stage && variant.defines == other.variant.defines

        /** Unless [shader] was unloaded or drew the stage meanwhile */
        fun load() {
            if (shader.loaded && shader.variants.getOrNull(stage - 1) == null) shader.load(stage, variant)
        }
    }

    /** The stages this shader, loaded or [prepared][prepare], has no [variant] for yet */
    fun missing(defines: (stage: Int) -> Map<String, Any>): List<Stage> {
        if (!(prepared?.transparent ?: transparent)) return emptyList()
        return (1..ImprovedTransparency.STAGES).filter { variants.getOrNull(it - 1) == null }.map { Stage(this, it, createVariant(defines(it))) }
    }

    /** Sets on [program], this shader or one of its variants, the uniforms set on this shader since it last got them */
    fun sync(program: OpenGlNativeShader) {
        for ((name, value) in values) {
            if (program.versions.getInt(name) == value.version) continue
            value.apply(program)
            program.versions.put(name, value.version)
        }
    }

    /** Sets [apply] on the bound program of this shader (one of its variants in the improved transparency pass) and later on the others */
    private fun record(uniform: String, apply: (OpenGlNativeShader) -> Unit) {
        val value = values.getOrPut(uniform) { Value(0, apply) }
        value.apply = apply
        value.matrix = null
        record(uniform, value)
    }

    private fun record(uniform: String, value: Value) {
        val bound = system.shader.bound
        val target = if (bound != null && bound.parent === this) bound else this
        value.version++
        target.versions.put(uniform, value.version)
        value.apply(target)
    }

    /** Sets the uniforms of the improved transparency pass on this variant, which is bound (transparency.glsl) */
    fun transparency(depth: FloatArray, bounds: Int, bins: Int) {
        gl { glUniform3f(getUniformLocation(DEPTH), depth[0], depth[1], depth[2]) }
        val single = "SINGLE_TEXTURE" in defines
        gl { glUniform1i(getUniformLocation(if (single) "uOitBounds" else "uTextures[$bounds]"), bounds) }
        gl { glUniform1i(getUniformLocation(if (single) "uOitBins" else "uTextures[$bins]"), bins) }
    }

    private fun getUniformLocation(uniform: String): Int {
        uniformLocations.getInt(uniform).let { if (it != UNKNOWN) return it }
        val location = gl { glGetUniformLocation(handler, uniform) }
        if (location < 0 && !optionalUniforms) {
            val error = "No uniform named $uniform in $this, maybe you use something that has been optimized out? Check your shader code!"
            if (!context.profile.advanced.allowUniformErrors) {
                throw IllegalArgumentException(error)
            }
            Log.log(LogMessageType.RENDERING, LogLevels.WARN, error)
        }
        uniformLocations.put(uniform, location)
        return location
    }

    override fun setFloat(uniform: String, value: Float) {
        if (transparent) return record(uniform) { gl { glUniform1f(it.getUniformLocation(uniform), value) } }
        gl { glUniform1f(getUniformLocation(uniform), value) }
    }

    override fun setInt(uniform: String, value: Int) {
        if (transparent) return record(uniform) { gl { glUniform1i(it.getUniformLocation(uniform), value) } }
        gl { glUniform1i(getUniformLocation(uniform), value) }
    }

    override fun setUInt(uniform: String, value: Int) {
        if (transparent) return record(uniform) { gl { glUniform1ui(it.getUniformLocation(uniform), value) } }
        gl { glUniform1ui(getUniformLocation(uniform), value) }
    }

    override fun setBoolean(uniform: String, boolean: Boolean) {
        setInt(uniform, if (boolean) 1 else 0)
    }

    override fun setMat4f(uniform: String, mat4: Mat4f) {
        val source = mat4._0.array
        if (!transparent) return uploadMatrix(uniform, source)
        val previous = values[uniform]
        val value = if (previous?.matrix != null) previous else {
            val snapshot = FloatArray(Mat4f.LENGTH)
            Value(previous?.version ?: 0, { it.uploadMatrix(uniform, snapshot) }, snapshot).also { values[uniform] = it }
        }
        // Variants may use the value after the caller has changed its matrix.
        source.copyInto(value.matrix!!)
        record(uniform, value)
    }

    private fun uploadMatrix(uniform: String, value: FloatArray) {
        gl { glUniformMatrix4fv(getUniformLocation(uniform), false, value) }
    }

    override fun setVec2f(uniform: String, vec2: Vec2f) {
        val x = vec2.x; val y = vec2.y
        if (transparent) return record(uniform) { gl { glUniform2f(it.getUniformLocation(uniform), x, y) } }
        gl { glUniform2f(getUniformLocation(uniform), x, y) }
    }

    override fun setVec3f(uniform: String, vec3: Vec3f) {
        val x = vec3.x; val y = vec3.y; val z = vec3.z
        if (transparent) return record(uniform) { gl { glUniform3f(it.getUniformLocation(uniform), x, y, z) } }
        gl { glUniform3f(getUniformLocation(uniform), x, y, z) }
    }

    override fun setVec4f(uniform: String, vec4: Vec4f) {
        val x = vec4.x; val y = vec4.y; val z = vec4.z; val w = vec4.w
        if (transparent) return record(uniform) { gl { glUniform4f(it.getUniformLocation(uniform), x, y, z, w) } }
        gl { glUniform4f(getUniformLocation(uniform), x, y, z, w) }
    }

    override fun setRGBColor(uniform: String, color: RGBColor) {
        setRGBAColor(uniform, color.rgba())
    }

    override fun setRGBAColor(uniform: String, color: RGBAColor) {
        val r = color.redf; val g = color.greenf; val b = color.bluef; val a = color.alphaf
        if (transparent) return record(uniform) { gl { glUniform4f(it.getUniformLocation(uniform), r, g, b, a) } }
        gl { glUniform4f(getUniformLocation(uniform), r, g, b, a) }
    }

    override fun setTexture(uniform: String, textureId: Int) {
        if (transparent) return record(uniform) { gl { glUniform1i(it.getUniformLocation(uniform), textureId) } }
        gl { glUniform1i(getUniformLocation(uniform), textureId) }
    }

    override fun setUniformBuffer(uniform: String, buffer: UniformBuffer) {
        if (buffer !is OpenGlUniformBuffer) throw IllegalArgumentException("Not an opengl buffer: $buffer")
        if (transparent) return record(uniform) { it.bindBlock(uniform, buffer) }
        bindBlock(uniform, buffer)
    }

    private fun bindBlock(uniform: String, buffer: OpenGlUniformBuffer) {
        var location = uniformLocations.getInt(uniform)
        if (location == UNKNOWN) {
            location = gl { glGetUniformBlockIndex(handler, uniform) }
            if (location < 0 && !optionalUniforms) {
                throw IllegalArgumentException("No uniform buffer called $uniform")
            }
            uniformLocations.put(uniform, location)
        }
        if (location < 0) return
        gl { glUniformBlockBinding(handler, location, buffer.bindingIndex) }
    }

    fun unsafeUse() {
        gl { glUseProgram(handler) }
    }

    override fun toString(): String {
        return "OpenGLShader: $vertex:$geometry:$fragment"
    }

    private companion object {
        const val UNKNOWN = Int.MIN_VALUE
        const val TRANSPARENCY = "\"libreblock:transparency\""
        const val DEPTH = "uOitDepth"
        val EMPTY = arrayOfNulls<OpenGlNativeShader>(0)
    }

    private enum class ShaderType(
        val native: Int,
    ) {
        GEOMETRY(GL_GEOMETRY_SHADER),
        VERTEX(GL_VERTEX_SHADER),
        FRAGMENT(GL_FRAGMENT_SHADER),
        COMPUTE(GL_COMPUTE_SHADER),
    }
}
