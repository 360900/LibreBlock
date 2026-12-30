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

package org.libreblock.gui.rendering.shader.pack.world

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.fade.ChunkFade
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.model.PackPlace
import org.libreblock.gui.rendering.shader.pack.model.PackPlaces
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType

/** Draws terrain with the shaders of a resource pack; its meshes are built with places in the block atlas. The render state is set by whoever draws. */
class PackTerrain(private val context: RenderContext, private val backend: PackShaderBackend, private val frame: PackFrame, private val programs: (PackShaderVariant) -> PackProgram?) {
    private val places = PackPlaces(context)
    private val sections = PackSections()

    /** Where the texture with the shader id [texture] is in the block atlas, on any thread; one that is not there looks like a missing one */
    fun place(texture: Int): PackPlace? {
        places.get()[texture]?.let { if (it.texture == ATLAS) return it }
        return context.textures.atlases?.get(TextureAtlasType.BLOCKS)?.missingSprite?.let { PackPlace(ATLAS, it.u0, it.v0, it.u1 - it.u0, it.v1 - it.v0) }
    }

    fun draw(type: ChunkMeshTypes, meshes: List<ChunkMesh>, time: Long, fade: Float): Boolean {
        val atlas = context.textures.atlases?.get(TextureAtlasType.BLOCKS) ?: return false
        val mask = if (type == ChunkMeshTypes.TRANSLUCENT) context.transparency.waterMask.unit else -1
        val sky = if (context.environment.profiles.rendering.fog.improved) context.renderer[SkyRenderer]?.fogUnit ?: -1 else -1
        val clouds = if (sky >= 0) context.transparency.clouds else null
        val program = programs(variant(type, mask >= 0, sky >= 0, clouds != null, backend.stage) ?: return false) ?: return false

        frame.terrain(Vec2i(atlas.width, atlas.height))
        frame.fog()
        frame.lightmap()
        val others = HashMap<String, PackSampled>()
        if (mask >= 0) others["WaterMaskSampler"] = PackTarget(PackTarget.Kind.WATER_MASK, mask, frame.index)
        if (sky >= 0) others["SkySampler"] = PackTarget(PackTarget.Kind.SKY, sky, frame.index)
        if (clouds != null) {
            others["CloudsSampler"] = PackTarget(PackTarget.Kind.CLOUDS, clouds.cloudUnit, frame.index)
            others["CloudsDepthSampler"] = PackTarget(PackTarget.Kind.CLOUDS_DEPTH, clouds.cloudDepthUnit, frame.index)
        }
        sections.clear()
        for (mesh in meshes) {
            val start = mesh.buffer.start
            sections.add(mesh.buffer, mesh.faces, mesh.section.x shl 4, mesh.section.y shl 4, mesh.section.z shl 4, ChunkFade.visibility(time - mesh.fadeStart, fade), start, start + mesh.quads, mesh.order)
        }
        return backend.sections(program, ATLAS, sections, others)
    }

    companion object {
        private val ATLAS = PackAtlas(TextureAtlasType.BLOCKS)

        /** The texture unit of the block atlas */
        val UNITS = listOf(0)

        /** The variants of a layer: those of the ordinary view, each in all its stages, then the two of the wireframe view, which the client draws with its own shaders */
        private const val FOGS = 4
        private const val LAYER = FOGS + 2
        private const val STAGES = 4
        private const val STAGED_LAYER = FOGS * STAGES + 2

        /** The variant for a layer in a [stage] of the improved transparency pass, null if the layer has none */
        fun variant(type: ChunkMeshTypes, mask: Boolean, sky: Boolean, clouds: Boolean, stage: Int): PackShaderVariant? {
            val fog = (if (sky) 2 else 0) + (if (clouds) 1 else 0)
            val index = when (type) {
                ChunkMeshTypes.OPAQUE -> fog
                ChunkMeshTypes.CUTOUT -> LAYER + fog
                ChunkMeshTypes.TRANSLUCENT -> 2 * LAYER + (if (mask) STAGED_LAYER else 0) + fog * STAGES + stage
                ChunkMeshTypes.TEXT -> return null
            }
            if (stage != 0 && type != ChunkMeshTypes.TRANSLUCENT) return null
            return PackShaderFamilies.TERRAIN.variants[index]
        }
    }
}
