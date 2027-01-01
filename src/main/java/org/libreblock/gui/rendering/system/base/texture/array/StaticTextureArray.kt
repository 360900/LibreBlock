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

package org.libreblock.gui.rendering.system.base.texture.array

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.AbstractLatch.Companion.child
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.animator.SpriteAnimator
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.file.PNGTextureLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.AtlasStitcher
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

abstract class StaticTextureArray(
    val context: RenderContext,
    val async: Boolean,
    mipmaps: Int,
) : TextureArray {
    var mipmaps = mipmaps
        private set
    protected val layout = TextureArrayLayout(context.system.textureUnits)
    protected abstract val maxLayers: Int
    /** The largest texture side the device and a layer take */
    open val maxResolution: Int by lazy { AtlasStitcher.computeMaxAtlasSide(minOf(context.system.maxTextureSize, TextureArrayLayout.MAX_RESOLUTION), context.system.maxSingleAllocationBytes) }
    /** Keyed by name, [Standalone] file or [SpriteTextureLoader]: one file can be an atlas sprite and a standalone image at once. */
    protected val named: MutableMap<Any, Texture> = mutableMapOf()
    /** The [model] textures by id and by file, so [get] finds them without allocating. */
    private val models: MutableMap<ResourceLocation, Texture> = mutableMapOf()
    protected val other: MutableSet<Texture> = mutableSetOf()
    protected val pending: MutableList<Texture> = mutableListOf()
    private val session: MutableSet<Texture> = mutableSetOf()
    private val atlasTextures: MutableSet<Texture> = mutableSetOf()
    /** The textures of [registerEarly] that nothing has asked for yet */
    private val early: MutableSet<Texture> = mutableSetOf()
    private val shaders: MutableMap<TextureShader, MutableSet<String>> = mutableMapOf()
    private val applied: MutableMap<TextureShader, Set<Int>> = mutableMapOf()
    private val lock = RWLock.rwlock()

    /** Rises with every [unloadSession]: the textures pushed before it are freed, so whoever keeps them has to make them again */
    @Volatile
    var sessionGeneration = 0
        private set

    /** Rises whenever textures gain, lose or change their layers */
    @Volatile
    var revision = 0
        private set

    val animator = SpriteAnimator(context)
    var state: TextureArrayStates = TextureArrayStates.PREPARING
        protected set

    final override fun use(shader: TextureShader, name: String) {
        shaders.getOrPut(shader) { mutableSetOf() } += name
        apply(shader, name)
    }

    override fun unuse(shader: TextureShader) {
        shaders -= shader
        applied -= shader
    }

    protected fun refreshShaders() {
        revision++
        for ((shader, names) in shaders) {
            for (name in names) {
                apply(shader, name)
            }
        }
    }

    private fun apply(shader: TextureShader, name: String) {
        checkReady()
        val current = arrayIndices().toSet()
        val previous = applied[shader] ?: emptySet()
        applied[shader] = current
        shader.use()
        for (index in previous - current) {
            setTexture(shader, name, index, 0)
        }
        for (index in current) {
            setTexture(shader, name, index, index)
        }
    }

    fun arrayIndices(): Collection<Int> = layout.indices

    protected abstract fun setTexture(shader: TextureShader, name: String, index: Int, textureUnit: Int)

    protected open fun checkReady() = Unit


    operator fun get(name: ResourceLocation): Texture? = lookup(name)

    fun spriteOrMissing(atlas: TextureAtlasType, id: ResourceLocation): Texture? =
        lookup(SpriteTextureLoader(atlas, id))?.takeIf { it.uploaded }
            ?: lookup(SpriteTextureLoader(atlas, MissingTexture.ID))?.takeIf { it.uploaded }

    private fun lookup(name: Any): Texture? {
        val state = state
        if (state != TextureArrayStates.UPLOADED) {
            lock.acquire()
        }
        val texture = named[name] ?: (name as? ResourceLocation)?.let(models::get)
        if (state != TextureArrayStates.UPLOADED) {
            lock.release()
        }
        return texture
    }

    operator fun plusAssign(texture: Texture) = push(texture)

    fun pushAtlas(texture: Texture) {
        lock.lock()
        atlasTextures += texture
        lock.unlock()
        push(texture)
        lock.lock()
        session -= texture
        lock.unlock()
    }

    fun push(texture: Texture) {
        if (state == TextureArrayStates.PREPARING) {
            lock.lock()
            texture.removed = false
            other += texture
            lock.unlock()
        } else {
            lock.lock()
            texture.removed = false
            pending += texture
            session += texture
            lock.unlock()
        }
        if (texture.state != TextureStates.LOADED && async) {
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { texture.load(context) }
        }
    }

    open fun create(name: ResourceLocation, mipmaps: Boolean = true, loader: TextureLoader = PNGTextureLoader(name)) = register(name, mipmaps, loader)

    /** The image at [file] itself, never an atlas sprite loaded from it. */
    fun standalone(file: ResourceLocation) = register(Standalone(file), true, PNGTextureLoader(file))

    /** Sprite [id] of [atlas], following the atlases of every resource load; [file] also makes it reachable by that file id. */
    fun sprite(atlas: TextureAtlasType, id: ResourceLocation, mipmaps: Boolean = true, file: ResourceLocation? = null) =
        SpriteTextureLoader(atlas, id).let { register(it, mipmaps, it, if (file == null) emptyList() else listOf(file)) }

    /** Registers the GUI sprites of [atlases] before they are drawn, so that they are not loaded and uploaded in the frame that shows them first; those that take too much memory load then */
    fun registerEarly(atlases: TextureAtlasRegistry) {
        for (id in earlySprites(atlases)) SpriteTextureLoader(TextureAtlasType.GUI, id).let { register(it, true, it, early = true) }
    }

    /** Forgets the sprites of [registerEarly] that nothing has used yet and [atlases] lack or make too large */
    private fun forgetEarly(atlases: TextureAtlasRegistry) {
        val keep = earlySprites(atlases)
        remove(lock.locked { early.filterTo(HashSet()) { (it.loader as SpriteTextureLoader).id !in keep } })
    }

    private fun earlySprites(atlases: TextureAtlasRegistry) = ArrayGrowth.early(atlases[TextureAtlasType.GUI]?.sprites?.mapValues { (_, sprite) -> Vec2i(sprite.width, sprite.height) } ?: emptyMap(), mipmaps, maxResolution)

    /** Uploads the textures registered since, on the render thread; sprites come from atlases in memory, so they do not wait for a worker that is busy with chunks, only files do */
    fun uploadLate() {
        if (state == TextureArrayStates.UPLOADED) {
            for (texture in lock.locked { pending.filter { it.state == TextureStates.DECLARED && it.loader is SpriteTextureLoader } }) texture.load(context)
        }
        if (state != TextureArrayStates.UPLOADED || lock.locked { pending.any { it.state == TextureStates.DECLARED } }) load(null)
        if (state == TextureArrayStates.UPLOADED && lock.locked { pending.none { it.state == TextureStates.LOADED } }) return // dropped ones wait for a reload
        upload(null)
    }

    /** Model texture [id], from the items atlas, else the blocks atlas, of every resource load. */
    fun model(id: ResourceLocation) = SpriteTextureLoader(null, id).let { register(it, true, it, listOf(id, ResourceLocation(id.namespace, "textures/${id.path}.png"))) }

    private fun register(key: Any, mipmaps: Boolean, loader: TextureLoader, files: List<ResourceLocation> = emptyList(), early: Boolean = false): Texture {
        lock.lock()
        val existing = named[key]
        if (existing != null) {
            for (file in files) models[file] = existing
            if (!early) this.early -= existing
            lock.unlock()
            return existing
        }
        val texture = Texture(loader, if (mipmaps) this.mipmaps else 0)
        named[key] = texture
        if (early) this.early += texture
        for (file in files) models[file] = texture

        if (state != TextureArrayStates.PREPARING) {
            pending += texture
            session += texture
        }
        lock.unlock()
        if (async) {
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { texture.load(context) }
        }

        return texture
    }

    abstract fun findResolution(size: Vec2i): Vec2i


    private fun load(latch: AbstractLatch, textures: Collection<Texture>) {
        for (texture in textures) {
            if (texture.state != TextureStates.DECLARED) continue

            latch.inc()
            DefaultThreadPool += ThreadPoolRunnable(ThreadPool.Priorities.HIGH) {
                try {
                    texture.load(context)
                } finally {
                    latch.dec()
                }
            }
        }
    }

    protected abstract fun upload(textures: Collection<Texture>)

    abstract fun update(texture: Texture)

    override fun load(latch: AbstractLatch?) {
        if (state == TextureArrayStates.PREPARING) {
            val latch = latch.child(0)
            load(latch, named.values)
            load(latch, other)
            latch.await()
            state = TextureArrayStates.LOADED
            return
        }

        val textures = lock.locked { pending.toList() }
        if (textures.isEmpty()) return
        val latch = latch.child(0)
        load(latch, textures)
        latch.await()
    }

    override fun upload(latch: AbstractLatch?) {
        when (state) {
            TextureArrayStates.LOADED -> {
                upload(fitting(named.values + other))
                named.clear()
                models.clear()
                other.clear()
                state = TextureArrayStates.UPLOADED
            }

            TextureArrayStates.UPLOADED -> {
                val textures = late()
                if (textures.isEmpty()) return
                Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Uploading ${textures.size} late textures: ${textures.take(LOGGED_TEXTURES).joinToString()}" }
                upload(fitting(textures))
            }

            else -> throw IllegalStateException("Not loaded!")
        }
    }

    /** The loaded textures the next [upload] gives their layers */
    protected fun late(): List<Texture> = lock.locked { pending.filter { it.state == TextureStates.LOADED } }

    /** Takes [textures] out of [pending]; those too large for any array are dropped and stay pending for a later reload. */
    private fun fitting(textures: Collection<Texture>): List<Texture> {
        val (oversized, fitting) = textures.partition { it.state == TextureStates.LOADED && TextureArrayLayout.resolution(it.size, maxResolution) < 0 }
        animator.remove(oversized.toSet())
        for (texture in oversized) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Texture $texture exceeds max resolution ($maxResolution): ${texture.size}" }
            texture.drop()
        }
        lock.locked {
            pending.removeAll(fitting.toSet())
            for (texture in oversized) if (texture !in pending) pending += texture
        }
        return fitting
    }

    /** [upload], but the pixels of the pending textures are left to [uploads]: they only get their layers, which is enough for their uv transforms */
    open fun place(latch: AbstractLatch?) = upload(latch)

    /** The pixel uploads [place] left, in slices for the render thread, in order; those of [first] run now */
    open fun uploads(first: Set<Texture> = emptySet()): List<() -> Unit> = emptyList()

    /** Loads the textures registered since and gives them their layers; their pixels follow in later frames */
    fun placeLate(frames: ReloadFrames) {
        frames.work("texture load") { load(null) }
        reserve(frames)
        frames.gl("texture upload", frames.now("texture upload") { place(null); uploads() })
    }

    fun textureCount(): Int = named.size + other.size + pending.size

    fun arrayCount(): Int = layout.size

    open fun unloadSession() {
        lock.lock()
        sessionGeneration++
        forget(session.toSet())
        lock.unlock()
        refreshShaders()
    }

    open fun unloadAtlas() {
        lock.lock()
        forget(atlasTextures.toSet())
        lock.unlock()
        refreshShaders()
    }

    /** Runs the animation of [texture], unless the texture was removed while it was loaded */
    internal fun animate(texture: Texture) = lock.locked { if (!texture.removed) texture.animation?.let(animator::add) }

    /** The next upload leaves [textures] out, which are about to be [removed][remove]; on any thread */
    fun withdraw(textures: Set<Texture>) {
        if (textures.isNotEmpty()) lock.locked { pending.removeAll(textures) }
    }

    /** What is kept of earlier drawings is drawn again, with other textures; on the render thread */
    fun redraw() {
        revision++
    }

    /** Frees the layers of [textures], which no name finds any more; on the render thread. */
    fun remove(textures: Set<Texture>) {
        if (textures.isEmpty()) return
        lock.lock()
        forget(textures)
        lock.unlock()
        refreshShaders()
    }

    /** Frees the layers of [textures] and drops them from every collection; the caller holds [lock]. */
    private fun forget(textures: Set<Texture>) {
        if (textures.isEmpty()) return
        for (texture in textures) texture.removed = true
        animator.remove(textures)
        unload(textures)
        // one pass each: a world has thousands of textures
        for (collection in listOf(pending, other, named.values, models.values, session, atlasTextures, early)) collection.removeIf { it in textures }
    }

    protected open fun unload(textures: Collection<Texture>) = Unit

    /** Every texture that holds a layer */
    fun uploaded(): Collection<Texture> = layout.textures

    /** Drops [textures], which have no layer any more, until a reload loads them again */
    protected fun postpone(textures: Set<Texture>) {
        animator.remove(textures)
        for (texture in textures) texture.drop()
        lock.locked { pending += textures }
    }

    /** Rebuilds the arrays of [slots] with the current [mipmaps]; the pixels may be left to [uploads] */
    protected abstract fun reupload(slots: List<TextureArrayLayout.Slot>)

    protected fun levels(array: TextureArrayLayout.LayeredArray) = if (array.levels > 0) array.levels else mipmaps

    /** The images [texture] fills the levels of its layer in [array] with */
    fun images(texture: Texture, array: TextureArrayLayout.LayeredArray): List<TextureBuffer> {
        val images = texture.data.collect().take(levels(array) + 1)
        if (array.dedicated) return images
        val padding = texture.sprite?.padding ?: 0
        return images.mapIndexed { level, image -> texture.sampler.fill(image, array.resolution shr level, padding shr level) }
    }

    /** The mipmap levels of the arrays for [requested] levels: no more than the blocks atlas of [atlases] has. */
    fun levels(requested: Int, atlases: TextureAtlasRegistry?) = minOf(requested, atlases?.get(TextureAtlasType.BLOCKS)?.mipLevel ?: requested)

    /** The textures of a resource reload, loaded but not used yet */
    class Rebuild internal constructor(internal val levels: Int, internal val atlases: TextureAtlasRegistry?, internal val loaded: Map<Texture, Texture.Snapshot>)

    /** Every uploaded or waiting texture; a declared one loads later anyway */
    private fun reloadable(): Set<Texture> = lock.locked { uploaded().toSet() + pending.filter { it.state != TextureStates.DECLARED } }

    /**
     * Loads every uploaded or waiting texture again, from [atlases] (the current ones by default) and with the [levels] of [mipmaps]; on the workers, the textures stay as they are until [apply].
     * Unless [reload], null while the arrays already have those levels. Only the render thread, through [frames], looks at the layers: it changes them without a lock.
     */
    fun prepareRebuild(mipmaps: Int, atlases: TextureAtlasRegistry? = context.textures.atlases, reload: Boolean = true, frames: ReloadFrames = ReloadFrames()): Rebuild? {
        if (state != TextureArrayStates.UPLOADED) return null
        val levels = levels(mipmaps, atlases)
        if (!reload && levels == this.mipmaps) return null
        val textures = frames.now("texture placement") { reloadable() }
        return frames.work("texture load") { read(textures, levels, atlases) }
    }

    private fun read(textures: Set<Texture>, levels: Int, atlases: TextureAtlasRegistry?): Rebuild {
        val loaded = ConcurrentHashMap<Texture, Texture.Snapshot>()
        val failure = AtomicReference<Throwable>()
        val latch = SimpleLatch(0)
        for (texture in textures) {
            val strict = texture.state == TextureStates.LOADED
            latch.inc()
            DefaultThreadPool += ThreadPoolRunnable(ThreadPool.Priorities.HIGH) {
                try {
                    loaded[texture] = texture.read(context, strict, atlases, levels)
                } catch (error: Throwable) {
                    failure.compareAndSet(null, error)
                } finally {
                    latch.dec()
                }
            }
        }
        latch.await()
        failure.get()?.let { throw it }
        return Rebuild(levels, atlases, loaded)
    }

    /** Gets the memory [apply] of [rebuild] needs off the render thread, as far as the driver can */
    open fun reserve(rebuild: Rebuild, frames: ReloadFrames) = Unit

    /** The same for the textures that [load] prepared and the next [place] gives their layers */
    open fun reserve(frames: ReloadFrames) = Unit

    /**
     * Changes every texture to what [rebuild] loaded and places it into a layer of the resolution it now needs; one too large for any array is dropped. On the render thread.
     * Only the pixels of [first] are there then, those of the others are left to the returned uploads.
     */
    fun apply(rebuild: Rebuild, first: Set<Texture> = emptySet()): List<() -> Unit> {
        val previous = mipmaps
        mipmaps = rebuild.levels // the workers load with these from now on
        val reloadable = reloadable()
        val loaded = IdentityHashMap<Texture, Texture.Snapshot>(reloadable.size)
        try {
            // some came after the others were loaded
            for (texture in reloadable) loaded[texture] = rebuild.loaded[texture] ?: texture.read(context, texture.state == TextureStates.LOADED, rebuild.atlases, rebuild.levels)
        } catch (error: Throwable) {
            mipmaps = previous
            throw error
        }
        // Until the new layers are placed, a step would write frames that do not match the layer.
        animator.remove(reloadable)
        for ((texture, snapshot) in loaded) texture.restore(snapshot)
        rebuild.atlases?.let(::forgetEarly)
        val (fits, replace) = uploaded().filter { it.state == TextureStates.LOADED }.partition { texture ->
            val resolution = TextureArrayLayout.resolution(texture.size, maxResolution)
            val slot = layout[texture]!!
            when {
                resolution < 0 -> false
                slot.array.dedicated -> slot.array.size == texture.size && slot.levels == texture.ownLevels
                else -> resolution <= TextureArrayLayout.SHARED_RESOLUTION
            }
        }
        unload(replace)
        lock.locked { pending += replace }
        layout.refit(fits.associateWith { it.size }, maxLayers, maxResolution)
        reupload(fits.map { layout[it]!! })
        refreshShaders() // the textures moved, also when none is left to place
        place(null)
        for (texture in reloadable) if (texture.uploaded && layout[texture] != null) texture.animation?.let(animator::add)
        return uploads(first)
    }

    /** [prepareRebuild] and [apply] at once, on the render thread */
    fun rebuild(mipmaps: Int, atlases: TextureAtlasRegistry? = context.textures.atlases, reload: Boolean = true) {
        val rebuild = prepareRebuild(mipmaps, atlases, reload) ?: return
        for (upload in apply(rebuild)) upload()
    }

    private companion object {
        const val LOGGED_TEXTURES = 32
    }

    private data class Standalone(val file: ResourceLocation)
}
