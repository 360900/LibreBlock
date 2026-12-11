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
package org.libreblock.protocol.packets.s2c.common

import org.libreblock.client.Client
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog.DialogStack
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ShowDialogS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val dialogId = buffer.readVarInt()
    val tag: Any? = when {
        dialogId == 0 -> buffer.readNbt(Int.MAX_VALUE, 512, accounted = false)
        dialogId > 0 -> buffer.session.dialogs.entries.getOrNull(dialogId - 1)?.second ?: throw IllegalArgumentException("Unknown dialog id: $dialogId")
        else -> throw IllegalArgumentException("Negative dialog id: $dialogId")
    }
    val dialog = DialogCodec.decode(tag, buffer.session.registries, buffer.session.language, buffer.session.dialogs.lookup)

    override fun handle(session: PlaySession) {
        Client.active?.openScreen { DialogStack.show(it, session, dialog) }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Show dialog (dialogId=$dialogId, dialog=$dialog)" }
    }
}
