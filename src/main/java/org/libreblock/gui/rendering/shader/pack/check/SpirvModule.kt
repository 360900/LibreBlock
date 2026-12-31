/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.shader.pack.check

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The interface of a compiled shader stage: what it declares, used or not */
class SpirvModule(code: ByteBuffer) {
    val words = code.duplicate().order(ByteOrder.nativeOrder()).asIntBuffer().let { buffer -> IntArray(buffer.remaining()) { buffer.get(it) } }
    private val names = HashMap<Int, String>()
    private val types = HashMap<Int, Type>()
    private val constants = HashMap<Int, Int>()
    private val decorations = HashMap<Int, HashMap<Int, Int>>()
    private val declared = ArrayList<IntArray>()

    val uniforms = ArrayList<Uniform>()
    val inputs = ArrayList<Value>()
    val outputs = ArrayList<Value>()

    enum class Base(val title: String) { FLOAT("fp"), SIGNED("int"), UNSIGNED("uint"), BOOL("bool"), OTHER("struct") }

    sealed interface Type
    /** [width] is in bits, [columns] is more than 1 for matrices */
    data class Numeric(val base: Base, val width: Int, val components: Int = 1, val columns: Int = 1) : Type {
        val title get() = if (base == Base.BOOL || base == Base.OTHER) base.title else "${base.title}$width"
    }

    /** [dimension] is one of [DIMENSION_2D] and so on; [sampled] is false for storage images */
    data class Image(val dimension: Int, val sampled: Boolean, val combined: Boolean = false) : Type
    data object Sampler : Type
    data class Array(val element: Type, val length: Int) : Type
    data object Struct : Type
    data class Pointer(val storage: Int, val target: Int) : Type

    enum class UniformClass { BLOCK, SAMPLER, ATTACHMENT, PUSH_CONSTANT, OTHER }

    /** [id] is that of the variable, [name] that of the block for one; [dimension] is set for a sampler, [attachment] for an input attachment */
    class Uniform(val id: Int, val name: String, val kind: UniformClass, val dimension: Int?, val attachment: Int?)

    class Value(val id: Int, val name: String, val type: Type, val location: Int, val component: Int?, val flat: Boolean) {
        val numeric get() = ((type as? Array)?.element ?: type) as? Numeric
        val length get() = (type as? Array)?.length ?: 1
        val compound get() = type is Array || (numeric?.columns ?: 1) > 1

        fun at(location: Int) = Value(id, name, type, location, component, flat)
    }

    init {
        var position = HEADER
        while (position < words.size) {
            val length = words[position] ushr 16
            if (length <= 0 || position + length > words.size) break
            read(words[position] and 0xFFFF, position + 1, length - 1)
            position += length
        }
        for ((pointer, id, storage) in declared) variable(pointer, id, storage)
    }

    private fun text(from: Int, end: Int): String {
        val bytes = ByteBuffer.allocate((end - from) * 4).order(ByteOrder.LITTLE_ENDIAN).apply { for (index in from until end) putInt(words[index]) }.array()
        return String(bytes, 0, bytes.indexOf(0).takeIf { it >= 0 } ?: bytes.size)
    }

    private fun read(operation: Int, at: Int, count: Int) {
        when (operation) {
            5 -> names[words[at]] = text(at + 1, at + count)
            20 -> types[words[at]] = Numeric(Base.BOOL, 1)
            21 -> types[words[at]] = Numeric(if (words[at + 2] != 0) Base.SIGNED else Base.UNSIGNED, words[at + 1])
            22 -> types[words[at]] = Numeric(Base.FLOAT, words[at + 1])
            23 -> types[words[at]] = (types[words[at + 1]] as? Numeric)?.copy(components = words[at + 2]) ?: Struct
            24 -> types[words[at]] = (types[words[at + 1]] as? Numeric)?.copy(columns = words[at + 2]) ?: Struct
            25 -> types[words[at]] = Image(words[at + 2], words[at + 6] != 2)
            26 -> types[words[at]] = Sampler
            27 -> types[words[at]] = (types[words[at + 1]] as Image).copy(combined = true)
            28 -> types[words[at]] = Array(types[words[at + 1]] ?: Struct, constants[words[at + 2]] ?: 1)
            29 -> types[words[at]] = Array(types[words[at + 1]] ?: Struct, 1)
            30 -> types[words[at]] = Struct
            32 -> types[words[at]] = Pointer(words[at + 1], words[at + 2])
            43 -> constants[words[at + 1]] = words[at + 2]
            59 -> declared += intArrayOf(words[at], words[at + 1], words[at + 2])
            71 -> decorations.getOrPut(words[at]) { HashMap() }[words[at + 1]] = if (count > 2) words[at + 2] else 0
            72 -> if (words[at + 2] == BUILTIN) decorations.getOrPut(words[at]) { HashMap() }[BUILTIN] = words[at + 3]
        }
    }

    private fun variable(pointer: Int, id: Int, storage: Int) {
        val target = (types[pointer] as? Pointer)?.target ?: return
        val type = types[target] ?: return
        val decorations = decorations[id] ?: emptyMap()
        val name = names[id].orEmpty()
        when (storage) {
            INPUT, OUTPUT -> {
                if (BUILTIN in decorations || BUILTIN in (this.decorations[target] ?: emptyMap())) return
                (if (storage == INPUT) inputs else outputs) += Value(id, name, type, decorations[LOCATION] ?: 0, decorations[COMPONENT], FLAT in decorations)
            }

            PUSH_CONSTANT -> uniforms += Uniform(id, name, UniformClass.PUSH_CONSTANT, null, null)
            STORAGE -> uniforms += Uniform(id, names[target].orEmpty(), UniformClass.OTHER, null, null)
            UNIFORM -> uniforms += Uniform(id, names[target].orEmpty(), if (BUFFER_BLOCK in (this.decorations[target] ?: emptyMap())) UniformClass.OTHER else UniformClass.BLOCK, null, null)
            CONSTANT -> {
                val image = (if (type is Array) type.element else type) as? Image
                uniforms += when {
                    image?.dimension == DIMENSION_ATTACHMENT -> Uniform(id, name, UniformClass.ATTACHMENT, null, decorations[ATTACHMENT] ?: 0)
                    // a buffer sampler is one object
                    image != null && image.sampled && (image.combined || image.dimension == DIMENSION_BUFFER) -> Uniform(id, name, UniformClass.SAMPLER, image.dimension, null)
                    else -> Uniform(id, name, UniformClass.OTHER, null, null)
                }
            }
        }
    }

    fun usesNamePrefix(prefix: String) = names.values.any { it.startsWith(prefix) }

    companion object {
        private const val HEADER = 5

        private const val CONSTANT = 0
        private const val INPUT = 1
        private const val UNIFORM = 2
        private const val OUTPUT = 3
        private const val PUSH_CONSTANT = 9
        private const val STORAGE = 12

        private const val BUFFER_BLOCK = 3
        private const val BUILTIN = 11
        private const val FLAT = 14
        private const val LOCATION = 30
        private const val COMPONENT = 31
        private const val ATTACHMENT = 43

        const val DIMENSION_1D = 0
        const val DIMENSION_2D = 1
        const val DIMENSION_3D = 2
        const val DIMENSION_CUBE = 3
        const val DIMENSION_RECTANGLE = 4
        const val DIMENSION_BUFFER = 5
        const val DIMENSION_ATTACHMENT = 6
    }
}
