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

package org.libreblock.gui.rendering.chunk.mesher.fluid

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.f.MVec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.fluid.FluidFlow
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import org.libreblock.gui.rendering.models.fluid.FluidModel
import org.libreblock.gui.rendering.tint.sampler.SingleTintSampler
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.tags.block.MinecraftBlockTags.isIn

/** Section fluid meshing, see spec `fluid/client-rendering` rules 3 to 23. */
class FluidSectionMesher(
    val context: RenderContext,
) {
    private val session = context.requireSession()
    private val water = session.registries.fluid[WaterFluid.Companion]
    private val lava = session.registries.fluid[LavaFluid.Companion]

    fun mesh(section: ChunkSection, builder: ChunkMeshesBuilder) {
        val blocks = section.blocks
        val chunk = section.chunk
        val cameraOffset = context.camera.offset.offset
        val cardinal = chunk.world.dimension.cardinalLight
        val brightness = IntArray(Directions.SIZE) { FluidGeometry.brightness(cardinal, Directions[it]) }
        val tags = session.tags
        val blocksFlow = { state: BlockState -> state.isIn(tags, FluidFlow.BLOCKS_FLUID_FLOW) }

        val geometry = FluidGeometry()
        val velocity = MVec3d()
        val offset = MVec3f()
        val sampler = if (ChunkMeshDetails.BIOME_SAMPLING in builder.details) context.tints.createSampler() else SingleTintSampler

        for (y in blocks.minPosition.y..blocks.maxPosition.y) {
            for (z in blocks.minPosition.z..blocks.maxPosition.z) {
                for (x in blocks.minPosition.x..blocks.maxPosition.x) {
                    val inSection = InSectionPosition(x, y, z)
                    val state = blocks[inSection] ?: continue
                    val content = state.fluidContent
                    val fluid = when (content.kind) {
                        FluidKind.WATER -> water
                        FluidKind.LAVA -> lava
                        FluidKind.NONE -> null
                    } ?: continue
                    val model = fluid.model ?: continue

                    val position = BlockPosition.of(chunk.position, section.height, inSection)
                    val neighbours = FluidFlow.Blocks { dx, dy, dz -> section.traceBlock(BlockPosition(x + dx, y + dy, z + dz)) }
                    offset.x = (position.x - cameraOffset.x).toFloat()
                    offset.y = (position.y - cameraOffset.y).toFloat()
                    offset.z = (position.z - cameraOffset.z).toFloat()

                    val tint = sampler.getFluidTint(chunk, fluid, position).rgb
                    val light = chunk.light[InChunkPosition(x, position.y, z)]
                    val top = light.max(chunk.light[InChunkPosition(x, position.y + 1, z)])
                    val bottom = light.max(chunk.light[InChunkPosition(x, position.y - 1, z)])
                    val mesh = builder[model.transparency]

                    val meshed = geometry.mesh(state, content, model.overlay != null, neighbours, x, z, { FluidFlow.flow(content, neighbours, blocksFlow, velocity); velocity.unsafe }) { direction, sprite, positions, uv, back ->
                        val texture = when (sprite) {
                            FluidGeometry.Sprite.STILL -> model.still
                            FluidGeometry.Sprite.FLOWING -> model.flowing
                            FluidGeometry.Sprite.OVERLAY -> model.overlay ?: model.flowing
                        }
                        val lightTint = ((if (direction == Directions.DOWN) bottom else top).index shl 24) or shade(tint, brightness[direction.ordinal])
                        mesh.ensureSize(1)
                        for (vertex in 0 until 4) {
                            mesh.addVertex(offset.x + positions[vertex * 3], offset.y + positions[vertex * 3 + 1], offset.z + positions[vertex * 3 + 2], texture.transformUV(PackedUV(uv[vertex * 2], uv[vertex * 2 + 1])).raw, texture, lightTint)
                        }
                        mesh.addIndexQuad(back, true)
                    }
                    if (meshed) builder.addBlock(x, y, z)

                    if (Thread.interrupted()) throw InterruptedException()
                }
            }
        }
    }

    companion object {
        val FluidModel.transparency get() = maxOf(still.transparency, flowing.transparency, overlay?.transparency ?: still.transparency)

        fun shade(tint: Int, brightness: Int): Int {
            val red = (tint shr 16 and 0xFF) * brightness / 255
            val green = (tint shr 8 and 0xFF) * brightness / 255
            val blue = (tint and 0xFF) * brightness / 255
            return (red shl 16) or (green shl 8) or blue
        }
    }
}
