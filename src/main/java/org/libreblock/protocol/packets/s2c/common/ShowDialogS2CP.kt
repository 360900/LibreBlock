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
import org.libreblock.data.dialog.Dialog
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.nbt.ItemNbt

/** Play `minecraft:show_dialog`: a registry id + 1, or 0 and an inline dialog (spec ui/dialogs statement 1). */
class ShowDialogS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    override val renderInBatch get() = true
    val dialogId = buffer.readVarInt()
    val dialog: Dialog? = when {
        dialogId == 0 -> TextComponentDecoder.strict { DialogCodec.decode(ItemNbt.read(buffer, Int.MAX_VALUE, accounted = false), buffer.session.registries, buffer.session.languageView, buffer.session.dialogs, registryAccess = true) }
        dialogId > 0 -> registered(buffer.session, buffer.session.dialogs.id(dialogId - 1) ?: throw IllegalArgumentException("Unknown dialog id: $dialogId"))
        else -> throw IllegalArgumentException("Negative dialog id: $dialogId")
    }

    /** Null for an entry of the registry that does not decode. */
    private fun registered(session: PlaySession, id: ResourceLocation) = try {
        session.dialogs[id]
    } catch (error: RuntimeException) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Can not decode dialog $id: $error" }
        null
    }

    override fun handle(session: PlaySession) {
        val dialog = dialog ?: return
        Client.active?.openScreen { DialogScreens.open(it, dialog, session) }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Show dialog (dialogId=$dialogId, dialog=$dialog)" }
    }
}
