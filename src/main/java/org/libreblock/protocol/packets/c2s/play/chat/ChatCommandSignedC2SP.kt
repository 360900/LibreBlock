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

package org.libreblock.protocol.packets.c2s.play.chat

import org.libreblock.data.chat.signature.Acknowledgement
import org.libreblock.data.chat.signature.ChatSignatureProperties.MAX_ARGUMENT_NAME
import org.libreblock.data.chat.signature.ChatSignatureProperties.MAX_SIGNED_ARGUMENTS
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.time.Instant

class ChatCommandSignedC2SP(
    val command: String,
    val time: Instant = Instant.now(),
    val salt: Long,
    val signature: List<Pair<String, ByteArray>>,
    val acknowledgement: Acknowledgement,
) : PlayC2SPacket {

    init {
        require(signature.size <= MAX_SIGNED_ARGUMENTS) { "${signature.size} argument signatures above $MAX_SIGNED_ARGUMENTS" }
        for ((argument, _) in signature) require(argument.length <= MAX_ARGUMENT_NAME) { "Argument name $argument above $MAX_ARGUMENT_NAME" }
    }

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeString(command)
        buffer.writeInstant(time)
        buffer.writeLong(salt)
        buffer.writeVarInt(signature.size)
        for ((argument, signature) in signature) {
            buffer.writeString(argument)
            buffer.writeSignatureData(signature)
        }
        buffer.writeAcknowledgement(acknowledgement)
        buffer.writeByte(acknowledgement.checksum.toInt())
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Signed command (command=$command, time=$time, signature=$signature)" }
    }
}
