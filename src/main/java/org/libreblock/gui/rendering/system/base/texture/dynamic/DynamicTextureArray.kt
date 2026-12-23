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

package org.libreblock.gui.rendering.system.base.texture.dynamic

import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantRWLock
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.shader.ShaderUniforms
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.array.TextureArray
import org.libreblock.gui.rendering.system.base.texture.data.MipmapTextureData
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.VisibleTexels
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.lang.ref.WeakReference

abstract class DynamicTextureArray(
    val context: RenderContext,
    val initialSize: Int,
    val mipmaps: Int,
    val resolution: Int,
) : TextureArray {
    protected var textures: Array<WeakReference<DynamicTexture>?> = arrayOfNulls(initialSize)
    protected val shaders: MutableSet<TextureShader> = mutableSetOf()
    private val lock = ReentrantRWLock()

    val capacity get() = textures.size

    val size: Int
        get() {
            var size = 0
            for (texture in textures) {
                if (texture == null) {
                    continue
                }
                size++
            }
            return size
        }


    operator fun get(identifier: Any): DynamicTexture? {
        lock.acquire()
        val texture = unsafeGet(identifier)
        lock.release()
        return texture
    }

    fun unsafeGet(identifier: Any): DynamicTexture? {
        for (reference in textures) {
            val texture = reference?.get() ?: continue
            if (texture.identifier == identifier) {
                return texture
            }
        }
        return null
    }

    /** The coordinates of a texture span its layer, which a smaller image does not fill alone. */
    private fun visible(buffer: TextureBuffer) = if (buffer.size.x == resolution && buffer.size.y == resolution) VisibleTexels.of(buffer) else null

    private fun DynamicTexture.load(index: Int, creator: () -> TextureBuffer, single: Boolean = false) {
        val buffer = try {
            creator.invoke()
        } catch (error: Throwable) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Could not load dynamic texture (index=$index, identifier=${this.identifier}): $error" }
            error.printStackTrace()
            this.state = DynamicTextureState.ERROR
            return
        }

        val data = MipmapTextureData(buffer, if (single) 0 else mipmaps)
        this.data = data
        this.visible = visible(buffer)
        this.transparency = data.buffer.getTransparency()
        if (single) {
            sampler = TextureSampler.STANDALONE
            samplerFlags = sampler.flags(buffer.size.x, buffer.size.y, resolution) or ShaderTextureIds.SINGLE_LEVEL
        }
        upload(index, this)
    }

    /** Missing files give the missing image; other failures too, unless [strict] and the texture already has an image. */
    private fun DynamicTexture.loadStandalone(index: Int, strict: Boolean) {
        synchronized(this) {
            val result = try {
                source!!.load(context)
            } catch (error: Exception) {
                if (strict && data != null && error !is FileNotFoundException) throw error
                Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load standalone texture $identifier: $error" }
                null
            }
            val buffer = result?.buffer ?: MissingTexture.createImage()
            sampler = result?.let { TextureSampler.of(it.texture) } ?: TextureSampler.STANDALONE
            samplerFlags = sampler.flags(buffer.size.x, buffer.size.y, resolution) or ShaderTextureIds.SINGLE_LEVEL
            data = MipmapTextureData(buffer, 0)
            visible = visible(buffer)
            transparency = buffer.getTransparency()
        }
        if (!strict) upload(index, this) // a reload uploads every layer afterwards
    }

    fun pushRaw(identifier: Any, async: Boolean = true, creator: () -> ByteArray): DynamicTexture {
        return push(identifier, async) { ByteArrayInputStream(creator()).readTexture() }
    }

    fun push(identifier: Any, async: Boolean = true, creator: () -> TextureBuffer) = push(identifier, async, null) { load(it, creator) }

    /** A single-mip texture with nearest filtering and repeat addressing, uploaded as an external texture that survives resource reloads. */
    fun pushSingle(identifier: Any, async: Boolean = true, creator: () -> TextureBuffer) = push(identifier, async, null) { load(it, creator, true) }

    /** A standalone texture file: one mip level, sampled as its metadata says and read again on every [reload]. */
    fun pushStandalone(identifier: Any, loader: TextureLoader, async: Boolean = true) = push(identifier, async, loader) { loadStandalone(it, false) }

    private fun push(identifier: Any, async: Boolean, source: TextureLoader?, read: DynamicTexture.(Int) -> Unit): DynamicTexture {
        lock.lock()
        cleanup()
        unsafeGet(identifier)?.let { lock.unlock(); return it }

        val index = getNextIndex()

        val texture = createTexture(identifier, index)
        texture.source = source
        textures[index] = WeakReference(texture)
        texture.state = DynamicTextureState.LOADING
        lock.unlock()

        if (async) {
            DefaultIOPool += ThreadPoolRunnable(forcePool = true) { texture.read(index) }
        } else {
            texture.read(index)
        }
        return texture
    }

    fun pushOrUpdate(identifier: Any, buffer: TextureBuffer): DynamicTexture {
        lock.lock()
        cleanup()
        var existingIndex = -1
        var existing: DynamicTexture? = null
        for ((index, reference) in textures.withIndex()) {
            val texture = reference?.get() ?: continue
            if (texture.identifier == identifier) {
                existingIndex = index
                existing = texture
                break
            }
        }
        val index = if (existingIndex >= 0) existingIndex else getNextIndex()
        val texture = existing ?: createTexture(identifier, index).also {
            textures[index] = WeakReference(it)
            it.state = DynamicTextureState.LOADING
        }
        val data = MipmapTextureData(buffer, mipmaps)
        texture.data = data
        texture.visible = null // may change often
        texture.transparency = data.buffer.getTransparency()
        lock.unlock()
        upload(index, texture)
        return texture
    }

    fun clear() {
        lock.lock()
        val removed = textures.mapNotNull { it?.get() }
        textures.fill(null)
        lock.unlock()
        for (texture in removed) texture.state = DynamicTextureState.ERROR
    }

    /**
     * Runs [upload] and marks [texture] loaded, only while it still holds layer [index] (a texture that lost it fails)
     * and the uploaded storage has that layer (else the next bulk [upload] writes and loads it).
     * Neither the upload nor the state listeners run under the array lock.
     */
    protected fun uploadOwned(index: Int, texture: DynamicTexture, upload: () -> Unit) {
        if (!owns(index, texture)) {
            texture.state = DynamicTextureState.ERROR
            return
        }
        if (index !in 0 until allocatedLayers) return
        upload()
        texture.setStateIf(DynamicTextureState.LOADED) { owns(index, texture) }
    }

    private fun owns(index: Int, texture: DynamicTexture): Boolean {
        lock.acquire()
        val owned = textures.getOrNull(index)?.get() === texture
        lock.release()
        return owned
    }

    /** Layers of the uploaded storage, -1 while none is uploaded. Only changed on the render thread by [uploaded] and [unloaded]. */
    @Volatile
    protected var allocatedLayers = -1
        private set

    /** Call once the storage of [layers] layers is uploaded and published: the [written] textures (by layer) are loaded now. */
    protected fun uploaded(layers: Int, written: List<Pair<Int, DynamicTexture>>) {
        allocatedLayers = layers
        for ((index, texture) in written) texture.setStateIf(DynamicTextureState.LOADED) { owns(index, texture) }
    }

    /** Call once the storage is deleted */
    protected fun unloaded() {
        allocatedLayers = -1
    }

    /** The images of every level of [texture]'s layer: its mip levels, each filled to the layer as its sampler says. */
    protected fun levels(texture: DynamicTexture): List<TextureBuffer> {
        val data = texture.data ?: throw IllegalArgumentException("No texture data?")
        return data.collect().mapIndexed { level, image -> texture.sampler.fill(image, resolution shr level) }
    }


    override fun use(shader: TextureShader, name: String) {
        shaders += shader
        unsafeUse(shader, name)
    }

    override fun unuse(shader: TextureShader) {
        shaders -= shader
    }


    private fun getNextIndex(): Int {
        lock.lock()
        for ((index, texture) in textures.withIndex()) {
            if (texture?.get() == null) {
                lock.unlock()
                return index
            }
        }
        val nextIndex = textures.size
        grow()
        lock.unlock()
        return nextIndex
    }

    override fun load(latch: AbstractLatch?) = Unit
    override fun upload(latch: AbstractLatch?) = upload()

    private fun grow() {
        lock.lock()
        val textures: Array<WeakReference<DynamicTexture>?> = arrayOfNulls(textures.size + initialSize)
        for ((index, texture) in this.textures.withIndex()) {
            if (texture == null) continue
            textures[index] = texture
        }
        this.textures = textures

        context.queue += { context.profiler("dynamic textures") { unload(); upload() } }
        lock.unlock()
    }

    private fun cleanup() {
        lock.lock()
        for ((index, reference) in textures.withIndex()) {
            if (reference == null) continue
            val texture = reference.get()
            if (texture != null && texture.state != DynamicTextureState.ERROR) continue // not gced yet, keep it for now
            textures[index] = null
        }
        lock.unlock()
    }

    /** A resource reload: standalone textures are read again, then every layer is uploaded again. */
    fun reload() {
        lock.lock()
        val standalone = textures.withIndex().mapNotNull { (index, reference) -> reference?.get()?.takeIf { it.source != null }?.let { index to it } }
        lock.unlock()
        for ((index, texture) in standalone) texture.loadStandalone(index, true)
        unload()
        upload()
    }


    protected abstract fun upload(index: Int, texture: DynamicTexture)
    protected abstract fun upload()
    protected abstract fun unload()
    protected abstract fun unsafeUse(shader: TextureShader, name: String = ShaderUniforms.TEXTURES)
    protected abstract fun createTexture(identifier: Any, index: Int): DynamicTexture
}
