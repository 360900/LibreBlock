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

package org.libreblock.gui.rendering.chunk.mesh

import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.chunk.sorting.TranslucentSorting
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.util.mesh.MeshStates

/** A layer mesh of a section: [faces] face records followed by the baked-quad table in [buffer], see [TerrainPacking] */
class ChunkMesh(
    val buffer: TexelBuffer,
    val section: SectionPosition,
    val faces: Int,
    private val records: IntArray? = null,
    val centres: FloatArray? = null,
    /** Texture array shared by every face, or -1 for a mesh using several. */
    val textureUnit: Int = -1,
    packed: Boolean = false,
) {
    /** Whether the corners have their places in the block atlas, as the shaders of resource packs need them */
    @Volatile
    var packed = packed
        private set
    var state = MeshStates.PREPARING
        private set
    var pointOfView: SectionPosition? = null
    /** Render thread: counts the resorts requested for this mesh, so a resort that finishes after a newer one is dropped */
    var sortTicket = 0
    var fadeStart = 0L

    /** Texel offset of the baked-quad table */
    val quads get() = faces * TerrainPacking.FACE_TEXELS

    /** The order the faces of a [packed] mesh are drawn in, null for their own: shaders of resource packs can read the number of a face, so its record stays where it is */
    var order: IntArray? = null
        private set

    /** Whether [unpack] had no memory, each try of which collects garbage */
    private var stuck = false

    /** What [upload] needs to draw the translucent faces back to front for a camera at [x], [y], [z] relative to the section origin: their sorted records, or only their order if this is [packed] */
    fun sort(x: Float, y: Float, z: Float): IntArray? {
        val centres = centres ?: return null
        val records = records ?: return null
        if (!packed) return TranslucentSorting.sort(centres, records, x, y, z)
        return TerrainMemory.heap.large(centres.size.toLong()) { TranslucentSorting.order(centres, x, y, z) }
    }

    /** Takes what [sort] returned, unless the mesh is no longer loaded */
    fun upload(sorted: IntArray) {
        if (packed) {
            if (state != MeshStates.UNLOADED) order = sorted
            return
        }
        if (state != MeshStates.LOADED) return
        buffer.update(0, sorted)
    }

    /**
     * Render thread: from now on the client's own shader can draw this, which reads the places in the layers and the faces in the order they are drawn in.
     * False if [memory] has no room for that: it is not drawn until its section is built again, which the end of the pack's shaders causes.
     */
    fun unpack(memory: TerrainMemory = TerrainMemory.heap): Boolean {
        if (!packed) return true
        if (stuck) return false
        val size = (buffer.texels - quads) * TexelBuffer.INTS
        val order = order
        val (table, sorted) = try {
            memory.large(size.toLong() + if (order == null) 0 else records!!.size) { Pair(buffer.read(quads, size), order?.let { TranslucentSorting.records(it, records!!) }) }
        } catch (_: TerrainMemoryError) {
            stuck = true
            return false
        }
        TerrainPacking.unpack(table)
        buffer.update(quads, table)
        sorted?.let { buffer.update(0, it) }
        this.order = null
        packed = false
        sortTicket++ // a resort that still runs has the order alone
        pointOfView = null
        return true
    }

    fun load() {
        check(state == MeshStates.PREPARING) { "Invalid mesh state: $state" }
        buffer.init()
        state = MeshStates.LOADED
    }

    /** Draws the faces with the section uniform of this mesh bound */
    fun draw(system: RenderSystem) {
        check(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
        buffer.bind(system.textureUnits.texelBuffer)
        system.drawQuads(faces)
    }

    fun unload() {
        check(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
        buffer.unload()
        state = MeshStates.UNLOADED
    }

    fun drop() {
        check(state == MeshStates.PREPARING) { "Invalid mesh state: $state" }
        buffer.drop()
        state = MeshStates.UNLOADED
    }
}
