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

package org.libreblock.gui.rendering.chunk.util

import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.entity.BlockWithEntity
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.update.AbstractWorldUpdate
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.ChunkLocalBlockUpdate
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkDataUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkLightUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkUnloadUpdate
import org.libreblock.data.world.chunk.update.chunk.NeighbourSetUpdate
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.util.VecUtil.inSectionHeight
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

object ChunkRendererChangeListener {

    private val BlockState.hasEntity get() = block is BlockWithEntity<*> || BlockEntityTypes.typeOf(block.identifier) != null

    private fun canIgnore(state: BlockState?, previous: BlockState?): Boolean {
        if (state?.hasEntity == true || previous?.hasEntity == true) return false
        val model = state?.block?.model ?: state?.model
        if (state != null && state.block is FluidBlock) {
            return state.block.fluid.getHeight(state) == state.block.fluid.getHeight(previous)
        }
        val previousModel = previous?.model ?: previous?.block?.model

        if (model == null && previousModel == null) return true
        if ((model == null) != (previousModel == null)) return false
        if (state == null || model == null) Broken()


        // TODO: light update, tints

        return model.matches(state, previous)
    }

    private fun ChunkRenderer.handle(update: SingleBlockUpdate) {
        if (!update.chunk.neighbours.complete) return
        if (canIgnore(update.state, update.previous)) {
            return
        }

        val neighbours = update.chunk.neighbours
        val sectionHeight = update.position.sectionHeight

        invalidate(update.chunk, sectionHeight)
        val inPosition = update.position.inSectionPosition

        if (inPosition.y == 0) {
            invalidate(update.chunk, sectionHeight - 1)
        } else if (inPosition.y == ChunkSize.SECTION_MAX_Y) {
            invalidate(update.chunk, sectionHeight + 1)
        }
        if (inPosition.z == 0) {
            invalidate(neighbours[Directions.NORTH], sectionHeight)
        } else if (inPosition.z == ChunkSize.SECTION_MAX_Z) {
            invalidate(neighbours[Directions.SOUTH], sectionHeight)
        }
        if (inPosition.x == 0) {
            invalidate(neighbours[Directions.WEST], sectionHeight)
        } else if (inPosition.x == ChunkSize.SECTION_MAX_X) {
            invalidate(neighbours[Directions.EAST], sectionHeight)
        }
    }

    private fun ChunkRenderer.handle(update: ChunkLocalBlockUpdate) {
        if (!update.chunk.neighbours.complete) return
        val sectionHeights: Int2ObjectOpenHashMap<BooleanArray> = Int2ObjectOpenHashMap()
        var updates = 0

        for (change in update.change) {
            val position = change.position
            if (canIgnore(change.state, change.previous)) {
                continue
            }
            updates++

            val neighbours = sectionHeights.getOrPut(position.sectionHeight) { BooleanArray(Directions.SIZE) }
            val inSectionHeight = position.y.inSectionHeight
            if (inSectionHeight == 0) {
                neighbours[Directions.O_DOWN] = true
            } else if (inSectionHeight == ChunkSize.SECTION_MAX_Y) {
                neighbours[Directions.O_UP] = true
            }
            if (position.z == 0) {
                neighbours[Directions.O_NORTH] = true
            } else if (position.z == ChunkSize.SECTION_MAX_Z) {
                neighbours[Directions.O_SOUTH] = true
            }
            if (position.x == 0) {
                neighbours[Directions.O_WEST] = true
            } else if (position.x == ChunkSize.SECTION_MAX_X) {
                neighbours[Directions.O_EAST] = true
            }
        }
        if (updates == 0) return

        val neighbours = update.chunk.neighbours
        for ((sectionHeight, neighbourUpdates) in sectionHeights) {
            invalidate(update.chunk, sectionHeight)

            if (neighbourUpdates[0]) {
                invalidate(update.chunk, sectionHeight - 1)
            }
            if (neighbourUpdates[1]) {
                invalidate(update.chunk, sectionHeight + 1)
            }
            if (neighbourUpdates[2]) {
                invalidate(neighbours[Directions.NORTH], sectionHeight)
            }
            if (neighbourUpdates[3]) {
                invalidate(neighbours[Directions.SOUTH], sectionHeight)
            }
            if (neighbourUpdates[4]) {
                invalidate(neighbours[Directions.WEST], sectionHeight)
            }
            if (neighbourUpdates[5]) {
                invalidate(neighbours[Directions.EAST], sectionHeight)
            }
        }
    }

    private fun ChunkRenderer.handle(update: ChunkLightUpdate) {
        if (update.cause == ChunkLightUpdate.Causes.BLOCK_CHANGE) return // change is already covered
        // TODO: Enqueue neighbour sections (light level from cullface)
        invalidate(update.section)
    }


    private fun ChunkRenderer.handle(update: ChunkUnloadUpdate) {
        unload(update.chunk)
    }

    private fun ChunkRenderer.handle(update: NeighbourSetUpdate) {
        invalidate(update.chunk)
    }

    private fun ChunkRenderer.handle(update: ChunkDataUpdate) {
        for (section in update.sections) {
            invalidate(section)
        }
    }


    private fun ChunkRenderer.handle(update: AbstractWorldUpdate) {
        if (context.state == RenderingStates.PAUSED || context.state == RenderingStates.QUITTING || context.state == RenderingStates.STOPPED) return
        when (update) {
            is NeighbourSetUpdate -> handle(update)
            is SingleBlockUpdate -> handle(update)
            is ChunkLocalBlockUpdate -> handle(update)
            is ChunkLightUpdate -> handle(update)
            is ChunkUnloadUpdate -> handle(update)
            is ChunkDataUpdate -> handle(update)
            else -> Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Unknown world update happened: $update" }
        }
    }

    fun register(renderer: ChunkRenderer) {
        val events = renderer.context.events

        events.listen<WorldUpdateEvent> { renderer.handle(it.update) }

        renderer.session::state.observe(this) { if (it == PlaySessionStates.DISCONNECTED) renderer.unload(renderer.world) }

        // chunks may arrive before the renderer is attached
        renderer.invalidate(renderer.world)
    }
}
