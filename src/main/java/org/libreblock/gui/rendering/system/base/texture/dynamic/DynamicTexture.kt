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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.data.MipmapTextureData
import org.libreblock.gui.rendering.system.base.texture.loader.TextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.VisibleTexels
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import java.util.WeakHashMap

abstract class DynamicTexture(
    val identifier: Any,
) : ShaderTexture {
    private val callbacks: MutableSet<DynamicTextureListener> = mutableSetOf()
    private val lock = RWLock.rwlock()

    /** Those that go with their owner, such as the images of a screen: a default skin or icon outlives every screen */
    private val owned = WeakHashMap<DynamicTextureListener, Boolean>()

    override var transparency = TextureTransparencies.OPAQUE
    override val dynamic get() = this

    var data: MipmapTextureData? = null

    /** The texels of the layer that show, null if not known */
    @Volatile
    var visible: VisibleTexels? = null
        internal set

    @Volatile
    var sampler = TextureSampler.SPRITE
        internal set

    /** Written by the loading thread, read by the render thread through [shaderId] */
    @Volatile
    var samplerFlags = 0
        internal set

    /** The file a standalone texture is read from again on every reload */
    internal var source: TextureLoader? = null
    @Volatile
    private var _state = DynamicTextureState.WAITING
    var state: DynamicTextureState
        get() = _state
        set(value) = setStateIf(value) { true }

    /** Sets [state] to [value] only if [condition] holds, checked atomically with any other change; the listeners run afterwards, outside that check. */
    internal fun setStateIf(value: DynamicTextureState, condition: () -> Boolean) {
        synchronized(callbacks) {
            if (_state == value || !condition()) return
            _state = value
        }
        lock.acquire()
        val iterator = callbacks.iterator()
        for (callback in iterator) {
            val remove = ignoreAll { callback.onDynamicTextureChange(this) } ?: continue
            if (remove) {
                iterator.remove()
            }
        }
        lock.release()
        for (listener in synchronized(owned) { owned.keys.toList() }) {
            if (ignoreAll { listener.onDynamicTextureChange(this) } == true) synchronized(owned) { owned -= listener }
        }
    }

    override fun toString(): String {
        return identifier.toString()
    }

    override fun transformUV(uv: Vec2f) = uv // TODO
    override fun transformUV(uv: PackedUV) = uv // TODO
    override fun transformU(u: Float) = u // TODO
    override fun transformV(v: Float) = v // TODO
    override fun transformUV(u: Float, v: Float) = PackedUV(u, v)

    operator fun plusAssign(callback: DynamicTextureListener) = addListener(callback)
    fun addListener(callback: DynamicTextureListener) = lock.locked {
        callbacks += callback
    }

    operator fun minusAssign(callback: DynamicTextureListener) = removeListener(callback)
    fun removeListener(callback: DynamicTextureListener) {
        lock.locked { callbacks -= callback }
        synchronized(owned) { owned -= callback }
    }

    /** As [addListener], but does not hold [callback]: somebody else has to. */
    fun addOwnedListener(callback: DynamicTextureListener) {
        synchronized(owned) { owned[callback] = true }
    }
}
