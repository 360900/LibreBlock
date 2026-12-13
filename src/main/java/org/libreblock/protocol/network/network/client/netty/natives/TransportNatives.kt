/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.network.client.netty.natives

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import io.netty.channel.Channel
import io.netty.channel.EventLoopGroup

interface TransportNatives {
    val pool: EventLoopGroup
    val channel: Class<out Channel>


    companion object {
        /** Event loops of a pool. Each connection takes the next loop and a loop's thread lives as long as the client, so the default (two per core) gained an idle thread with every rejoin. */
        const val LOOPS = 2

        fun get(): TransportNatives {
            return catchAll { EpollNatives } ?: NioNatives
        }
    }
}
