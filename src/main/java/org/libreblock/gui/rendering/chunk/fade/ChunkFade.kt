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

package org.libreblock.gui.rendering.chunk.fade

/** Fade-in of newly meshed sections (rendering/terrain, Chunk fade-in) */
object ChunkFade {
    const val NEAR = 16.0f
    const val ENTITY_VISIBILITY = 0.3f

    /** Visibility of a section [elapsed] ms after its first mesh, with a fade time of [seconds] */
    fun visibility(elapsed: Long, seconds: Float): Float {
        val duration = seconds * 1000.0f
        if (elapsed >= duration) return 1.0f
        return elapsed / duration
    }

    /** Visibility of a vertex [distance] blocks from the camera */
    fun vertex(distance: Float, section: Float): Float {
        val amount = ((distance - NEAR) / NEAR).coerceIn(0.0f, 1.0f)
        return 1.0f + (section - 1.0f) * amount
    }
}
