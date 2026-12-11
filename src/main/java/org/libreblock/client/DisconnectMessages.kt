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

package org.libreblock.client

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import io.netty.handler.timeout.ReadTimeoutException
import java.io.EOFException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.ClosedChannelException
import java.util.concurrent.TimeoutException

/** Titles and reasons of the disconnected screen (spec ui/multiplayer-realms section 7). */
object DisconnectMessages {

    private fun translate(key: String, vararg data: Any?): ChatComponent = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(key), *data)

    /** `disconnect.lost` once configuration or play was reached, else the connect failure title; [quickPlay] only before the connection opened. */
    fun title(transfer: Boolean, configured: Boolean, quickPlay: Boolean = false): ChatComponent = translate(
        when {
            configured -> "disconnect.lost"
            transfer -> "connect.failed.transfer"
            quickPlay -> "quickplay.error.title"
            else -> "connect.failed"
        }
    )

    /** The reason when resolving or opening the connection failed, without the server address. */
    fun connectFailed(error: Throwable, vararg addresses: String?): ChatComponent {
        val cause = error.cause ?: error
        if (cause is UnknownHostException || error is UnknownHostException) return translate("disconnect.genericReason", translate("disconnect.unknownHost"))
        var message = cause.message ?: cause.toString()
        for (address in addresses) if (!address.isNullOrEmpty()) message = message.replace(address, "")
        return translate("disconnect.genericReason", message)
    }

    private fun cause(error: Throwable?) = generateSequence(error) { it.cause }.firstOrNull { it is PacketHandleException || it is ReadTimeoutException || it is SocketTimeoutException || it is TimeoutException || it is EOFException || it is ClosedChannelException } ?: error

    /** The reason when an established connection ends with [error], or the generic one without. */
    fun reason(error: Throwable?): ChatComponent {
        return when (val cause = cause(error)) {
            null -> translate("multiplayer.disconnect.generic")
            is PacketHandleException -> translate("disconnect.packetError")
            is ReadTimeoutException, is SocketTimeoutException, is TimeoutException -> translate("disconnect.timeout")
            is EOFException, is ClosedChannelException -> translate("disconnect.endOfStream")
            else -> translate("disconnect.genericReason", "Internal Exception: $cause")
        }
    }

    /** Whether [error] is a packet handling error or an internal exception, which get a disconnection report. */
    fun reportable(error: Throwable?): Boolean = when (cause(error)) {
        null, is ReadTimeoutException, is SocketTimeoutException, is TimeoutException, is EOFException, is ClosedChannelException -> false
        else -> true
    }
}
