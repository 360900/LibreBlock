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

package org.libreblock.singleplayer.process

/**
 * The world file upgrade the server runs at start (spec protocol/server-management 59 and 60): [progress] is the finished fraction of the file
 * operations, null before the first one finished; [failure] the server's reason once it failed.
 */
data class WorldUpgrade(val progress: Float? = null, val finished: Boolean = false, val failure: String? = null) {
    val failed get() = failure != null

    fun progress(value: Float) = copy(progress = maxOf(progress ?: 0.0f, value))

    companion object {
        const val STARTED = "Starting upgrade for world "
        const val PROGRESS = "Upgrading progress: "
        const val DONE = "Upgrade done for world "

        /** The console's upgrade lines, for a server whose management API is not connected yet: the new state, or null for any other line. */
        fun line(line: String, current: WorldUpgrade?): WorldUpgrade? = when {
            STARTED in line -> current ?: WorldUpgrade()
            PROGRESS in line -> line.substringAfter(PROGRESS).trim().removeSuffix("%").toIntOrNull()?.let { (current ?: WorldUpgrade()).progress(it / 100.0f) }
            DONE in line -> (current ?: WorldUpgrade()).copy(finished = true)
            else -> null
        }
    }
}
