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

package org.libreblock.protocol.packets.c2s.play.chat

import org.libreblock.data.chat.signature.Acknowledgement
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.packetChecksum
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.time.Instant

class SignedChatMessageC2SP(
    val message: ByteArray,
    val time: Instant = Instant.now(),
    val salt: Long,
    val signature: ByteArray? = null,
    val acknowledgement: Acknowledgement,
) : PlayC2SPacket {

    override fun write(buffer: PlayOutByteBuffer) {
        buffer.writeByteArray(message)
        buffer.writeInstant(time)
        buffer.writeLong(salt)
        buffer.writeOptional(signature) { buffer.writeSignatureData(it) }
        buffer.writeAcknowledgement(acknowledgement)
        buffer.writeByte(acknowledgement.packetChecksum().toInt())
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_OUT, LogLevels.VERBOSE) { "Signed chat message (message=$message, time=$time, signature=$signature)" }
    }
}
