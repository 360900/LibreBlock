/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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

import org.libreblock.data.entities.entities.player.Hands
import de.bixilon.kmath.vec.vec3.i.Vec3i
import org.libreblock.data.entities.entities.vehicle.CommandBlockMinecart
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.modding.event.events.session.play.PlaySessionEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.chat.CommandSuggestionsS2CP

/** Opens the writable book editor ([editor]) or the written book reader for the stack in [hand] (spec ui/book-sign-edit, statements 7 and 16). */
class OpenBookEvent(session: PlaySession, val hand: Hands, val editor: Boolean) : PlaySessionEvent(session), CancelableEvent

/** Opens the editor of the technical block at [position] or of the command block [minecart] (spec ui/book-sign-edit, statement 4). */
class OpenBlockEditorEvent(session: PlaySession, val position: BlockPosition?, val minecart: CommandBlockMinecart? = null) : PlaySessionEvent(session), CancelableEvent

/** Status of the test instance block shown in its open editor (spec ui/book-sign-edit, statement 36). */
class TestInstanceStatusEvent(session: PlaySession, val status: ChatComponent, val size: Vec3i?) : PlaySessionEvent(session)

/** Server command suggestions response delivered to the open command editor (spec ui/book-sign-edit, statement 26). */
class CommandSuggestionsEvent(session: PlaySession, val id: Int, val start: Int, val length: Int, val matches: Array<CommandSuggestionsS2CP.Match>) : PlaySessionEvent(session)
