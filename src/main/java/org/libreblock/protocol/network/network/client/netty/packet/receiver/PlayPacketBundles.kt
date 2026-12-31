/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.network.client.netty.packet.receiver

import org.libreblock.protocol.network.network.client.netty.exceptions.PacketDecodeException
import org.libreblock.protocol.packets.registry.PacketType
import org.libreblock.protocol.packets.s2c.S2CPacket

/** Groups the packets framed by two bundle delimiters and applies them as one unit when the group closes. */
class PlayPacketBundles(
    private val apply: (List<QueuedS2CP<S2CPacket>>) -> Unit,
    private val close: (PacketDecodeException) -> Unit,
) {
    private var group: MutableList<QueuedS2CP<S2CPacket>>? = null

    /** Frame handling for a received packet; true when the bundle logic consumed it. */
    fun receive(type: PacketType, packet: S2CPacket): Boolean {
        if (type.name == DELIMITER) {
            val group = group
            if (group == null) {
                this.group = ArrayList()
            } else {
                this.group = null
                if (group.isNotEmpty()) apply(group)
            }
            return true
        }

        val group = group ?: return false
        if (type.name == START_CONFIGURATION) {
            this.group = null
            close(PacketDecodeException.bundleEnd())
            return true
        }

        group += QueuedS2CP(type, packet)
        if (group.size > MAX_PACKETS) {
            this.group = null
            close(PacketDecodeException.bundleSize())
        }
        return true
    }

    companion object {
        const val DELIMITER = "bundle_delimiter"
        const val START_CONFIGURATION = "start_configuration"
        const val MAX_PACKETS = 4096
    }
}
