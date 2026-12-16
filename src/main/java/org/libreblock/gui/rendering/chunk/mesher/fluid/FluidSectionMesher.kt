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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.fluid.FluidFlow
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import org.libreblock.gui.rendering.chunk.mesher.light.ChunkTerrainAccess
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightUtil
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.fluid.FluidModel
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.tint.sampler.SingleTintSampler
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.tags.block.MinecraftBlockTags.isIn

/** Section fluid meshing, see specs `fluid/client-rendering` rules 3 to 23 and `rendering/terrain` rules 35 and 62 to 77. */
class FluidSectionMesher(
    val context: RenderContext,
) {
    private val session = context.requireSession()
    private val water = session.registries.fluid[WaterFluid.Companion]
    private val lava = session.registries.fluid[LavaFluid.Companion]

    /** The vertex scratch of one [mesh] call: mesher threads share this mesher, so it must not hold any */
    private class Emitter(private val mesh: ChunkMeshesBuilder) {
        private val emitted = FloatArray(12)
        private val light = IntArray(4)
        private val brightness = IntArray(4)

        fun quad(offset: Vec3f, positions: FloatArray, uv: FloatArray, texture: Texture, transparency: TextureTransparencies, light: Int, tint: Int, brightness: Int, back: Boolean) {
            if (!texture.uploaded) return
            val packed = PackedUVArray()
            for (index in 0 until 4) {
                val corner = BakedFace.corner(index)
                positions.copyInto(emitted, index * 3, corner * 3, corner * 3 + 3)
                packed[index] = texture.transformUV(PackedUV(uv[corner * 2], uv[corner * 2 + 1]))
            }
            this.light.fill(light)
            this.brightness.fill(brightness)
            mesh.addQuad(offset, emitted, packed, texture, transparency, this.light, tint, this.brightness)
            if (!back) return

            val reversed = FloatArray(12)
            val reversedUV = PackedUVArray()
            for ((target, source) in BACK.withIndex()) {
                emitted.copyInto(reversed, target * 3, source * 3, source * 3 + 3)
                reversedUV[target] = packed[source]
            }
            mesh.addQuad(offset, reversed, reversedUV, texture, transparency, this.light, tint, this.brightness)
        }
    }

    fun mesh(section: ChunkSection, builder: ChunkMeshesBuilder) {
        val blocks = section.blocks
        val chunk = section.chunk
        val cardinal = chunk.world.dimension.cardinalLight
        val brightness = IntArray(Directions.SIZE) { FluidGeometry.brightness(cardinal, Directions[it]) }
        val tags = session.tags
        val blocksFlow = { state: BlockState -> state.isIn(tags, FluidFlow.BLOCKS_FLUID_FLOW) }
        val access = ChunkTerrainAccess(chunk)

        val emitter = Emitter(builder)
        val geometry = FluidGeometry()
        val velocity = MVec3d()
        val offset = MVec3f()
        val sampler = if (ChunkMeshDetails.BIOME_SAMPLING in builder.details) context.tints.createSampler(chunk.world) else SingleTintSampler

        fun light(position: BlockPosition, dy: Int): Int {
            val y = position.y + dy
            return TerrainLightUtil.light(access.state(position.x, y, position.z), access.light(position.x, y, position.z))
        }

        for (z in blocks.minPosition.z..blocks.maxPosition.z) {
            for (y in blocks.minPosition.y..blocks.maxPosition.y) {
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
                    offset.x = x.toFloat()
                    offset.y = y.toFloat()
                    offset.z = z.toFloat()

                    val tint = sampler.getFluidTint(chunk, fluid, position).rgb
                    val own = light(position, 0)
                    val top = max(own, light(position, 1))
                    val bottom = max(own, light(position, -1))
                    val transparency = model.transparency

                    val meshed = geometry.mesh(state, content, model.overlay != null, neighbours, x, z, { FluidFlow.flow(content, neighbours, blocksFlow, velocity); velocity.unsafe }) { direction, sprite, positions, uv, back ->
                        val texture = when (sprite) {
                            FluidGeometry.Sprite.STILL -> model.still
                            FluidGeometry.Sprite.FLOWING -> model.flowing
                            FluidGeometry.Sprite.OVERLAY -> model.overlay ?: model.flowing
                        }
                        emitter.quad(offset.unsafe, positions, uv, texture, transparency, if (direction == Directions.DOWN) bottom else top, tint, brightness[direction.ordinal], back)
                    }
                    if (meshed) builder.addBlock(x, y, z)

                    if (Thread.interrupted()) throw InterruptedException()
                }
            }
        }
    }

    companion object {
        private val BACK = intArrayOf(0, 3, 2, 1)

        val FluidModel.transparency get() = maxOf(still.transparency, flowing.transparency, overlay?.transparency ?: still.transparency)

        private fun max(a: Int, b: Int) = maxOf(a and 0xFF, b and 0xFF) or maxOf(a and 0xFF0000, b and 0xFF0000)

        fun shade(tint: Int, brightness: Int) = BakedFace.color(tint, brightness)
    }
}
