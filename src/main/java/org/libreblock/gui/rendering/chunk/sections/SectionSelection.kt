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

import org.libreblock.data.world.positions.SectionPosition

object SectionSelection {

    /** Dirty sections of [list], in order, that have a mesh or whose 8 horizontal neighbour columns are stored and lit; each selected section is cleaned. */
    fun select(
        list: List<SectionPosition>,
        tracker: SectionDirtyTracker,
        hasMesh: (SectionPosition) -> Boolean,
        neighboursReady: (SectionPosition) -> Boolean,
    ): List<Selected> {
        val selected = ArrayList<Selected>()
        for (position in list) {
            if (!tracker.isDirty(position)) continue
            if (!hasMesh(position) && !neighboursReady(position)) continue
            selected += Selected(position, tracker.isPlayerCaused(position))
            tracker.clean(position)
        }
        return selected
    }

    data class Selected(val position: SectionPosition, val playerCaused: Boolean)
}
