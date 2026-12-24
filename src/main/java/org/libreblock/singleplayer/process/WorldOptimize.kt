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

package org.libreblock.singleplayer.process

/** The progress of an optimising server: [done] of [total] chunks, converted and skipped ones together. Only its log tells it. */
data class WorldOptimize(val done: Int, val total: Int) {
    val progress get() = if (total <= 0) 0.0f else (done.toFloat() / total).coerceIn(0.0f, 1.0f)

    companion object {
        private val PROGRESS = Regex("^\\[[^\\]]+\\] \\[[^\\]]+/INFO\\]: \\d+% completed \\((\\d+) / (\\d+) chunks\\)")

        /** Null for any other line. */
        fun line(line: String): WorldOptimize? {
            val (done, total) = PROGRESS.find(line)?.destructured ?: return null
            return WorldOptimize(done.toIntOrNull() ?: return null, total.toIntOrNull() ?: return null)
        }
    }
}
