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

package org.libreblock.protocol.network.network.client.netty.exceptions

import org.libreblock.protocol.network.network.client.netty.exceptions.buffer.PacketBufferUnderflowException

/** A received play packet or bundle that can not be decoded. [message] is what the disconnect screen shows, the [cause] is for the log. */
class PacketDecodeException(
    override val message: String,
    override val cause: Throwable? = null,
) : NetworkException() {
    override fun toString() = "$DECODER_EXCEPTION: $message"

    companion object {
        private const val DECODER_EXCEPTION = "io.netty.handler.codec.DecoderException"

        fun unknown(id: Int, cause: Throwable) = PacketDecodeException("Received unknown packet id $id", cause)

        fun failed(name: String, cause: Throwable) = when (cause) {
            is PacketBufferUnderflowException -> PacketDecodeException("java.io.IOException: Packet play/clientbound/minecraft:$name (${cause.packet}) was larger than I expected, found ${cause.size - cause.read} bytes extra whilst reading packet clientbound/minecraft:$name", cause)
            else -> PacketDecodeException("Failed to decode packet 'clientbound/minecraft:$name'", cause)
        }

        fun bundleSize() = PacketDecodeException("java.lang.IllegalStateException: Too many packets in a bundle")
        fun bundleEnd() = PacketDecodeException("Terminal message received in bundle")
    }
}
