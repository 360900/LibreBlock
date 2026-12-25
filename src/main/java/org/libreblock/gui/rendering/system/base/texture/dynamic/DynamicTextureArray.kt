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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantRWLock
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.shader.ShaderUniforms
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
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
import kotlin.math.max
import kotlin.math.min

abstract class DynamicTextureArray(
    val context: RenderContext,
    val initialSize: Int,
    val mipmaps: Int,
    resolution: Int,
) : TextureArray {
    /** Texture coordinates address a sheet of this size, whatever the [resolution] of the layers is. */
    val base = resolution

    /** The size of every layer, a multiple of [base]: grows with the largest image, and shrinks with it once every layer is uploaded again */
    @Volatile
    var resolution = resolution
        private set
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

    /** The part of the [base] sheet that [buffer] covers: its own size, a larger image is scaled to fit. */
    fun covered(buffer: TextureBuffer): Vec2i {
        val side = max(buffer.size.x, buffer.size.y)
        if (side <= base) return buffer.size
        return Vec2i(max(1, buffer.size.x * base / side), max(1, buffer.size.y * base / side))
    }

    /** The coordinates of a texture span its layer, which a smaller image does not fill alone. */
    private fun visible(buffer: TextureBuffer) = covered(buffer).let { if (it.x == base && it.y == base) VisibleTexels.of(buffer) else null }

    private fun flags(sampler: TextureSampler, buffer: TextureBuffer) = covered(buffer).let { sampler.flags(it.x, it.y, base) }

    /** The layer size that keeps all texels of [buffer], up to [MAX_RESOLUTION]. */
    private fun fitting(buffer: TextureBuffer): Int {
        val side = min(max(buffer.size.x, buffer.size.y), max(base, MAX_RESOLUTION))
        var size = base
        while (size < side) size *= 2
        return size
    }

    /** Makes every layer large enough for all texels of [buffer], which its texture holds already: a [resize] meanwhile counts it. */
    private fun fit(buffer: TextureBuffer) {
        val size = fitting(buffer)
        lock.lock()
        val grown = size > resolution
        if (grown) resolution = size
        lock.unlock()
        if (grown) queueUpload()
    }

    /** Makes every layer as large as the largest image in use needs. */
    private fun resize() {
        lock.lock()
        resolution = textures.maxOfOrNull { reference -> reference?.get()?.data?.let { fitting(it.buffer) } ?: base } ?: base
        lock.unlock()
    }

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
            samplerFlags = flags(sampler, buffer) or ShaderTextureIds.SINGLE_LEVEL
        }
        fit(buffer)
        upload(index, this)
    }

    /** Missing files give the missing image; other failures too, unless [strict] and the texture already has an image. */
    private fun DynamicTexture.readStandalone(strict: Boolean): Standalone {
        val result = try {
            source!!.load(context)
        } catch (error: Exception) {
            if (strict && data != null && error !is FileNotFoundException) throw error
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Can not load standalone texture $identifier: $error" }
            null
        }
        val buffer = result?.buffer ?: MissingTexture.createImage()
        return Standalone(buffer, result?.let { TextureSampler.of(it.texture) } ?: TextureSampler.STANDALONE, visible(buffer), buffer.getTransparency())
    }

    private fun DynamicTexture.apply(standalone: Standalone) = synchronized(this) {
        sampler = standalone.sampler
        samplerFlags = flags(sampler, standalone.buffer) or ShaderTextureIds.SINGLE_LEVEL
        data = MipmapTextureData(standalone.buffer, 0)
        visible = standalone.visible
        transparency = standalone.transparency
    }

    private fun DynamicTexture.loadStandalone(index: Int) {
        synchronized(this) { apply(readStandalone(false)) } // a reload waits for it
        fit(data!!.buffer)
        upload(index, this)
    }

    internal class Standalone(val buffer: TextureBuffer, val sampler: TextureSampler, val visible: VisibleTexels?, val transparency: TextureTransparencies)

    /** The images of the standalone textures for a [reload] */
    class Prepared internal constructor(internal val textures: List<Triple<Int, DynamicTexture, Standalone>>)

    fun pushRaw(identifier: Any, async: Boolean = true, creator: () -> ByteArray): DynamicTexture {
        return push(identifier, async) { ByteArrayInputStream(creator()).readTexture() }
    }

    fun push(identifier: Any, async: Boolean = true, creator: () -> TextureBuffer) = push(identifier, async, null) { load(it, creator) }

    /** A single-mip texture with nearest filtering and repeat addressing, uploaded as an external texture that survives resource reloads. */
    fun pushSingle(identifier: Any, async: Boolean = true, creator: () -> TextureBuffer) = push(identifier, async, null) { load(it, creator, true) }

    /** A standalone texture file: one mip level, sampled as its metadata says and read again on every [reload]. */
    fun pushStandalone(identifier: Any, loader: TextureLoader, async: Boolean = true) = push(identifier, async, loader) { loadStandalone(it) }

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
        fit(buffer)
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
     * and the uploaded storage has a layer for it (else it waits for a larger one; a bulk [upload] that failed is tried again now).
     * [upload] gets the layer size of the storage: another thread may change [resolution] at any time.
     * Neither the upload nor the state listeners run under the array lock.
     */
    protected fun uploadOwned(index: Int, texture: DynamicTexture, upload: (resolution: Int) -> Unit) {
        if (!owns(index, texture)) {
            texture.state = DynamicTextureState.ERROR
            return
        }
        if (failed) return reupload()
        val size = allocatedResolution
        if (size != resolution || index !in 0 until allocatedLayers) {
            waiting[index] = WeakReference(texture)
            return
        }
        upload(size)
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

    /** The size of the uploaded storage, or of the last one while there is none */
    private var lastLayers = initialSize
    private var allocatedResolution = resolution

    /** The texels of the smallest storage that the GPU refused: none of that size is tried before the next [reload], as every upload would wait for the driver to refuse it */
    private var refused = Long.MAX_VALUE

    /** The last bulk [upload] failed and left no storage: the next upload of any kind tries it again. */
    @Volatile
    protected var failed = false
        private set

    /** The textures that had data before the storage had room for them, by layer; render thread only */
    private val waiting = LinkedHashMap<Int, WeakReference<DynamicTexture>>()

    /**
     * The storage sizes to try, the best first: a layer for every texture goes before detail, and the last size had room before.
     * The layers are as large as one of the images needs, or as they were; the smallest size is the last, there every texture that had a layer keeps it.
     */
    private fun sizes(): Set<Pair<Int, Int>> {
        lock.acquire()
        val layers = max(textures.size, lastLayers)
        val resolutions = textures.mapNotNullTo(sortedSetOf(allocatedResolution, base)) { reference -> reference?.get()?.data?.let { fitting(it.buffer) } }
        lock.release()
        val sizes = linkedSetOf(layers to resolution)
        for (resolution in resolutions.descendingSet()) if (resolution <= this.resolution) sizes += layers to resolution
        sizes += lastLayers to allocatedResolution
        sizes += lastLayers to base
        return sizes
    }

    private fun texels(layers: Int, resolution: Int) = layers.toLong() * resolution * resolution

    /** Every layer gets this size; an image that needs more meanwhile queues another [enlarge] */
    private fun select(resolution: Int) {
        lock.lock()
        this.resolution = resolution
        lock.unlock()
    }

    /** The bulk [upload] of every texture, replacing the uploaded storage if there is one; the size of the previous one is taken if the GPU refuses more */
    private fun reupload() {
        if (allocatedLayers >= 0) unload()
        resize()
        waiting.clear()
        failed = true
        val smallest = lastLayers to base // always tried: nothing is drawn without a storage
        for ((layers, resolution) in sizes()) {
            val texels = texels(layers, resolution)
            if (texels >= refused && (layers to resolution) != smallest) continue
            select(resolution)
            upload(layers, resolution)
            if (allocatedLayers >= 0) break
            refused = min(refused, texels)
        }
        failed = allocatedLayers < 0
        for ((index, reference) in textures.withIndex()) {
            if (index >= allocatedLayers && reference?.get()?.data != null) waiting[index] = reference
        }
    }

    /** Makes the uploaded storage as large as needed: the layers it holds are kept, only those of [waiting] and those that had lost detail are uploaded. If the GPU refuses every other size, the storage stays as it is and those without a layer go on waiting. */
    private fun enlarge() {
        if (failed) return reupload()
        val previous = allocatedResolution
        resize()
        for ((layers, resolution) in sizes()) {
            val current = layers == allocatedLayers && resolution == allocatedResolution
            val texels = texels(layers, resolution)
            if (!current && texels >= refused) continue
            select(resolution)
            if (current) break
            failed = true // one that throws is made up for by the next upload
            val written = extend(layers, resolution)
            failed = false
            if (written != null) {
                uploaded(layers, written, resolution)
                if (resolution > previous) reduced(previous, written)
                break
            }
            refused = min(refused, texels)
        }
        val textures = waiting.toList()
        waiting.clear()
        for ((index, texture) in textures) texture.get()?.let { upload(index, it) }
    }

    /** Adds the drawn textures to [waiting] whose layers had less detail than their images in the [previous] layer size, except those just [written] */
    private fun reduced(previous: Int, written: List<Pair<Int, DynamicTexture>>) {
        val done = written.mapTo(HashSet()) { it.first }
        for ((index, reference) in textures.withIndex()) {
            val texture = reference?.get() ?: continue
            if (index in done || texture.state != DynamicTextureState.LOADED) continue
            if (texture.data?.let { fitting(it.buffer) > previous } == true) waiting[index] = reference
        }
    }

    /**
     * Replaces the storage by one of [layers] layers of [resolution] that has the content of every uploaded layer, and returns the textures it wrote again.
     * Null if the GPU refused it: the previous storage is then still there and drawn.
     */
    protected abstract fun extend(layers: Int, resolution: Int): List<Pair<Int, DynamicTexture>>?

    /** The layers and layer size of the uploaded storage */
    protected val allocated: Pair<Int, Int> get() = allocatedLayers to allocatedResolution

    /** Call once the storage of [layers] layers of [resolution] is uploaded and published: the [written] textures (by layer) are loaded now. */
    protected fun uploaded(layers: Int, written: List<Pair<Int, DynamicTexture>>, resolution: Int) {
        allocatedResolution = resolution
        allocatedLayers = layers
        lastLayers = layers
        for ((index, texture) in written) if (waiting[index]?.get() === texture) waiting -= index
        for ((index, texture) in written) texture.setStateIf(DynamicTextureState.LOADED) { owns(index, texture) }
    }

    /** Call once the storage is deleted */
    protected fun unloaded() {
        allocatedLayers = -1
    }

    /** The images of every level of [texture]'s layer: its mip levels, each filled to the layer as its sampler says. */
    protected fun levels(texture: DynamicTexture, resolution: Int): List<TextureBuffer> {
        val data = texture.data ?: throw IllegalArgumentException("No texture data?")
        val covered = covered(data.buffer)
        val scale = resolution / base
        return data.collect().mapIndexed { level, image -> texture.sampler.fill(image.scaled(max(1, covered.x * scale shr level), max(1, covered.y * scale shr level)), resolution shr level) }
    }

    private fun TextureBuffer.scaled(width: Int, height: Int): TextureBuffer {
        if (size.x == width && size.y == height) return this
        val scaled = create(Vec2i(width, height))
        for (y in 0 until height) {
            val sourceY = y * size.y / height
            for (x in 0 until width) {
                val sourceX = x * size.x / width
                scaled.setRGBA(x, y, getR(sourceX, sourceY), getG(sourceX, sourceY), getB(sourceX, sourceY), getA(sourceX, sourceY))
            }
        }
        return scaled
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
    override fun upload(latch: AbstractLatch?) {
        refused = Long.MAX_VALUE
        reupload()
    }

    private fun grow() {
        lock.lock()
        val textures: Array<WeakReference<DynamicTexture>?> = arrayOfNulls(textures.size + max(initialSize, textures.size / 2))
        for ((index, texture) in this.textures.withIndex()) {
            if (texture == null) continue
            textures[index] = texture
        }
        this.textures = textures

        queueUpload()
        lock.unlock()
    }

    private fun queueUpload() {
        context.queue += {
            // the first upload takes the current size
            if (allocatedLayers >= 0 || failed) context.profiler("dynamic textures") { enlarge() }
        }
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

    /** Reads the standalone textures again, on any thread; they stay as they are until [reload] */
    fun prepareReload(): Prepared {
        val standalone = lock.locked { textures.withIndex().mapNotNull { (index, reference) -> reference?.get()?.takeIf { it.source != null }?.let { index to it } } }
        return Prepared(standalone.map { (index, texture) -> Triple(index, texture, synchronized(texture) { texture.readStandalone(true) }) })
    }

    /** A resource reload: standalone textures are read again and uploaded. The other layers are only uploaded again for a storage of another size: replacing it waits until the driver is done with everything uploaded before. */
    fun reload(prepared: Prepared = prepareReload()) {
        val standalone = lock.locked { prepared.textures.filter { (index, texture) -> textures.getOrNull(index)?.get() === texture } }
        for ((_, texture, image) in standalone) texture.apply(image)
        refused = Long.MAX_VALUE
        resize()
        if (failed || allocatedLayers < capacity || allocatedResolution != resolution) return reupload()
        for ((index, texture) in standalone) upload(index, texture)
    }


    protected abstract fun upload(index: Int, texture: DynamicTexture)
    /** Uploads every texture of the first [layers] layers into new storage with layers of [resolution]; one that throws, or returns without [uploaded] because the GPU refused the storage, leaves none behind. */
    protected abstract fun upload(layers: Int, resolution: Int)
    protected abstract fun unload()
    protected abstract fun unsafeUse(shader: TextureShader, name: String = ShaderUniforms.TEXTURES)
    protected abstract fun createTexture(identifier: Any, index: Int): DynamicTexture

    companion object {
        private const val MAX_RESOLUTION = 1024
    }
}
