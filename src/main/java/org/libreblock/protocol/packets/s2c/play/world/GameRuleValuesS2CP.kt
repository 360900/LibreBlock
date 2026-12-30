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
package org.libreblock.protocol.packets.s2c.play.world

import org.libreblock.client.Client
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.GameRulesScreen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class GameRuleValuesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val rules: Map<ResourceLocation, String> = buffer.readMap(
        key = { buffer.readResourceLocation() },
        value = { buffer.readString() },
    )

    /** Only the open game rules screen takes the first reply; a known rule it lacks is a packet handling error (ui/world-options-remote statement 16). */
    override fun handle(session: PlaySession) {
        val client = Client.active ?: return
        val screen = client.context.renderer[GUIRenderer]?.gui?.screens?.firstOrNull() as? GameRulesScreen ?: return // waits for no frame without it
        if (screen.edits.received) return
        screen.edits.check(rules)
        client.openScreen { if (it.gui.screens.firstOrNull() === screen) screen.receive(rules) }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Game rule values (rules=$rules)" }
    }
}
