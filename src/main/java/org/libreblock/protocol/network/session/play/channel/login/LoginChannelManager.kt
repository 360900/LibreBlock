/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.session.play.channel.login

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedList
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.channel.ChannelManager
import org.libreblock.protocol.packets.c2s.login.ChannelC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

class LoginChannelManager(
    private val session: PlaySession,
) : ChannelManager<LoginChannelHandler>() {


    fun handle(messageId: Int, channel: ResourceLocation, data: ByteArray) {
        val handlers = handlers[channel] ?: return reject(messageId)

        var handled = 0
        for (handler in handlers.toSynchronizedList()) { // ToDo: properly lock
            val buffer = PlayInByteBuffer(data, session)
            try {
                handler.handle(messageId, buffer)
                handled++
            } catch (error: Throwable) {
                error.printStackTrace()
            }
        }
        if (handled == 0) {
            reject(messageId)
        }
    }

    private fun reject(messageId: Int) {
        send(messageId, null)
    }

    fun send(messageId: Int, data: OutByteBuffer) {
        send(messageId, data.toArray())
    }

    fun send(messageId: Int, data: ByteArray?) {
        if (session.connection.nullCast<NetworkConnection>()?.state != ProtocolStates.LOGIN) {
            throw IllegalStateException("Not in login!")
        }
        session.connection.send(ChannelC2SP(messageId, data))
    }
}
