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

import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.text.ChatComponent
import io.netty.handler.timeout.ReadTimeoutException
import java.io.EOFException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.ClosedChannelException
import java.util.concurrent.TimeoutException

data class DisconnectMessage(
    val title: ChatComponent,
    val reason: ChatComponent,
)

object DisconnectMessages {

    fun of(error: Throwable?): DisconnectMessage {
        val cause = generateSequence(error) { it.cause }.firstOrNull { it.isKnown() } ?: error
        return when (cause) {
            is ReadTimeoutException -> message("connection_lost", "timed_out")
            is UnknownHostException -> message("failed", "unknown_host")
            is NoRouteToHostException -> message("failed", "no_route")
            is SocketTimeoutException -> message("connection_lost", "timed_out")
            is TimeoutException -> message("connection_lost", "timed_out")
            is ConnectException -> message("failed", if (cause.message?.contains("refused", ignoreCase = true) == true) "connection_refused" else "unexpected")
            is ClosedChannelException, is EOFException -> message("connection_lost", "server_closed")
            is SocketException -> message("connection_lost", "server_closed")
            else -> message("failed", "unexpected")
        }
    }

    private fun Throwable.isKnown() = this is ReadTimeoutException || this is UnknownHostException || this is NoRouteToHostException || this is SocketException || this is TimeoutException || this is ClosedChannelException || this is EOFException

    private fun message(title: String, reason: String) = DisconnectMessage(
        ChatComponent.of("disconnect.$title".i18n()),
        ChatComponent.of("disconnect.$reason".i18n()),
    )
}
