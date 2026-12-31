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

import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketDecodeException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketReadException
import org.libreblock.protocol.network.session.status.StatusPingException
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.singleplayer.SingleplayerException
import io.netty.channel.ConnectTimeoutException
import io.netty.handler.codec.DecoderException
import io.netty.handler.codec.EncoderException
import io.netty.handler.timeout.ReadTimeoutException
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.ClosedChannelException
import java.util.concurrent.TimeoutException

/** Titles and reasons of the disconnected screen (spec ui/multiplayer-realms section 7). */
object DisconnectMessages {
    /** The system's texts for a peer that is gone, on Linux, macOS and Windows; the exception types do not tell. */
    private val RESET = Regex("connection (was )?(reset|aborted)|broken pipe|forcibly closed", RegexOption.IGNORE_CASE)

    private fun RenderContext?.translate(key: String, vararg data: Any?): ChatComponent = ScreenText.tr(this, key, *data)

    /** `disconnect.lost` once configuration or play was reached, else the connect failure title; [quickPlay] only before the connection opened. Texts are in the client language of [context]. */
    fun title(transfer: Boolean, configured: Boolean, quickPlay: Boolean = false, context: RenderContext? = null): ChatComponent = context.translate(
        when {
            configured -> "disconnect.lost"
            transfer -> "connect.failed.transfer"
            quickPlay -> "quickplay.error.title"
            else -> "connect.failed"
        }
    )

    /** The reason when resolving or opening the connection failed, without the server address. */
    fun connectFailed(error: Throwable, vararg addresses: String?, context: RenderContext? = null) = connectFailed(error, context) { message -> addresses.fold(message) { it, address -> if (address.isNullOrEmpty()) it else it.replace(address, "") } }

    /** [connectFailed] without `host:port`, the resolved `host/ip:port` or the host of [address]. */
    fun connectFailed(error: Throwable, address: ServerAddress, context: RenderContext? = null): ChatComponent {
        val host = Regex.escape(address.hostname)
        val pattern = Regex("(?:$host)?/\\S*?:${address.port}|$host:${address.port}|$host")
        return connectFailed(error, context) { it.replace(pattern, "") }
    }

    /** The system call and error number the native transport puts before the system's own words. */
    private val SYSTEM_CALL = Regex("\\w+\\(\\.\\.\\) failed(?: with error\\(-?\\d+\\))?: ")

    private fun plain(message: String) = message.replaceFirst(SYSTEM_CALL, "")

    private fun connectFailed(error: Throwable, context: RenderContext?, strip: (String) -> String): ChatComponent {
        val cause = error.cause ?: error
        if (cause is UnknownHostException || error is UnknownHostException) return context.translate("disconnect.genericReason", context.translate("disconnect.unknownHost"))
        if (cause is ClosedChannelException) return context.translate("disconnect.endOfStream")
        if (cause is TimeoutException) return context.translate("disconnect.timeout")
        return context.translate("disconnect.genericReason", strip(plain(cause.message ?: cause.toString())))
    }

    private fun cause(error: Throwable?) = generateSequence(error) { it.cause }.firstOrNull { it is PacketDecodeException || it is PacketHandleException || it is ReadTimeoutException || it is SocketTimeoutException || it is TimeoutException || it is EOFException || it is ClosedChannelException } ?: error

    /** Unwraps decoder/packet-read wrappers; [handle] also unwraps a packet handling wrapper for its description. */
    internal fun unwrap(error: Throwable, handle: Boolean = true): Throwable = when (error) {
        is PacketReadException -> unwrap(error.cause, handle)
        is DecoderException, is EncoderException -> error.cause?.let { unwrap(it, handle) } ?: error
        is PacketHandleException -> if (handle) unwrap(error.cause, handle) else error
        else -> error
    }

    private fun description(error: Throwable): String = unwrap(error).let { plain(it.message ?: it.toString()) }

    /** The reason when an established connection ends with [error], or the generic one without. */
    fun reason(error: Throwable?, context: RenderContext? = null, login: Boolean = false): ChatComponent {
        return when (val cause = cause(error)) {
            null -> context.translate("multiplayer.disconnect.generic")
            is PacketHandleException -> if (login) context.translate("disconnect.genericReason", description(cause)) else context.translate("disconnect.packetError")
            is ReadTimeoutException, is SocketTimeoutException, is TimeoutException -> context.translate("disconnect.timeout")
            is EOFException, is ClosedChannelException -> context.translate("disconnect.endOfStream")
            else -> context.translate("disconnect.genericReason", if (login) description(cause) else "Internal Exception: ${plain(unwrap(cause).toString())}")
        }
    }

    /** The other side went away without closing the connection. */
    private fun reset(error: Throwable?) = generateSequence(error) { it.cause }.any { it is IOException && it !is ConnectException && it.message?.let(RESET::containsMatchIn) == true }

    /**
     * The log text of a connection that ended without a fault of the client (a timeout, a reset, the end of the stream), null for any other [error].
     * Downloads get reset too: only an error the server [connection] itself reported tells that the server is gone.
     */
    fun expected(error: Throwable?, connection: Boolean = false): String? = when (cause(error)) {
        is ReadTimeoutException -> "timed out, nothing received for ${ProtocolDefinition.SOCKET_TIMEOUT}"
        is SocketTimeoutException, is TimeoutException -> "timed out"
        is EOFException, is ClosedChannelException -> "the server closed the connection"
        is PacketHandleException -> null // a fault while handling a packet, whatever caused it
        else -> if (connection && reset(error)) "the server went away" else null
    }

    /** The log text when no connection could be opened, null when [error] is anything else. */
    fun unreachable(error: Throwable?): String? {
        val causes = generateSequence(error) { it.cause }.toList()
        if (causes.any { it is UnknownHostException }) return "unknown host"
        if (causes.any { it is ConnectTimeoutException }) return "timed out"
        val cause = causes.lastOrNull { it is ConnectException || it is NoRouteToHostException } ?: return null
        return plain(cause.message ?: cause.toString())
    }

    /** The log text when a join ended before its session existed because of the network or the own world, null when [error] is anything else. */
    fun joinFailed(error: Throwable): String? = unreachable(error) ?: when {
        error is StatusPingException -> expected(error.cause, connection = true)
        error is SingleplayerException && error.cause == null -> error.message
        else -> null
    }

    /** Whether [error] is a packet handling error or an internal exception, which get a disconnection report. */
    fun reportable(error: Throwable?): Boolean = when (cause(error)) {
        null, is ReadTimeoutException, is SocketTimeoutException, is TimeoutException, is EOFException, is ClosedChannelException -> false
        else -> true
    }
}
