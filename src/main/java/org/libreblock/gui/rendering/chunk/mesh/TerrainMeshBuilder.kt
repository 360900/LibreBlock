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

package org.libreblock.gui.rendering.chunk.mesh

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.sorting.TranslucentSorting
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.shader.pack.world.PackTerrain
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.util.collections.MemoryOptions
import kotlin.math.abs

/** A layer mesh of a section: a record per face and each distinct baked quad once (rendering/terrain rules 39 and 40), see [TerrainPacking]. Offsets are block positions relative to the [section] origin. */
class TerrainMeshBuilder(
    val context: RenderContext,
    val section: SectionPosition,
    val sorted: Boolean = false,
    private val pack: PackTerrain? = null,
) {
    private val scratch = Scratch.take()
    private var faces = scratch.faces
    private var quads = scratch.quads
    private var table = scratch.table
    private var centres = scratch.centres
    private val entry = IntArray(TerrainPacking.QUAD_INTS)
    private val brightness = IntArray(4)
    private val light = IntArray(4)
    private var textureUnit = -1

    var size = 0
        private set
    var unique = 0
        private set

    val isEmpty get() = size == 0

    /** The record of face [index] */
    fun face(index: Int) = faces.copyOfRange(index * TerrainPacking.FACE_INTS, (index + 1) * TerrainPacking.FACE_INTS)

    /** The baked-quad table entry [index] */
    fun quad(index: Int) = quads.copyOfRange(index * TerrainPacking.QUAD_INTS, (index + 1) * TerrainPacking.QUAD_INTS)

    /** Adds a quad; [positions], [uv], [light] and [brightness] are in emission order (see [BakedFace]), [light] packed as in rendering/terrain rule 57 */
    fun add(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: Int, light: IntArray, tint: Int, brightness: IntArray) {
        val unit = ShaderTextureIds.array(texture)
        if (size == 0) textureUnit = unit else if (textureUnit != unit) textureUnit = -1
        val x = position(offset.x)
        val y = position(offset.y)
        val z = position(offset.z)
        val dx = residual(offset.x, x)
        val dy = residual(offset.y, y)
        val dz = residual(offset.z, z)
        val place = pack?.place(texture)
        for (corner in 0 until 4) {
            val index = BakedFace.corner(corner)
            val packed = PackedUV(uv.raw[index])
            TerrainPacking.corner(
                entry, 0, corner, positions[index * 3] + dx, positions[index * 3 + 1] + dy, positions[index * 3 + 2] + dz,
                if (place == null) packed.u else place.u(packed.u), if (place == null) packed.v else place.v(packed.v), texture,
            )
            if (pack != null) TerrainPacking.layer(entry, corner, packed.u, packed.v)
            this.brightness[corner] = brightness[index]
            this.light[corner] = light[index]
        }
        val quad = intern()
        faces = TerrainMemory.heap.grow(faces, (size + 1L) * TerrainPacking.FACE_INTS, 64 * TerrainPacking.FACE_INTS)
        TerrainPacking.face(faces, size * TerrainPacking.FACE_INTS, x, y, z, tint, this.brightness, this.light, quad)
        if (sorted) {
            centres = TerrainMemory.heap.grow(centres, (size + 1L) * 3, 64 * 3)
            for (axis in 0 until 3) {
                centres[size * 3 + axis] = (Float.fromBits(entry[axis]) + Float.fromBits(entry[2 * TerrainPacking.CORNER_INTS + axis])) * 0.5f + TerrainPacking.unpack(if (axis == 0) x else if (axis == 1) y else z)
            }
        }
        size++
    }

    private fun hash(data: IntArray, offset: Int): Int {
        var hash = 1
        for (index in offset until offset + TerrainPacking.QUAD_INTS) hash = 31 * hash + data[index]
        return hash xor (hash ushr 16)
    }

    private fun matches(quad: Int): Boolean {
        val offset = quad * TerrainPacking.QUAD_INTS
        for (index in 0 until TerrainPacking.QUAD_INTS) if (quads[offset + index] != entry[index]) return false
        return true
    }

    /** The index of [entry] in the baked-quad table, appended when new */
    private fun intern(): Int {
        if (table.isEmpty()) table = IntArray(128)
        val mask = table.size - 1
        var slot = hash(entry, 0) and mask
        while (true) {
            val stored = table[slot]
            if (stored == 0) break
            if (matches(stored - 1)) return stored - 1
            slot = (slot + 1) and mask
        }
        quads = TerrainMemory.heap.grow(quads, (unique + 1L) * TerrainPacking.QUAD_INTS, 64 * TerrainPacking.QUAD_INTS)
        entry.copyInto(quads, unique * TerrainPacking.QUAD_INTS)
        table[slot] = ++unique
        if (unique * 2 > table.size) rehash()
        return unique - 1
    }

    private fun rehash() {
        table = TerrainMemory.heap.large(table.size * 2L) { IntArray(it.toInt()) }
        val mask = table.size - 1
        for (quad in 0 until unique) {
            var slot = hash(quads, quad * TerrainPacking.QUAD_INTS) and mask
            while (table[slot] != 0) slot = (slot + 1) and mask
            table[slot] = quad + 1
        }
    }

    /** The face records followed by the baked-quad table; translucent faces farthest from the camera first (rendering/terrain rule 78) */
    fun bake(): ChunkMesh? {
        if (size == 0) return null.also { drop() }
        val memory = TerrainMemory.heap
        val records = if (sorted) memory.large(size * TerrainPacking.FACE_INTS.toLong()) { faces.copyOf(it.toInt()) } else null
        val centres = if (sorted) memory.large(size * 3L) { centres.copyOf(it.toInt()) } else null
        val data = memory.native((size.toLong() * TerrainPacking.FACE_TEXELS + unique.toLong() * TerrainPacking.QUAD_TEXELS) * TexelBuffer.INTS)
        try {
            // gone once the world is left: a build that still runs then is dropped
            val view = context.cameraOrNull
            val sort = if (records == null || centres == null || view == null) null else {
                val camera = view.matrix.position
                val origin = BlockPosition.of(section) - view.offset.offset
                Vec3f(camera.x - origin.x, camera.y - origin.y, camera.z - origin.z)
            }
            if (sort != null && pack == null) data.put(TranslucentSorting.sort(centres!!, records!!, sort.x, sort.y, sort.z)) else data.put(faces, 0, size * TerrainPacking.FACE_INTS)
            data.put(quads, 0, unique * TerrainPacking.QUAD_INTS).flip()
            val order = if (sort != null && pack != null) memory.large(centres!!.size.toLong()) { TranslucentSorting.order(centres, sort.x, sort.y, sort.z) } else null
            val mesh = ChunkMesh(context.system.createTexelBuffer(data, shared = true), section, size, records, centres, textureUnit, pack != null)
            order?.let(mesh::upload)
            drop()
            return mesh
        } catch (error: Throwable) {
            MemoryOptions.free(data)
            throw error
        }
    }

    fun drop() {
        if (faces === EMPTY) return
        table.fill(0)
        scratch.faces = faces; scratch.quads = quads; scratch.table = table; scratch.centres = centres
        Scratch.give(scratch)
        faces = EMPTY; quads = EMPTY; table = EMPTY; centres = FloatArray(0)
    }

    /** The growable arrays of a builder; a mesher thread reuses those of the meshes it baked, so the next ones need not grow from empty */
    private class Scratch {
        var faces = EMPTY
        var quads = EMPTY
        var table = EMPTY
        var centres = FloatArray(0)

        companion object {
            private const val KEPT = 8
            private const val MAX_BYTES = 1 shl 20
            private const val MAX_THREAD_BYTES = 4 shl 20
            private val free = ThreadLocal.withInitial { ArrayDeque<Scratch>(KEPT) }

            private fun sizeBytes(scratch: Scratch) = (scratch.faces.size.toLong() + scratch.quads.size + scratch.table.size + scratch.centres.size) * Int.SIZE_BYTES

            fun take() = free.get().removeLastOrNull() ?: Scratch()

            fun give(scratch: Scratch) {
                val bytes = sizeBytes(scratch)
                if (bytes > MAX_BYTES) return
                val free = free.get()
                var retained = free.sumOf(::sizeBytes)
                while (free.isNotEmpty() && (free.size >= KEPT || retained + bytes > MAX_THREAD_BYTES)) retained -= sizeBytes(free.removeFirst())
                free += scratch
            }
        }
    }

    companion object {
        private val EMPTY = IntArray(0)
        private const val MIN = -7.0f / 15.0f
        private const val MAX = 248.0f / 15.0f
        private const val SNAP = 1.0e-3f

        private fun position(value: Float) = TerrainPacking.pack(value.coerceIn(MIN, MAX))

        /** What the packed channel leaves of [value]; it moves the corners, unless it is only the float error of a 1/15 block step */
        private fun residual(value: Float, packed: Int): Float {
            val residual = value - TerrainPacking.unpack(packed)
            return if (abs(residual) < SNAP) 0.0f else residual
        }
    }
}
