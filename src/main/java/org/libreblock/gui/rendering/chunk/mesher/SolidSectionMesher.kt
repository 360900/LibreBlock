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

package org.libreblock.gui.rendering.chunk.mesher

import de.bixilon.kmath.vec.vec3.f.MVec3f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.data.direction.Directions
import org.libreblock.data.direction.Directions.Companion.O_DOWN
import org.libreblock.data.direction.Directions.Companion.O_EAST
import org.libreblock.data.direction.Directions.Companion.O_NORTH
import org.libreblock.data.direction.Directions.Companion.O_SOUTH
import org.libreblock.data.direction.Directions.Companion.O_UP
import org.libreblock.data.direction.Directions.Companion.O_WEST
import org.libreblock.data.entities.block.BlockEntityRenderGate
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.blocks.types.properties.offset.OffsetBlock
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.chunk.light.types.LightLevel.Companion.MAX_LEVEL
import org.libreblock.data.world.chunk.neighbours.ChunkNeighbours
import org.libreblock.data.world.container.block.BlockSectionDataProvider
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.breaking.BreakingOverlayLogic
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import org.libreblock.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidSectionMesher
import org.libreblock.gui.rendering.chunk.mesher.light.ChunkTerrainAccess
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLighting
import org.libreblock.gui.rendering.chunk.sections.SectionSnapshot
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.tint.sampler.SingleTintSampler
import java.util.*

