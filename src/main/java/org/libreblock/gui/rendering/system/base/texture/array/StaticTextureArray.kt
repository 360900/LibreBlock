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
import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.AbstractLatch.Companion.child
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.animator.SpriteAnimator
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.loader.file.PNGTextureLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

abstract class StaticTextureArray(
    val context: RenderContext,
    val async: Boolean,
    val mipmaps: Int,
) : TextureArray {
    protected val named: MutableMap<ResourceLocation, Texture> = mutableMapOf()
    protected val other: MutableSet<Texture> = mutableSetOf()
    protected val pending: MutableList<Texture> = mutableListOf()
    private val session: MutableSet<Texture> = mutableSetOf()
    protected val atlasTextures: MutableSet<Texture> = mutableSetOf()
    private val shaders: MutableMap<TextureShader, MutableSet<String>> = mutableMapOf()
    private val applied: MutableMap<TextureShader, Set<Int>> = mutableMapOf()
    private var baseAnimations = 0
    private val lock = RWLock.rwlock()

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

    protected abstract fun arrayIndices(): Collection<Int>

    protected abstract fun setTexture(shader: TextureShader, name: String, index: Int, textureUnit: Int)

    protected open fun checkReady() = Unit


    operator fun get(name: ResourceLocation): Texture? {
        val state = state
        if (state != TextureArrayStates.UPLOADED) {
            lock.acquire()
        }
        val texture = this.named[name]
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
            other += texture
            lock.unlock()
        } else {
            lock.lock()
            pending += texture
            session += texture
            lock.unlock()
        }
        if (texture.state != TextureStates.LOADED && async) {
            DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { texture.load(context) }
        }
    }

    open fun create(name: ResourceLocation, mipmaps: Boolean = true, loader: TextureLoader = PNGTextureLoader(name)): Texture {
        lock.lock()
        named[name]?.let { lock.unlock(); return it }
        val texture = Texture(loader, if (mipmaps) this.mipmaps else 0)
        named[name] = texture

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
            DefaultThreadPool += ThreadPoolRunnable(ThreadPool.Priorities.HIGH) { texture.load(context); latch.dec() }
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
            baseAnimations = animator.size
            return
        }

        val textures = pending.toList()
        if (textures.isEmpty()) return
        val latch = latch.child(0)
        load(latch, textures)
        latch.await()
    }

    override fun upload(latch: AbstractLatch?) {
        when (state) {
            TextureArrayStates.LOADED -> {
                upload(named.values)
                upload(other)
                named.clear()
                other.clear()
                state = TextureArrayStates.UPLOADED
            }

            TextureArrayStates.UPLOADED -> {
                val textures = pending.toList()
                if (textures.isEmpty()) return
                upload(textures)
                pending.clear()
            }

            else -> throw IllegalStateException("Not loaded!")
        }
    }

    fun textureCount(): Int = named.size + other.size + pending.size

    open fun arrayCount(): Int = 0

    open fun unloadSession() {
        unloadSessionArrays()
        for (texture in session) {
            pending.remove(texture)
            other.remove(texture)
            named.entries.removeAll { it.value === texture }
        }
        session.clear()
        animator.truncate(baseAnimations)
        refreshShaders()
    }

    open fun unloadAtlas() {
        unloadAtlasArrays()
        lock.lock()
        for (texture in atlasTextures) {
            pending.remove(texture)
            other.remove(texture)
            named.entries.removeAll { it.value === texture }
            session.remove(texture)
        }
        atlasTextures.clear()
        lock.unlock()
        refreshShaders()
    }

    protected open fun unloadSessionArrays() = Unit

    protected open fun unloadAtlasArrays() = Unit
}
