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


package org.libreblock.gui.rendering.chunk.sections

import org.libreblock.config.options.OptionsSpec
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.SectionPosition
import java.lang.Math.floorMod

enum class ChunkUpdatePriority {
    NONE,
    PLAYER_AFFECTED,
    NEARBY,
    ;

    /** Whether a selected section is built at once on the render thread instead of being queued. */
    fun buildsNow(position: SectionPosition, playerCaused: Boolean, camera: BlockPosition) = OptionsSpec.compileSynchronously(ordinal, playerCaused, position.centerDistance2(camera).toDouble())

    companion object {
        fun of(id: Int) = entries[floorMod(id, entries.size)]

        fun SectionPosition.centerDistance2(camera: BlockPosition): Int {
            val dx = x * 16 + 8 - camera.x
            val dy = y * 16 + 8 - camera.y
            val dz = z * 16 + 8 - camera.z
            return dx * dx + dy * dy + dz * dz
        }
    }
}