class SolidSectionMesher(
    val context: RenderContext,
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val fluid = FluidSectionMesher(context)
    private val profile = context.environment.profiles.block.rendering
    private val tints = context.tints
    private var ambientOcclusion = false

    init {
        val profile = context.environment.profiles.rendering
        profile.light::ambientOcclusion.observe(this, true) { this.ambientOcclusion = it }
    }

    private fun areAllNeighboursFullOpaque(position: InSectionPosition, blocks: BlockSectionDataProvider, neighbours: Array<ChunkSection?>): Boolean {
        return (if (position.y > 0) blocks.fullOpaque[position.minusY().index] else (neighbours[Directions.O_DOWN]?.blocks?.fullOpaque?.get(position.with(y = ChunkSize.SECTION_MAX_Y).index) == true))
            && (if (position.y < ChunkSize.SECTION_MAX_Y) blocks.fullOpaque[position.plusY().index] else (neighbours[Directions.O_UP]?.blocks?.fullOpaque?.get(position.with(y = 0).index) == true))

            && (if (position.z > 0) blocks.fullOpaque[position.minusZ().index] else (neighbours[Directions.O_NORTH]?.blocks?.fullOpaque?.get(position.with(z = ChunkSize.SECTION_MAX_Z).index) == true))
            && (if (position.z < ChunkSize.SECTION_MAX_Z) blocks.fullOpaque[position.plusZ().index] else (neighbours[Directions.O_SOUTH]?.blocks?.fullOpaque?.get(position.with(z = 0).index) == true))

            && (if (position.x > 0) blocks.fullOpaque[position.minusX().index] else (neighbours[Directions.O_WEST]?.blocks?.fullOpaque?.get(position.with(x = ChunkSize.SECTION_MAX_X).index) == true))
            && (if (position.x < ChunkSize.SECTION_MAX_X) blocks.fullOpaque[position.plusX().index] else (neighbours[Directions.O_EAST]?.blocks?.fullOpaque?.get(position.with(x = 0).index) == true))
    }

    fun mesh(section: ChunkSection, cache: ChunkMeshCache, neighbourChunks: ChunkNeighbours, neighbours: Array<ChunkSection?>, mesh: ChunkMeshesBuilder, snapshot: SectionSnapshot? = null) {
        val details = mesh.details
        val random = if (profile.antiMoirePattern && ChunkMeshDetails.ANTI_MOIRE_PATTERN in details) Random(0L) else null

        val chunk = section.chunk


        val isLowestSection = section.height == chunk.world.dimension.minSection
        val isHighestSection = section.height == chunk.world.dimension.maxSection
        val blocks = section.blocks
        val entities: ArrayList<BlockEntityRenderer> = if (ChunkMeshDetails.ENTITIES in details) ArrayList(section.entities.count) else EMPTY_ARRAY_LIST

        val sampler = if (ChunkMeshDetails.BIOME_SAMPLING in details) tints.createSampler(chunk.world) else SingleTintSampler
        var tints = RGBArray(1)
        val neighbourBlocks: Array<BlockState?> = arrayOfNulls(Directions.SIZE)
        val light = ByteArray(Directions.SIZE + 1) // last index (6) for the current block

        val offset = BlockPosition.of(chunk.position, section.height)

        val floatOffset = MVec3f()

        val smooth = ambientOcclusion && ChunkMeshDetails.AMBIENT_OCCLUSION in details
        val lighting = TerrainLighting(ChunkTerrainAccess(chunk, snapshot), chunk.world.dimension.cardinalLight)

        val fluids = fluid.blockMesher(section, mesh, snapshot)
        val props = WorldRenderProps(floatOffset.unsafe, mesh, random, neighbourBlocks, light, details, lighting, profile.cutoutLeaves, chunk.world.session.tags) // TODO: really use unsafe?

        val min = blocks.minPosition
        val max = blocks.maxPosition

        for (z in min.z..max.z) {
            for (y in min.y..max.y) {
                for (x in min.x..max.x) {
                    val inSection = InSectionPosition(x, y, z)
                    val state = blocks[inSection] ?: continue
                    if (state.isAir()) continue
                    val position = offset + inSection
                    if (!state.fluidContent.empty) fluids.mesh(inSection, state, position)
                    if (state.block is FluidBlock) {
                        if (Thread.interrupted()) throw InterruptedException()
                        continue
                    }

                    if (ChunkMeshDetails.NON_FULL_BLOCKS !in details && BlockStateFlags.FULL_OUTLINE !in state.flags) continue
                    if (ChunkMeshDetails.MINOR_VISUAL_IMPACT !in details && BlockStateFlags.MINOR_VISUAL_IMPACT in state.flags) continue
                    if (ChunkMeshDetails.CULL_FULL_OPAQUE in details && areAllNeighboursFullOpaque(inSection, blocks, neighbours)) continue

                    val model = (state.block.model ?: state.model)?.takeIf { BreakingOverlayLogic.model(state.block.identifier) }
                    val entity = if (ChunkMeshDetails.ENTITIES in details) section.entities[inSection] else null
                    val entityRenderer = entity?.takeUnless(BlockEntityRenderGate::offScreen)?.let { cache.createEntity(inSection, it) }
                    if (model == null && entityRenderer == null) continue

                    val inChunk = InChunkPosition(inSection.x, position.y, inSection.z)
                    floatOffset.x = x.toFloat()
                    floatOffset.y = y.toFloat()
                    floatOffset.z = z.toFloat()


                    if (ChunkMeshDetails.SIDE_DOWN in details) setDown(inSection, isLowestSection, neighbourBlocks, neighbours, light, section, chunk)
                    if (ChunkMeshDetails.SIDE_UP in details) setUp(isHighestSection, inSection, neighbourBlocks, neighbours, light, section, chunk)

                    // TODO: mesh details (sides)
                    setZ(neighbourBlocks, inChunk, neighbours, light, neighbourChunks, section, chunk)
                    setX(neighbourBlocks, inChunk, neighbours, light, neighbourChunks, section, chunk)


                    light[SELF_LIGHT_INDEX] = section.light[inSection].raw

                    if (ChunkMeshDetails.RANDOM_OFFSET in details && BlockStateFlags.OFFSET in state.flags && state.block is OffsetBlock) {
                        val randomOffset = state.block.getModelOffset(position)
                        floatOffset.x += TerrainSeeds.quantize(randomOffset.x)
                        floatOffset.y += TerrainSeeds.quantize(randomOffset.y)
                        floatOffset.z += TerrainSeeds.quantize(randomOffset.z)
                    }

                    val seed = TerrainSeeds.seedPosition(state, position).hash
                    random?.setSeed(seed)
                    props.reset()
                    props.solid = !props.cutoutLeaves && state.stateFlags?.rule == StateFlags.Rule.LEAVES
                    lighting.begin(state, position, smooth && model?.ambientOcclusion(random) != false)
                    random?.setSeed(seed)


                    val providedTints = sampler.getBlockTint(chunk, state, position, tints)
                    if (providedTints != null) {
                        tints = providedTints
                    }
                    var rendered = false
                    model?.render(props, position, state, entity, providedTints)?.let { if (it) rendered = true }

                    if (entityRenderer != null) {
                        entityRenderer.update(LightLevel(light[SELF_LIGHT_INDEX]))
                        entities += entityRenderer
                        rendered = true
                    }

                    if (rendered) {
                        mesh.addBlock(x, y, z)
                    }
                    if (Thread.interrupted()) throw InterruptedException()
                }
            }
        }
        mesh.entities = entities
    }

    private inline fun setDown(position: InSectionPosition, lowest: Boolean, neighbourBlocks: Array<BlockState?>, neighbours: Array<ChunkSection?>, light: ByteArray, section: ChunkSection, chunk: Chunk) {
        if (position.y == 0) {
            neighbourBlocks[O_DOWN] = neighbours[O_DOWN]?.blocks?.let { it[position.with(y = ChunkSize.SECTION_MAX_Y)] }
            light[O_DOWN] = (if (lowest) chunk.light.bottom else neighbours[O_DOWN]?.light)?.get(position.with(y = ChunkSize.SECTION_MAX_Y))?.raw ?: 0x00
        } else {
            neighbourBlocks[O_DOWN] = section.blocks[position.minusY()]
            light[O_DOWN] = section.light[position.minusY()].raw
        }
    }

    fun setUp(highest: Boolean, position: InSectionPosition, neighbourBlocks: Array<BlockState?>, neighbours: Array<ChunkSection?>, light: ByteArray, section: ChunkSection, chunk: Chunk) {
        if (position.y == ChunkSize.SECTION_MAX_Y) {
            neighbourBlocks[O_UP] = neighbours[O_UP]?.blocks?.let { it[position.with(y = 0)] }
            light[O_UP] = (if (highest) chunk.light.top else neighbours[O_UP]?.light)?.get(position.with(y = 0))?.raw ?: 0x00
        } else {
            neighbourBlocks[O_UP] = section.blocks[position.plusY()]
            light[O_UP] = section.light[position.plusY()].raw
        }
    }

    private inline fun setZ(neighbourBlocks: Array<BlockState?>, position: InChunkPosition, neighbours: Array<ChunkSection?>, light: ByteArray, neighbourChunks: ChunkNeighbours, section: ChunkSection, chunk: Chunk) = when (position.z) {
        0 -> {
            setNeighbour(neighbourBlocks, position.with(z = ChunkSize.SECTION_MAX_Z), light, neighbours[O_NORTH], neighbourChunks[Directions.NORTH], O_NORTH)
            setNeighbour(neighbourBlocks, position.plusZ(), light, section, chunk, O_SOUTH)
        }

        ChunkSize.SECTION_MAX_Z -> {
            setNeighbour(neighbourBlocks, position.minusZ(), light, section, chunk, O_NORTH)
            setNeighbour(neighbourBlocks, position.with(z = 0), light, neighbours[O_SOUTH], neighbourChunks[Directions.SOUTH], O_SOUTH)
        }

        else -> {
            setNeighbour(neighbourBlocks, position.minusZ(), light, section, chunk, O_NORTH)
            setNeighbour(neighbourBlocks, position.plusZ(), light, section, chunk, O_SOUTH)
        }
    }


    private inline fun setX(neighbourBlocks: Array<BlockState?>, position: InChunkPosition, neighbours: Array<ChunkSection?>, light: ByteArray, neighbourChunks: ChunkNeighbours, section: ChunkSection, chunk: Chunk) = when (position.x) {
        0 -> {
            setNeighbour(neighbourBlocks, position.with(x = ChunkSize.SECTION_MAX_X), light, neighbours[O_WEST], neighbourChunks[Directions.WEST], O_WEST)
            setNeighbour(neighbourBlocks, position.plusX(), light, section, chunk, O_EAST)
        }

        ChunkSize.SECTION_MAX_X -> {
            setNeighbour(neighbourBlocks, position.with(x = 0), light, neighbours[O_EAST], neighbourChunks[Directions.EAST], O_EAST)
            setNeighbour(neighbourBlocks, position.minusX(), light, section, chunk, O_WEST)
        }

        else -> {
            setNeighbour(neighbourBlocks, position.minusX(), light, section, chunk, O_WEST)
            setNeighbour(neighbourBlocks, position.plusX(), light, section, chunk, O_EAST)
        }
    }

    private inline fun setNeighbour(blocks: Array<BlockState?>, position: InChunkPosition, light: ByteArray, section: ChunkSection?, chunk: Chunk?, direction: Int) {
        val inSection = position.inSectionPosition
        blocks[direction] = section?.blocks?.let { it[inSection] }

        light[direction] = section?.light?.get(inSection)?.raw ?: 0x00
    }

    companion object {
        const val SELF_LIGHT_INDEX = Directions.SIZE // after all directions
        val EMPTY_ARRAY_LIST = ArrayList<BlockEntityRenderer>(0)
    }
}
