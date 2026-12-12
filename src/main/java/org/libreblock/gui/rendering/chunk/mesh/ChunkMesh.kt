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
import org.libreblock.gui.rendering.RenderConstants.GPU_OCCLUSION_CULLING
import org.libreblock.gui.rendering.chunk.sorting.TranslucentSorting
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.base.query.RenderQuery
import org.libreblock.gui.rendering.util.mesh.MeshStates

/** A layer mesh of a section: [faces] face records followed by the baked-quad table in [buffer], see [TerrainPacking] */
class ChunkMesh(
    val buffer: TexelBuffer,
    val section: SectionPosition,
    val faces: Int,
    val query: RenderQuery,
    private val records: IntArray? = null,
    val centres: FloatArray? = null,
) {
    var state = MeshStates.PREPARING
        private set
    var occlusion = OcclusionStates.MAYBE
    var pointOfView: SectionPosition? = null
    var fadeStart = 0L

    /** Texel offset of the baked-quad table */
    val quads get() = faces * TerrainPacking.FACE_TEXELS

    /** Sorts the translucent faces back to front for a camera at [x], [y], [z] relative to the section origin */
    fun resort(x: Float, y: Float, z: Float) {
        val centres = centres ?: return
        val records = records ?: return
        if (state != MeshStates.LOADED) return
        buffer.update(0, TranslucentSorting.records(TranslucentSorting.order(centres, x, y, z), records))
    }

    fun load() {
        check(state == MeshStates.PREPARING) { "Invalid mesh state: $state" }
        buffer.init()
        query.init()
        state = MeshStates.LOADED
    }

    /** Draws the faces with the section uniform of this mesh bound */
    fun draw(system: RenderSystem) {
        check(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
        if (occlusion == OcclusionStates.INVISIBLE) return

        val query = if (GPU_OCCLUSION_CULLING) occlusion == OcclusionStates.MAYBE else false

        if (query) this.query.begin()
        buffer.bind(system.textureUnits.texelBuffer)
        system.drawQuads(faces)
        if (query) this.query.end()
    }

    fun updateOcclusion() {
        if (occlusion != OcclusionStates.MAYBE) return
        if (query.recordings == 0) return

        query.collect()
        occlusion = if (query.result > 10) OcclusionStates.VISIBLE else OcclusionStates.INVISIBLE
    }

    fun unload() {
        check(state == MeshStates.LOADED) { "Invalid mesh state: $state" }
        buffer.unload()
        query.destroy()
        state = MeshStates.UNLOADED
    }

    fun drop() {
        check(state == MeshStates.PREPARING) { "Invalid mesh state: $state" }
        buffer.drop()
        state = MeshStates.UNLOADED
    }

    enum class OcclusionStates {
        INVISIBLE,
        VISIBLE,
        MAYBE,
    }
}
