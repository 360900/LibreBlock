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

package org.libreblock.modding.event.events

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.modding.event.events.session.play.PlaySessionEvent
import org.libreblock.protocol.network.session.play.PlaySession

/** `minecraft:add_transient_block` arrived at monotonic ns [arrival] (spec other/gaps-8 statement 31). */
class TransientBlockEvent(
    session: PlaySession,
    val position: BlockPosition,
    val state: BlockState?,
    val arrival: Long,
) : PlaySessionEvent(session)
