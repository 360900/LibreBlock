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

package org.libreblock.protocol.network.session.play.channel.vanila

import org.libreblock.data.registries.fallback.FallbackRegistries
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.modding.channels.DefaultPluginChannels
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.channel.play.PlayChannelHandler
import org.libreblock.protocol.packets.c2s.common.ChannelC2SP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.util.MonotonicClock

object BrandHandler {
    const val VANILLA = "vanilla"
    const val LIBREBLOCK = "libreblock"

    fun register(session: PlaySession) {
        session.channels.play[session.getBrandChannel()] = BrandChannelHandler(session)
    }

    private fun PlaySession.getBrandChannel(): ResourceLocation {
        return FallbackRegistries.DEFAULT_PLUGIN_CHANNELS.forVersion(version)[DefaultPluginChannels.BRAND]!!.name
    }

    private fun PlaySession.sendBrand(channel: ResourceLocation, brand: String) {
        val buffer = PlayOutByteBuffer(this)
        buffer.writeString(brand)
        connection.send(ChannelC2SP(channel, buffer))
    }

    val PlaySession.clientBrand get() = if (profiles.session.fakeBrand) VANILLA else LIBREBLOCK

    fun PlaySession.sendBrand() {
        sendBrand(getBrandChannel(), clientBrand)
    }


    private class BrandChannelHandler(
        private val session: PlaySession,
    ) : PlayChannelHandler {

        override fun handle(buffer: PlayInByteBuffer) {
            val brand = buffer.readString(buffer.size)
            session.serverInfo.brand = brand
            session.telemetry.onServerBrand(brand, MonotonicClock.millis)
        }
    }
}
