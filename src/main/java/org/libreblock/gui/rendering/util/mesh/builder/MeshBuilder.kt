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

package org.libreblock.gui.rendering.util.mesh.builder

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.collections.primitive.floats.FloatList
import de.bixilon.kutil.collections.primitive.ints.IntList
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.HeldTextures
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.struct.MeshStruct
import org.libreblock.util.Cleanup
import org.libreblock.util.collections.MemoryOptions
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.math.sqrt

abstract class MeshBuilder(
    val context: RenderContext,
    val struct: MeshStruct,
    val primitive: PrimitiveTypes,
    var estimate: Int = 512,
    data: FloatList? = null,
    index: IntList? = null,
    /** The dynamic textures of the quads, for the buffer */
    val held: HeldTextures = HeldTextures(),
) : VertexConsumer {
    var _data = data
    val data: FloatList
        get() {
            if (_data == null) {
                _data = FloatListUtil.direct(estimate * primitive.vertices * struct.floats)
            }
            return _data.unsafeCast()
        }

    var _index = index
    val index: IntList
        get() {
            if (_index == null) {
                _index = IntListUtil.direct(estimate * primitive.vertices)
            }
            return _index.unsafeCast()
        }

    init {
        assert(primitive in context.system.primitives) { "Primitive type not supported by render system: $primitive" }
    }


    protected open val reused: Boolean = false

    private fun createNativeData(): FloatBuffer {
        val data = this._data

        val native = data?.toUnsafeNativeBuffer()?.let { if (reused) it.duplicate() else it } // the position is the size of the list, which stays in use
        val buffer = native ?: data?.toBuffer { MemoryOptions.allocateFloat(it) } ?: MemoryOptions.allocateFloat(0)

        buffer.limit(data?.size ?: 0); buffer.position(0)

        dropData(native == null)

        return buffer
    }

    private fun createIndexNativeData(): IntBuffer? {
        val index = this._index ?: return null
        if (index.isEmpty) return null

        val native = index.toUnsafeNativeBuffer()
        val buffer = native ?: index.toBuffer { MemoryOptions.allocateInt(it) }

        buffer.limit(index.size); buffer.position(0)

        dropIndex(native == null)

        return buffer
    }

    protected fun createVertexBuffer(): VertexBuffer {
        val data = createNativeData()
        val index = createIndexNativeData()

        return context.system.createVertexBuffer(struct, data, primitive, index, reused).also { it.held = held.toList() }
    }

    /** The distance of the farthest vertex from the origin; all vertices start with their position. To be asked before [bake]. */
    open fun radius(): Float {
        val data = _data ?: return 0.0f
        var max = 0.0f
        for (index in 0 until data.size step struct.floats) {
            val x = data[index]; val y = data[index + 1]; val z = data[index + 2]
            max = maxOf(max, x * x + y * y + z * z)
        }
        return sqrt(max)
    }

    open fun bake() = Mesh(createVertexBuffer())

    protected fun dropIndex(free: Boolean) {
        val index = _index ?: return
        _index = null
        if (free && !reused) index.free()
    }

    protected fun dropData(free: Boolean) {
        val data = _data ?: return
        _data = null
        if (free && !reused) data.free()
    }

    open fun drop(free: Boolean = true) {
        val cleanup = Cleanup()
        cleanup.step { dropIndex(free) }
        cleanup.step { dropData(free) }
        cleanup.finish()
    }

    override fun ensureSize(primitives: Int) {
        data.ensureSize(primitives * primitive.vertices * struct.floats)
    }
}
