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

import de.bixilon.kutil.enums.inline.IntInlineSet
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.container.block.occlusion.FaceVisibility
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.camera.frustum.FrustumResults
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.cache.BlockEntityReferences
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypeMap

class ChunkMeshes(
    val section: ChunkSection,
    val position: SectionPosition,
    val min: InSectionPosition,
    val max: InSectionPosition,

    val details: IntInlineSet,

    val meshes: ChunkMeshTypeMap,
    val entities: Array<BlockEntityRenderer>?,
    private val references: BlockEntityReferences? = null,
) {
    val center = BlockPosition.of(position, InSectionPosition(8, 8, 8))

    var visibility = FaceVisibility.ALL

    var delta = BlockPosition()
    var result = FrustumResults.FULLY_INSIDE

    var distance = 0
    var sort = 0

    /** Wall clock time (ms) the section first got a mesh */
    var fadeStart = 0L
        set(value) {
            field = value
            meshes.forEach { _, mesh -> mesh.fadeStart = value }
        }

    init {
        entities?.forEach { references?.retain(it) }
    }

    fun load() {
        meshes.forEach { _, mesh -> mesh.load() }
        entities?.forEach { it.load() }
    }

    fun unload() {
        meshes.forEach { _, mesh -> mesh.unload() }
        entities?.forEach { references?.release(it) }
    }

    fun drop() {
        meshes.forEach { _, mesh -> mesh.drop() }
        entities?.forEach { references?.release(it) }
    }

    fun update(camera: BlockPosition, frustum: FrustumResults) {
        val delta = (camera - center)
        val distance = delta.x * delta.x + (delta.y * delta.y / 4) + delta.z * delta.z

        var occlusion = true
        if ((delta - this.delta) == BlockPosition.EMPTY && this.result == FrustumResults.FULLY_INSIDE) {
            occlusion = false
        } else {
            this.delta = delta
        }

        this.result = frustum


        meshes.forEach { type, mesh ->
            mesh.distance = distance * if (type.inverseDistance) -1 else 1
            if (occlusion) mesh.occlusion = ChunkMesh.OcclusionStates.MAYBE
        }
    }

    fun resetOcclusion() {
        meshes.forEach { _, mesh ->
            mesh.occlusion = ChunkMesh.OcclusionStates.MAYBE
        }
    }
}
