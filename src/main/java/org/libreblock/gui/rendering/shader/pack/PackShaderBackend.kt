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

package org.libreblock.gui.rendering.shader.pack

import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import java.nio.ByteBuffer

interface PackProgram {
    fun delete()
}

/** What a sampler reads */
sealed interface PackSampled

/** The layer of a shader texture [id], or its part up to [width] and [height] of the layer; read as its red channel alone with [intensity], beyond its edges again with [repeat] */
data class PackTexture(val id: Int, val intensity: Boolean = false, val width: Float = 1.0f, val height: Float = 1.0f, val repeat: Boolean = false) : PackSampled

/** The whole atlas of [type] */
data class PackAtlas(val type: TextureAtlasType) : PackSampled

/** Signed bytes for a sampler that reads a buffer; [data] stays as it is */
class PackBytes(val data: ByteArray) : PackSampled

/** A screen-sized target in layer 0 of the array on texture unit [unit], as it is at its first use in [frame] */
data class PackTarget(val kind: Kind, val unit: Int, val frame: Int) : PackSampled {
    enum class Kind { SKY, CLOUDS, CLOUDS_DEPTH, WATER_MASK }
}

/** Terrain draws: the [buffers] of their faces and what the block of a section holds for each, [INTS] numbers in [data] */
class PackSections {
    val buffers = ArrayList<TexelBuffer>()
    val quads = ArrayList<Int>()

    /** The order each is drawn in, null for that of its faces; an array never changes */
    val orders = ArrayList<IntArray?>()
    var data = IntArray(256 * INTS)
        private set

    fun clear() {
        buffers.clear()
        quads.clear()
        orders.clear()
    }

    fun add(buffer: TexelBuffer, quads: Int, x: Int, y: Int, z: Int, visibility: Float, faces: Int, corners: Int, order: IntArray? = null) {
        val index = buffers.size * INTS
        if (index + INTS > data.size) data = data.copyOf(data.size * 2)
        data[index] = x
        data[index + 1] = y
        data[index + 2] = z
        data[index + 3] = visibility.toRawBits()
        data[index + 4] = faces
        data[index + 5] = corners
        buffers += buffer
        this.quads += quads
        orders += order
    }

    companion object {
        const val INTS = 8
    }
}

/** How vertices become triangles; the four of a line are both sides of its start, then both of its end */
enum class PackShape { QUADS, LINES, FAN, TRIANGLES, STRIP }

/** A rectangle of the framebuffer in pixels, from its bottom left corner */
data class PackScissor(val x: Int, val y: Int, val width: Int, val height: Int)

/** What draws share a vertex buffer in: the ids of their vertices go on from each other */
enum class PackBatch { WORLD, HAND, SCREEN, INTERFACE }

/** Vertices in the buffer of a batch from [first] on; the ids of their first draw start at [id] */
class PackPart(val first: Int, val id: Int, val quads: Int)

/** Draws one after the other with [draw], false if the first one could not be: nothing is drawn then and the client's own shader draws all of them. [PackShaderBackend.ready] has said that they can be. */
inline fun <T> Iterable<T>.drawn(draw: (T) -> Boolean): Boolean {
    for ((index, part) in withIndex()) if (!draw(part) && index == 0) return false
    return true
}

/** Draws with shaders of resource packs; everything but [start] and [busy] is for the render thread */
interface PackShaderBackend {
    /** What this device defines for every shader */
    val defines: Map<String, String> get() = emptyMap()

    /** Whether a program that was [started][start] is still compiled */
    val busy: Boolean

    /** The stage of the improved transparency pass that is drawn, 0 outside of it */
    val stage: Int

    /** The batch of the next draws, whose ids start again with each [frame] */
    var batch: PackBatch

    /** Before each frame */
    fun frame() = Unit

    /** Has the driver compile [source] for a later [compile] */
    fun start(source: PackProgramSource)

    /** Throws a [PackShaderException] unless [source] compiles, links and only uses what its variant has */
    fun compile(source: PackProgramSource): PackProgram

    /** Frees what was made for draws and is made again by the next ones, the [lightmap] too, what belongs to programs that are deleted, and what was [started][start] and not used */
    fun release() = Unit

    /** The std140 [data] of [block] for the next draws */
    fun set(block: PackBlock, data: ByteBuffer)

    /** The 16 by 16 RGBA pixels of the lightmap, block light to the right and sky light down */
    fun lightmap(pixels: ByteBuffer)

    /** Whether there is everything [program] samples for a draw with [texture] and [others], which can not fail then */
    fun ready(program: PackProgram, texture: PackSampled?, others: Map<String, PackSampled> = emptyMap()): Boolean

    /** Counts [vertices] of [stride] bytes that something else draws: the ids of the next ones go on behind them */
    fun skip(vertices: Int, stride: Int)

    /** Puts each of [vertices] behind the other in the buffer of the batch; the parts are there until the next upload */
    fun upload(vertices: List<PackVertices>): List<PackPart>

    /** Draws [quads] quads of an [uploaded][upload] [part], those that [order] has from [start] on or the ones from there on; otherwise as the other [draw] */
    fun draw(program: PackProgram, texture: PackSampled?, part: PackPart, order: IntArray?, start: Int, quads: Int, others: Map<String, PackSampled> = emptyMap()): Boolean

    /**
     * Draws [quads] quads of [vertices], laid out as the inputs of the family, from the vertex [first] on, with the render state that is set; the shader in use stays the same.
     * [texture] is that of `Sampler0`, [others] those of further samplers by name; the lightmap and the overlay texture are always there. False if there is no texture to draw with.
     */
    fun draw(program: PackProgram, texture: PackSampled?, vertices: IntArray, first: Int, quads: Int, scissor: PackScissor? = null, others: Map<String, PackSampled> = emptyMap()): Boolean

    /** As [draw], but for [count] vertices of a [shape] with a buffer of their own, whose ids start at [id], or those of the batch if it is null; [vertices] is not read for a family without inputs */
    fun shape(program: PackProgram, texture: PackSampled?, vertices: IntArray, count: Int, shape: PackShape, id: Int? = 0, others: Map<String, PackSampled> = emptyMap()): Boolean

    /** Draws [sections] one after another, the ids starting at 0 in each; their faces come from the terrain buffer */
    fun sections(program: PackProgram, texture: PackSampled, sections: PackSections, others: Map<String, PackSampled> = emptyMap()): Boolean

    /** The RGBA pixels, bottom row first, that the full-screen triangle of [program] draws into a target of [size] by [size] pixels */
    fun pixels(program: PackProgram, size: Int): ByteBuffer
}
