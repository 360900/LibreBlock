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

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.data.world.chunk.update.AbstractWorldUpdate
import org.libreblock.data.world.chunk.update.SectionMarkEvent
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.ChunkLocalBlockUpdate
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkUnloadUpdate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.sections.SectionReach
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySessionStates

/** Section marks of world/client-chunks 6.2. */
object ChunkRendererChangeListener {

    private fun ChunkRenderer.mark(position: BlockPosition, playerCaused: Boolean) {
        SectionReach.forEachMarked(position) { sections.mark(it, playerCaused) }
        global.touch(position.sectionPosition)
    }

    private fun ChunkRenderer.handle(update: AbstractWorldUpdate) {
        when (update) {
            is SingleBlockUpdate -> mark(update.position, update.playerCaused)
            is ChunkLocalBlockUpdate -> for (change in update.change) mark(BlockPosition.of(update.chunk.position, change.position), false)
            is ChunkUnloadUpdate -> context.queue += { forgetBlockEntities(update.chunk.position) }
            else -> Unit // a chunk packet marks nothing itself: its light task marks the columns around it (protocol/chunk-format 8.8)
        }
    }

    fun register(renderer: ChunkRenderer) {
        val events = renderer.context.events

        events.listen<WorldUpdateEvent> { renderer.handle(it.update) }
        events.listen<SectionMarkEvent> { for (section in it.sections) renderer.sections.mark(section, false) }

        renderer.session::state.observe(this) { if (it == PlaySessionStates.DISCONNECTED) renderer.unloadMeshes() }
    }
}
