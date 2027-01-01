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

package org.libreblock.singleplayer

import org.libreblock.data.language.OwnText
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket

data class PortPair(
    val server: Int,
    val management: Int,
)

object PortAllocator {
    val LOOPBACK: InetAddress = InetAddress.getByName("127.0.0.1")

    fun isFree(port: Int): Boolean {
        if (port !in 1..65535) return false
        return try {
            ServerSocket(port, 1, LOOPBACK).close()
            true
        } catch (_: IOException) {
            false
        }
    }

    fun allocate(preferred: Int? = null, excluded: Set<Int> = emptySet(), attempts: Int = 32): Int {
        if (preferred != null && preferred !in excluded && isFree(preferred)) return preferred
        repeat(attempts) {
            val port = ServerSocket(0, 1, LOOPBACK).use { it.localPort }
            if (port !in excluded && isFree(port)) return port
        }
        throw SingleplayerException(OwnText("singleplayer.error.no_port"))
    }

    fun allocatePair(
        preferred: Pair<Int?, Int?> = Pair(null, null),
        excluded: Set<Int> = emptySet(),
    ): PortPair {
        val server = allocate(preferred.first, excluded)
        val management = allocate(preferred.second, excluded + server)
        return PortPair(server, management)
    }
}
