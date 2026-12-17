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

package org.libreblock.data.registries.misc.event.game.handler.player

import org.libreblock.data.chat.message.ClientChatMessage
import org.libreblock.data.chat.type.DefaultMessageTypes
import org.libreblock.data.container.creative.CreativeTooltip
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.game.GameEventHandler
import org.libreblock.protocol.network.session.play.PlaySession

/** The demo hint values of game event 5. */
object DemoEventHandler : GameEventHandler {
    override val identifier = minecraft("demo_event")

    override fun handle(data: Float, session: PlaySession) {
        val key = when (data) {
            101f -> "demo.help.movement"
            102f -> "demo.help.jump"
            103f -> "demo.help.inventory"
            104f -> "demo.day.6"
            else -> return
        }
        hint(session, key)
    }

    private fun hint(session: PlaySession, key: String) =
        session.chat.client(ClientChatMessage(CreativeTooltip.translate(session, key), session.registries.messageType[DefaultMessageTypes.CHAT]!!))
}
