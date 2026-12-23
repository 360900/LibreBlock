/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.opengl.texture

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.array.font.FontCompressions
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray
import org.libreblock.gui.rendering.system.base.texture.array.font.FontTextureArray.Companion.rgba
import org.libreblock.gui.rendering.system.base.texture.data.TextureData
import org.libreblock.gui.rendering.font.types.GlyphAtlas
import org.libreblock.gui.rendering.system.opengl.error.OpenGlError
import org.libreblock.gui.rendering.system.opengl.error.OpenGlException
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem.Companion.gl
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glFormat
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureUtil.glType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.opengl.GL30.*
import org.lwjgl.system.MemoryUtil
import java.nio.ByteBuffer
import java.util.IdentityHashMap
import java.util.concurrent.CompletableFuture

/**
 * The glyph pages in texture arrays of [GlyphAtlas.PAGE_SIZE] pixel layers, split over several arrays, each on its own texture unit, when one can not hold them.
 * Pages added after the upload go to an array of their own that grows with them.
 */
class OpenGlFontTextureArray(
    val system: OpenGlRenderSystem,
    compressed: FontCompressions,
) : FontTextureArray(system.context, GlyphAtlas.PAGE_SIZE, compressed) {
    override val index = system.textureUnits.allocate()

    /** The arrays of the uploaded pages, then those of pages added since */
    private var parts: List<Part> = emptyList()
    /** The arrays of the upload in progress, until [uploaded] */
    private var staged: List<Part>? = null
    /** The pages added since the upload, by layer, so they can move to another array */
    private val added = HashMap<Int, Texture>()
    private val shaders = IdentityHashMap<TextureShader, MutableSet<String>>()
    private var maxLayers = 0

    override val units: Int get() = synchronized(this) { parts.filter { it.handle >= 0 }.fold(1 shl index) { mask, part -> mask or (1 shl part.unit) } }

    /** An array on texture unit [unit] that holds the layers from [start], at most [limit] of them */
    private class Part(val unit: Int, val start: Int, var limit: Int) {
        var handle = -1
        var capacity = 0
        var used = 0

        operator fun contains(layer: Int) = layer >= start && layer < start + limit
    }

    /** Reads the limits of the GPU, once; on the render thread */
    private fun limits(): Int {
        if (maxLayers > 0) return maxLayers
        val size = gl { glGetInteger(GL_MAX_TEXTURE_SIZE) }
        if (size < resolution) throw IllegalStateException("The GPU supports textures of up to $size pixels, glyph pages need $resolution")
        maxLayers = gl { glGetInteger(GL_MAX_ARRAY_TEXTURE_LAYERS) }.coerceIn(1, ShaderTextureIds.MAX_LAYERS)
        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Font texture arrays hold up to $maxLayers layers (textures of up to $size pixels)" }
        return maxLayers
    }

    /** The errors of earlier calls, which are not those of the next allocation */
    private fun clearErrors() {
        while (true) {
            val error = glGetError()
            if (error == GL_NO_ERROR) break
            Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "OpenGL error before a font texture allocation: ${OpenGlError(error)}" }
        }
    }

    /** A new array of [layers] layers on [unit], bound to it; null if the GPU refused it */
    private fun allocate(unit: Int, layers: Int): Int? {
        clearErrors()
        val handle = OpenGlTextureUtil.createTextureArray(unit, 0)
        val error = try {
            gl { glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, resolution, resolution, layers, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as ByteBuffer?) }
            glGetError()
        } catch (error: OpenGlException) {
            error.error.id
        }
        if (error == GL_NO_ERROR) return handle
        gl { glDeleteTextures(handle) }
        system.boundTexture = -1
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not allocate a font texture array of $layers layers of $resolution x $resolution pixels (${mib(layers)} MiB): ${OpenGlError(error)}" }
        return null
    }

    /** [part] as the array on its texture unit */
    private fun bind(part: Part) {
        system.activeTexture(part.unit)
        gl { glBindTexture(GL_TEXTURE_2D_ARRAY, part.handle) }
        system.boundTexture = part.handle
    }

    private fun free(parts: List<Part>, units: Boolean) {
        for (part in parts) {
            if (part.handle >= 0) gl { glDeleteTextures(part.handle) }
            part.handle = -1
            if (units && part.unit != index) system.textureUnits.release(part.unit)
        }
    }

    /** Arrays for [layers] layers, [each] at most in one; null if one of them can not be allocated */
    private fun arrays(layers: Int, each: Int): List<Part>? {
        val parts = ArrayList<Part>()
        var start = 0
        while (start < layers || parts.isEmpty()) {
            val unit = if (parts.isEmpty()) index else if (system.textureUnits.available) system.textureUnits.allocate() else {
                free(parts, true)
                throw IllegalStateException("No texture unit is left for the ${parts.size + 1}th font texture array")
            }
            val part = Part(unit, start, each)
            parts += part
            val capacity = minOf(each, maxOf(layers - start, 1))
            part.handle = allocate(unit, capacity) ?: run { free(parts, true); return null }
            part.capacity = capacity
            start += each
        }
        return parts
    }

    /** [page] as an RGBA layer, at least [resolution] high: sub-images shorter than the layer are rejected by some drivers */
    private fun layer(page: Texture): TextureBuffer {
        val rgba = rgba(page.data.buffer)
        if (rgba.size.y >= resolution) return rgba.apply { data.clear() }
        return rgba.create(Vec2i(rgba.size.x, resolution)).also { it.data.put(0, rgba.data, 0, rgba.size.x * rgba.size.y * 4) }
    }

    private fun List<Part>.of(layer: Int) = last { layer >= it.start }

    override fun upload(pages: List<Texture>) {
        var each = limits()
        var allocated: List<Part>?
        try {
            while (true) {
                allocated = arrays(pages.size, each)
                if (allocated != null) break
                if (each <= MIN_SPLIT) throw IllegalStateException("The GPU can not hold ${pages.size} glyph pages of $resolution x $resolution pixels (${mib(pages.size)} MiB)")
                each = (each + 1) / 2
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Splitting the glyph pages into font texture arrays of up to $each layers" }
            }
        } catch (error: Throwable) {
            restore()
            throw error
        }
        val parts = allocated!!
        // the layers are converted off the render thread, a few ahead of the upload, so only those are held at once
        val converted = ArrayDeque<CompletableFuture<TextureBuffer>>()
        var next = 0
        fun convert() {
            if (next >= pages.size) return
            val page = pages[next++]
            converted += CompletableFuture.supplyAsync { layer(page) }
        }
        try {
            repeat(CONVERTING) { convert() }
            clearErrors()
            for ((layer, page) in pages.withIndex()) {
                val upload = converted.removeFirst().join()
                convert()
                val part = parts.of(layer)
                bind(part)
                gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, layer - part.start, upload.size.x, upload.size.y, 1, upload.glFormat, upload.glType, upload.data) }
                part.used = maxOf(part.used, layer - part.start + 1)
            }
            val error = glGetError()
            if (error != GL_NO_ERROR) throw OpenGlException(OpenGlError(error))
            val data = pages.mapIndexed { layer, page -> parts.of(layer).let { OpenGlTextureData(it.unit, layer - it.start, uvEnd(page.size, resolution)) } }
            for ((layer, page) in pages.withIndex()) {
                page.data = TextureData.NULL // fonts are built again on reload, the layer is all that is needed
                page.renderData = data[layer]
            }
        } catch (error: Throwable) {
            for (future in converted) future.cancel(false)
            free(parts, true)
            restore()
            throw error
        }
        synchronized(this) { staged = parts }
        Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Loaded ${pages.size} font textures into ${parts.size} array(s) of ${parts.sumOf { it.capacity }} layers (${mib(parts.sumOf { it.capacity })} MiB)" }
    }

    /** Binds the uploaded arrays again, after an upload that failed */
    private fun restore() {
        for (part in synchronized(this) { parts }) if (part.handle >= 0) bind(part)
    }

    override fun uploaded() {
        val staged = staged ?: return
        this.staged = null
        free(parts.filter { part -> staged.none { it.unit == part.unit } }, true)
        free(parts.filter { part -> staged.any { it.unit == part.unit } }, false)
        // the uploaded arrays are full: pages added later start an array of their own
        for (part in staged) part.limit = part.capacity
        parts = staged
        added.clear()
        reserve()
        refresh()
    }

    /** On llvmpipe, takes the array and texture unit of the pages added later now: it compiles every shader again when a texture appears on a free unit, which stopped the game for 5 s at the first rare glyph */
    private fun reserve() {
        if (!system.llvmpipe || !system.textureUnits.available) return
        val part = Part(system.textureUnits.allocate(), parts.sumOf { it.capacity }, maxLayers)
        part.handle = allocate(part.unit, GROW) ?: return system.textureUnits.release(part.unit)
        part.capacity = GROW
        parts = parts + part
    }

    override fun read(page: Texture): RGBA8Buffer? = read(listOf(page))[page]

    /** Pulls each array that holds one of [pages] back from the GPU once and slices their layers from it */
    override fun read(pages: Collection<Texture>): Map<Texture, RGBA8Buffer> {
        val current = synchronized(this) { parts.filter { it.handle >= 0 } }
        val layers = IdentityHashMap<Part, MutableList<Pair<Texture, Int>>>()
        for (page in pages) {
            val data = page.renderData as? OpenGlTextureData ?: continue
            val part = current.firstOrNull { it.unit == data.array } ?: continue
            if (data.index >= part.used) continue
            layers.getOrPut(part) { ArrayList() } += page to data.index
        }
        val read = IdentityHashMap<Texture, RGBA8Buffer>()
        val size = resolution * resolution * 4
        for ((part, wanted) in layers) {
            val pixels = MemoryUtil.memAlloc(size * part.capacity)
            try {
                bind(part)
                gl { glGetTexImage(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels) }
                for ((page, layer) in wanted) read[page] = RGBA8Buffer(Vec2i(resolution)).apply { data.put(0, pixels, layer * size, size) }
            } catch (error: Exception) {
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not read back the font texture array on unit ${part.unit}: $error" }
            } finally {
                MemoryUtil.memFree(pixels)
            }
        }
        return read
    }

    override fun place(page: Texture, array: Int, layer: Int, uvEnd: Vec2f?) {
        page.renderData = OpenGlTextureData(index, layer, uvEnd)
    }

    override fun assign(page: Texture, layer: Int, uvEnd: Vec2f?) {
        val part = part(layer)
        added[layer] = page
        page.renderData = OpenGlTextureData(part.unit, layer - part.start, uvEnd)
    }

    /** The array of [layer], a new one once the last one is full; under the lock of this array */
    private fun part(layer: Int): Part {
        val last = parts.lastOrNull() ?: throw IllegalStateException("The font texture array is not uploaded")
        if (layer in last || layer < last.start) return parts.of(layer)
        if (!system.textureUnits.available) {
            // no texture unit for an array of its own: the last array grows instead
            if (layer - last.start >= maxLayers) throw IllegalStateException("No texture unit is left for glyph page $layer")
            last.limit = maxLayers
            return last
        }
        val part = Part(system.textureUnits.allocate(), layer, maxLayers)
        parts = parts + part
        return part
    }

    /** Sets the samplers of every array in the shaders that draw glyphs */
    private fun refresh() {
        for ((shader, names) in shaders) for (name in names) apply(shader, name)
    }

    private fun apply(shader: TextureShader, name: String) {
        shader.use()
        shader.native.setTexture("$name[$index]", index)
        for (part in parts) if (part.handle >= 0) shader.native.setTexture("$name[${part.unit}]", part.unit)
    }

    /** Moves [part] into a new array of [capacity] layers on the GPU; false if it can not be allocated */
    private fun grow(part: Part, capacity: Int): Boolean {
        val previous = part.handle
        val handle = allocate(part.unit, capacity) ?: run {
            if (previous >= 0) bind(part)
            return false
        }
        if (previous >= 0) {
            val read = gl { glGetInteger(GL_READ_FRAMEBUFFER_BINDING) }
            val framebuffer = gl { glGenFramebuffers() }
            gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, framebuffer) }
            for (layer in 0 until part.used) {
                gl { glFramebufferTextureLayer(GL_READ_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, previous, 0, layer) }
                gl { glCopyTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, layer, 0, 0, resolution, resolution) }
            }
            gl { glBindFramebuffer(GL_READ_FRAMEBUFFER, read) }
            gl { glDeleteFramebuffers(framebuffer) }
            gl { glDeleteTextures(previous) }
        }
        val created = part.handle < 0
        part.handle = handle
        part.capacity = capacity
        if (created) refresh()
        Log.log(LogMessageType.RENDERING, LogLevels.INFO) { "Font texture array on unit ${part.unit} grew to $capacity layers (${mib(synchronized(this) { parts }.sumOf { it.capacity })} MiB in all)" }
        return true
    }

    override fun add(layer: Int) {
        val part = synchronized(this) { if (parts.isEmpty()) return; parts.of(layer) }
        val local = layer - part.start
        if (local >= part.capacity) {
            val wanted = minOf(part.limit, maxOf(local + 1, part.capacity + maxOf(GROW, part.capacity / 4)))
            if (!grow(part, wanted) && (wanted == local + 1 || !grow(part, local + 1))) {
                split(part, layer)
                return
            }
        }
        part.used = maxOf(part.used, local + 1)
    }

    /** [part] can not grow to hold [layer]: it is closed at its size, and [layer] and the pages after it move to a new array */
    private fun split(part: Part, layer: Int) {
        val moved = synchronized(this) {
            if (!system.textureUnits.available) null else {
                part.limit = layer - part.start
                val next = Part(system.textureUnits.allocate(), layer, maxLayers)
                parts = parts.flatMap { if (it === part) listOf(it, next) else listOf(it) }
                for ((pageLayer, page) in added) {
                    if (pageLayer < layer || parts.of(pageLayer) !== next) continue
                    page.renderData = OpenGlTextureData(next.unit, pageLayer - next.start, (page.renderData as OpenGlTextureData).uvEnd)
                }
                next
            }
        }
        if (moved == null || !grow(moved, minOf(maxLayers, GROW))) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "No room for glyph page $layer on the GPU, its glyphs are not drawn" }
            return
        }
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Glyph pages from $layer go to a new font texture array on unit ${moved.unit}" }
        moved.used = 1
    }

    override fun write(layer: Int, x: Int, y: Int, glyph: TextureBuffer) {
        val part = synchronized(this) { if (parts.isEmpty()) return; parts.of(layer) }
        val local = layer - part.start
        if (part.handle < 0 || local >= part.used) return
        bind(part)
        val rgba = rgba(glyph)
        gl { glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, x, y, local, rgba.size.x, rgba.size.y, 1, GL_RGBA, GL_UNSIGNED_BYTE, rgba.data) }
    }

    override fun use(shader: TextureShader, name: String) {
        if (state != TextureArrayStates.UPLOADED) throw IllegalStateException("Texture array is not uploaded yet! Are you trying to load a shader in the init phase?")
        shaders.getOrPut(shader) { mutableSetOf() } += name
        apply(shader, name)
    }

    override fun unuse(shader: TextureShader) {
        shaders -= shader
    }

    override fun load(latch: AbstractLatch?) {
        if (state != TextureArrayStates.PREPARING) throw IllegalStateException("Already loaded!")
        state = TextureArrayStates.LOADED
    }

    private fun mib(layers: Int) = layers.toLong() * resolution * resolution * 4 / (1024 * 1024)

    private companion object {
        const val CONVERTING = 4
        const val GROW = 4
        /** Arrays of fewer layers are not split further */
        const val MIN_SPLIT = 16
    }
}
