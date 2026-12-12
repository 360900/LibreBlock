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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.enums.inline.IntInlineSet
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.cache.BlockEntityReferences
import org.libreblock.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypeMap
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.models.block.element.FaceVertexData
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

class ChunkMeshesBuilder(
    context: RenderContext,
    val section: ChunkSection,
    val details: IntInlineSet,
) : BlockVertexConsumer { // TODO: Don't inherit
    var opaque = ChunkMeshBuilder(context, section.blocks.count.opaqueCount())
    var cutout = ChunkMeshBuilder(context, section.blocks.count.translucentCount())
    var translucent = ChunkMeshBuilder(context, section.blocks.count.translucentCount()).apply { sorted = true }
    var text = ChunkMeshBuilder(context, if (ChunkMeshDetails.TEXT in details && section.entities.count > 0) 128 else 0)
    var entities: ArrayList<BlockEntityRenderer> = ArrayList(if (ChunkMeshDetails.ENTITIES in details) section.entities.count else 0)

    // used for frustum culling
    var minPosition = InSectionPosition(ChunkSize.SECTION_MAX_X, ChunkSize.SECTION_MAX_Y, ChunkSize.SECTION_MAX_Z)
    var maxPosition = InSectionPosition(0, 0, 0)


    fun addBlock(x: Int, y: Int, z: Int) {
        if (x < minPosition.x) {
            minPosition = minPosition.with(x = x)
        }
        if (y < minPosition.y) {
            minPosition = minPosition.with(y = y)
        }
        if (z < minPosition.z) {
            minPosition = minPosition.with(z = z)
        }

        if (x > maxPosition.x) {
            maxPosition = maxPosition.with(x = x)
        }
        if (y > maxPosition.y) {
            maxPosition = maxPosition.with(y = y)
        }
        if (z > maxPosition.z) {
            maxPosition = maxPosition.with(z = z)
        }
    }


    fun build(position: SectionPosition, references: BlockEntityReferences? = null): ChunkMeshes? {
        val meshes = ChunkMeshTypeMap()

        meshes[ChunkMeshTypes.OPAQUE] = opaque
        meshes[ChunkMeshTypes.CUTOUT] = cutout
        meshes[ChunkMeshTypes.TRANSLUCENT] = translucent
        meshes[ChunkMeshTypes.TRANSLUCENT]?.section = position
        meshes[ChunkMeshTypes.TEXT] = text

        val entities = entities.takeIf { it.isNotEmpty() }?.toTypedArray()

        if (meshes.size == 0 && entities == null) {
            return null
        }

        return ChunkMeshes(section, position, minPosition, maxPosition, details, meshes, entities, references)
    }

    fun drop() {
        opaque.drop()
        cutout.drop()
        translucent.drop()
        text.drop()
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) {
        val mesh = this[texture.transparency]
        mesh.addQuad(offset, positions, uv, texture, light, tint, ao)
    }

    override fun addQuad(offset: Vec3f, positions: FaceVertexData, uv: PackedUVArray, texture: ShaderTexture, transparency: TextureTransparencies, light: IntArray, color: IntArray) {
        this[transparency].addQuad(offset, positions, uv, texture, light, color)
    }

    operator fun get(transparency: TextureTransparencies) = when (transparency) {
        TextureTransparencies.TRANSLUCENT -> translucent
        TextureTransparencies.TRANSPARENT -> cutout
        TextureTransparencies.OPAQUE -> opaque
    }

    companion object {

        private fun Int.opaqueCount() = when { // Rounded mean counts of faces in a normal world
            this <= 32 -> 32
            this <= 128 -> 300
            this <= 512 -> 600
            this <= 3584 -> 1024
            this <= 4064 -> 512
            else -> 280
        }

        private fun Int.translucentCount() = when {
            this <= 32 -> 32
            this <= 4064 -> 256
            else -> 32
        }
    }
}
